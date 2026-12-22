package app.shift.player.ui.screens

import androidx.compose.ui.unit.dp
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
}
