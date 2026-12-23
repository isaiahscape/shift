package app.shift.player.data.cider

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class CiderLinkClientTest {
    private val server = MockWebServer()
    private var now = 0L
    private lateinit var client: CiderLinkClient

    @Before
    fun setUp() {
        server.start()
        client = CiderLinkClient(server.url("/link"), OkHttpClient()) { now }
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    private fun read(response: MockResponse): CiderReading {
        server.enqueue(response)
        return runBlocking { client.read() }
    }

    @Test
    fun `an unchanged answer keeps counting from where it was`() {
        // 1 000 000 ms, when the position was true, plus four seconds.
        val first = read(
            MockResponse().setBody(CIDER_PLAYING)
                .setHeader("ETag", "W/\"one\"")
                .setHeader("Date", "Thu, 01 Jan 1970 00:16:44 GMT"),
        ) as CiderReading.Read
        assertEquals(14_000L, first.playback!!.positionAt(0))
        assertNull(server.takeRequest().getHeader("If-None-Match"))

        now = 5_000
        val second = read(MockResponse().setResponseCode(304)) as CiderReading.Read
        assertEquals(19_000L, second.playback!!.positionAt(now))
        assertEquals("W/\"one\"", server.takeRequest().getHeader("If-None-Match"))
    }

    @Test
    fun `every failure has its own answer`() {
        assertEquals(CiderReading.Failed(CiderProblem.LinkNotFound), read(MockResponse().setResponseCode(404)))
        assertEquals(CiderReading.Failed(CiderProblem.Unreachable), read(MockResponse().setResponseCode(503)))
        assertEquals(CiderReading.Failed(CiderProblem.Unsupported), read(MockResponse().setBody("<html>")))
        assertEquals(
            CiderReading.Failed(CiderProblem.Unsupported),
            read(MockResponse().setBody(" ".repeat(300 * 1024) + CIDER_PLAYING)),
        )
        assertEquals(
            CiderReading.Failed(CiderProblem.Unreachable, retryMs = 12_000),
            read(MockResponse().setResponseCode(429).setHeader("x-ratelimit-reset", "12")),
        )
        assertEquals(
            CiderReading.Failed(CiderProblem.Unreachable, retryMs = 60_000),
            read(MockResponse().setResponseCode(429).setHeader("x-ratelimit-reset", "9999")),
        )
        server.shutdown()
        assertEquals(CiderReading.Failed(CiderProblem.Unreachable), runBlocking { client.read() })
    }
}
