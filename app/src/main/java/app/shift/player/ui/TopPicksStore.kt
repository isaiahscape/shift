package app.shift.player.ui

import android.content.Context
import app.shift.player.data.LocalGroups
import app.shift.player.data.LocalLibraryIndex
import app.shift.player.data.LocalMediaRepository
import app.shift.player.data.model.Song
import app.shift.player.data.picks.MixMaker
import app.shift.player.data.picks.PickResolver
import app.shift.player.data.picks.TopPicks
import app.shift.player.data.picks.artistKey
import app.shift.player.data.picks.isFileId
import app.shift.player.data.picks.onRepeatPicks
import app.shift.player.data.picks.topArtistPick
import app.shift.player.data.recentlyAddedTracks
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.LocalMusicScanMode
import app.shift.player.data.smb.SmbConfig
import app.shift.player.data.smb.SmbRepository
import app.shift.player.data.sources.SourceRegistry
import app.shift.player.data.sources.server.ServerPages
import app.shift.player.data.stats.ArtistFacts
import app.shift.player.data.stats.ListeningStats
import app.shift.player.data.stats.RankedEntry
import app.shift.player.data.stats.ReplayPeriod
import app.shift.player.data.webdav.WebDavConfig
import app.shift.player.data.webdav.WebDavRepository
import app.shift.player.download.Downloads
import app.shift.player.playback.AudioCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.util.Locale

/**
 * Home's Top picks, and the songs behind the pages they open.
 *
 * Kept in memory only: it is worked out again from the listening history each
 * time Home comes up, and the last answer stays on screen until the next is in.
 */
internal object TopPicksStore {

    private val lock = Mutex()
    private val _picks = MutableStateFlow<TopPicks?>(null)

    /** Null until they have been worked out once. */
    val picks: StateFlow<TopPicks?> = _picks.asStateFlow()

    /**
     * Works the picks out, and again whenever something they are made from
     * changes, for as long as it is collected: while Home is on screen.
     */
    suspend fun keepFresh() {
        // The saved library is still being read when the app opens onto Home.
        // Asked too early, every song in it would look gone.
        if (_picks.value == null && AppSettings.localMusicScanMode.value != LocalMusicScanMode.NOT_CONFIGURED) {
            withTimeoutOrNull(LIBRARY_WAIT_MS) { LocalLibraryIndex.songs.first { it.isNotEmpty() } }
        }
        refresh(LocalLibraryIndex.songs.value)
        merge(
            LocalLibraryIndex.songs.drop(1),
            Downloads.saved.drop(1),
            SourceRegistry.configs.drop(1),
            ListeningStats.changes.drop(1),
            ListeningStats.peerRevision.drop(1),
            ArtistFacts.revision.drop(1),
            // Dropped to free memory with Home still up.
            _picks.filter { it == null },
        ).collectLatest {
            // A scan hands the library over in pieces.
            delay(SETTLE_MS)
            refresh(LocalLibraryIndex.songs.value)
        }
    }

    /** The songs of the page [browseId] names, which may be a mix from another day. */
    suspend fun songsOf(context: Context, browseId: String): List<Song> {
        fun held(): List<Song>? = _picks.value?.let { picks ->
            if (browseId == TopPicks.REPEAT_ID) picks.onRepeat else picks.mixes.firstOrNull { it.id == browseId }?.songs
        }?.takeIf { it.isNotEmpty() }
        held()?.let { return it }
        // Reopened from the player before Home was ever shown.
        val library = LocalMediaRepository.getLocalMusic(context)
        refresh(library)
        held()?.let { return it }
        val artist = TopPicks.mixArtist(browseId) ?: return emptyList()
        return withContext(Dispatchers.Default) { mixMaker(library, resolverFor(library)).mix(artist)?.songs.orEmpty() }
    }

    fun trimMemory() {
        _picks.value = null
    }

    private suspend fun refresh(library: List<Song>) = lock.withLock {
        _picks.value = withContext(Dispatchers.Default) { workOut(library) }
    }

    private suspend fun workOut(library: List<Song>): TopPicks {
        val resolver = resolverFor(library)
        val today = LocalDate.now()
        val offline = AudioCache.isOffline()
        return TopPicks(
            mixes = mixMaker(library, resolver).all(),
            onRepeat = onRepeatPicks(ListeningStats.played(today.minusDays(REPEAT_DAYS - 1), today), resolver::resolve),
            recent = recentlyAddedTracks(library).take(RECENT_KEPT),
            artist = topArtistPick(
                ListeningStats.summary(ReplayPeriod.ALL_TIME).artists,
                pageOf = { artistPage(it, library, offline) },
                coverOf = { artistCover(it, library, offline) },
            ),
        )
    }

    private suspend fun mixMaker(library: List<Song>, resolver: PickResolver): MixMaker {
        val today = LocalDate.now()
        // Up to yesterday, so that listening to a mix doesn't change it. On the
        // first day there is only today to go by.
        val lately = ListeningStats.played(today.minusDays(MIX_DAYS), today.minusDays(1))
            .ifEmpty { ListeningStats.played(today, today) }
        val ever = ListeningStats.summary(ReplayPeriod.ALL_TIME).songs
        return MixMaker(lately, ever, library, today.toEpochDay(), resolver::resolve)
    }

    private fun resolverFor(library: List<Song>): PickResolver {
        val saved = Downloads.saved.value
        val offline = AudioCache.isOffline()
        val webDav = WebDavRepository.isConfigured()
        val smb = SmbRepository.isConfigured()
        val servers = serversOn()
        return PickResolver(library) { song ->
            playableElsewhere(song, saved, offline, webDav, smb) { it in servers }
        }
    }

    private fun artistPage(entry: RankedEntry, library: List<Song>, offline: Boolean): String? =
        LocalPages.artist(entry.title, library)
            ?: entry.browseId?.takeIf { id ->
                !offline && ServerPages.parse(id)?.first?.let { it in serversOn() } == true
            }

    /** The servers switched on and still signed in to, by id. */
    private fun serversOn(): Set<String> =
        SourceRegistry.enabledConfigs(SourceRegistry.configs.value).mapTo(HashSet()) { it.id }

    private fun artistCover(entry: RankedEntry, library: List<Song>, offline: Boolean): String? {
        // The pictures are addresses on the internet; a cover is on the device.
        if (!offline) ArtistFacts.imageFor(entry.title)?.let { return it }
        val key = entry.title.trim().lowercase(Locale.ROOT)
        return LocalGroups.bestCover(library.filter { artistKey(it) == key }) ?: entry.artworkUrl
    }

    private const val LIBRARY_WAIT_MS = 1_500L
    private const val SETTLE_MS = 300L

    /** Four whole weeks, so that every day of the week counts the same. */
    private const val REPEAT_DAYS = 28L
    private const val MIX_DAYS = 90L

    /** Only the newest is named on the card; the rest are there for a cover. */
    private const val RECENT_KEPT = 10
}

/**
 * [song] as it plays when it is no file in the library: its downloaded copy, or
 * itself on a share or server that is set up and switched on, with a network to
 * reach it over. Null otherwise.
 */
internal fun playableElsewhere(
    song: Song,
    saved: Map<String, String>,
    offline: Boolean,
    webDav: Boolean,
    smb: Boolean,
    serverOn: (String) -> Boolean,
): Song? {
    saved[song.videoId]?.let { return song.copy(localUri = it) }
    if (offline || isFileId(song.videoId)) return null
    return when {
        WebDavConfig.isWebDavId(song.videoId) -> song.withFileUri().takeIf { webDav }
        SmbConfig.isSmbId(song.videoId) -> song.withFileUri().takeIf { smb }
        else -> song.takeIf { SourceRegistry.parseTrackKey(it.videoId)?.first?.let(serverOn) == true }
    }
}

/**
 * What is left of an open pick page once the library is [library]: a file
 * deleted or hidden goes, everything else stays where it was.
 */
internal fun stillInLibrary(shown: List<Song>, library: List<Song>, saved: Map<String, String>): List<Song> {
    val here = library.mapTo(HashSet()) { it.videoId }
    return shown.filter { !isFileId(it.localUri ?: it.videoId) || it.videoId in here || it.videoId in saved }
}
