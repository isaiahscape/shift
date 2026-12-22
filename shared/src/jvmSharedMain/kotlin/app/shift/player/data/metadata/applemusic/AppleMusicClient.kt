package app.shift.player.data.metadata.applemusic

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/** A response longer than its cap. */
internal class BodyTooLarge(capBytes: Long) : IOException("body over $capBytes bytes")

/**
 * The one place Shift talks to Apple Music, read-only and without any token or
 * sign-in: the public iTunes Search/Lookup API and the public Apple Music web
 * pages. Nothing here is ever streamed or played (`RemovedPlatformsTest`
 * allows these hosts in this file only).
 *
 * Returns `null` for "Apple has nothing" (404, no results, a body past its cap) and throws
 * [AmTransientException] for anything that may pass: offline, timeout,
 * rate limit, server error. A 429 or 403 also holds every
 * further request back for a while, so a busy page cannot hammer Apple.
 */
class AppleMusicClient internal constructor(
    baseClient: OkHttpClient,
    private val userAgent: String,
    private val itunesBase: HttpUrl = ITUNES_BASE.toHttpUrl(),
    private val musicBase: HttpUrl = MUSIC_BASE.toHttpUrl(),
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val http: OkHttpClient = baseClient.newBuilder()
        .callTimeout(REQUEST_TIMEOUT_SEC, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    @Volatile
    private var throttledUntilMs = 0L

    suspend fun searchArtists(term: String, storefront: String): List<AmArtist> {
        val url = itunesBase.newBuilder().addPathSegment("search")
            .addQueryParameter("term", term)
            .addQueryParameter("media", "music")
            .addQueryParameter("entity", "musicArtist")
            .addQueryParameter("limit", ARTIST_SEARCH_LIMIT.toString())
            .addQueryParameter("country", storefront)
            .build()
        return AppleMusicParser.parseArtists(getJson(url) ?: return emptyList())
    }

    suspend fun artistAlbums(artistId: String, storefront: String): List<AmAlbum> =
        AppleMusicParser.parseAlbums(lookup(artistId, storefront, entity = "album", limit = ALBUM_LOOKUP_LIMIT) ?: return emptyList())

    suspend fun topSongs(artistId: String, storefront: String, limit: Int): List<AmSong> =
        AppleMusicParser.parseSongs(
            lookup(artistId, storefront, entity = "song", limit = limit, sort = "popular") ?: return emptyList(),
        ).take(limit)

    suspend fun albumTracks(albumId: String, storefront: String): List<AmSong> =
        AppleMusicParser.parseSongs(lookup(albumId, storefront, entity = "song", limit = TRACK_LOOKUP_LIMIT) ?: return emptyList())
            .sortedWith(compareBy({ it.discNumber ?: 1 }, { it.trackNumber ?: Int.MAX_VALUE }))

    /** The songs with these [ids], as [storefront] names them. */
    suspend fun songs(ids: List<String>, storefront: String): List<AmSong> =
        AppleMusicParser.parseSongs(lookup(ids.joinToString(","), storefront, entity = "song", limit = ids.size) ?: return emptyList())

    /** The artist's page HTML, or null on 404. */
    suspend fun artistPage(artistId: String, storefront: String): String? =
        getText(musicBase.newBuilder().addPathSegment(storefront).addPathSegment("artist").addPathSegment("-").addPathSegment(artistId).build(), HTML_CAP_BYTES)

    /** The album's page HTML, or null on 404. */
    suspend fun albumPage(albumId: String, storefront: String): String? =
        getText(musicBase.newBuilder().addPathSegment(storefront).addPathSegment("album").addPathSegment("-").addPathSegment(albumId).build(), HTML_CAP_BYTES)

    private suspend fun lookup(id: String, storefront: String, entity: String, limit: Int, sort: String? = null): String? {
        val url = itunesBase.newBuilder().addPathSegment("lookup")
            .addQueryParameter("id", id)
            .addQueryParameter("entity", entity)
            .apply { if (sort != null) addQueryParameter("sort", sort) }
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("country", storefront)
            .build()
        return getJson(url)
    }

    private suspend fun getJson(url: HttpUrl): String? = getText(url, JSON_CAP_BYTES)

    private suspend fun getText(url: HttpUrl, capBytes: Long): String? = withContext(Dispatchers.IO) {
        if (clock() < throttledUntilMs) throw AmTransientException("throttled")
        val request = Request.Builder().url(url).header("User-Agent", userAgent).get().build()
        try {
            http.newCall(request).execute().use { response ->
                when (response.code) {
                    // A body past the cap will be as big next time: "nothing here", not a retry.
                    200 -> try {
                        readCapped(response.body.byteStream(), capBytes).toString(Charsets.UTF_8)
                    } catch (e: BodyTooLarge) {
                        null
                    }
                    404 -> null
                    429 -> {
                        val retry = response.header("Retry-After")?.trim()?.toLongOrNull()?.coerceIn(1, 3600) ?: DEFAULT_RETRY_SEC
                        throttledUntilMs = clock() + retry * 1000
                        throw AmTransientException("rate limited")
                    }
                    403 -> {
                        throttledUntilMs = clock() + FORBIDDEN_HOLD_MS
                        throw AmTransientException("forbidden")
                    }
                    else -> throw AmTransientException("http ${response.code}")
                }
            }
        } catch (e: AmTransientException) {
            throw e
        } catch (e: IOException) {
            throw AmTransientException("network: ${e.javaClass.simpleName}", e)
        }
    }

    companion object {
        private const val ITUNES_BASE = "https://itunes.apple.com/"
        private const val MUSIC_BASE = "https://music.apple.com/"
        private const val REQUEST_TIMEOUT_SEC = 12L
        private const val DEFAULT_RETRY_SEC = 30L
        private const val FORBIDDEN_HOLD_MS = 60 * 60 * 1000L
        private const val ARTIST_SEARCH_LIMIT = 5
        private const val ALBUM_LOOKUP_LIMIT = 200
        private const val TRACK_LOOKUP_LIMIT = 300
        internal const val JSON_CAP_BYTES = 1L * 1024 * 1024
        internal const val HTML_CAP_BYTES = 3L * 1024 * 1024

        /** Reads at most [capBytes]; a longer body is an error, never a truncated parse. */
        internal fun readCapped(input: InputStream, capBytes: Long): ByteArray {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > capBytes) throw BodyTooLarge(capBytes)
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
    }
}
