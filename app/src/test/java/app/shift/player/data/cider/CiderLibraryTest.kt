package app.shift.player.data.cider

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CiderLibraryTest {
    private val server = MockWebServer()
    private lateinit var client: CiderPcClient

    @Before
    fun setUp() {
        server.start()
        client = CiderPcClient(CiderPc("http://127.0.0.1:${server.port}/", "secret"), OkHttpClient()) { 0L }
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    private fun track(title: String) = CiderTrack(title, "Artist", "Album", null, 1_000)

    private fun queue(vararg titles: String, first: Int = 0, current: Int = first) =
        CiderQueue(first, current, titles.map(::track))

    @Test
    fun `playlists and their songs are read as Cider lists them`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"data":{"items":[{"id":"p.a/b","name":"Mine","canEdit":true,"trackCount":2,
                "artwork":{"url":"https://art.example/a.jpg","width":300}}]},"meta":{"offset":0,"limit":100,"total":1}}""",
            ),
        )
        val playlists = (client.playlists(0) as CiderAnswer.Ok).value
        assertEquals(listOf(CiderPlaylist("p.a/b", "Mine", 2, "https://art.example/a.jpg")), playlists.items)
        assertEquals("/api/v2/library/playlists?offset=0&limit=100", server.takeRequest().path)

        server.enqueue(
            MockResponse().setBody(
                """{"data":{"items":[{"id":"i.1","name":"One","artistName":"A","albumName":"B","durationMs":61000},{}]},
                "meta":{"total":2}}""",
            ),
        )
        val songs = (client.songs("p.a/b", 100) as CiderAnswer.Ok).value
        assertEquals(CiderTrack("One", "A", "B", null, 61_000), songs.items[0])
        // Kept, as every song after it is asked for by its place.
        assertEquals(2, songs.items.size)
        assertEquals("/api/v2/library/playlists/p.a%2Fb/songs?offset=100&limit=100", server.takeRequest().path)
    }

    @Test
    fun `the queue says where it is`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"data":{"items":[{"track":{"id":"1","type":"songs","attributes":{"name":"One","artistName":"A",
                "durationInMillis":2000,"artwork":{"url":"https://art.example/{w}x{h}.jpg"}}},"source":"user"}],"position":7},
                "meta":{"total":120}}""",
            ),
        )
        val queue = (client.queue(6, 100) as CiderAnswer.Ok).value
        assertEquals(6, queue.first)
        assertEquals(7, queue.current)
        assertEquals(CiderTrack("One", "A", "", "https://art.example/600x600.jpg", 2_000), queue.tracks.single())
    }

    @Test
    fun `a token without the library is not a lost pairing`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":{"code":"INSUFFICIENT_SCOPE"}}"""))
        assertEquals(CiderAnswer.Failed(CiderProblem.NotAllowed), client.playlists(0))
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"UNAUTHORIZED_APP_TOKEN"}"""))
        assertEquals(CiderAnswer.Failed(CiderProblem.NotPaired), client.playlists(0))
        server.enqueue(MockResponse().setResponseCode(502))
        assertEquals(CiderAnswer.Failed(CiderProblem.Unreachable), client.playlists(0))
    }

    @Test
    fun `playing and the queue are asked for as documented`() = runBlocking {
        server.enqueue(MockResponse().setBody("{}"))
        assertTrue(client.play("p.1", shuffle = true))
        val play = server.takeRequest()
        assertEquals("/api/v2/playback/play-collection", play.path)
        assertEquals("""{"type":"playlists","id":"p.1","shuffle":true}""", play.body.readUtf8())
        server.enqueue(MockResponse().setResponseCode(400))
        assertFalse(client.play("p.1", shuffle = false))
        server.takeRequest()

        suspend fun said(command: CiderCommand): String {
            server.enqueue(MockResponse())
            client.send(command)
            return server.takeRequest().run { "$method $path ${body.readUtf8()}" }
        }
        assertEquals("""POST /api/v2/queue/jump {"index":4}""", said(CiderCommand.Jump(4)))
        assertEquals("""POST /api/v2/queue/move {"from":5,"to":4}""", said(CiderCommand.Move(5, 4)))
        assertEquals("DELETE /api/v2/queue/items/6 ", said(CiderCommand.Remove(6)))
    }

    @Test
    fun `pages are added up until there are no more`() = runBlocking {
        val asked = mutableListOf<Int>()
        val lists = ciderPages { skip ->
            asked += skip
            CiderAnswer.Ok(CiderPage(if (skip == 0) listOf(1, 2) else listOf(3), total = 3))
        }.toList()
        assertEquals(listOf(0, 2), asked)
        assertEquals(CiderList(listOf(1, 2, 3)), lists.last())
        assertTrue(lists[1].loading)
        // Fewer than promised must not be asked for for ever.
        assertEquals(CiderList<Int>(), ciderPages { CiderAnswer.Ok(CiderPage(emptyList<Int>(), total = 9)) }.toList().last())
    }

    @Test
    fun `what was read stays when a later page fails`() = runBlocking {
        val last = ciderPages { skip ->
            if (skip == 0) CiderAnswer.Ok(CiderPage(listOf(1), total = 2)) else CiderAnswer.Failed(CiderProblem.Unreachable)
        }.toList().last()
        assertEquals(CiderList(listOf(1), problem = CiderProblem.Unreachable), last)
    }

    @Test
    fun `the playing row is found by name, near where Cider says`() {
        val queue = queue("a", "b", "a", "c", first = 10, current = 12)
        assertEquals(2, queue.rowOf("a", "Artist"))
        assertEquals(1, queue.rowOf("b", "Artist"))
        assertEquals(-1, queue.rowOf("z", "Artist"))
    }

    @Test
    fun `an edit is shown as Cider will make it`() {
        val queue = queue("a", "b", "c", "d", first = 10, current = 11)
        assertEquals(listOf("a", "b", "d", "c"), queue.moved(13, 12).tracks.map { it.title })
        assertEquals(11, queue.moved(13, 12).current)
        assertEquals(10, queue.moved(10, 12).current)
        assertSame(queue, queue.moved(13, 40))
        assertEquals(listOf("a", "b", "d"), queue.without(12).tracks.map { it.title })
        assertEquals(10, queue.without(10).current)
    }

    @Test
    fun `a song further down is jumped to once its playlist has replaced the old queue`() = runTest {
        val old = queue("c", "x", "y")
        val new = queue("a", "b", "c")
        val found = placeOnceLoaded(track("c"), 2, old, { currentTime }, { delay(it) }) { if (currentTime < 3_000) old else new }
        assertEquals(2, found)
        assertEquals(3_000L, currentTime)
    }

    @Test
    fun `the same playlist again looks the same, and one that never comes is given up`() = runTest {
        val same = queue("a", "b", "c")
        assertEquals(1, placeOnceLoaded(track("b"), 1, same, { currentTime }, { delay(it) }) { same })
        assertEquals(5_000L, currentTime)
        assertNull(placeOnceLoaded(track("z"), 1, same, { currentTime }, { delay(it) }) { same })
    }

    @Test
    fun `the lyrics of the song playing are asked for with their document`() = runBlocking {
        server.enqueue(
            MockResponse().setBody("""{"data":{"source":{"timingType":"Line"},"lines":[{"start":1.5,"end":2.0,"text":"One"}]}}"""),
        )
        val lyrics = (client.lyrics() as CiderAnswer.Ok).value
        assertEquals(listOf(1_500L), lyrics.filter { !it.isGap }.map { it.timeMs })
        assertEquals("/api/v2/lyrics/current?words=true&ttml=true", server.takeRequest().path)
        // None is an answer; a Cider that can't be reached is not.
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"code":"LYRICS_NOT_FOUND"}}"""))
        assertTrue((client.lyrics() as CiderAnswer.Ok).value.isEmpty())
        server.enqueue(MockResponse().setResponseCode(504))
        assertEquals(CiderAnswer.Failed(CiderProblem.Unreachable), client.lyrics())
    }

    @Test
    fun `a rating and the library are told for the song playing`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"data":{"inLibrary":true,"rating":-1}}"""))
        assertEquals(CiderAnswer.Ok(CiderSongStatus(inLibrary = true, rating = -1)), client.songStatus())
        assertEquals("/api/v2/library/now-playing/status", server.takeRequest().path)

        suspend fun said(change: CiderSongChange): String {
            server.enqueue(MockResponse())
            assertTrue(client.change(change))
            return server.takeRequest().run { "$method ${path?.removePrefix("/api/v2/library/now-playing")}" }
        }
        assertEquals("POST /love", said(CiderSongChange.Love))
        assertEquals("POST /dislike", said(CiderSongChange.Dislike))
        assertEquals("DELETE /rating", said(CiderSongChange.ClearRating))
        assertEquals("POST /add", said(CiderSongChange.AddToLibrary))
        assertEquals("DELETE ", said(CiderSongChange.RemoveFromLibrary))
        server.enqueue(MockResponse().setResponseCode(502))
        assertFalse(client.change(CiderSongChange.Love))
    }

    @Test
    fun `a song that is in the queue twice is found nearest to where it should be`() {
        val twice = queue("a", "b", "c", "d", "a", "e", first = 10)
        assertEquals(14, twice.placeOf(track("a"), 15))
        assertEquals(10, twice.placeOf(track("a"), 11))
        assertEquals(12, twice.placeOf(track("c"), 12))
        assertEquals(null, twice.placeOf(track("z"), 12))
    }

    @Test
    fun `a change Cider would not have is taken back without the ones made since`() {
        val before = CiderSongStatus(inLibrary = false, rating = 0)
        val loved = before.copy(rating = 1)
        assertEquals(before, loved.without(before, loved))
        // Added to the library before the answer to the rating came.
        assertEquals(before.copy(inLibrary = true), loved.copy(inLibrary = true).without(before, loved))
        // Rated again since.
        assertEquals(before.copy(rating = -1), before.copy(rating = -1).without(before, loved))
    }
}
