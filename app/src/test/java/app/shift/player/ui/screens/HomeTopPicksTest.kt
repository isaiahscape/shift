package app.shift.player.ui.screens

import androidx.compose.ui.unit.dp
import app.shift.player.data.model.Song
import app.shift.player.data.picks.PickArtist
import app.shift.player.data.picks.PickMix
import app.shift.player.data.picks.TopPicks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTopPicksTest {

    @Test
    fun `a phone's card leaves room for the next one`() {
        assertEquals(335f, pickCardSize(411.dp, 891.dp).width.value, 0.5f)
        assertEquals(284f, pickCardSize(360.dp, 640.dp).width.value, 0.5f)
        assertEquals(244f, pickCardSize(320.dp, 568.dp).width.value, 0.5f)
    }

    @Test
    fun `a low window keeps the card under half its height`() {
        for ((width, height) in listOf(640 to 360, 891 to 411, 1280 to 720)) {
            val size = pickCardSize(width.dp, height.dp)
            assertTrue("$width x $height", size.height.value <= height * 0.45f + 0.5f)
            assertTrue("two fit across", size.width.value * 2 < width)
        }
    }

    @Test
    fun `a tablet's card is held to its largest size`() {
        assertEquals(420f, pickCardSize(800.dp, 1280.dp).width.value, 0.5f)
    }

    @Test
    fun `your mixes wears the cover of an artist no other card shows`() {
        fun by(artist: String) = Song("id-$artist", "Song", artist, null)
        val picks = TopPicks(
            mixes = listOf("Most", "New", "Third").map { PickMix(it, listOf(by(it))) },
            onRepeat = listOf(by("most & Guest")),
            recent = listOf(by("New")),
            artist = PickArtist("Most", "id", null),
        )
        assertEquals("Third", picks.mixOnCard().artist)
        assertEquals("Most", picks.copy(mixes = picks.mixes.take(1)).mixOnCard().artist)
    }

    @Test
    fun `a card is full size once all of it is in the row`() {
        // A row 1000 wide with 40 of padding at its start: its own zero is at the padding's end.
        assertEquals(1f, pickScale(offset = 0, size = 800, start = -40, end = 960), 0f)
        assertEquals(1f, pickScale(offset = 160, size = 800, start = -40, end = 960), 0f)
    }

    @Test
    fun `a card is smaller the more of it is past either edge`() {
        assertEquals(0.95f, pickScale(offset = 560, size = 800, start = -40, end = 960), 0.001f)
        assertEquals(0.95f, pickScale(offset = -440, size = 800, start = -40, end = 960), 0.001f)
        assertEquals(0.9f, pickScale(offset = 2_000, size = 800, start = -40, end = 960), 0.001f)
        assertEquals(1f, pickScale(offset = 0, size = 0, start = 0, end = 0), 0f)
    }
}
