package app.shift.player.ui.expressive

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class MiniActionCountTest {

    @Test
    fun `a phone has both of the card's buttons`() {
        // 411dp, 393dp and 360dp across.
        assertEquals(2, miniActionCount(282.dp))
        assertEquals(2, miniActionCount(264.dp))
        assertEquals(2, miniActionCount(231.dp))
        assertEquals(2, miniActionCount(196.dp))
        assertEquals(2, miniActionCount(1000.dp))
    }

    @Test
    fun `the heart gives way before the song's name is squeezed`() {
        // 320dp across: the card's inside is 191dp.
        assertEquals(1, miniActionCount(191.dp))
        assertEquals(1, miniActionCount(170.dp))
    }

    @Test
    fun `the queue's button is always there`() {
        assertEquals(1, miniActionCount(150.dp))
        assertEquals(1, miniActionCount(0.dp))
    }
}
