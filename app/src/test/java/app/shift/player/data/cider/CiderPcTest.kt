package app.shift.player.data.cider

import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.UnknownHostException

class CiderPcTest {
    private val server = MockWebServer()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    private fun address() = "http://127.0.0.1:${server.port}/"

    private fun client() =
        CiderPcClient(CiderPc(address(), "secret", canSetVolume = true), OkHttpClient()) { 0L }

    private fun read(response: MockResponse): CiderReading {
        server.enqueue(response)
        return runBlocking { client().read() }
    }

    private fun sent(command: CiderCommand): RecordedRequest {
        server.enqueue(MockResponse().setBody("""{"data":{}}"""))
        runBlocking { client().send(command) }
        return server.takeRequest()
    }

    private fun pair(response: MockResponse): CiderPairing {
        server.enqueue(response)
        return runBlocking { pairWithCider(ciderPcUrl(address())!!, OkHttpClient()) }
    }

    @Test
    fun `a home address gets http and Cider's port`() {
        assertEquals("http://my-pc.local:10767/", ciderPcUrl(" my-pc.local ").toString())
        assertEquals("http://my-pc:10767/", ciderPcUrl("my-pc").toString())
        assertEquals("http://192.168.1.20:10767/", ciderPcUrl("192.168.1.20").toString())
        assertEquals("http://192.168.1.20:9000/", ciderPcUrl("http://192.168.1.20:9000").toString())
        assertEquals("http://100.101.1.2:10767/", ciderPcUrl("100.101.1.2").toString())
        assertEquals("http://[fd00::1]:10767/", ciderPcUrl("[fd00::1]").toString())
        assertEquals("https://cider.example/", ciderPcUrl("https://cider.example").toString())
    }

    @Test
    fun `the token never leaves home in clear text`() {
        listOf(
            "", "http://cider.example", "8.8.8.8", "172.32.0.1", "[2001:db8::1]", "my-pc.local.example",
            "http://me:pw@my-pc.local", "my-pc.local/api", "my-pc.local?a=b",
        ).forEach { assertNull(it, ciderPcUrl(it)) }
    }

    @Test
    fun `what the computer says is read in full`() {
        val playback = (read(MockResponse().setBody(PLAYING)) as CiderReading.Read).playback!!
        assertEquals(CiderStatus.Playing, playback.status)
        assertEquals("Song", playback.title)
        assertEquals("https://art.example/600x600bb.jpg", playback.artworkUrl)
        assertEquals(45_200L, playback.positionAt(0))
        assertEquals(240_000L, playback.durationMs)
        assertEquals(CiderRepeat.One, playback.repeat)
        assertTrue(playback.shuffle)
        assertTrue(playback.canControl)
        assertEquals(0.75f, playback.volume!!, 0f)
        val request = server.takeRequest()
        assertEquals("/api/v2/playback", request.path)
        assertEquals("secret", request.getHeader("apptoken"))
        // Asked for by a name of Shift's own, which Cider would refuse to answer to.
        assertEquals("127.0.0.1:${server.port}", request.getHeader("Host"))
    }

    @Test
    fun `a name is only followed home`() {
        fun dns(vararg found: String) = HomeDns(
            "my-pc",
            object : Dns {
                override fun lookup(hostname: String) = found.map { InetAddress.getByName(it) }
            },
        )
        assertEquals(
            listOf("192.168.1.20"),
            dns("8.8.8.8", "192.168.1.20").lookup("cider.local").map { it.hostAddress },
        )
        assertThrows(UnknownHostException::class.java) { dns("8.8.8.8", "2001:db8::1").lookup("cider.local") }
    }

    @Test
    fun `Cider's code holds all there is to pairing`() {
        fun code(address: String, method: String) =
            """{"address":"$address","token":"abc","method":"$method","initialData":{"version":"4.1.0"}}"""
        assertEquals(CiderPc("http://192.168.1.20:10767/", "abc", true), parseCiderCode(code("192.168.1.20", "lan")))
        assertEquals(CiderPc("https://some.tunnel/", "abc", true), parseCiderCode(code("some.tunnel", "tunnel")))
        listOf(
            "", "https://cider.example", "[]", "{}", """{"address":"192.168.1.20"}""",
            code("", "lan"), code("8.8.8.8", "lan"),
            // A tunnel is only ever https, on the home network too.
            code("http://192.168.1.20:10767", "tunnel"),
        ).forEach { assertNull(it, parseCiderCode(it)) }
    }

    @Test
    fun `what a code's token may not do is asked for`() {
        val code = """{"address":"127.0.0.1:${server.port}","token":"abc","method":"lan"}"""
        var asked = 0
        fun scan(answer: MockResponse): CiderPairing {
            server.enqueue(MockResponse().setBody(PLAYING))
            server.enqueue(MockResponse().setBody("""{"data":{"items":[],"position":0}}"""))
            server.enqueue(MockResponse().setBody("""{"data":{"inLibrary":false,"rating":0}}"""))
            server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":{"code":"INSUFFICIENT_SCOPE"}}"""))
            server.enqueue(answer)
            return runBlocking { pairFromCode(code, OkHttpClient(), { asked++ }) { 0L } }
        }
        val full = MockResponse().setBody("""{"data":{"token":"full","scopes":["playback","audio","queue","library","lyrics"]}}""")
        assertEquals(CiderPairing.Paired(CiderPc(address(), "full", true)), scan(full))
        assertEquals(1, asked)
        // Turned down, what the code gave still stands.
        assertEquals(CiderPairing.Paired(CiderPc(address(), "abc", true)), scan(MockResponse().setResponseCode(403)))
    }

    @Test
    fun `a code is tried before it is kept`() {
        val code = """{"address":"127.0.0.1:${server.port}","token":"abc","method":"lan"}"""
        fun scan(text: String) = runBlocking { pairFromCode(text, OkHttpClient()) { 0L } }
        server.enqueue(MockResponse().setBody(PLAYING))
        // The queue, the library and the lyrics: allowed, or failing for some other reason.
        server.enqueue(MockResponse().setBody("""{"data":{"items":[],"position":0}}"""))
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setBody("""{"data":{"languages":[]}}"""))
        assertEquals(CiderPairing.Paired(CiderPc(address(), "abc", true)), scan(code))
        repeat(4) { server.takeRequest() }
        server.enqueue(MockResponse().setResponseCode(403))
        assertEquals(CiderPairing.Failed(CiderPairing.Reason.NotApproved), scan(code))
        assertEquals(CiderPairing.Failed(CiderPairing.Reason.WrongCode), scan("https://example.com"))
        server.shutdown()
        assertEquals(CiderPairing.Failed(CiderPairing.Reason.Unreachable), scan(code))
    }

    @Test
    fun `volume is offered only where it was allowed`() {
        assertNull(parseCiderPc(PLAYING, 0, canSetVolume = false)!!.volume)
    }

    @Test
    fun `every answer that is no song has its meaning`() {
        assertNull((read(MockResponse().setBody("""{"data":{"state":"stopped","nowPlaying":null}}""")) as CiderReading.Read).playback)
        assertEquals(CiderReading.Failed(CiderProblem.NotPaired), read(MockResponse().setResponseCode(403)))
        assertEquals(CiderReading.Failed(CiderProblem.Unreachable), read(MockResponse().setResponseCode(404)))
        assertEquals(CiderReading.Failed(CiderProblem.Unreachable), read(MockResponse().setBody("<html>")))
    }

    @Test
    fun `the token does not follow a redirect`() {
        assertEquals(
            CiderReading.Failed(CiderProblem.Unreachable),
            read(MockResponse().setResponseCode(302).setHeader("Location", "/elsewhere")),
        )
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `each command says what it means`() {
        fun RecordedRequest.said() = "$method $path ${body.readUtf8()}"
        assertEquals("POST /api/v2/playback/play {}", sent(CiderCommand.SetPlaying(true)).said())
        assertEquals("POST /api/v2/playback/pause {}", sent(CiderCommand.SetPlaying(false)).said())
        assertEquals("POST /api/v2/playback/next {}", sent(CiderCommand.Next).said())
        assertEquals("POST /api/v2/playback/previous {}", sent(CiderCommand.Previous).said())
        assertEquals("""POST /api/v2/playback/seek {"position":45.5}""", sent(CiderCommand.Seek(45_500)).said())
        assertEquals("""PATCH /api/v2/audio/volume {"volume":0.5}""", sent(CiderCommand.SetVolume(0.5f)).said())
        assertEquals("""PUT /api/v2/playback/shuffle {"enabled":true}""", sent(CiderCommand.SetShuffle(true)).said())
        assertEquals("""PUT /api/v2/playback/repeat {"mode":"none"}""", sent(CiderCommand.SetRepeat(CiderRepeat.Off)).said())
    }

    @Test
    fun `a lost answer does not skip twice`() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        server.enqueue(MockResponse())
        runBlocking { client().send(CiderCommand.Next) }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `pairing keeps the token with its address`() {
        val paired = pair(MockResponse().setBody("""{"data":{"token":"abc","scopes":["playback","audio"]}}"""))
        assertEquals(CiderPairing.Paired(CiderPc(address(), "abc", canSetVolume = true)), paired)
        val request = server.takeRequest()
        assertEquals("/api/v2/auth/request", request.path)
        assertEquals("""{"app_name":"Shift","scopes":["playback","audio","queue","library","lyrics"]}""", request.body.readUtf8())
        assertNull(request.getHeader("apptoken"))
    }

    @Test
    fun `pairing that fails says why`() {
        fun reason(response: MockResponse) = (pair(response) as CiderPairing.Failed).reason
        assertEquals(CiderPairing.Reason.NotApproved, reason(MockResponse().setResponseCode(403)))
        assertEquals(CiderPairing.Reason.NotApproved, reason(MockResponse().setResponseCode(408)))
        assertEquals(CiderPairing.Reason.Busy, reason(MockResponse().setResponseCode(409)))
        assertEquals(CiderPairing.Reason.Busy, reason(MockResponse().setResponseCode(429)))
        assertEquals(CiderPairing.Reason.Unreachable, reason(MockResponse().setBody("<html>")))
        assertEquals(
            CiderPairing.Reason.NotApproved,
            reason(MockResponse().setBody("""{"data":{"token":"abc","scopes":["audio"]}}""")),
        )
    }

    @Test
    fun `release builds use plain http only at home`() {
        fun config(set: String) = File("src/$set/res/xml/network_security_config.xml").readText()
        val main = config("main")
        assertTrue(main.contains("""<base-config cleartextTrafficPermitted="false" />"""))
        val names = Regex("<domain [^>]*>([^<]*)</domain>").findAll(main).map { it.groupValues[1] }.toList()
        assertEquals(listOf("127.0.0.1", "cider.local"), names)
        assertFalse(config("dev").contains("false"))
    }

    private companion object {
        const val PLAYING = """{"data":{"state":"playing","nowPlaying":{"name":"Song","artistName":"Artist","albumName":"Album",
            "artwork":{"url":"https://art.example/{w}x{h}bb.jpg","width":3000},"durationInMillis":240000,"inLibrary":true},
            "time":{"currentTime":45.2,"duration":240,"remaining":194.8},"volume":0.75,"repeatMode":"one","shuffleMode":true,
            "autoplay":true,"rate":1.0}}"""
    }
}
