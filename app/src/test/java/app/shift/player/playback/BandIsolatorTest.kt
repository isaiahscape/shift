package app.shift.player.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mix it's band mutes: each kill takes out its own band and leaves the others be. */
class BandIsolatorTest {

    private val rate = 48_000

    /** The level, in dB against the input, of a [hz] sine through an isolator at these band levels. */
    private fun levelDb(hz: Double, low: Float, mid: Float, high: Float): Double {
        val isolator = BandIsolator()
        isolator.configure(rate, 1)
        isolator.setBands(low, mid, high)
        val total = rate // one second: the filters settle and the gains glide in well before the end
        val measureFrom = rate / 2
        var inPower = 0.0
        var outPower = 0.0
        for (n in 0 until total) {
            val x = sin(2 * PI * hz * n / rate).toFloat()
            isolator.stepFrame()
            val y = isolator.process(0, x)
            if (n >= measureFrom) {
                inPower += x * x
                outPower += y * y
            }
        }
        return 10 * log10(outPower / inPower)
    }

    @Test
    fun withEveryBandUpTheSoundIsUnchanged() {
        // Engaged (one band nudged down a hair, then measured where that band is not).
        for (hz in listOf(80.0, 1_000.0, 8_000.0)) {
            val db = levelDb(hz, 0.999f, 1f, 1f)
            assertTrue("$hz Hz moved by $db dB", abs(db) < 0.5)
        }
    }

    @Test
    fun eachKillTakesOutItsOwnBand() {
        assertTrue(levelDb(80.0, 0f, 1f, 1f) < -24.0)
        assertTrue(levelDb(1_000.0, 1f, 0f, 1f) < -24.0)
        assertTrue(levelDb(8_000.0, 1f, 1f, 0f) < -24.0)
    }

    @Test
    fun aKillLeavesTheOtherBandsAlone() {
        assertTrue(abs(levelDb(1_000.0, 0f, 1f, 1f)) < 3.0)
        assertTrue(abs(levelDb(8_000.0, 0f, 1f, 1f)) < 3.0)
        assertTrue(abs(levelDb(80.0, 1f, 0f, 1f)) < 3.0)
        assertTrue(abs(levelDb(8_000.0, 1f, 0f, 1f)) < 3.0)
        assertTrue(abs(levelDb(80.0, 1f, 1f, 0f)) < 3.0)
        assertTrue(abs(levelDb(1_000.0, 1f, 1f, 0f)) < 3.0)
    }

    @Test
    fun engagingNeverJumps() {
        val isolator = BandIsolator()
        isolator.configure(rate, 1)
        var previous = 0f
        var largestStep = 0f
        for (n in 0 until rate / 4) {
            if (n == rate / 8) isolator.setBands(0f, 1f, 1f)
            val x = (0.5 * sin(2 * PI * 100.0 * n / rate) + 0.5 * sin(2 * PI * 3_000.0 * n / rate)).toFloat()
            val y = if (isolator.isEngaged) {
                isolator.stepFrame()
                isolator.process(0, x)
            } else {
                x
            }
            if (n > 0) largestStep = maxOf(largestStep, abs(y - previous))
            previous = y
        }
        // A 3 kHz sine at half level moves about 0.2 a sample at 48 kHz; a click would be far more.
        assertTrue("step $largestStep", largestStep < 0.35f)
    }

    @Test
    fun aClearedIsolatorWithNothingMutedIsBypassedAgain() {
        val isolator = BandIsolator()
        isolator.configure(rate, 2)
        isolator.setBands(0f, 1f, 1f)
        assertTrue(isolator.isEngaged)
        isolator.setBands(1f, 1f, 1f)
        isolator.clear()
        assertTrue(!isolator.isEngaged)
    }
}
