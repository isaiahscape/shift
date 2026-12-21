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
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** How the two songs' tempos meet during the mix. */
@Serializable
enum class MixItTempo {
    /** Whatever Automix decides for the pair. */
    AUTO,

    /** Song 2 plays at Song 1's tempo. */
    MATCH_SONG_1,

    /** Song 1 eases to Song 2's tempo before the mix. */
    MATCH_SONG_2,

    /** Neither song changes speed. */
    ORIGINAL,
}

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
    /** When it was last edited (epoch ms), for keeping the most recent pairs. */
    val updatedAt: Long = 0L,
) {
    val isDefault: Boolean
        get() = outStartSeconds == null && inCueSeconds == null && tempo == MixItTempo.AUTO && bars == null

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
    if (p.isDefault) return this

    // Tempo first: Song 2's entry room depends on the rate it plays at.
    // A mode that can't be met (no BPM yet, or too far apart) plays both at their own speed.
    val asked = if (p.tempo == MixItTempo.AUTO) null else mixItRates(p.tempo, outgoing.bpm, incoming.bpm)
    val rates = if (p.tempo == MixItTempo.AUTO) null else asked ?: (1.0 to 1.0)
    val outRate = rates?.first ?: outgoingPlaybackRate
    val inRate = rates?.second ?: incomingPlaybackRate
    val matched = asked != null && (p.tempo == MixItTempo.MATCH_SONG_1 || p.tempo == MixItTempo.MATCH_SONG_2)
    val lockable = matched && beatSeconds > 0.0 &&
        outgoing.beatConfidence >= MIN_BEATMATCH_CONFIDENCE && incoming.beatConfidence >= MIN_BEATMATCH_CONFIDENCE

    // A length not known yet (0) is no limit, rather than a song with no room at all.
    val outDuration = outgoingDuration.takeIf { it > 0.0 && it.isFinite() } ?: Double.MAX_VALUE
    val inDuration = incomingDuration.takeIf { it > 0.0 && it.isFinite() } ?: Double.MAX_VALUE
    val beat = mixItBeatSeconds(beatSeconds, outgoing.bpm)
    var fade = p.bars?.let { it * 4 * beat } ?: fadeSeconds
    val ratio = inRate / outRate.coerceAtLeast(0.01)

    // Where Song 1 starts mixing: the listener's point, snapped to a downbeat; or, for a
    // new length alone, ending where Automix would have ended. Never behind the playhead.
    val wantedStart = when {
        p.outStartSeconds != null ->
            if (outgoing.isUsable) nearest(outgoing.downbeats, p.outStartSeconds) ?: p.outStartSeconds else p.outStartSeconds
        p.bars != null -> transitionEnd - fade
        else -> transitionStart
    }
    val latestStart = (outDuration - END_ROOM_SECONDS - MIN_MIX_SECONDS).coerceAtLeast(0.0)
    val placed = wantedStart.coerceIn(0.0, latestStart)
    // Behind the playhead (a seek past it, say): Automix's own start and length for this play.
    val behind = placed < now
    val start = if (behind) transitionStart.coerceIn(0.0, latestStart) else placed
    if (behind) fade = fadeSeconds

    // Where Song 2 comes in, snapped to its own downbeat.
    val cue = p.inCueSeconds?.let { wanted ->
        val snapped = if (incoming.isUsable) nearest(incoming.downbeats, wanted) ?: wanted else wanted
        snapped.coerceIn(0.0, (inDuration - ENTRY_ROOM_SECONDS - MIN_MIX_SECONDS * ratio).coerceAtLeast(0.0))
    } ?: incomingCueTime

    // Then the length, trimmed to what both songs have left from those points.
    fade = fade
        .coerceAtMost(outDuration - start - END_ROOM_SECONDS)
        .coerceAtMost((inDuration - cue - ENTRY_ROOM_SECONDS) / ratio)
        .coerceAtLeast(MIN_MIX_SECONDS)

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
        transitionBeats = if (beatSeconds > 0.0) (fade / beatSeconds).roundToInt() else transitionBeats,
        incomingCueTime = cue,
        outgoingPlaybackRate = outRate,
        incomingPlaybackRate = inRate,
        phaseLock = if (rates == null) phaseLock else lockable,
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
