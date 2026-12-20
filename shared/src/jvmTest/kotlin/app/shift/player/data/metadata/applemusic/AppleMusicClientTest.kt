package app.shift.player.data.metadata.applemusic

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.ByteArrayInputStream
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** No network: an interceptor answers every request. */
class AppleMusicClientTest {

    private class Fake(var answer: (Request) -> Response) : Interceptor {
        val seen = mutableListOf<Request>()
        override fun intercept(chain: Interceptor.Chain): Response {
            seen += chain.request()
            return answer(chain.request())
        }
    }

    private fun reply(request: Request, code: Int, body: String = "", vararg headers: Pair<String, String>): Response =
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("x")
            .body(body.toResponseBody())
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()

    private var now = 1_000_000L

    private fun client(fake: Fake) = AppleMusicClient(
        OkHttpClient.Builder().addInterceptor(fake).build(),
        userAgent = "Shift/test",
        clock = { now },
    )

    @Test
    fun `search builds an encoded query and parses artists`() = runBlocking {
        val fake = Fake { reply(it, 200, """{"results":[{"wrapperType":"artist","artistName":"AC/DC","artistId":7}]}""") }
        val result = client(fake).searchArtists("AC/DC & \"Friends\"", "us")
        assertEquals("7", result.single().id)
        val url = fake.seen.single().url
        assertEquals("itunes.apple.com", url.host)
        assertEquals("AC/DC & \"Friends\"", url.queryParameter("term"))
        assertEquals("us", url.queryParameter("country"))
        assertEquals("Shift/test", fake.seen.single().header("User-Agent"))
    }

    @Test
    fun `a missing page is null, not an error`() = runBlocking {
        val fake = Fake { reply(it, 404) }
        assertNull(client(fake).albumPage("1", "us"))
        assertEquals("/us/album/-/1", fake.seen.single().url.encodedPath)
    }

    @Test
    fun `rate limiting is transient and holds further requests back`() = runBlocking {
        val fake = Fake { reply(it, 429, "", "Retry-After" to "5") }
        val api = client(fake)
        assertFailsWith<AmTransientException> { api.artistPage("1", "us") }
        assertFailsWith<AmTransientException> { api.artistPage("1", "us") }
        assertEquals(1, fake.seen.size)
        now += 6_000
        fake.answer = { reply(it, 200, "<html></html>") }
        assertEquals("<html></html>", api.artistPage("1", "us"))
    }

    @Test
    fun `forbidden holds requests back for an hour`() = runBlocking {
        val fake = Fake { reply(it, 403) }
        val api = client(fake)
        assertFailsWith<AmTransientException> { api.topSongs("1", "us", 10) }
        now += 30 * 60 * 1000L
        assertFailsWith<AmTransientException> { api.topSongs("1", "us", 10) }
        assertEquals(1, fake.seen.size)
    }

    @Test
    fun `server errors and network failures are transient`() = runBlocking {
        assertFailsWith<AmTransientException> { client(Fake { reply(it, 503) }).albumTracks("1", "us") }
        assertFailsWith<AmTransientException> { client(Fake { throw IOException("offline") }).albumTracks("1", "us") }
        Unit
    }

    @Test
    fun `album tracks come back in disc and track order`() = runBlocking {
        val fake = Fake {
            reply(it, 200, """{"results":[
              {"wrapperType":"track","trackName":"B","trackNumber":1,"discNumber":2},
              {"wrapperType":"track","trackName":"A2","trackNumber":2,"discNumber":1},
              {"wrapperType":"track","trackName":"A1","trackNumber":1,"discNumber":1}]}""")
        }
        assertEquals(listOf("A1", "A2", "B"), client(fake).albumTracks("1", "us").map { it.title })
    }

    @Test
    fun `bodies over the cap are rejected, not truncated`() {
        assertFailsWith<BodyTooLarge> {
            AppleMusicClient.readCapped(ByteArrayInputStream(ByteArray(2048)), 1024)
        }
        assertTrue(AppleMusicClient.readCapped(ByteArrayInputStream(ByteArray(1024)), 1024).size == 1024)
    }
}
