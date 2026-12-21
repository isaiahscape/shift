package app.shift.player.data.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Mix it editor's beat lines: each song's own grid, over whatever stretch of it is on screen. */
class MixDeckGridTest {

    @Test
    fun beatsInAWindowLandOnTheGrid() {
        // 120 BPM from 0.25 s: beats at 0.25, 0.75, 1.25 …
        val lines = gridLines(firstBeat = 0.25, beatSeconds = 0.5, from = 10.0, to = 12.0)
        assertEquals(listOf(10.25, 10.75, 11.25, 11.75), lines.toList())
    }

    @Test
    fun noTempoNoLines() {
        assertEquals(0, gridLines(0.0, 0.0, 0.0, 100.0).size)
        assertEquals(0, gridLines(0.0, 0.5, 12.0, 10.0).size)
        assertEquals(0, gridLines(0.0, 0.5, Double.NaN, 10.0).size)
    }

    @Test
    fun aHugeWindowIsBounded() {
        assertTrue(gridLines(0.0, 0.01, 0.0, 10_000.0, limit = 500).size <= 500)
    }
}
