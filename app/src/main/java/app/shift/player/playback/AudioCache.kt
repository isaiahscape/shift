package app.shift.player.playback

import android.content.Context
import android.media.MediaDataSource
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import app.shift.player.R
import app.shift.player.data.TrackLog
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.SimpleCache
import java.io.IOException
import app.shift.player.data.model.Song
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.sources.SourceRegistry
import app.shift.player.data.sources.SourceResolver
import app.shift.player.playback.resolve.TrackUnavailableException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * On-disk cache of the audio itself: everything played is written to disk on
 * the way through, so seeking back is always a file read and a track heard
 * once plays again without a connection.
 *
 * The cache is keyed by track, not by URL: stream URLs are often single-use,
 * expire within hours, and differ between resolves of the same track, so keying
 * on them would cache every track afresh on every play. Because
 * [CacheDataSource] sits *outside* the resolving data source it sees the
 * original `shift://source` request, and a cache hit never resolves a URL at
 * all.
 *
 * Copies kept under a `shift://watch` address by an older version are still
 * played, from disk alone, as long as they are whole — see [playbackFactory].
 */
@UnstableApi
object AudioCache {

    private const val TAG = "Shift"

    /**
     * The disk budget, straight from [AppSettings] — 512MB by default, roughly
     * 150 tracks at the highest bitrate offered, adjustable up to 10GB — or
     * unlimited — from Settings. Least-recently-used entries are dropped past it, so it's a
     * ceiling rather than something the listener has to manage day to day.
     */
    private val evictor = DynamicLruCacheEvictor(AppSettings.DEFAULT_CACHE_LIMIT_BYTES)

    /**
     * How far into a rendition [cachedPrefixBytes] looks when its real length
     * isn't known yet. Only an upper bound on the answer, so it costs nothing
     * to set well past the half-minute of audio any caller actually wants —
     * eight megabytes covers that even for lossless.
     */
    private const val HEAD_PROBE_BYTES = 8L * 1024 * 1024

    /** How long [savedRenditionOf]'s answer is reused. */
    private const val SAVED_RENDITION_TTL_MS = 5_000L

    private lateinit var cache: SimpleCache
    private val initLock = Any()
    private val initLatch = java.util.concurrent.CountDownLatch(1)

    /** Waits briefly (bounded) if an off-main caller races cold-start cache open. */
    private fun awaitReady() {
        if (!::cache.isInitialized) {
            runCatching { initLatch.await(3, java.util.concurrent.TimeUnit.SECONDS) }
        }
    }

    private lateinit var appContext: Context

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /**
     * Kept in the app's no-backup files directory, not its cache directory.
     *
     * It used to live in `cacheDir`, on the reasoning that it is disposable.
     * It is not disposable to the listener any more: the Cached songs folder
     * lists it, offline playback reads from it, and Settings lets it grow
     * without a ceiling. Android treats `cacheDir` as its own to reclaim — it
     * empties whole cache directories, largest-over-quota first, during idle
     * maintenance whenever storage runs low — and a multi-gigabyte song cache
     * is exactly the app it picks first. That is the "everything vanished
     * overnight, all at once" report: the evictor never touched it, the system
     * did. Here only [DynamicLruCacheEvictor], [clear] and the folder's own
     * remove actions take anything out. No-backup rather than plain
     * `filesDir` so gigabytes of audio are never offered to Auto Backup.
     *
     * [SimpleCache] still copes with files disappearing underneath it by
     * dropping the spans that named them.
     */
    fun init(context: Context) {
        synchronized(initLock) {
            if (::cache.isInitialized) return
            try {
                appContext = context.applicationContext
                evictor.maxBytes = AppSettings.audioCacheLimitBytes.value
                val dir = File(context.noBackupFilesDir, CACHE_DIR_NAME)
                val databaseProvider = StandaloneDatabaseProvider(context)
                migrateFromCacheDir(File(context.cacheDir, LEGACY_CACHE_DIR_NAME), dir, databaseProvider)
                cache = SimpleCache(dir, evictor, databaseProvider)
                val state = context.getSharedPreferences(CACHE_STATE_PREFS, Context.MODE_PRIVATE)
                val format = state.getInt(KEY_CACHE_FORMAT, -1)
                if (format in 0 until CACHE_FORMAT) {
                    cache.keys.toList().forEach { runCatching { cache.removeResource(it) } }
                    TrackLog.d(TAG, "cleared the song cache for cache format $CACHE_FORMAT")
                }
                if (format != CACHE_FORMAT) state.edit().putInt(KEY_CACHE_FORMAT, CACHE_FORMAT).apply()
                if (state.getInt(KEY_MATCHING_SCHEMA, 0) < MATCHING_SCHEMA) {
                    val stale = cache.keys.filter { it.contains(ALT_SUFFIX) || it.contains(HIFI_SUFFIX) }
                    stale.forEach { runCatching { cache.removeResource(it) } }
                    state.edit().putInt(KEY_MATCHING_SCHEMA, MATCHING_SCHEMA).apply()
                    TrackLog.d(TAG, "invalidated ${stale.size} source cache entries after matcher upgrade")
                }
                dropForeignEntries(keep = emptySet())
                scope.launch {
                    AppSettings.audioCacheLimitBytes.collect { maxBytes ->
                        evictor.maxBytes = maxBytes
                        evictor.applyNow(cache)
                    }
                }
            } finally {
                initLatch.countDown()
            }
        }
    }

    /**
     * Moves a cache left in `cacheDir` by an older build to [dir], keeping
     * every track in it. A rename within app storage, so instant and free; the
     * index survives with it, because [SimpleCache] keys its database tables on
     * the uid file inside the directory. Should the rename fail, the old copy
     * is deleted rather than left for the system to find.
     */
    private fun migrateFromCacheDir(legacy: File, dir: File, databaseProvider: StandaloneDatabaseProvider) {
        if (!legacy.isDirectory) return
        if (!dir.exists()) {
            dir.parentFile?.mkdirs()
            if (legacy.renameTo(dir)) {
                TrackLog.d(TAG, "moved the song cache out of the system-clearable cache directory")
                return
            }
        }
        runCatching { SimpleCache.delete(legacy, databaseProvider) }
            .onFailure { legacy.deleteRecursively() }
    }

    /** True when the on-disk audio cache currently holds any cached bytes. */
    fun hasCachedData(): Boolean {
        awaitReady()
        if (!::cache.isInitialized) return false
        return runCatching { cache.cacheSpace > 0L }.getOrDefault(false)
    }

    /** Drops everything on disk. The listener asked; no grace period. */
    fun clear(onComplete: () -> Unit = {}) {
        savedRenditions.clear()
        scope.launch {
            cache.keys.toList().forEach { runCatching { cache.removeResource(it) } }
            _contentsChanged.value++
            withContext(Dispatchers.Main) { onComplete() }
        }
    }

    /**
     * Throws away everything held for the track [uri] plays, so the next open
     * fetches it again from the top.
     *
     * For when what is on disk is the problem rather than the network: a
     * half-written entry, or one filled from two different files and now
     * unreadable at the seam. The cost is a re-download rather than a track
     * that cannot be played at all.
     *
     * A key still locked by a live reader can't be removed; that throw is
     * caught rather than prevented, because the alternative is holding a lock
     * of our own across the player's teardown.
     *
     * Runs on the caller's thread rather than off in [scope], so that a caller
     * about to re-open the track can be sure the old bytes are gone first.
     * Call it off the main thread.
     *
     * @param keepComplete spare every entry that is on disk in full. For a
     *   failure that was the network's rather than the file's — a dropped
     *   connection, an expired URL, no connection at all. A complete entry is
     *   never written to again, so it cannot be the half-filled seam this
     *   exists to clear, and throwing it away for a network error is how
     *   playing offline used to delete the very songs it was playing.
     */
    fun discard(uri: Uri, keepComplete: Boolean = false) {
        val key = keyFactory.buildCacheKey(DataSpec(uri))
        val about = mediaIdIn(uri)
        if (keepComplete && isComplete(key)) {
            TrackLog.d(TAG, "kept complete cache entry $key through a network failure", about = about)
            return
        }
        runCatching { cache.removeResource(key) }
            .onSuccess {
                savedRenditions.clear()
                TrackLog.d(TAG, "discarded cache entry $key", about = about)
            }
            .onFailure { TrackLog.d(TAG, "cache entry $key still in use: ${it.message}", about = about) }
    }

    /**
     * Marks a read made for the Shift watch app. Its streams are capped below
     * lossless — see [AppSettings.streamCeilingOverride] — and so are kept apart
     * from this phone's own: a lossless file cached by the phone must never be
     * what the watch is handed, and the other way round.
     */
    const val WATCH_READ_PARAM = "watch_read"

    private val keyFactory = CacheKeyFactory { spec ->
        val key = phoneKey(spec)
        if (spec.uri.getQueryParameter(WATCH_READ_PARAM) != null) "$key$WATCH_SUFFIX" else key
    }

    private fun phoneKey(spec: androidx.media3.datasource.DataSpec): String =
        spec.uri.takeIf { it.scheme == "shift" }?.getQueryParameter("v")
            ?.let { videoId -> savedRenditionOf(videoId) ?: videoId }
            // A source-backed track keys on the source and its track id alone.
            // The full URI would work but carries the title and artist used
            // for cross-source matching, and the same track queued from a row
            // that spelled either of them differently would then occupy a
            // second copy of itself on disk.
            ?: spec.uri.takeIf { it.authority == "source" }?.let { uri ->
                val source = uri.getQueryParameter("s")
                val track = uri.getQueryParameter("t")
                if (source != null && track != null) {
                    "$source|$track"
                } else {
                    null
                }
            }
            ?: spec.key
            ?: spec.uri.toString()

    /**
     * The best whole copy an older version kept of [videoId], or null when it
     * left none. Such a track can have several entries — `id`, `id#alt`,
     * `id#hifi` — and nothing fills any of them now, so the largest complete one
     * is simply the best audio there is. A copy made for the watch is capped
     * below that and is never offered to this phone.
     *
     * Remembered for a few seconds: every open and every crossfade tick asks,
     * and the answer takes the cache's whole key set and a file read.
     */
    private fun savedRenditionOf(videoId: String): String? {
        if (!::cache.isInitialized) return null
        val now = SystemClock.elapsedRealtime()
        savedRenditions[videoId]?.let { (at, key) ->
            if (now - at < SAVED_RENDITION_TTL_MS) return key.ifEmpty { null }
        }
        if (savedRenditions.size > MAX_NOTED_SONGS) savedRenditions.clear()
        val best = cache.keys
            .filter { it == videoId || it.startsWith("$videoId#") }
            .filter { !it.endsWith(WATCH_SUFFIX) && isComplete(it) && containerOf(it) != null }
            .maxByOrNull { ContentMetadata.getContentLength(cache.getContentMetadata(it)) }
        savedRenditions[videoId] = now to best.orEmpty()
        return best
    }

    /** [savedRenditionOf]'s answers and when they were found; an empty key means there was none. */
    private val savedRenditions = ConcurrentHashMap<String, Pair<Long, String>>()

    /** Whether every byte of the entry [key] is on disk. */
    private fun isComplete(key: String): Boolean = runCatching {
        val length = ContentMetadata.getContentLength(cache.getContentMetadata(key))
        length > 0 && cache.isCached(key, 0, length)
    }.getOrDefault(false)

    /**
     * Whether the device has no usable connection right now. Asked by the
     * places that must behave differently offline, such as deciding whether a
     * failed read means the bytes on disk are bad.
     */
    fun isOffline(): Boolean {
        if (!::appContext.isInitialized) return false
        val connectivity = appContext.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = runCatching { connectivity.getNetworkCapabilities(connectivity.activeNetwork) }
            .getOrNull()
        return capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true
    }

    /** One track in the Cached songs folder. */
    data class CachedSong(
        val song: Song,
        /** Bytes on disk across every kept rendition of the track. */
        val bytes: Long,
        /** When any of those bytes were last read or written, epoch millis. */
        val lastUsedMs: Long,
        /**
         * Whether one of those renditions is on disk from first byte to last —
         * what playing it with no connection, and saving it to Downloads
         * straight from the cache, both need. See [completeCopyOf].
         */
        val complete: Boolean,
    )

    private val _contentsChanged = MutableStateFlow(0)

    /** Bumped whenever the cache is emptied, so an open Cached songs folder can re-read itself. */
    val contentsChanged: StateFlow<Int> = _contentsChanged.asStateFlow()

    /**
     * What the queue said about the tracks the cache is about to hold.
     *
     * The resolver seam [recordServed] runs at only has a DataSpec in hand, so
     * the title and artwork the folder shows are noted here by the player as
     * tracks are queued up and become current. Bounded: only tracks near the
     * playhead are ever being written.
     */
    private val notedSongs = ConcurrentHashMap<String, Song>()

    /**
     * Tracks that have become current this session — the ones playback has
     * really played. Read by [recordServed] for entries whose first bytes
     * arrive after the track became current.
     */
    private val playedIds = ConcurrentHashMap.newKeySet<String>()

    /**
     * Remembers [songs]' metadata for the cache entries they are about to
     * fill, and backfills it into any entry already tagged without it.
     */
    fun noteSongs(songs: List<Song>) {
        val playable = songs.filter { it.localUri == null && it.videoId.isNotBlank() }
        if (playable.isEmpty()) return
        if (notedSongs.size > MAX_NOTED_SONGS) notedSongs.clear()
        playable.forEach { notedSongs[it.videoId] = it }
        if (!::cache.isInitialized) return
        scope.launch {
            val keys = cache.keys
            playable.forEach { song ->
                val base = cacheKeyBaseOf(song.videoId)
                keys.filter { it == base || it.startsWith("$base#") }.forEach { key ->
                    runCatching {
                        val meta = cache.getContentMetadata(key)
                        if (meta.get(META_ORIGIN, null as String?) == null) return@runCatching
                        if (meta.get(META_TITLE, null as String?) != null &&
                            meta.get(META_ART, null as String?) != null
                        ) {
                            return@runCatching
                        }
                        cache.applyContentMetadataMutations(
                            key,
                            ContentMetadataMutations().also { describe(it, song, null) },
                        )
                    }
                }
            }
        }
    }

    /**
     * The track [song] just became current, playing from [uri]: marks the
     * entry the player reads it from as played, which is what lists it in the
     * Cached songs folder.
     *
     * The key comes from the same [keyFactory] the player's [CacheDataSource]
     * uses, so it names exactly the rendition playback is reading, never a
     * sibling copy something else wrote. A track replayed entirely from disk
     * never reaches [recordServed], so this is also what keeps such a replay
     * counted. If the entry doesn't exist yet, [recordServed] marks it as its
     * first bytes arrive.
     */
    fun notePlayed(song: Song, uri: Uri?) {
        if (song.localUri != null || song.videoId.isBlank()) return
        if (playedIds.size > MAX_NOTED_SONGS) playedIds.clear()
        playedIds += song.videoId
        noteSongs(listOf(song))
        if (!::cache.isInitialized || uri?.scheme != "shift") return
        scope.launch {
            val key = keyFactory.buildCacheKey(DataSpec(uri))
            runCatching {
                val meta = cache.getContentMetadata(key)
                if (meta.get(META_ORIGIN, null as String?) == null) return@runCatching
                if (meta.get(META_PLAYED, null as String?) != null) return@runCatching
                cache.applyContentMetadataMutations(
                    key,
                    ContentMetadataMutations().set(META_PLAYED, "1"),
                )
            }
        }
    }

    /**
     * Tags the cache entry [spec] is filling with the track it belongs to.
     *
     * Called from the player's resolving data source — see PlaybackService.
     * [CacheDataSource] has already put the cache key it is writing under into
     * [DataSpec.key], so the tag lands on exactly the entry being filled.
     *
     * Stored in the entry's own content metadata rather than a side table:
     * it is evicted, discarded and cleared together with the bytes it
     * describes, and there is nothing to keep in step.
     */
    fun recordServed(spec: DataSpec) {
        if (!::cache.isInitialized) return
        if (spec.uri.scheme != "shift") return
        val mediaId = mediaIdIn(spec.uri) ?: return
        val key = spec.key ?: keyFactory.buildCacheKey(spec)
        val song = notedSongs[mediaId]
        runCatching {
            val meta = cache.getContentMetadata(key)
            fun has(name: String) = meta.get(name, null as String?) != null
            val played = has(META_PLAYED) || mediaId in playedIds
            val tagged = meta.get(META_ORIGIN, null as String?) == ORIGIN_ADDON &&
                meta.get(META_MEDIA_ID, null as String?) == mediaId &&
                has(META_PLAYED) == played
            // Every re-open — a seek, a continuation fetch — passes through
            // here. Only write when something would actually change.
            if (tagged && (song == null || has(META_TITLE))) return
            cache.applyContentMetadataMutations(
                key,
                ContentMetadataMutations().also { mutations ->
                    mutations.set(META_ORIGIN, ORIGIN_ADDON)
                    mutations.set(META_MEDIA_ID, mediaId)
                    if (played) mutations.set(META_PLAYED, "1")
                    describe(mutations, song, spec.uri)
                },
            )
        }.onFailure {
            TrackLog.d(TAG, "could not tag cache entry $key: ${it.message}", about = mediaId)
        }
    }

    /** Writes what the folder shows about a track into [mutations]. */
    private fun describe(mutations: ContentMetadataMutations, song: Song?, uri: Uri?) {
        val title = song?.title?.takeIf { it.isNotBlank() } ?: uri?.getQueryParameter("n")
        val artist = song?.artist?.takeIf { it.isNotBlank() } ?: uri?.getQueryParameter("a")
        val album = song?.albumName?.takeIf { it.isNotBlank() } ?: uri?.getQueryParameter("l")
        val duration = song?.durationText
            ?: uri?.getQueryParameter("d")?.toIntOrNull()?.let { "%d:%02d".format(Locale.ROOT, it / 60, it % 60) }
        title?.takeIf { it.isNotBlank() }?.let { mutations.set(META_TITLE, it) }
        artist?.takeIf { it.isNotBlank() }?.let { mutations.set(META_ARTIST, it) }
        album?.takeIf { it.isNotBlank() }?.let { mutations.set(META_ALBUM, it) }
        duration?.takeIf { it.isNotBlank() }?.let { mutations.set(META_DURATION, it) }
        song?.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { mutations.set(META_ART, it) }
    }

    /**
     * Every track the player has played that is still on disk, most recently
     * used first — what the Cached songs folder lists. Only the entries
     * playback read from count, not ones only fetched.
     *
     * A track owns up to several entries (see [keyFactory]); they are folded
     * into one row. Spans are checked against the disk rather than trusted:
     * the system's "Clear cache" deletes the files underneath a running
     * [SimpleCache], which goes on believing in them until it next reads one.
     */
    suspend fun cachedSongs(): List<CachedSong> = withContext(Dispatchers.IO) {
        awaitReady()
        if (!::cache.isInitialized) return@withContext emptyList()
        class Entry(
            val meta: ContentMetadata,
            val bytes: Long,
            val touched: Long,
            val complete: Boolean,
        )
        val byTrack = LinkedHashMap<String, MutableList<Entry>>()
        for (key in cache.keys) {
            val meta = runCatching { cache.getContentMetadata(key) }.getOrNull() ?: continue
            if (meta.get(META_ORIGIN, null as String?) == null) continue
            if (meta.get(META_PLAYED, null as String?) == null) continue
            val mediaId = meta.get(META_MEDIA_ID, null as String?) ?: continue
            val spans = cache.getCachedSpans(key).filter { it.isCached && it.file?.exists() == true }
            val bytes = spans.sumOf { it.length }
            if (bytes <= 0L) continue
            val touched = spans.maxOf { it.lastTouchTimestamp }
            val length = ContentMetadata.getContentLength(meta)
            val complete = length > 0 && bytes >= length && cache.isCached(key, 0, length)
            byTrack.getOrPut(mediaId) { mutableListOf() } += Entry(meta, bytes, touched, complete)
        }
        byTrack.map { (mediaId, entries) ->
            fun field(name: String): String? =
                entries.firstNotNullOfOrNull { it.meta.get(name, null as String?)?.takeIf(String::isNotBlank) }
            val bytes = entries.sumOf { it.bytes }
            val lastUsed = entries.maxOf { it.touched }
            val complete = entries.any { it.complete }
            val noted = notedSongs[mediaId]
            val fromServer = SourceRegistry.parseTrackKey(mediaId) != null
            CachedSong(
                song = Song(
                    videoId = mediaId,
                    title = field(META_TITLE) ?: noted?.title?.takeIf(String::isNotBlank) ?: mediaId,
                    artist = field(META_ARTIST) ?: noted?.artist.orEmpty(),
                    thumbnailUrl = field(META_ART) ?: noted?.thumbnailUrl,
                    durationText = field(META_DURATION) ?: noted?.durationText,
                    albumName = field(META_ALBUM) ?: noted?.albumName,
                    // The row's second line: where the copy came from, what
                    // it costs on disk, and — when only part of it is there —
                    // that it will need a connection to play to the end.
                    downloadFormat = listOfNotNull(
                        "Server".takeIf { fromServer },
                        formatBytes(bytes),
                        appContext.getString(R.string.cached_song_partial).takeUnless { complete },
                    ).joinToString(" · "),
                    localDateAddedSeconds = lastUsed / 1000,
                ),
                bytes = bytes,
                lastUsedMs = lastUsed,
                complete = complete,
            )
        }.sortedByDescending { it.lastUsedMs }
    }

    /** Every cache key holding a rendition of [mediaId]; see [keyFactory]. */
    private fun keysOf(mediaId: String): List<String> {
        val base = cacheKeyBaseOf(mediaId)
        return cache.keys.filter { key ->
            key == base || key.startsWith("$base#") ||
                runCatching { cache.getContentMetadata(key).get(META_MEDIA_ID, null as String?) }
                    .getOrNull() == mediaId
        }
    }

    /**
     * Whether the cache holds any bytes of [mediaId] — what decides whether a
     * song's menu offers to remove it from the cache. Reads the index, so call
     * it off the main thread.
     */
    fun holds(mediaId: String): Boolean {
        if (!::cache.isInitialized || mediaId.isBlank()) return false
        return keysOf(mediaId).any { key -> cache.getCachedSpans(key).any { it.isCached } }
    }

    /**
     * Takes every rendition of [mediaId] off disk, and with it the track's row
     * in the Cached songs folder. The listener asked, from a song's menu or
     * the folder itself.
     *
     * A track that is playing right now keeps playing: the reader already has
     * its file open, and whatever it fetches after this is written back. It is
     * forgotten as played, though, so those bytes come back as ordinary cache
     * the folder does not list rather than undoing the removal in front of the
     * listener.
     *
     * @return how many entries went.
     */
    suspend fun remove(mediaId: String): Int = withContext(Dispatchers.IO) {
        if (!::cache.isInitialized || mediaId.isBlank()) return@withContext 0
        playedIds.remove(mediaId)
        savedRenditions.remove(mediaId)
        var removed = 0
        keysOf(mediaId).forEach { key ->
            runCatching { cache.removeResource(key) }
                .onSuccess { removed++ }
                .onFailure { TrackLog.d(TAG, "cache entry $key still in use: ${it.message}", about = mediaId) }
        }
        TrackLog.d(TAG, "removed $removed cache entries at the listener's request", about = mediaId)
        _contentsChanged.value++
        removed
    }

    /**
     * One rendition of a track that is on disk in full, ready to be copied out
     * by [copyOut] — see [completeCopyOf].
     */
    class CompleteCopy(
        internal val key: String,
        val length: Long,
        /** The file extension its container is saved under: `webm`, `m4a` or `flac`. */
        val extension: String,
        val mimeType: String,
    )

    /**
     * The best complete copy of [mediaId] the cache holds, or null when none
     * is whole or its container is not one a download can be filed as.
     *
     * This is what lets the Cached songs folder save a track to Downloads
     * without the network — the bytes are already here, and fetching them
     * again would spend the listener's data on a file they have. The largest
     * complete rendition is taken, which across one track's renditions is the
     * highest quality. A copy made for the watch is never offered: it is
     * capped below what the phone would keep.
     *
     * The container is read off the file's own first bytes rather than
     * inferred from where it came from: a substituted rendition can be any of
     * several, and a manifest cached by mistake must not become a `.flac`.
     */
    fun completeCopyOf(mediaId: String): CompleteCopy? {
        if (!::cache.isInitialized || mediaId.isBlank()) return null
        return keysOf(mediaId)
            .filterNot { it.endsWith(WATCH_SUFFIX) }
            // Never an addon's own file. Those are kept to be *played*, and an addon whose manifest says
            // `allowDownloads: 0` plays but does not download. Copying its file
            // out of the cache would be a download it was never asked about,
            // so the network route decides instead, where that rule is applied.
            .filterNot { key ->
                runCatching { cache.getContentMetadata(key).get(META_ORIGIN, null as String?) }
                    .getOrNull() == ORIGIN_ADDON
            }
            .mapNotNull { key ->
                val length = runCatching { ContentMetadata.getContentLength(cache.getContentMetadata(key)) }
                    .getOrDefault(C.LENGTH_UNSET.toLong())
                if (length <= 0 || !cache.isCached(key, 0, length)) return@mapNotNull null
                val (extension, mime) = containerOf(key) ?: return@mapNotNull null
                CompleteCopy(key, length, extension, mime)
            }
            .maxByOrNull { it.length }
    }

    /** The container of the entry [key], from the magic at its very start. */
    private fun containerOf(key: String): Pair<String, String>? {
        val head = cache.getCachedSpans(key)
            .firstOrNull { it.position == 0L && it.isCached }
            ?.file
            ?.takeIf { it.exists() }
            ?: return null
        val magic = ByteArray(CONTAINER_MAGIC_BYTES)
        val read = runCatching { head.inputStream().use { it.read(magic) } }.getOrDefault(-1)
        if (read < magic.size) return null
        return cachedContainerOf(magic)
    }

    /**
     * Writes [copy] to [sink] from disk alone, never the network.
     *
     * Read through a [CacheDataSource] with no upstream at all, so a span that
     * has gone missing since [completeCopyOf] looked fails the copy instead of
     * being quietly filled from a stream that may be a different file.
     */
    suspend fun copyOut(
        copy: CompleteCopy,
        sink: java.io.OutputStream,
        onProgress: (written: Long, total: Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        // No upstream factory, so anything not on disk fails rather than streams.
        val source = CacheDataSource.Factory().setCache(cache).createDataSource()
        val spec = DataSpec.Builder()
            .setUri(Uri.parse("shift://cache"))
            .setKey(copy.key)
            .setPosition(0)
            .setLength(copy.length)
            .build()
        try {
            source.open(spec)
            val buffer = ByteArray(COPY_BUFFER_BYTES)
            var written = 0L
            while (written < copy.length) {
                ensureActive()
                val read = source.read(buffer, 0, buffer.size)
                if (read == C.RESULT_END_OF_INPUT) break
                sink.write(buffer, 0, read)
                written += read
                onProgress(written, copy.length)
            }
            if (written < copy.length) {
                throw IOException("cached copy ended at $written of ${copy.length} bytes")
            }
        } finally {
            source.close()
        }
    }

    /**
     * Drops every tagged entry that can never be played from start to end,
     * except the ones belonging to [keep]: the tracks around the playhead,
     * whose bytes are still being read and seeked through.
     *
     * A complete copy stays, and plays straight off disk next time — after a
     * restart, or with no connection at all. What goes is what cannot be
     * finished safely: a partial addon file has nobody left to finish it once
     * its signed URL is gone, and the next resolve may land on a different file
     * and stream it into the middle. Untagged entries — a network share's —
     * are always the same file and are left to the evictor.
     */
    fun dropForeignEntries(keep: Set<String>) {
        if (!::cache.isInitialized) return
        scope.launch {
            var dropped = 0
            cache.keys.toList().forEach { key ->
                val meta = runCatching { cache.getContentMetadata(key) }.getOrNull() ?: return@forEach
                if (meta.get(META_ORIGIN, null as String?) == null || isWorthKeeping(key, meta)) return@forEach
                val mediaId = meta.get(META_MEDIA_ID, null as String?)
                if (mediaId != null && mediaId in keep) return@forEach
                runCatching { cache.removeResource(key) }
                    .onSuccess { dropped++ }
                    .onFailure { TrackLog.d(TAG, "unkept cache entry $key still in use: ${it.message}") }
            }
            if (dropped > 0) {
                savedRenditions.clear()
                TrackLog.d(TAG, "dropped $dropped cache entries that could not be finished")
            }
        }
    }

    /**
     * Whether the tagged file under [key] is worth keeping once the queue has
     * moved past it. Each condition rules out a copy that would do harm, or
     * nothing at all, if it were kept:
     *
     *  - **Complete.** A whole entry is never written to again, so it can't
     *    become the mixed-file seam a partial one is.
     *  - **Audio, by its first bytes.** An addon can answer with a DASH
     *    manifest, and the XML lands under the track's own key; kept, the next
     *    play would read a manifest of expired segment URLs off disk as if it
     *    were the song. WebM, MP4 and FLAC pass, as [cachedContainerOf] reads
     *    them.
     *  - **Reachable.** An older version also cached copies for analysis alone
     *    and upgrades of addon tracks, which nothing opens any more.
     */
    private fun isWorthKeeping(key: String, meta: ContentMetadata): Boolean {
        fun has(name: String) = meta.get(name, null as String?) != null
        val analysisOnly = has(META_ANALYSIS) && !has(META_PLAYBACK) && !has(META_PLAYED)
        val addonUpgrade = key.contains('|') && key.contains(HIFI_SUFFIX)
        return !analysisOnly && !addonUpgrade && isComplete(key) && containerOf(key) != null
    }

    /** The part of a cache key that names the track, before any `#rendition`; see [keyFactory]. */
    private fun cacheKeyBaseOf(mediaId: String): String =
        SourceRegistry.parseTrackKey(mediaId)?.let { (source, track) -> "$source|$track" } ?: mediaId

    private fun formatBytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024) "%.1f GB".format(Locale.ROOT, mb / 1024) else "%.1f MB".format(Locale.ROOT, mb)
    }

    private const val META_ORIGIN = "bc_origin"

    /**
     * [META_ORIGIN] of every entry written now: an addon's file. Entries from an
     * older version can carry another value, which [completeCopyOf] relies on to
     * tell the copies that may still be saved to Downloads.
     */
    private const val ORIGIN_ADDON = "OTHER"
    private const val META_MEDIA_ID = "bc_media_id"
    private const val META_TITLE = "bc_title"
    private const val META_ARTIST = "bc_artist"
    private const val META_ALBUM = "bc_album"
    private const val META_DURATION = "bc_duration"
    private const val META_ART = "bc_art"

    /** Set by an older version once playback, not analysis, had read an entry. */
    private const val META_PLAYBACK = "bc_playback"

    /** Set by an older version on a copy it downloaded to analyse. */
    private const val META_ANALYSIS = "bc_analysis"

    /** Set once the player has played the track from this entry. */
    private const val META_PLAYED = "bc_played"
    private const val MAX_NOTED_SONGS = 256
    private const val COPY_BUFFER_BYTES = 64 * 1024

    private const val CACHE_DIR_NAME = "audio_cache"
    private const val LEGACY_CACHE_DIR_NAME = "audio"
    private const val CACHE_STATE_PREFS = "audio_cache_state"
    private const val KEY_CACHE_FORMAT = "cache_format"

    /**
     * Bumped only by a build whose keys or bytes the previous one's cache
     * cannot be read under. Bumping it empties the Cached songs folder for
     * everyone who updates, so it is not for ordinary releases.
     */
    private const val CACHE_FORMAT = 1
    private const val KEY_MATCHING_SCHEMA = "matching_schema"
    private const val MATCHING_SCHEMA = 3
    private const val ALT_SUFFIX = "#alt"
    private const val HIFI_SUFFIX = "#hifi"
    private const val WATCH_SUFFIX = "#watch"

    /**
     * Wraps [upstream] so everything played is written to disk on the way
     * through, and anything already there is served without a request.
     * Local file and content URIs bypass disk caching to prevent redundant writes.
     *
     * A `shift://watch` address can only be answered from a whole copy already
     * on disk. It is opened with no upstream, so an unexpected hole fails rather
     * than being filled from somewhere else, and without such a copy the open
     * fails for good — see [TrackUnavailableException].
     */
    fun playbackFactory(upstream: DataSource.Factory): DataSource.Factory = DataSource.Factory {
        awaitReady()
        val cacheDs = cacheFactory(upstream).createDataSource()
        val upstreamDs = upstream.createDataSource()
        val diskOnlyDs = diskOnlyFactory().createDataSource()
        object : DataSource {
            private var activeDs: DataSource = cacheDs

            override fun addTransferListener(transferListener: TransferListener) {
                cacheDs.addTransferListener(transferListener)
                upstreamDs.addTransferListener(transferListener)
                diskOnlyDs.addTransferListener(transferListener)
            }

            override fun open(dataSpec: DataSpec): Long {
                val uri = dataSpec.uri
                activeDs = when {
                    uri.scheme == "file" || uri.scheme == "content" -> upstreamDs
                    uri.scheme == "http" && uri.host == "127.0.0.1" -> upstreamDs
                    uri.scheme == "shift" && uri.authority != "source" -> {
                        if (!isFullyCached(uri)) throw TrackUnavailableException(mediaIdIn(uri))
                        diskOnlyDs
                    }
                    else -> cacheDs
                }
                return activeDs.open(dataSpec)
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                activeDs.read(buffer, offset, length)

            override fun getUri(): Uri? = activeDs.uri

            override fun close() {
                activeDs.close()
            }
        }
    }

    /** Reads what is on disk and fails at the first byte that is not. */
    private fun diskOnlyFactory() = CacheDataSource.Factory()
        .setCache(cache)
        .setCacheKeyFactory(keyFactory)

    private fun cacheFactory(upstream: DataSource.Factory) = CacheDataSource.Factory()
        .setCache(cache)
        .setUpstreamDataSourceFactory(upstream)
        .setCacheKeyFactory(keyFactory)
        // A cache write that fails (full disk, evicted mid-write) should drop
        // to streaming, not surface as a playback error.
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /** Set once the player exists; see [excerptSource]. */
    @Volatile
    private var upstreamFactory: DataSource.Factory? = null

    fun setUpstream(factory: DataSource.Factory) {
        upstreamFactory = factory
    }

    /**
     * A reader over [song]'s own audio, for cutting an excerpt out of it — the
     * lyrics share video, the year recap — and the URI to open it with. Works
     * for anything the app can play: a saved or device file, a network share, a
     * whole cached copy, or a track an addon serves.
     *
     * Nothing it fetches is cached. An excerpt is a few seconds from the middle
     * of a file, and writing those under the track's own key would leave a
     * partial entry for the next play to finish from a different stream.
     *
     * Null when there is no audio to read, and until the player's upstream
     * exists. Checks for a saved file, so call it off the main thread.
     */
    fun excerptSource(song: Song): Pair<DataSource.Factory, Uri>? {
        val upstream = upstreamFactory ?: return null
        val uri = song.toMediaItem().localConfiguration?.uri ?: return null
        val factory = when {
            uri.scheme != "shift" -> upstream
            isFullyCached(uri) -> diskOnlyFactory()
            uri.authority == "source" -> upstream
            else -> return null
        }
        return DataSource.Factory { UngatedDataSource(factory.createDataSource()) } to uri
    }

    /**
     * Opens past [DirectSourceGate], which holds a track back until it is about
     * to play: an excerpt is of a track that usually is not in the queue at all.
     */
    private class UngatedDataSource(private val source: DataSource) : DataSource by source {
        override fun open(dataSpec: DataSpec): Long = DirectSourceGate.ungated { source.open(dataSpec) }
    }

    /**
     * True once every byte of [uri]'s rendition is on disk.
     *
     * Automix's analyzer needs this before it can safely decode a track: a
     * partially fetched file may not even have a parsable container, and
     * analysing the head of a track whose tail hasn't arrived would produce a
     * grid for audio the listener will never reach through that transition.
     *
     * Reads the content length Media3 recorded against this cache key from the
     * upstream response, the first time anything read this rendition.
     */
    fun isFullyCached(uri: Uri): Boolean {
        val contentLength = contentLengthOf(uri)
        if (contentLength <= 0) return false
        // [Cache.getCachedLength], not [Cache.getCachedBytes]. The latter counts
        // every cached byte in the span *however it is scattered*, so a
        // rendition with holes in it — which is the normal result of seeking
        // around a track — reports the same total as a complete one. The decoder does not skip holes: it
        // stops at the first, and the analyzer then reads the entire missing
        // remainder as trailing silence and places the mix-out anchor there.
        // That is how a four-minute track came to be analysed as ending at
        // 61 seconds and transitioned out of at 56. Contiguous-from-zero is what
        // "fully cached" was always meant to mean.
        return cachedPrefixBytes(uri) >= contentLength
    }

    /**
     * The full size of [uri]'s rendition in bytes, or 0 when it isn't known yet.
     *
     * Read from the content metadata Media3 recorded from the upstream response
     * the first time anything opened this rendition, so it is available well
     * before the bytes are.
     */
    fun contentLengthOf(uri: Uri): Long {
        if (!::cache.isInitialized) return 0L
        val key = keyFactory.buildCacheKey(DataSpec(uri))
        return ContentMetadata.getContentLength(cache.getContentMetadata(key)).coerceAtLeast(0L)
    }

    /**
     * How many bytes of [uri]'s rendition are on disk *contiguously from the
     * start*, which is the only measure a head-only decode can act on: a
     * rendition holding its last megabyte and nothing else has plenty of cached
     * bytes and no parsable beginning.
     *
     * Zero when the rendition's length isn't known yet, when nothing is cached,
     * or when the cached region doesn't start at byte 0.
     */
    fun cachedPrefixBytes(uri: Uri): Long {
        if (!::cache.isInitialized) return 0L
        val key = keyFactory.buildCacheKey(DataSpec(uri))
        // Probed over a fixed span rather than the content length. The length is
        // only recorded once something has *opened* the rendition, and the whole
        // point of this measurement is a track that has barely been opened.
        // Requiring the length here made this return zero for exactly the
        // tracks it exists to describe.
        val probe = contentLengthOf(uri).takeIf { it > 0 } ?: HEAD_PROBE_BYTES
        // Negative means "this many bytes of hole", i.e. position 0 isn't cached at all.
        return cache.getCachedLength(key, 0, probe).coerceAtLeast(0L)
    }

    /**
     * One rendition of a recording, as Automix's analyzer sees it.
     *
     * [key] is the cache key the player reads it under.
     */
    data class Rendition(val key: String, val contentLength: Long, val cachedPrefix: Long) {
        val isComplete: Boolean get() = contentLength > 0 && cachedPrefix >= contentLength
    }

    /** What is on disk of the copy the player reads [uri] from, or null when nothing is. */
    fun renditionOf(uri: Uri): Rendition? {
        if (!::cache.isInitialized) return null
        return renditionFor(keyFactory.buildCacheKey(DataSpec(uri)))
    }

    private fun renditionFor(key: String): Rendition? {
        val contentLength =
            ContentMetadata.getContentLength(cache.getContentMetadata(key)).coerceAtLeast(0L)
        val probe = contentLength.takeIf { it > 0 } ?: HEAD_PROBE_BYTES
        val prefix = cache.getCachedLength(key, 0, probe).coerceAtLeast(0L)
        return if (prefix <= 0L) null else Rendition(key, contentLength, prefix)
    }

    /**
     * A reader over one named [Rendition], from disk alone. The key is pinned,
     * so the bytes are the ones [renditionOf] measured even if the copy the
     * player would pick has changed since.
     *
     * A rendition that is still downloading can be read too: a read into a
     * region that hasn't arrived reaches [NoUpstream], which throws, and
     * [CacheMediaDataSource] turns that into an end-of-stream. So it presents
     * itself to [android.media.MediaExtractor] as a short file that stops where
     * the cache does, which is what a head-only decode wants. Callers must
     * [MediaDataSource.close] it.
     */
    fun renditionDataSource(uri: Uri, rendition: Rendition): MediaDataSource =
        CacheMediaDataSource(
            CacheDataSource.Factory()
                .setCache(cache)
                .setUpstreamDataSourceFactory(NoUpstream)
                .setCacheKeyFactory { rendition.key }
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                .createDataSource(),
            uri,
        )

    /**
     * Never fetches. For a fully cached rendition nothing should reach this; for
     * a partially cached one, throwing is how a read past the cached prefix
     * becomes an end-of-stream instead of a download.
     */
    private object NoUpstream : DataSource.Factory {
        override fun createDataSource(): DataSource = object : DataSource {
            override fun addTransferListener(transferListener: TransferListener) {}
            override fun open(dataSpec: DataSpec): Long =
                throw IOException("Automix analysis reads only cached bytes; no upstream is wired up")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                throw IOException("Automix analysis reads only cached bytes; no upstream is wired up")
            override fun getUri(): Uri? = null
            override fun close() {}
        }
    }

    /**
     * Adapts a Media3 [DataSource] (reading only from [cache]) to the
     * [MediaDataSource] interface [android.media.MediaExtractor] wants.
     *
     * Keeps the underlying source open across consecutive sequential reads —
     * the pattern MediaExtractor actually uses — and only reopens at a new
     * position when the read pattern jumps, e.g. a seek.
     */
    private class CacheMediaDataSource(
        private val dataSource: DataSource,
        private val uri: Uri,
    ) : MediaDataSource() {
        private var isOpen = false
        private var openPosition = -1L

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (size == 0) return 0
            if (!isOpen || position != openPosition) {
                closeUpstream()
                val available = try {
                    dataSource.open(DataSpec.Builder().setUri(uri).setPosition(position).build())
                } catch (error: IOException) {
                    return -1
                }
                isOpen = true
                openPosition = position
                if (available == 0L) return -1
            }
            val count = try {
                dataSource.read(buffer, offset, size)
            } catch (error: IOException) {
                closeUpstream()
                return -1
            }
            if (count == C.RESULT_END_OF_INPUT) {
                closeUpstream()
                return -1
            }
            openPosition += count
            return count
        }

        override fun getSize(): Long {
            closeUpstream()
            return try {
                dataSource.open(DataSpec(uri))
            } catch (error: IOException) {
                -1L
            } finally {
                closeUpstream()
            }
        }

        override fun close() {
            closeUpstream()
        }

        private fun closeUpstream() {
            if (isOpen) {
                runCatching { dataSource.close() }
                isOpen = false
            }
        }
    }
}

/** How many leading bytes [cachedContainerOf] needs to tell the containers apart. */
internal const val CONTAINER_MAGIC_BYTES = 12

/**
 * The file extension and MIME type a download of a cached file is filed under,
 * from the file's first [CONTAINER_MAGIC_BYTES] — or null for anything that is
 * not WebM, MP4 or FLAC, which a download made from the cache refuses rather
 * than misnames. See [AudioCache.completeCopyOf].
 */
internal fun cachedContainerOf(magic: ByteArray): Pair<String, String>? {
    if (magic.size < CONTAINER_MAGIC_BYTES) return null
    fun ascii(from: Int, to: Int) = String(magic, from, to - from, Charsets.US_ASCII)
    return when {
        magic[0] == 0x1A.toByte() && magic[1] == 0x45.toByte() &&
            magic[2] == 0xDF.toByte() && magic[3] == 0xA3.toByte() -> "webm" to "audio/webm"
        ascii(4, 8) == "ftyp" -> "m4a" to "audio/mp4"
        ascii(0, 4) == "fLaC" -> "flac" to "audio/flac"
        else -> null
    }
}
