package app.shift.player.data.metadata.applemusic

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppleMusicRepositoryTest {

    private val dir = Files.createTempDirectory("am-repo").toFile()
    private val seen = mutableListOf<Request>()
    private var offline = false

    private fun ok(request: Request, body: String) = Response.Builder().request(request)
        .protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body.toResponseBody()).build()

    private val catalogue = Interceptor { chain ->
        val request = chain.request()
        seen += request
        if (offline) throw IOException("offline")
        val url = request.url
        when {
            url.encodedPath == "/search" ->
                ok(request, """{"results":[{"wrapperType":"artist","artistName":"Band","artistId":10,"primaryGenreName":"Rock"}]}""")
            url.encodedPath == "/lookup" && url.queryParameter("entity") == "album" ->
                ok(request, """{"results":[{"wrapperType":"collection","collectionId":20,"collectionName":"Record","artistName":"Band","releaseDate":"2001-01-01T00:00:00Z"}]}""")
            url.encodedPath == "/lookup" ->
                ok(request, """{"results":[{"wrapperType":"track","trackId":7,"trackName":"Hit","trackTimeMillis":180000,"trackNumber":1}]}""")
            url.encodedPath.contains("/album/") ->
                ok(request, """<script id="serialized-server-data">{"data":[{"data":{"sections":[{"id":"album-detail-header-section - 20","items":[{"modalPresentationDescriptor":{"paragraphText":"Notes."},"videoArtwork":{"dictionary":{"motionDetailSquare":{"video":"https://mvod.itunes.apple.com/v/P_default.m3u8"}}}}]}]}}]}</script>""")
            else ->
                ok(request, """<script id="serialized-server-data">{"data":[{"data":{"sections":[{"id":"x.marker.ArtistDetailHeader-ArtistDetailHeader","items":[{"bio":"A band."}]}]}}]}</script>""")
        }
    }

    private fun install() = AppleMusicRepository.installForTest(
        AppleMusicClient(OkHttpClient.Builder().addInterceptor(catalogue).build(), userAgent = "Shift/test"),
        AppleMusicCache(dir),
    )

    @AfterTest
    fun cleanUp() {
        AppleMusicRepository.installForTest(null, AppleMusicCache(null))
        dir.deleteRecursively()
    }

    @Test
    fun `artist page data comes together`() = runBlocking {
        install()
        val data = assertNotNull(AppleMusicRepository.artist("band", "us"))
        assertEquals("Rock", data.artist.genre)
        assertEquals("A band.", data.info?.bio)
        assertEquals(listOf("Hit"), data.topSongs.map { it.title })
        assertNotNull(AppleMusicRepository.cachedArtist("Band", "us"))
        Unit
    }

    @Test
    fun `an artist's photo is found without asking for top songs, and only once`() = runBlocking {
        install()
        // The page of this catalogue has a biography and no picture.
        assertNull(AppleMusicRepository.artistPhoto("Band", "us"))
        assertTrue(seen.none { it.url.encodedPath == "/lookup" })
        val asked = seen.size
        AppleMusicRepository.artistPhoto("Band", "us")
        assertEquals(asked, seen.size)
        assertNull(AppleMusicRepository.artistPhoto("Various Artists", "us"))
        assertEquals(asked, seen.size)
    }

    @Test
    fun `another store's names are joined by id and asked for once`() = runBlocking {
        install()
        val songs = listOf(AmSong("Hit", id = "7"), AmSong("No id"))
        assertEquals("Hit", AppleMusicRepository.namesIn("jp", songs).getValue("7").title)
        val request = seen.single().url
        assertEquals("7", request.queryParameter("id"))
        assertEquals("jp", request.queryParameter("country"))
        AppleMusicRepository.namesIn("jp", songs)
        assertEquals(1, seen.size)
        assertTrue(AppleMusicRepository.namesIn("jp", listOf(AmSong("No id"))).isEmpty())
        assertEquals(1, seen.size)
    }

    @Test
    fun `album data carries notes, motion art and tracks`() = runBlocking {
        install()
        val data = assertNotNull(AppleMusicRepository.album("Record", "Band", "us"))
        assertEquals("20", data.album.id)
        assertEquals("Notes.", data.notes)
        assertEquals("https://mvod.itunes.apple.com/v/P_default.m3u8", data.motion?.squareHls)
        assertEquals(1, data.tracks.size)
    }

    @Test
    fun `generic or blank names make no request`() = runBlocking {
        install()
        assertNull(AppleMusicRepository.artist("Various Artists", "us"))
        assertNull(AppleMusicRepository.album("Hits", "Unknown Artist", "us"))
        assertNull(AppleMusicRepository.album(" ", "Band", "us"))
        assertTrue(seen.isEmpty())
    }

    @Test
    fun `an offline album lookup is not remembered as not found`() = runBlocking {
        install()
        offline = true
        assertNull(AppleMusicRepository.album("Record", "Band", "us"))
        offline = false
        // A fresh memory layer stands in for the 30 s transient window passing.
        install()
        assertNotNull(AppleMusicRepository.album("Record", "Band", "us"))
        Unit
    }

    @Test
    fun `nothing is requested before init`() = runBlocking {
        AppleMusicRepository.installForTest(null, AppleMusicCache(null))
        assertNull(AppleMusicRepository.artist("Band", "us"))
        assertTrue(seen.isEmpty())
    }
}
