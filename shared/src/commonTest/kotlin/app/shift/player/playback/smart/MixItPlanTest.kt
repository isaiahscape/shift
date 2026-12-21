package app.shift.player.playback.smart

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** How Mix it reshapes an Automix plan without touching its timing. */
class MixItPlanTest {

    /** A beat-matched blend near the end of a 200 s track, on a 0.5 s beat. */
    private val blend = TransitionPlan(
        shouldStart = true,
        markerVisible = true,
        transitionStart = 180.0,
        transitionEnd = 188.0,
        fadeSeconds = 8.0,
        transitionStyle = TransitionStyle.DJ_BLEND,
        incomingCueTime = 12.0,
        incomingPlaybackRate = 1.02,
        bassSwap = true,
        bassSwapFraction = 0.7,
        beatSeconds = 0.5,
        phaseLock = true,
    )

    private val noGrid = blend.copy(transitionStyle = TransitionStyle.EQUAL_POWER, beatSeconds = 0.0, phaseLock = false)

    @Test
    fun blockedAndGaplessPlansAreLeftAlone() {
        val blocked = blend.copy(blocked = true)
        assertSame(blocked, blocked.withMixIt(MixItPreset.FILTER_RIDE.shape(), 200.0))
        val gapless = blend.copy(transitionStyle = TransitionStyle.GAPLESS)
        assertSame(gapless, gapless.withMixIt(MixItPreset.FILTER_RIDE.shape(), 200.0))
    }

    @Test
    fun timingStaysWithAutomix() {
        val shaped = blend.withMixIt(MixItPreset.ECHO_DROP.shape(), 200.0)
        assertEquals(blend.transitionStart, shaped.transitionStart)
        assertEquals(blend.transitionEnd, shaped.transitionEnd)
        assertEquals(blend.fadeSeconds, shaped.fadeSeconds)
        assertEquals(blend.incomingCueTime, shaped.incomingCueTime)
        assertEquals(blend.incomingPlaybackRate, shaped.incomingPlaybackRate)
        assertEquals(blend.phaseLock, shaped.phaseLock)
        assertEquals(blend.shouldStart, shaped.shouldStart)
    }

    @Test
    fun aFilterOnEitherSideIsAFilterRide() {
        val low = blend.withMixIt(MixItShape(outEffect = MixItOutEffect.LOW_PASS), 200.0)
        assertEquals(TransitionStyle.DJ_FILTER, low.transitionStyle)
        assertEquals(FilterTransitionVariant.SWEEP, low.filterVariant)
        assertEquals(FILTER_SWEEP, low.filterSweep)
        assertFalse(low.bassSwap)
        val high = blend.withMixIt(MixItShape(inEffect = MixItInEffect.HIGH_PASS), 200.0)
        assertEquals(TransitionStyle.DJ_FILTER, high.transitionStyle)
    }

    @Test
    fun filtersNeedABeatLikeEveryEffect() {
        val unanalysed = noGrid.withMixIt(MixItShape(outEffect = MixItOutEffect.LOW_PASS, inEffect = MixItInEffect.HIGH_PASS), 200.0)
        assertEquals(TransitionStyle.EQUAL_POWER, unanalysed.transitionStyle)
        assertEquals(0.0, unanalysed.filterSweep)
    }

    @Test
    fun plainFadesKeepABlendAndFlattenAFilterRide() {
        val kept = blend.withMixIt(MixItShape(), 200.0)
        assertEquals(TransitionStyle.DJ_BLEND, kept.transitionStyle)
        assertEquals(0.0, kept.filterSweep)
        val ride = blend.copy(transitionStyle = TransitionStyle.DJ_FILTER, filterSweep = FILTER_SWEEP)
        val flat = ride.withMixIt(MixItShape(), 200.0)
        assertEquals(TransitionStyle.EQUAL_POWER, flat.transitionStyle)
        assertEquals(0.0, flat.filterSweep)
    }

    @Test
    fun bassSwapNeedsABeatAndABlend() {
        val swap = blend.withMixIt(MixItShape(bassSwap = true, swapAt = 0.4f), 200.0)
        assertTrue(swap.bassSwap)
        assertEquals(0.4, swap.bassSwapFraction, 1e-6)
        assertFalse(blend.withMixIt(MixItShape(bassSwap = false), 200.0).bassSwap)
        assertFalse(noGrid.withMixIt(MixItShape(bassSwap = true), 200.0).bassSwap)
    }

    @Test
    fun echoRepeatsOnTheBeatWhenThereIsRoomForItsTail() {
        val echo = blend.withMixIt(MixItShape(outEffect = MixItOutEffect.ECHO), 200.0)
        assertEquals(0.5, echo.echoSeconds)
        val planned = blend.copy(echoSeconds = 0.25).withMixIt(MixItShape(outEffect = MixItOutEffect.ECHO), 200.0)
        assertEquals(0.25, planned.echoSeconds)
    }

    @Test
    fun echoIsDroppedWithoutABeatOrRoom() {
        assertEquals(0.0, noGrid.withMixIt(MixItShape(outEffect = MixItOutEffect.ECHO), 200.0).echoSeconds)
        // 188 s end + a 2.5 s tail does not fit in a 189 s file.
        assertEquals(0.0, blend.withMixIt(MixItShape(outEffect = MixItOutEffect.ECHO), 189.0).echoSeconds)
        assertEquals(0.0, blend.withMixIt(MixItShape(outEffect = MixItOutEffect.ECHO), Double.NaN).echoSeconds)
    }

    @Test
    fun anythingButEchoClearsThePlannersEcho() {
        val planned = blend.copy(echoSeconds = 0.5)
        assertEquals(0.0, planned.withMixIt(MixItShape(), 200.0).echoSeconds)
    }
}
