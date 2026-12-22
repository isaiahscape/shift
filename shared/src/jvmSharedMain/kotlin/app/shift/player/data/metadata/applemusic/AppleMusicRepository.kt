package app.shift.player.data.metadata.applemusic

import app.shift.player.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.util.Locale

/**
 * Artist and album information from Apple Music for the pages of the user's
 * own library, plus the album's motion art. Metadata only: nothing is played
 * from Apple. Never throws; `null` means "nothing to show".
 *
 * Callers decide whether the feature is on (`AppSettings.appleMusicInfo`);
 * this object makes no request until [init] has run and a caller asks.
 */
object AppleMusicRepository {

    private const val TOP_SONGS = 10

    /** Well under what one lookup takes, and what fits an address. */
    private const val IDS_PER_LOOKUP = 100
    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private const val INFO_TTL_MS = 7 * DAY_MS
    private const val ARTIST_ID_TTL_MS = 30 * DAY_MS
    private const val TOP_SONGS_TTL_MS = DAY_MS
    private const val FALLBACK_STOREFRONT = "us"

    @Volatile
    private var cache = AppleMusicCache(dir = null)

    @Volatile
    private var client: AppleMusicClient? = null

    /** Called once from the application's start. [cacheDir] is the app's cache folder. */
    fun init(cacheDir: File, appVersion: String) {
        cache = AppleMusicCache(File(cacheDir, "apple_music"))
        client = AppleMusicClient(Http.transportClient, userAgent = "Shift/$appVersion")
    }

    internal fun installForTest(client: AppleMusicClient?, cache: AppleMusicCache) {
        this.client = client
        this.cache = cache
    }

    /** The storefront for a device locale: its two-letter country, else `us`. */
    fun storefrontFor(locale: Locale = Locale.getDefault()): String = AppleMusicParser.storefront(locale.country)

    // ── Artist ───────────────────────────────────────────────────────────────

    suspend fun artist(name: String, storefront: String): AmArtistData? = withContext(Dispatchers.IO) {
        val artist = resolveArtist(name, storefront) ?: return@withContext null
        coroutineScope {
            val info = async { artistInfo(artist.id, storefront) }
            val top = async { topSongs(artist.id, storefront) }
            AmArtistData(artist, info.await(), top.await().orEmpty())
        }.takeIf { it.hasContent }
    }

    /** Only the artist's photo, for Home: without the top songs the artist's page needs. */
    suspend fun artistPhoto(name: String, storefront: String): String? = withContext(Dispatchers.IO) {
        resolveArtist(name, storefront)?.let { artistInfo(it.id, storefront)?.imageUrl }
    }

    /** What memory already holds for [name], for the page's first frame. */
    fun cachedArtist(name: String, storefront: String): AmArtistData? {
        val artist = cache.peek<AmArtist>(artistKey(name, storefront)) ?: return null
        return AmArtistData(
            artist = artist,
            info = cache.peek(infoKey(artist.id, storefront)),
            topSongs = cache.peek<List<AmSong>>(topKey(artist.id, storefront)).orEmpty(),
        ).takeIf { it.hasContent }
    }

    private suspend fun resolveArtist(name: String, storefront: String): AmArtist? {
        val query = name.trim()
        if (AppleMusicParser.isGenericName(query)) return null
        val api = client ?: return null
        return cache.fetch(artistKey(query, storefront), AmArtist.serializer(), ARTIST_ID_TTL_MS) {
            AppleMusicParser.bestArtist(query, api.searchArtists(query, storefront))
        }
    }

    private suspend fun artistInfo(artistId: String, storefront: String): AmArtistInfo? {
        val api = client ?: return null
        return cache.fetch(infoKey(artistId, storefront), AmArtistInfo.serializer(), INFO_TTL_MS) {
            var fallback: AmArtistInfo? = null
            for (sf in storefronts(storefront)) {
                val info = api.artistPage(artistId, sf)?.let(AppleMusicParser::parseArtistPage) ?: continue
                if (info.hasContent) return@fetch info
                fallback = fallback ?: info
            }
            fallback?.takeIf { it.hasContent }
        }
    }

    private suspend fun topSongs(artistId: String, storefront: String): List<AmSong>? {
        val api = client ?: return null
        return cache.fetch(topKey(artistId, storefront), ListSerializer(AmSong.serializer()), TOP_SONGS_TTL_MS) {
            api.topSongs(artistId, storefront, TOP_SONGS).takeIf { it.isNotEmpty() }
        }
    }

    /**
     * What [songs] are called in [storefront], by id: for a library named in the
     * original language, where the listener's own store has translations.
     */
    suspend fun namesIn(storefront: String, songs: List<AmSong>): Map<String, AmSongName> = withContext(Dispatchers.IO) {
        val ids = songs.mapNotNull { it.id }.distinct().sorted()
        val api = client
        if (ids.isEmpty() || api == null) return@withContext emptyMap()
        cache.fetch("names|${ids.joinToString(",")}|$storefront", ListSerializer(AmSongName.serializer()), INFO_TTL_MS) {
            ids.chunked(IDS_PER_LOOKUP)
                .flatMap { api.songs(it, storefront) }
                .mapNotNull { song -> song.id?.let { AmSongName(it, song.title, song.artist) } }
                .takeIf { it.isNotEmpty() }
        }.orEmpty().associateBy { it.id }
    }

    // ── Album ────────────────────────────────────────────────────────────────

    suspend fun album(album: String, artist: String, storefront: String): AmAlbumData? = withContext(Dispatchers.IO) {
        val match = resolveAlbum(album, artist, storefront) ?: return@withContext null
        coroutineScope {
            val page = async { albumPage(match.id, storefront) }
            val tracks = async { albumTracks(match.id, storefront) }
            val loaded = page.await()
            AmAlbumData(match, loaded?.notes, loaded?.motion, tracks.await().orEmpty())
        }
    }

    /**
     * Only the album's motion art, for Now Playing: resolves the album and reads
     * its page, without the track list the album page needs.
     */
    suspend fun motion(album: String, artist: String, storefront: String): AmMotionArt? = withContext(Dispatchers.IO) {
        val match = resolveAlbum(album, artist, storefront) ?: return@withContext null
        albumPage(match.id, storefront)?.motion
    }

    /** Motion art memory already holds for this album, or null. */
    fun cachedMotion(album: String, artist: String, storefront: String): AmMotionArt? {
        val match = cache.peek<AmAlbum>(albumKey(album, artist, storefront)) ?: return null
        return cache.peek<AmAlbumPage>(pageKey(match.id, storefront))?.motion
    }

    /** What memory already holds for this album, for the page's first frame. */
    fun cachedAlbum(album: String, artist: String, storefront: String): AmAlbumData? {
        val match = cache.peek<AmAlbum>(albumKey(album, artist, storefront)) ?: return null
        val page = cache.peek<AmAlbumPage>(pageKey(match.id, storefront))
        return AmAlbumData(match, page?.notes, page?.motion, cache.peek<List<AmSong>>(tracksKey(match.id, storefront)).orEmpty())
    }

    private suspend fun resolveAlbum(album: String, artist: String, storefront: String): AmAlbum? {
        val albumName = album.trim()
        val artistName = artist.trim()
        if (albumName.isEmpty() || AppleMusicParser.isGenericName(artistName)) return null
        val api = client ?: return null
        return cache.fetch(albumKey(albumName, artistName, storefront), AmAlbum.serializer(), INFO_TTL_MS) {
            // Not through resolveArtist(): its cache turns a transient failure into
            // null, which here would be cached as "album not found" for hours.
            // Searching directly lets the failure reach this cache as transient.
            val owner = cache.peek<AmArtist>(artistKey(artistName, storefront))
                ?: AppleMusicParser.bestArtist(artistName, api.searchArtists(artistName, storefront))
                ?: return@fetch null
            AppleMusicParser.bestAlbum(albumName, api.artistAlbums(owner.id, storefront))
        }
    }

    private suspend fun albumPage(albumId: String, storefront: String): AmAlbumPage? {
        val api = client ?: return null
        return cache.fetch(pageKey(albumId, storefront), AmAlbumPage.serializer(), INFO_TTL_MS) {
            var fallback: AmAlbumPage? = null
            for (sf in storefronts(storefront)) {
                val page = api.albumPage(albumId, sf)?.let(AppleMusicParser::parseAlbumPage) ?: continue
                if (page.notes != null) return@fetch page.copy(motion = page.motion ?: fallback?.motion)
                fallback = fallback ?: page
            }
            fallback?.takeIf { it.hasContent }
        }
    }

    private suspend fun albumTracks(albumId: String, storefront: String): List<AmSong>? {
        val api = client ?: return null
        return cache.fetch(tracksKey(albumId, storefront), ListSerializer(AmSong.serializer()), INFO_TTL_MS) {
            api.albumTracks(albumId, storefront).takeIf { it.isNotEmpty() }
        }
    }

    // ── Housekeeping ─────────────────────────────────────────────────────────

    /** Low memory: drops the memory layer, keeps the disk copy for offline pages. */
    fun trimMemory() = cache.trimMemory()

    /** The feature was turned off: forget everything (disk work off the caller's thread). */
    fun clear() {
        val current = cache
        current.trimMemory()
        kotlin.concurrent.thread(name = "apple-music-clear") { current.clear() }
    }

    private fun storefronts(primary: String) =
        if (primary == FALLBACK_STOREFRONT) listOf(primary) else listOf(primary, FALLBACK_STOREFRONT)

    private fun norm(value: String) = AppleMusicParser.normalize(value)
    private fun artistKey(name: String, sf: String) = "artist|${norm(name)}|$sf"
    private fun infoKey(id: String, sf: String) = "artist-info|$id|$sf"
    // "2": kept since songs carry their id.
    private fun topKey(id: String, sf: String) = "top-songs2|$id|$sf"
    private fun albumKey(album: String, artist: String, sf: String) = "album|${norm(artist)}|${norm(album)}|$sf"
    private fun pageKey(id: String, sf: String) = "album-page|$id|$sf"
    private fun tracksKey(id: String, sf: String) = "album-tracks2|$id|$sf"
}
