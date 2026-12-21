package app.shift.player.playback.smart

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Mix it per song pair: start points, length and tempo applied to an Automix plan. */
class MixItPairTest {

    /** A steady 4/4 track: downbeats every 4 beats from 0.5 s. */
    private fun track(bpm: Double, duration: Double = 200.0, confidence: Double = 0.9): TrackAnalysis {
        val beat = 60.0 / bpm
        return TrackAnalysis(
            status = TrackAnalysis.STATUS_READY,
            duration = duration,
            bpm = bpm,
            beatInterval = beat,
            beatConfidence = confidence,
            downbeats = generateSequence(0.5) { it + 4 * beat }.takeWhile { it < duration }.toList(),
        )
    }

    private val song1 = track(120.0)
    private val song2 = track(124.0)
    private val unknown = TrackAnalysis()

    /** Automix's own plan: an 8 s blend at 180 s, Song 2 cued at 10 s, beatmatched. */
    private val plan = TransitionPlan(
        shouldStart = true,
        markerVisible = true,
        transitionStart = 180.0,
        transitionEnd = 188.0,
        fadeSeconds = 8.0,
        transitionStyle = TransitionStyle.DJ_BLEND,
        incomingCueTime = 10.0,
        incomingPlaybackRate = 0.97,
        beatSeconds = 0.5,
        phaseLock = true,
    )

    private fun TransitionPlan.with(pair: MixItPair, out: TrackAnalysis = song1, into: TrackAnalysis = song2, now: Double = 30.0) =
        withMixItPair(pair, out, into, 200.0, 200.0, now)

    @Test
    fun anUntouchedPairBlendsButKeepsAutomixsPlacement() {
        val blended = plan.with(MixItPair())
        assertEquals(plan.transitionStart, blended.transitionStart, 1e-9)
        assertEquals(plan.transitionEnd, blended.transitionEnd, 1e-9)
        assertEquals(plan.fadeSeconds, blended.fadeSeconds, 1e-9)
        assertEquals(plan.incomingCueTime, blended.incomingCueTime, 1e-9)
        assertEquals(plan.transitionBeats, blended.transitionBeats)
        // Song 2 enters on Song 1's tempo and both glide to Song 2's.
        assertEquals(1.0, blended.outgoingPlaybackRate, 1e-9)
        assertEquals(120.0 / 124.0, blended.incomingPlaybackRate, 1e-9)
        assertEquals(124.0 / 120.0, blended.glideTo, 1e-9)
        assertTrue(blended.phaseLock)
    }

    @Test
    fun blendWorksWhateverTheGap() {
        // 79 against 140: counted as 70, then glided.
        val far = plan.with(MixItPair(tempo = MixItTempo.BLEND), out = track(79.0), into = track(140.0))
        assertEquals(79.0 / 70.0, far.incomingPlaybackRate, 1e-9)
        assertEquals(70.0 / 79.0, far.glideTo, 1e-9)
        // And beyond any match window: 100 into 140 (no octave helps).
        val wide = plan.with(MixItPair(tempo = MixItTempo.BLEND), out = track(100.0), into = track(140.0))
        assertEquals(100.0 / 140.0, wide.incomingPlaybackRate, 1e-9)
        assertEquals(1.4, wide.glideTo, 1e-9)
    }

    @Test
    fun blendWithoutABpmKeepsAutomixsTempo() {
        val unknownBpm = plan.with(MixItPair(), into = unknown)
        assertEquals(plan.incomingPlaybackRate, unknownBpm.incomingPlaybackRate, 1e-9)
        assertEquals(1.0, unknownBpm.glideTo, 1e-9)
    }

    @Test
    fun onlyBlendGlides() {
        assertEquals(1.0, plan.with(MixItPair(tempo = MixItTempo.MATCH_SONG_1)).glideTo, 1e-9)
        assertEquals(1.0, plan.with(MixItPair(tempo = MixItTempo.ORIGINAL)).glideTo, 1e-9)
    }

    @Test
    fun theGlideMovesEvenlyFromOneToItsEnd() {
        assertEquals(1.0, glideFactor(1.4, 0f), 1e-9)
        assertEquals(1.4, glideFactor(1.4, 1f), 1e-9)
        assertEquals(kotlin.math.sqrt(1.4), glideFactor(1.4, 0.5f), 1e-6)
        assertEquals(1.0, glideFactor(Double.NaN, 0.5f), 1e-9)
        assertEquals(1.4, glideFactor(1.4, 3f), 1e-9)
    }

    @Test
    fun mutedBandsSwitchAtTheSwap() {
        val lows = setOf(MixItBand.LOWS)
        // Song 1: full before the swap, gone after it.
        assertEquals(1f, mixItBandGain(lows, MixItBand.LOWS, 0.2f, 0.5f, 0.04f, outgoing = true), 1e-6f)
        assertEquals(0.5f, mixItBandGain(lows, MixItBand.LOWS, 0.5f, 0.5f, 0.04f, outgoing = true), 1e-6f)
        assertEquals(0f, mixItBandGain(lows, MixItBand.LOWS, 0.6f, 0.5f, 0.04f, outgoing = true), 1e-6f)
        // Song 2: gone before the swap, full after it.
        assertEquals(0f, mixItBandGain(lows, MixItBand.LOWS, 0.2f, 0.5f, 0.04f, outgoing = false), 1e-6f)
        assertEquals(1f, mixItBandGain(lows, MixItBand.LOWS, 0.9f, 0.5f, 0.04f, outgoing = false), 1e-6f)
        // A band that is not muted is never touched.
        assertEquals(1f, mixItBandGain(lows, MixItBand.MIDS, 0.9f, 0.5f, 0.04f, outgoing = true), 1e-6f)
    }

    @Test
    fun mutesTravelWithThePlanAndTheStore() {
        val pair = MixItPair(outMuted = setOf(MixItBand.MIDS), inMuted = setOf(MixItBand.LOWS, MixItBand.HIGHS), updatedAt = 5L)
        val muted = plan.with(pair)
        assertEquals(setOf(MixItBand.MIDS), muted.outMuted)
        assertEquals(setOf(MixItBand.LOWS, MixItBand.HIGHS), muted.inMuted)
        val key = MixItPairs.key("a", "b")
        assertEquals(pair, MixItPairs.decode(MixItPairs.encode(mapOf(key to pair)))[key])
        assertFalse(pair.isDefault)
    }

    @Test
    fun barsBetweenTwoPointsRoundAndStayInRange() {
        // 120 BPM: a bar is 2 s.
        assertEquals(8, mixItBarsBetween(100.0, 116.0, 0.5))
        assertEquals(8, mixItBarsBetween(100.0, 116.9, 0.5))
        assertEquals(1, mixItBarsBetween(100.0, 100.2, 0.5))
        assertEquals(MIX_IT_MAX_BARS, mixItBarsBetween(0.0, 10_000.0, 0.5))
        // No tempo yet: 120 BPM stands in.
        assertEquals(4, mixItBarsBetween(0.0, 8.0, 0.0))
        assertEquals(1, mixItBarsBetween(5.0, Double.NaN, 0.5))
    }

    @Test
    fun aStepIsOneBarOrTwoSeconds() {
        assertEquals(2.0, mixItStepSeconds(120.0), 1e-9)
        assertEquals(4 * 60.0 / 79.0, mixItStepSeconds(79.0), 1e-9)
        assertEquals(2.0, mixItStepSeconds(0.0), 1e-9)
    }

    @Test
    fun blockedAndGaplessPlansAreLeftAlone() {
        val blocked = plan.copy(blocked = true)
        assertSame(blocked, blocked.with(MixItPair(outStartSeconds = 60.0)))
        val gapless = plan.copy(transitionStyle = TransitionStyle.GAPLESS)
        assertSame(gapless, gapless.with(MixItPair(outStartSeconds = 60.0)))
    }

    @Test
    fun theStartSnapsToSongOnesNearestDownbeat() {
        // Downbeats at 0.5 + 2k: 150.5 is nearest to 151.
        val moved = plan.with(MixItPair(outStartSeconds = 151.0))
        assertEquals(150.5, moved.transitionStart, 1e-9)
        assertEquals(158.5, moved.transitionEnd, 1e-9)
        assertEquals(8.0, moved.fadeSeconds, 1e-9)
    }

    @Test
    fun withoutAnalysisTheStartIsTakenAsIs() {
        val moved = plan.with(MixItPair(outStartSeconds = 151.0), out = unknown, into = unknown)
        assertEquals(151.0, moved.transitionStart, 1e-9)
    }

    @Test
    fun aStartPastTheEndIsPulledBackAndTheMixStillFits() {
        val moved = plan.with(MixItPair(outStartSeconds = 500.0), out = unknown)
        assertTrue(moved.transitionEnd <= 200.0 - 0.5 + 1e-9)
        assertTrue(moved.fadeSeconds >= 1.0)
    }

    @Test
    fun aStartBehindThePlayheadLeavesAutomixsStart() {
        val moved = plan.with(MixItPair(outStartSeconds = 40.0), now = 90.0)
        assertEquals(plan.transitionStart, moved.transitionStart, 1e-9)
    }

    @Test
    fun aLengthWhoseStartIsBehindThePlayheadKeepsAutomixsTiming() {
        // 64 bars ending at 188 s would start at 60 s: already played at 90 s.
        val moved = plan.with(MixItPair(bars = 64), now = 90.0)
        assertEquals(plan.transitionStart, moved.transitionStart, 1e-9)
        assertEquals(plan.fadeSeconds, moved.fadeSeconds, 1e-9)
    }

    @Test
    fun songTwosEntrySnapsAndClamps() {
        // Song 2 downbeats every 4 * 60/124 s from 0.5.
        val bar = 4 * 60.0 / 124.0
        val snapped = plan.with(MixItPair(inCueSeconds = 0.5 + 10 * bar + 0.2))
        assertEquals(0.5 + 10 * bar, snapped.incomingCueTime, 1e-9)
        val late = plan.with(MixItPair(inCueSeconds = 1_000.0), into = unknown)
        assertTrue(late.incomingCueTime + late.fadeSeconds * late.incomingPlaybackRate <= 200.0)
    }

    @Test
    fun barsSetTheLengthOnSongOnesBeat() {
        val long = plan.with(MixItPair(bars = 32))
        assertEquals(32 * 4 * 0.5, long.fadeSeconds, 1e-9)
        // A length alone keeps Automix's ending point.
        assertEquals(plan.transitionEnd, long.transitionEnd, 1e-9)
        assertEquals(128, long.transitionBeats)
    }

    @Test
    fun lengthIsNotCappedAtSixteenBarsButFitsTheSongs() {
        val huge = plan.with(MixItPair(outStartSeconds = 20.5, bars = MIX_IT_MAX_BARS), now = 10.0)
        assertTrue(huge.fadeSeconds > 16 * 4 * 0.5)
        assertTrue(huge.transitionEnd <= 200.0)
        assertTrue(huge.incomingCueTime + huge.fadeSeconds * huge.incomingPlaybackRate <= 200.0)
    }

    @Test
    fun anUnknownSongLengthDoesNotSqueezeTheMix() {
        val moved = plan.withMixItPair(MixItPair(inCueSeconds = 30.0, bars = 8), song1, song2, 200.0, 0.0, 30.0)
        assertEquals(8 * 4 * 0.5, moved.fadeSeconds, 1e-9)
    }

    @Test
    fun barsWithoutATempoUse120Bpm() {
        val noGrid = plan.copy(beatSeconds = 0.0)
        val long = noGrid.with(MixItPair(bars = 4), out = unknown, into = unknown)
        assertEquals(4 * 4 * 0.5, long.fadeSeconds, 1e-9)
    }

    @Test
    fun matchSongOneBringsSongTwoToItsTempo() {
        val matched = plan.with(MixItPair(tempo = MixItTempo.MATCH_SONG_1))
        assertEquals(1.0, matched.outgoingPlaybackRate, 1e-9)
        assertEquals(120.0 / 124.0, matched.incomingPlaybackRate, 1e-9)
        assertTrue(matched.phaseLock)
    }

    @Test
    fun matchSongTwoEasesSongOneToItsTempo() {
        val matched = plan.with(MixItPair(tempo = MixItTempo.MATCH_SONG_2))
        assertEquals(124.0 / 120.0, matched.outgoingPlaybackRate, 1e-9)
        assertEquals(1.0, matched.incomingPlaybackRate, 1e-9)
        assertTrue(matched.phaseLock)
    }

    @Test
    fun tempoIsFoldedIntoTheSameOctave() {
        // 70 BPM counted against 140: matched at 140, rate 1.
        assertEquals(1.0 to 1.0, mixItRates(MixItTempo.MATCH_SONG_1, 140.0, 70.0))
    }

    @Test
    fun tooFarApartOrUnknownPlaysAtOriginalSpeed() {
        assertEquals(null, mixItRates(MixItTempo.MATCH_SONG_2, 100.0, 125.0))
        val far = plan.with(MixItPair(tempo = MixItTempo.MATCH_SONG_2), into = track(125.0).copy(bpm = 125.0), out = track(100.0))
        assertEquals(1.0, far.outgoingPlaybackRate, 1e-9)
        assertEquals(1.0, far.incomingPlaybackRate, 1e-9)
        assertFalse(far.phaseLock)
        val noBpm = plan.with(MixItPair(tempo = MixItTempo.MATCH_SONG_1), into = unknown)
        assertEquals(1.0, noBpm.incomingPlaybackRate, 1e-9)
        assertFalse(noBpm.phaseLock)
    }

    @Test
    fun originalSpeedsNeverLock() {
        val original = plan.with(MixItPair(tempo = MixItTempo.ORIGINAL))
        assertEquals(1.0, original.outgoingPlaybackRate, 1e-9)
        assertEquals(1.0, original.incomingPlaybackRate, 1e-9)
        assertFalse(original.phaseLock)
    }

    @Test
    fun lockNeedsTwoTrustedGrids() {
        val shaky = plan.with(MixItPair(tempo = MixItTempo.MATCH_SONG_1), into = track(124.0, confidence = 0.1))
        assertFalse(shaky.phaseLock)
    }

    @Test
    fun aMatchedFilterRideBecomesABlend() {
        val ride = plan.copy(transitionStyle = TransitionStyle.DJ_FILTER, filterSweep = FILTER_SWEEP)
        val matched = ride.with(MixItPair(tempo = MixItTempo.MATCH_SONG_1))
        assertEquals(TransitionStyle.DJ_BLEND, matched.transitionStyle)
        assertEquals(0.0, matched.filterSweep)
    }

    @Test
    fun theStoreKeepsTheNewestPairsAndSurvivesDamage() {
        val many = (1..MixItPairs.MAX_PAIRS + 20).associate { i ->
            MixItPairs.key("a$i", "b$i") to MixItPair(outStartSeconds = i.toDouble(), updatedAt = i.toLong())
        }
        val read = MixItPairs.decode(MixItPairs.encode(many))
        assertEquals(MixItPairs.MAX_PAIRS, read.size)
        assertTrue(MixItPairs.key("a${MixItPairs.MAX_PAIRS + 20}", "b${MixItPairs.MAX_PAIRS + 20}") in read)
        assertFalse(MixItPairs.key("a1", "b1") in read)
        assertEquals(emptyMap(), MixItPairs.decode(null))
        assertEquals(emptyMap(), MixItPairs.decode("not json"))
        assertEquals(emptyMap(), MixItPairs.decode("[]"))
    }

    @Test
    fun theStoreDropsDefaultAndBrokenEntries() {
        // Keys as JSON writes them: the separator is a control character, escaped.
        val raw = """{"a\u001fb":{"tempo":"WARP","future":1},""" +
            """"c\u001fd":{"outStartSeconds":12.5,"bars":999}}"""
        val read = MixItPairs.decode(raw)
        assertEquals(setOf(MixItPairs.key("c", "d")), read.keys)
        assertEquals(MIX_IT_MAX_BARS, read.getValue(MixItPairs.key("c", "d")).bars)
    }
}
