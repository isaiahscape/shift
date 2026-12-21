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
    fun timesShowToTheMillisecond() {
        assertEquals("0:00.000", formatMixTime(0.0))
        assertEquals("3:12.450", formatMixTime(192.45))
        assertEquals("1:00.000", formatMixTime(59.9996))
        assertEquals("\u22120:03.000", formatMixTime(-3.0))
        assertEquals("\u22120:00.250", formatMixTime(-0.25))
        assertEquals("0:00.000", formatMixTime(Double.NaN))
        assertEquals("12.450", formatMixSeconds(12.45))
        assertEquals("0.500", formatMixSeconds(0.5))
    }

    @Test
    fun anOldLengthInBarsCarriesOverAsMilliseconds() {
        // Counted at 120 BPM: 8 bars of 2 s.
        assertEquals(16_000L, MixItPair(bars = 8).sanitized().lengthMs)
        assertEquals(null, MixItPair(bars = 8).sanitized().bars)
        assertEquals(MIX_IT_MAX_LENGTH_MS, MixItPair(lengthMs = 9_999_999L).sanitized().lengthMs)
        assertEquals(MIX_IT_MIN_LENGTH_MS, MixItPair(lengthMs = 3L).sanitized().lengthMs)
    }

    @Test
    fun blockedPlansAndUntouchedAlbumPairsAreLeftAlone() {
        val blocked = plan.copy(blocked = true)
        assertSame(blocked, blocked.with(MixItPair(outStartSeconds = 60.0)))
        val gapless = plan.copy(transitionStyle = TransitionStyle.GAPLESS)
        assertSame(gapless, gapless.with(MixItPair(tempo = MixItTempo.ORIGINAL)))
    }

    @Test
    fun anEditedAlbumPairIsMixed() {
        val gapless = plan.copy(transitionStyle = TransitionStyle.GAPLESS, fadeSeconds = 0.05, transitionStart = 187.95)
        val mixed = gapless.with(MixItPair(inCueSeconds = 42.5))
        assertEquals(TransitionStyle.EQUAL_POWER, mixed.transitionStyle)
        assertEquals(8.0, mixed.fadeSeconds, 1e-9)
        assertEquals(188.0, mixed.transitionEnd, 1e-9)
        assertEquals(42.5, mixed.incomingCueTime, 1e-9)
        val timed = gapless.with(MixItPair(lengthMs = 3_250L))
        assertEquals(3.25, timed.fadeSeconds, 1e-9)
    }

    @Test
    fun theDeckIsDecodedOverTheWholeSongWhileEditing() {
        assertEquals(0.0 to 245.0, mixWaveRange(editorOpen = true, durationSeconds = 245.0, from = 170.0, to = 200.0))
        assertEquals(170.0 to 200.0, mixWaveRange(editorOpen = false, durationSeconds = 245.0, from = 170.0, to = 200.0))
        // A length not known yet keeps the mix's own window.
        assertEquals(170.0 to 200.0, mixWaveRange(editorOpen = true, durationSeconds = 0.0, from = 170.0, to = 200.0))
        // A window running past the end stays inside the song, so a whole-song decode covers it.
        assertEquals(190.0 to 200.0, mixWaveRange(editorOpen = false, durationSeconds = 200.0, from = 190.0, to = 201.9))
    }

    @Test
    fun theStartIsUsedToTheMillisecond() {
        // No snapping: not 150.5, the downbeat nearby.
        val moved = plan.with(MixItPair(outStartSeconds = 151.237))
        assertEquals(151.237, moved.transitionStart, 1e-9)
        assertEquals(159.237, moved.transitionEnd, 1e-9)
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
        assertTrue(moved.fadeSeconds >= MIX_IT_MIN_LENGTH_MS / 1000.0)
    }

    @Test
    fun aStartBehindThePlayheadLeavesAutomixsStart() {
        val moved = plan.with(MixItPair(outStartSeconds = 40.0), now = 90.0)
        assertEquals(plan.transitionStart, moved.transitionStart, 1e-9)
    }

    @Test
    fun aLengthWhoseStartIsBehindThePlayheadKeepsAutomixsTiming() {
        // 128 s ending at 188 s would start at 60 s: already played at 90 s.
        val moved = plan.with(MixItPair(lengthMs = 128_000L), now = 90.0)
        assertEquals(plan.transitionStart, moved.transitionStart, 1e-9)
        assertEquals(plan.fadeSeconds, moved.fadeSeconds, 1e-9)
    }

    @Test
    fun songTwoCanComeInPartwayIntoTheMix() {
        val pair = MixItPair(outStartSeconds = 100.0, inCueSeconds = -2.0, lengthMs = 8_000L)
        val led = plan.with(pair)
        val ratio = 120.0 / 124.0
        val lead = 2.0 / ratio
        // The window stays where it was put; the blend starts when Song 2 does, from its 0:00.
        assertEquals(lead, led.leadInSeconds, 1e-9)
        assertEquals(100.0 + lead, led.transitionStart, 1e-9)
        assertEquals(108.0, led.transitionEnd, 1e-9)
        assertEquals(8.0 - lead, led.fadeSeconds, 1e-9)
        assertEquals(0.0, led.incomingCueTime, 1e-9)
        // Song 1 has glided through the lead-in; the blend carries on along the same curve.
        val atEntry = glideFactor(124.0 / 120.0, (lead / 8.0).toFloat())
        assertEquals(atEntry, led.outgoingPlaybackRate, 1e-9)
        assertEquals(ratio * atEntry, led.incomingPlaybackRate, 1e-9)
        assertEquals(124.0 / 120.0, led.outgoingPlaybackRate * led.glideTo, 1e-9)
        assertTrue(led.outgoingPlaybackRate > 1.0)
    }

    @Test
    fun aLeadInAlwaysLeavesTheShortestMix() {
        val led = plan.with(MixItPair(outStartSeconds = 100.0, inCueSeconds = -100.0, lengthMs = 8_000L))
        assertEquals(MIX_IT_MIN_LENGTH_MS / 1000.0, led.fadeSeconds, 1e-9)
        assertEquals(108.0, led.transitionEnd, 1e-9)
        assertEquals(7.5, led.leadInSeconds, 1e-9)
    }

    @Test
    fun aLeadInWithoutAGlideKeepsBothSpeeds() {
        val led = plan.with(MixItPair(outStartSeconds = 100.0, inCueSeconds = -1.0, lengthMs = 8_000L, tempo = MixItTempo.ORIGINAL))
        assertEquals(1.0, led.leadInSeconds, 1e-9)
        assertEquals(1.0, led.outgoingPlaybackRate, 1e-9)
        assertEquals(1.0, led.incomingPlaybackRate, 1e-9)
        assertEquals(1.0, led.glideTo, 1e-9)
    }

    @Test
    fun aNegativeEntryIsKeptWithinTheLongestMix() {
        assertEquals(-2.5, MixItPair(inCueSeconds = -2.5).sanitized().inCueSeconds)
        assertEquals(null, MixItPair(inCueSeconds = -1_000.0).sanitized().inCueSeconds)
        assertEquals(null, MixItPair(outStartSeconds = -1.0).sanitized().outStartSeconds)
    }

    @Test
    fun theWindowAndTheBlendMapBothWays() {
        assertEquals(0.25f, mixWindowAt(0.25f, 0f), 1e-6f)
        assertEquals(1f, mixWindowAt(0.25f, 1f), 1e-6f)
        assertEquals(0.5f, mixBlendAt(0.25f, mixWindowAt(0.25f, 0.5f)), 1e-6f)
        assertTrue(mixBlendAt(0.25f, 0.1f) < 0f)
        assertEquals(0.3f, mixBlendAt(0f, 0.3f), 1e-6f)
    }

    @Test
    fun songTwosEntryIsExactAndClamped() {
        val exact = plan.with(MixItPair(inCueSeconds = 21.873))
        assertEquals(21.873, exact.incomingCueTime, 1e-9)
        val late = plan.with(MixItPair(inCueSeconds = 1_000.0), into = unknown)
        assertTrue(late.incomingCueTime + late.fadeSeconds * late.incomingPlaybackRate <= 200.0)
    }

    @Test
    fun theLengthIsMilliseconds() {
        val long = plan.with(MixItPair(lengthMs = 12_450L))
        assertEquals(12.45, long.fadeSeconds, 1e-9)
        // A length alone keeps Automix's ending point.
        assertEquals(plan.transitionEnd, long.transitionEnd, 1e-9)
    }

    @Test
    fun aLongLengthFitsTheSongs() {
        val huge = plan.with(MixItPair(outStartSeconds = 20.5, lengthMs = MIX_IT_MAX_LENGTH_MS), now = 10.0)
        assertTrue(huge.fadeSeconds > 100.0)
        assertTrue(huge.transitionEnd <= 200.0)
        assertTrue(huge.incomingCueTime + huge.fadeSeconds * huge.incomingPlaybackRate <= 200.0)
    }

    @Test
    fun anUnknownSongLengthDoesNotSqueezeTheMix() {
        val moved = plan.withMixItPair(MixItPair(inCueSeconds = 30.0, lengthMs = 16_000L), song1, song2, 200.0, 0.0, 30.0)
        assertEquals(16.0, moved.fadeSeconds, 1e-9)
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
            """"c\u001fd":{"outStartSeconds":12.5,"lengthMs":99999999}}"""
        val read = MixItPairs.decode(raw)
        assertEquals(setOf(MixItPairs.key("c", "d")), read.keys)
        assertEquals(MIX_IT_MAX_LENGTH_MS, read.getValue(MixItPairs.key("c", "d")).lengthMs)
    }
}
