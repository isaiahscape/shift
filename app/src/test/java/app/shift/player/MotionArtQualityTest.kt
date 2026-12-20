package app.shift.player

import app.shift.player.data.settings.MotionArtGate
import app.shift.player.data.settings.MotionArtLimits
import app.shift.player.data.settings.MotionArtQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionArtQualityTest {

    @Test
    fun eachLevelCapsSideAndBitrate() {
        assertEquals(MotionArtLimits(486, 1_200_000), MotionArtQuality.DATA_SAVER.limits(1000))
        assertEquals(MotionArtLimits(1080, Int.MAX_VALUE), MotionArtQuality.HIGH.limits(300))
        assertEquals(MotionArtLimits(Int.MAX_VALUE, Int.MAX_VALUE), MotionArtQuality.MAXIMUM.limits(300))
        assertEquals(0, MotionArtQuality.OFF.limits(1000).maxSidePx)
    }

    @Test
    fun autoFollowsTheViewSize() {
        assertEquals(360, MotionArtQuality.AUTO.limits(300).maxSidePx)
        assertEquals(1080, MotionArtQuality.AUTO.limits(1000).maxSidePx)
        assertEquals(2160, MotionArtQuality.AUTO.limits(5000).maxSidePx)
        assertEquals(6_000_000, MotionArtQuality.AUTO.limits(1000).maxBitrate)
    }

    @Test
    fun storedNamesReadBackAndUnknownOnesFallToTheDefault() {
        assertEquals(MotionArtQuality.HIGH, MotionArtQuality.fromStored("HIGH", MotionArtQuality.AUTO))
        assertEquals(MotionArtQuality.AUTO, MotionArtQuality.fromStored("ULTRA", MotionArtQuality.AUTO))
        assertEquals(MotionArtQuality.OFF, MotionArtQuality.fromStored(null, MotionArtQuality.OFF))
    }

    @Test
    fun theConnectionPicksTheSetting() {
        val wifi = MotionArtQuality.HIGH
        val cellular = MotionArtQuality.DATA_SAVER
        assertEquals(wifi, MotionArtQuality.forConnection(false, wifi, cellular))
        assertEquals(cellular, MotionArtQuality.forConnection(true, wifi, cellular))
        // Unknown spends no data by mistake.
        assertEquals(cellular, MotionArtQuality.forConnection(null, wifi, cellular))
    }

    @Test
    fun defaultsPlayOnWifiOnly() {
        assertEquals(MotionArtQuality.AUTO, MotionArtQuality.DEFAULT_WIFI)
        assertEquals(MotionArtQuality.OFF, MotionArtQuality.DEFAULT_CELLULAR)
        val onMobile = MotionArtQuality.forConnection(true, MotionArtQuality.DEFAULT_WIFI, MotionArtQuality.DEFAULT_CELLULAR)
        assertFalse(MotionArtGate.shouldPlay(true, onMobile, batterySaver = false, reduceAnimation = false, exclusiveOutput = false))
    }

    @Test
    fun everyBlockingConditionStopsIt() {
        val q = MotionArtQuality.AUTO
        assertTrue(MotionArtGate.shouldPlay(true, q, batterySaver = false, reduceAnimation = false, exclusiveOutput = false))
        assertFalse(MotionArtGate.shouldPlay(false, q, batterySaver = false, reduceAnimation = false, exclusiveOutput = false))
        assertFalse(MotionArtGate.shouldPlay(true, MotionArtQuality.OFF, batterySaver = false, reduceAnimation = false, exclusiveOutput = false))
        assertFalse(MotionArtGate.shouldPlay(true, q, batterySaver = true, reduceAnimation = false, exclusiveOutput = false))
        assertFalse(MotionArtGate.shouldPlay(true, q, batterySaver = false, reduceAnimation = true, exclusiveOutput = false))
        assertFalse(MotionArtGate.shouldPlay(true, q, batterySaver = false, reduceAnimation = false, exclusiveOutput = true))
    }
}
