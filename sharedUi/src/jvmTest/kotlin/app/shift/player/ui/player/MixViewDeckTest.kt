package app.shift.player.ui.player

import kotlin.test.Test
import kotlin.test.assertEquals

/** The mix view's decks turn a finger's pixels into seconds of the song the same way they draw it. */
class MixViewDeckTest {

    @Test
    fun aDeckShowsTheBlendWithContextEitherSide() {
        // A 10 s blend, shown with 0.24 of it either side: 14.8 s across 1480 px.
        assertEquals(0.01, deckSecondsPerPx(100.0, 110.0, 1480f), 1e-9)
    }

    @Test
    fun draggingRightIsLaterInTheSong() {
        val spp = deckSecondsPerPx(100.0, 110.0, 1480f)
        assertEquals(1.0, dragToSeconds(100f, spp), 1e-6)
        assertEquals(-1.0, dragToSeconds(-100f, spp), 1e-6)
        assertEquals(0.0, dragToSeconds(0f, spp), 1e-9)
    }

    @Test
    fun nothingToMeasureIsZero() {
        assertEquals(0.0, deckSecondsPerPx(100.0, 110.0, 0f), 1e-9)
        assertEquals(0.0, deckSecondsPerPx(100.0, 100.0, 500f), 1e-9)
        assertEquals(0.0, deckSecondsPerPx(110.0, 100.0, 500f), 1e-9)
        assertEquals(0.0, deckSecondsPerPx(0.0, Double.NaN, 500f), 1e-9)
    }
}
