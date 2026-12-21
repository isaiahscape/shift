/*
 * Shift: Mix it per song pair — where Song 1 starts mixing, where Song 2
 * comes in, and the tempo the two meet at.
 *
 * The idea of remembering a hand-made transition for one pair of songs, with
 * its own start points and beat-matching mode, is adapted from the Mix It
 * editor in Mochy Music by @realidkroo
 * (https://github.com/realidkroo/Mochy-Music, GPL-3.0;
 * db/entities/PlaylistTransition.kt, mixit/MixItModels.kt). See NOTICE.
 *
 * This program is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by the Free
 * Software Foundation, either version 3 of the License, or (at your option)
 * any later version.
 */

package app.shift.player.playback.smart

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** How the two songs' tempos meet during the mix. */
@Serializable
enum class MixItTempo {
    /** Not chosen: under Mix it, the same as [BLEND]. */
    AUTO,

    /** Song 2 plays at Song 1's tempo. */
    MATCH_SONG_1,

    /** Song 1 eases to Song 2's tempo before the mix. */
    MATCH_SONG_2,

    /** Neither song changes speed. */
    ORIGINAL,

    /**
     * Song 2 comes in at Song 1's tempo and both glide to Song 2's own by the end of the
     * mix, on the same beat throughout, whatever the gap (halved or doubled first).
     */
    BLEND,
}

/** A third of the spectrum, as a DJ mixer's kill switches split it. */
@Serializable
enum class MixItBand { LOWS, MIDS, HIGHS }

/**
 * The listener's choices for one "Song 1 into Song 2" mix. Null start points
 * leave the placement to Automix.
 */
@Serializable
data class MixItPair(
    /** Where Song 1 starts mixing, in seconds on its own timeline. */
    val outStartSeconds: Double? = null,
    /** Where Song 2 comes in, in seconds on its own timeline. */
    val inCueSeconds: Double? = null,
    val tempo: MixItTempo = MixItTempo.AUTO,
    /** How long the mix runs, in bars of Song 1; null = Automix decides. */
    val bars: Int? = null,
    /** Song 1's bands that drop out at the bass swap. */
    val outMuted: Set<MixItBand> = emptySet(),
    /** Song 2's bands that stay out until the bass swap. */
    val inMuted: Set<MixItBand> = emptySet(),
    /** When it was last edited (epoch ms), for keeping the most recent pairs. */
    val updatedAt: Long = 0L,
) {
    val isDefault: Boolean
        get() = outStartSeconds == null && inCueSeconds == null && tempo == MixItTempo.AUTO && bars == null &&
            outMuted.isEmpty() && inMuted.isEmpty()

    /** The tempo mode in force: unchosen is Blend. */
    val effectiveTempo: MixItTempo get() = if (tempo == MixItTempo.AUTO) MixItTempo.BLEND else tempo

    /** Start points finite and not negative; anything else reads as "Automix decides". */
    fun sanitized(): MixItPair = copy(
        outStartSeconds = outStartSeconds?.takeIf { it.isFinite() && it >= 0.0 },
        inCueSeconds = inCueSeconds?.takeIf { it.isFinite() && it >= 0.0 },
        bars = bars?.takeIf { it > 0 }?.coerceAtMost(MIX_IT_MAX_BARS),
    )
}

/** The longest mix the editor offers, in bars; the songs' own lengths may allow less. */
const val MIX_IT_MAX_BARS = 128

/** The pairs as kept in settings: one JSON object keyed by [key], at most [MAX_PAIRS] of them. */
object MixItPairs {
    /** How many pairs are kept; the least recently edited go first. */
    const val MAX_PAIRS = 200

    private const val SEPARATOR = "\u001F"

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = false
    }
    private val serializer = MapSerializer(String.serializer(), MixItPair.serializer())

    /** The key for [fromId] playing into [toId]. */
    fun key(fromId: String, toId: String): String = fromId + SEPARATOR + toId

    /** Only the most recent [MAX_PAIRS] non-default pairs, sanitized. */
    fun trimmed(pairs: Map<String, MixItPair>): Map<String, MixItPair> =
        pairs.asSequence()
            .map { (key, pair) -> key to pair.sanitized() }
            .filter { (key, pair) -> SEPARATOR in key && !pair.isDefault }
            .sortedByDescending { (_, pair) -> pair.updatedAt }
            .take(MAX_PAIRS)
            .toMap()

    fun encode(pairs: Map<String, MixItPair>): String = json.encodeToString(serializer, trimmed(pairs))

    /** Null, blank or damaged text gives no pairs; never throws. */
    fun decode(raw: String?): Map<String, MixItPair> {
        if (raw.isNullOrBlank()) return emptyMap()
        val read = runCatching { json.decodeFromString(serializer, raw) }.getOrNull() ?: return emptyMap()
        return trimmed(read)
    }
}

/** Song 1 may be eased by at most this much either way: the phase-lock nudges stack on top of it. */
const val MIX_IT_MAX_OUTGOING_RATE = 1.12
const val MIX_IT_MIN_OUTGOING_RATE = 0.9

/** Room left after a start point so the mix still ends before Song 1 does. */
private const val END_ROOM_SECONDS = 0.5

/** Room left after Song 2's entry so the mix still ends inside it. */
private const val ENTRY_ROOM_SECONDS = 1.0

/** The shortest mix a length can be squeezed to by the songs' ends. */
private const val MIN_MIX_SECONDS = 1.0

/** A bar's beat when Song 1's tempo is not known yet: 120 BPM. */
private const val UNKNOWN_BEAT_SECONDS = 0.5

/** The mix length, in whole bars of [beatSeconds], that runs from [start] to [end]: 1 to [MIX_IT_MAX_BARS]. */
fun mixItBarsBetween(start: Double, end: Double, beatSeconds: Double): Int {
    val bar = 4 * (if (beatSeconds.isFinite() && beatSeconds > 0.0) beatSeconds else UNKNOWN_BEAT_SECONDS)
    val span = end - start
    if (!span.isFinite()) return 1
    return (span / bar).roundToInt().coerceIn(1, MIX_IT_MAX_BARS)
}

/** One step of an editor's Earlier / Later: a bar at [bpm], or two seconds while the tempo is unknown. */
fun mixItStepSeconds(bpm: Double): Double = if (bpm.isFinite() && bpm > 0.0) 4 * 60.0 / bpm else 2.0

/** Seconds per beat of Song 1: the plan's grid, else its BPM, else 120 BPM. */
fun mixItBeatSeconds(planBeatSeconds: Double, outgoingBpm: Double): Double = when {
    planBeatSeconds > 0.0 -> planBeatSeconds
    outgoingBpm > 0.0 -> 60.0 / outgoingBpm
    else -> UNKNOWN_BEAT_SECONDS
}

/**
 * The rates a tempo mode asks for, or null when it cannot be met: a BPM is not
 * known yet, or the stretch would leave the engine's clean window.
 * First is Song 1's rate, second Song 2's.
 */
fun mixItRates(tempo: MixItTempo, outgoingBpm: Double, incomingBpm: Double): Pair<Double, Double>? {
    return when (tempo) {
        MixItTempo.AUTO -> null
        // Song 2 starts on Song 1's tempo, whatever the gap once it is halved or doubled.
        MixItTempo.BLEND -> {
            val rate = incomingRateBetween(outgoingBpm, incomingBpm)
            if (rate.isFinite() && rate > 0.0) 1.0 to rate else null
        }
        MixItTempo.ORIGINAL -> 1.0 to 1.0
        MixItTempo.MATCH_SONG_1 -> {
            val rate = incomingRateBetween(outgoingBpm, incomingBpm)
            if (rate.isFinite() && rate in MIN_INCOMING_RATE..MAX_INCOMING_RATE) 1.0 to rate else null
        }
        MixItTempo.MATCH_SONG_2 -> {
            if (outgoingBpm <= 0 || incomingBpm <= 0) return null
            val rate = alignTempoOctave(outgoingBpm, incomingBpm) / outgoingBpm
            if (rate.isFinite() && rate in MIX_IT_MIN_OUTGOING_RATE..MIX_IT_MAX_OUTGOING_RATE) rate to 1.0 else null
        }
    }
}

/**
 * Blend's glide: the speed factor both songs end on, from Song 1's tempo to Song 2's
 * (folded into the same octave), or null when a BPM is not known.
 */
fun mixItGlide(outgoingBpm: Double, incomingBpm: Double): Double? {
    if (outgoingBpm <= 0 || incomingBpm <= 0) return null
    val target = alignTempoOctave(outgoingBpm, incomingBpm) / outgoingBpm
    return target.takeIf { it.isFinite() && it > 0.0 }
}

/**
 * How far along a Blend glide the speed is at [progress] 0..1 through the mix: geometric,
 * so the tempo moves by the same proportion each beat. 1 at the start, [glideTo] at the end.
 */
fun glideFactor(glideTo: Double, progress: Float): Double {
    if (!glideTo.isFinite() || glideTo <= 0.0) return 1.0
    val p = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    return glideTo.pow(p.toDouble())
}

/**
 * The level, 0..1, of one band of one song at [progress] 0..1 through the mix: 1 when it is
 * not muted. Song 1's muted bands drop out at [swapAt]; Song 2's stay out until it and then
 * come in. Over [ramp] (a fraction of the mix, half a beat in practice) so nothing clicks.
 */
fun mixItBandGain(muted: Set<MixItBand>, band: MixItBand, progress: Float, swapAt: Float, ramp: Float, outgoing: Boolean): Float {
    if (band !in muted) return 1f
    val width = if (ramp.isFinite() && ramp > 0f) ramp else 0.03f
    val p = if (progress.isFinite()) progress else 0f
    val past = ((p - (swapAt - width / 2f)) / width).coerceIn(0f, 1f)
    return if (outgoing) 1f - past else past
}

/**
 * The planner's plan with the listener's start points and tempo for this pair.
 *
 * Blocked plans and album play-through (gapless) are left alone, and so is a
 * default pair. A start point snaps to Song 1's nearest downbeat once its beat
 * is known, and is ignored for this play when the playhead is already past it
 * (after a seek, say). Song 2's entry snaps to its own downbeat. A tempo mode
 * that cannot be met — no BPM yet, or too far apart for a clean stretch —
 * plays both songs at their own speed.
 */
fun TransitionPlan.withMixItPair(
    pair: MixItPair,
    outgoing: TrackAnalysis,
    incoming: TrackAnalysis,
    outgoingDuration: Double,
    incomingDuration: Double,
    now: Double,
): TransitionPlan {
    if (blocked || transitionStyle == TransitionStyle.GAPLESS) return this
    val p = pair.sanitized()
    val tempo = p.effectiveTempo

    // Tempo first: Song 2's entry room depends on the rate it plays at.
    // Blend with a BPM missing keeps Automix's own tempo plan: there is nothing to glide on yet.
    val glide = if (tempo == MixItTempo.BLEND) mixItGlide(outgoing.bpm, incoming.bpm) else null
    // A match mode that can't be met (no BPM yet, or too far apart) plays both at their own speed.
    val asked = if (tempo == MixItTempo.BLEND && glide == null) null else mixItRates(tempo, outgoing.bpm, incoming.bpm)
    val rates = if (tempo == MixItTempo.BLEND) asked else asked ?: (1.0 to 1.0)
    val outRate = rates?.first ?: outgoingPlaybackRate
    val inRate = rates?.second ?: incomingPlaybackRate
    val matched = asked != null && tempo != MixItTempo.ORIGINAL
    val lockable = matched && beatSeconds > 0.0 &&
        outgoing.beatConfidence >= MIN_BEATMATCH_CONFIDENCE && incoming.beatConfidence >= MIN_BEATMATCH_CONFIDENCE

    // A length not known yet (0) is no limit, rather than a song with no room at all.
    val outDuration = outgoingDuration.takeIf { it > 0.0 && it.isFinite() } ?: Double.MAX_VALUE
    val inDuration = incomingDuration.takeIf { it > 0.0 && it.isFinite() } ?: Double.MAX_VALUE
    val beat = mixItBeatSeconds(beatSeconds, outgoing.bpm)
    var fade = p.bars?.let { it * 4 * beat } ?: fadeSeconds
    val ratio = inRate / outRate.coerceAtLeast(0.01)

    // Only what the listener moved is moved: an untouched mix keeps Automix's placement,
    // and only a new tempo can still need Song 2's room checked.
    val moved = p.outStartSeconds != null || p.inCueSeconds != null || p.bars != null
    var start = transitionStart
    var cue = incomingCueTime
    if (moved) {
        // Where Song 1 starts mixing: the listener's point, snapped to a downbeat; or, for a
        // new length alone, ending where Automix would have ended. Never behind the playhead.
        val wantedStart = when {
            p.outStartSeconds != null ->
                if (outgoing.isUsable) nearest(outgoing.downbeats, p.outStartSeconds) ?: p.outStartSeconds else p.outStartSeconds
            p.bars != null -> transitionEnd - fade
            else -> transitionStart
        }
        val latestStart = (outDuration - END_ROOM_SECONDS - MIN_MIX_SECONDS).coerceAtLeast(0.0)
        val spot = wantedStart.coerceIn(0.0, latestStart)
        // Behind the playhead (a seek past it, say): Automix's own start and length for this play.
        val behind = spot < now
        start = if (behind) transitionStart.coerceIn(0.0, latestStart) else spot
        if (behind) fade = fadeSeconds

        // Where Song 2 comes in, snapped to its own downbeat.
        cue = p.inCueSeconds?.let { wanted ->
            val snapped = if (incoming.isUsable) nearest(incoming.downbeats, wanted) ?: wanted else wanted
            snapped.coerceIn(0.0, (inDuration - ENTRY_ROOM_SECONDS - MIN_MIX_SECONDS * ratio).coerceAtLeast(0.0))
        } ?: incomingCueTime

        // Then the length, trimmed to what both songs have left from those points.
        fade = fade
            .coerceAtMost(outDuration - start - END_ROOM_SECONDS)
            .coerceAtMost((inDuration - cue - ENTRY_ROOM_SECONDS) / ratio)
            .coerceAtLeast(MIN_MIX_SECONDS)
    } else if (rates != null) {
        fade = fade.coerceAtMost((inDuration - cue - ENTRY_ROOM_SECONDS) / ratio).coerceAtLeast(MIN_MIX_SECONDS)
    }

    val style = when {
        rates == null -> transitionStyle
        // Matched by the listener where Automix had kept them apart: a blend can hold the beats now.
        lockable && transitionStyle == TransitionStyle.DJ_FILTER -> TransitionStyle.DJ_BLEND
        else -> transitionStyle
    }
    return copy(
        transitionStart = start,
        transitionEnd = start + fade,
        fadeSeconds = fade,
        transitionBeats = if (fade != fadeSeconds && beatSeconds > 0.0) (fade / beatSeconds).roundToInt() else transitionBeats,
        incomingCueTime = cue,
        outgoingPlaybackRate = outRate,
        incomingPlaybackRate = inRate,
        phaseLock = if (rates == null) phaseLock else lockable,
        glideTo = glide ?: 1.0,
        outMuted = p.outMuted,
        inMuted = p.inMuted,
        transitionStyle = style,
        filterSweep = if (style == TransitionStyle.DJ_BLEND && transitionStyle == TransitionStyle.DJ_FILTER) 0.0 else filterSweep,
    )
}

/** The time in [sorted] nearest to [at], or null when there are none. */
private fun nearest(sorted: List<Double>, at: Double): Double? {
    if (sorted.isEmpty()) return null
    var lo = 0
    var hi = sorted.size - 1
    while (lo < hi) {
        val mid = (lo + hi) / 2
        if (sorted[mid] < at) lo = mid + 1 else hi = mid
    }
    val after = sorted[lo]
    val before = if (lo > 0) sorted[lo - 1] else after
    return if (abs(before - at) <= abs(after - at)) before else after
}
