package app.shift.player.data.cider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CiderLinkTest {
    private val id = "AbCdEf12_-GhIjKl345678"
    private val link = "https://cider.example/api/v2/link/public/$id"

    @Test
    fun `a pasted link is trimmed to its address`() {
        assertEquals(link, ciderLinkUrl("  $link/?a=b#c \n").toString())
        assertEquals(link, ciderLinkUrl(link.removePrefix("https://")).toString())
    }

    @Test
    fun `anything else is refused`() {
        listOf(
            "",
            "cider",
            "https://cider.example",
            link.replace("https", "http"),
            link.replace("public", "private"),
            link.replace("https://", "https://me:pw@"),
            "https://cider.example/api/v2/link/public/",
            "https://cider.example/api/v2/link/public/short",
            "$link/more",
        ).forEach { assertNull(it, ciderLinkUrl(it)) }
    }

    @Test
    fun `a playing song counts on from the age of the answer`() {
        val playback = parseCiderPlayback(CIDER_PLAYING, serverNowMs = 1_002_000, receivedAtMs = 50)!!
        assertEquals(CiderStatus.Playing, playback.status)
        assertEquals("Song", playback.title)
        assertEquals("Artist", playback.artist)
        assertEquals("Album", playback.album)
        assertEquals("https://art.example/600x600bb.jpg", playback.artworkUrl)
        assertEquals(12_000, playback.positionAt(50))
        assertEquals(15_000, playback.positionAt(3_050))
        assertEquals(60_000, playback.positionAt(9_999_999))
        assertEquals(12_000, playback.positionAt(0))
        assertEquals(CiderRepeat.All, playback.repeat)
        assertEquals(false, playback.canControl)
        assertEquals(false, playback.shuffle)
    }

    @Test
    fun `an answer from a clock that runs behind has no age`() {
        assertEquals(10_000, parseCiderPlayback(CIDER_PLAYING, 1, 0)!!.positionMs)
        assertEquals(10_000, parseCiderPlayback(CIDER_PLAYING, null, 0)!!.positionMs)
    }

    @Test
    fun `a paused song stands still`() {
        val json = CIDER_PLAYING.replace("\"playing\"", "\"paused\"")
        val playback = parseCiderPlayback(json, serverNowMs = 1_500_000, receivedAtMs = 0)!!
        assertEquals(CiderStatus.Paused, playback.status)
        assertEquals(10_000, playback.positionAt(30_000))
    }

    @Test
    fun `an idle Cider shows the last song, or nothing`() {
        val last = parseCiderPlayback(
            """{"version":1,"status":"idle","playback":null,"track":null,"lastPlayed":{"track":{"title":"Old"},"new":1}}""", 1, 0,
        )!!
        assertEquals(CiderStatus.LastPlayed, last.status)
        assertEquals("Old", last.title)
        assertNull(parseCiderPlayback("""{"version":1,"status":"idle","lastPlayed":null}""", 1, 0))
    }

    @Test
    fun `an answer that is not Cider's is refused`() {
        listOf("{}", "[]", "<html>", "", """{"version":1,"track":"x"}""").forEach {
            assertThrows(it, IllegalArgumentException::class.java) { parseCiderPlayback(it, 1, 0) }
        }
    }
}

internal const val CIDER_PLAYING = """{"version":1,"status":"playing","updatedAt":1,
"playback":{"playing":true,"positionMs":10000,"durationMs":60000,"rate":1,"at":1000000,"repeat":"all","shuffle":false},
"track":{"kind":"song","title":"Song","artist":"Artist","artists":[{"name":"Artist"}],"album":{"title":"Album"},
"artwork":{"url":"https://art.example/600x600bb.jpg"},"durationMs":60000},"lastPlayed":null}"""
