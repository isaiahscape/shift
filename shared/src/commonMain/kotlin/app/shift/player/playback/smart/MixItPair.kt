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
import kotlin.math.roundToLong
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
    /**
     * Where Song 2 comes in, in seconds on its own timeline. Below 0 the mix starts before
     * Song 2 does: it comes in that far (in its own seconds) into the mix.
     */
    val inCueSeconds: Double? = null,
    val tempo: MixItTempo = MixItTempo.AUTO,
    /**
     * v3's length in bars of Song 1. Only read, to carry an old saved mix over to
     * [lengthMs]; [sanitized] converts it and a save drops it.
     */
    val bars: Int? = null,
    /** How long the mix runs, in milliseconds; null = Automix decides. */
    val lengthMs: Long? = null,
    /** Song 1's bands that drop out at the bass swap. */
    val outMuted: Set<MixItBand> = emptySet(),
    /** Song 2's bands that stay out until the bass swap. */
    val inMuted: Set<MixItBand> = emptySet(),
    /** When it was last edited (epoch ms), for keeping the most recent pairs. */
    val updatedAt: Long = 0L,
) {
    val isDefault: Boolean
        get() = outStartSeconds == null && inCueSeconds == null && tempo == MixItTempo.AUTO &&
            bars == null && lengthMs == null &&
            outMuted.isEmpty() && inMuted.isEmpty()

    /** The tempo mode in force: unchosen is Blend. */
    val effectiveTempo: MixItTempo get() = if (tempo == MixItTempo.AUTO) MixItTempo.BLEND else tempo

    /**
     * Start points finite, Song 1's not negative and Song 2's no further before its start
     * than the longest mix; anything else reads as "Automix decides".
     */
    fun sanitized(): MixItPair = copy(
        outStartSeconds = outStartSeconds?.takeIf { it.isFinite() && it >= 0.0 },
        inCueSeconds = inCueSeconds?.takeIf { it.isFinite() && it >= -MIX_IT_MAX_LENGTH_MS / 1000.0 },
        bars = null,
        // An old length in bars, counted at 120 BPM: a saved pair carries no tempo of its own.
        lengthMs = (lengthMs ?: bars?.takeIf { it > 0 }?.let { (it * 4 * UNKNOWN_BEAT_SECONDS * 1000).roundToLong() })
            ?.coerceIn(MIX_IT_MIN_LENGTH_MS, MIX_IT_MAX_LENGTH_MS),
    )
}

/** The shortest and longest mix the editor offers; the songs' own lengths may allow less. */
const val MIX_IT_MIN_LENGTH_MS = 500L
const val MIX_IT_MAX_LENGTH_MS = 600_000L

/** How far a nudge moves a point: one tap, and each repeat while held. */
const val MIX_IT_NUDGE_MS = 10L
const val MIX_IT_NUDGE_HELD_MS = 100L

/**
 * [seconds] as `m:ss.mmm`, to the nearest millisecond: `3:12.450`. Before a song's start
 * (Song 2 coming in partway into the mix) with a minus sign: `−0:01.250`.
 */
fun formatMixTime(seconds: Double): String {
    val signed = if (seconds.isFinite()) (seconds * 1000).roundToLong().coerceAtLeast(-Long.MAX_VALUE) else 0L
    val ms = abs(signed)
    val minutes = ms / 60_000
    val secs = (ms / 1000) % 60
    val millis = ms % 1000
    return (if (signed < 0L) "\u2212" else "") +
        minutes.toString() + ":" + secs.toString().padStart(2, '0') + "." + millis.toString().padStart(3, '0')
}

/** A length as seconds to the millisecond, `12.450`, for "%1$s s". */
fun formatMixSeconds(seconds: Double): String {
    val ms = if (seconds.isFinite()) (seconds * 1000).roundToLong().coerceAtLeast(0L) else 0L
    return (ms / 1000).toString() + "." + (ms % 1000).toString().padStart(3, '0')
}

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

/** An edited album pair's mix length when the listener set none. */
private const val EDITED_ALBUM_MIX_SECONDS = 8.0

/** The shortest mix a length can be squeezed to by the songs' ends: the editor's own shortest. */
private const val MIN_MIX_SECONDS = MIX_IT_MIN_LENGTH_MS / 1000.0

/** A bar's beat when Song 1's tempo is not known yet: 120 BPM. */
private const val UNKNOWN_BEAT_SECONDS = 0.5

/**
 * The stretch of a song its deck waveform is decoded over: the whole song while the Mix it
 * editor is open (so it can be dragged anywhere and shows real audio all the way), else the
 * mix's own window [from]..[to]. An unknown length keeps the window.
 */
fun mixWaveRange(editorOpen: Boolean, durationSeconds: Double, from: Double, to: Double): Pair<Double, Double> {
    val known = durationSeconds.isFinite() && durationSeconds > 0.0
    if (editorOpen && known) return 0.0 to durationSeconds
    // Kept inside the song, so a whole song already decoded still covers the window.
    return from.coerceAtLeast(0.0) to (if (known) to.coerceAtMost(durationSeconds) else to)
}

/**
 * How far through the blend, 0..1, a point [window] 0..1 across the Mix it window is, when
 * the blend only starts [lead] of the way in (Song 2 coming in partway into the mix);
 * negative before it starts.
 */
fun mixBlendAt(lead: Float, window: Float): Float {
    val l = if (lead.isFinite()) lead.coerceIn(0f, 0.999f) else 0f
    return (window - l) / (1f - l)
}

/** Where a point [blend] 0..1 through the blend sits across the Mix it window: [mixBlendAt]'s inverse. */
fun mixWindowAt(lead: Float, blend: Float): Float {
    val l = if (lead.isFinite()) lead.coerceIn(0f, 0.999f) else 0f
    return l + (1f - l) * blend
}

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
 * Blocked plans are left alone, and so is album play-through (gapless) unless the
 * listener placed this mix themselves. Start points and
 * the length are used exactly as saved, to the millisecond — no snapping to the
 * beat — and a start already behind the playhead (after a seek, say) is left for
 * this play. A tempo mode that cannot be met — no BPM yet, or too far apart for a
 * clean stretch — plays both songs at their own speed.
 */
fun TransitionPlan.withMixItPair(
    pair: MixItPair,
    outgoing: TrackAnalysis,
    incoming: TrackAnalysis,
    outgoingDuration: Double,
    incomingDuration: Double,
    now: Double,
): TransitionPlan {
    if (blocked) return this
    val p = pair.sanitized()
    if (transitionStyle == TransitionStyle.GAPLESS) {
        // Album neighbours play through seamlessly — unless the listener placed this mix
        // themselves, in which case it is a mix: a plain blend ending where the handoff was.
        val edited = p.outStartSeconds != null || p.inCueSeconds != null || p.lengthMs != null
        if (!edited) return this
        val fade = p.lengthMs?.let { it / 1000.0 } ?: EDITED_ALBUM_MIX_SECONDS
        return copy(
            transitionStyle = TransitionStyle.EQUAL_POWER,
            fadeSeconds = fade,
            transitionStart = (transitionEnd - fade).coerceAtLeast(0.0),
            bassSwap = false,
            filterSweep = 0.0,
            echoSeconds = 0.0,
            phaseLock = false,
        ).withMixItPair(p, outgoing, incoming, outgoingDuration, incomingDuration, now)
    }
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
    var fade = p.lengthMs?.let { it / 1000.0 } ?: fadeSeconds
    val ratio = inRate / outRate.coerceAtLeast(0.01)

    // Only what the listener moved is moved: an untouched mix keeps Automix's placement,
    // and only a new tempo can still need Song 2's room checked.
    val moved = p.outStartSeconds != null || p.inCueSeconds != null || p.lengthMs != null
    var start = transitionStart
    var cue = incomingCueTime
    if (moved) {
        // Where Song 1 starts mixing: the listener's point, to the millisecond; or, for a
        // new length alone, ending where Automix would have ended. Never behind the playhead.
        val wantedStart = when {
            // Exactly where the listener put it: no snapping to the beat.
            p.outStartSeconds != null -> p.outStartSeconds
            p.lengthMs != null -> transitionEnd - fade
            else -> transitionStart
        }
        val latestStart = (outDuration - END_ROOM_SECONDS - MIN_MIX_SECONDS).coerceAtLeast(0.0)
        val spot = wantedStart.coerceIn(0.0, latestStart)
        // Behind the playhead (a seek past it, say): Automix's own start and length for this play.
        val behind = spot < now
        start = if (behind) transitionStart.coerceIn(0.0, latestStart) else spot
        if (behind) fade = fadeSeconds

        // Where Song 2 comes in, exactly as placed. Below 0 it comes in partway into the mix.
        cue = p.inCueSeconds?.let { wanted ->
            wanted.coerceIn(-fade * ratio, (inDuration - ENTRY_ROOM_SECONDS - MIN_MIX_SECONDS * ratio).coerceAtLeast(0.0))
        } ?: incomingCueTime

        // Then the length, trimmed to what both songs have left from those points.
        fade = fade
            .coerceAtMost(outDuration - start - END_ROOM_SECONDS)
            .coerceAtMost((inDuration - cue.coerceAtLeast(0.0) - ENTRY_ROOM_SECONDS) / ratio)
            .coerceAtLeast(MIN_MIX_SECONDS)
        // Song 2 always leaves at least the shortest mix of real overlap at the end.
        cue = cue.coerceAtLeast(-(fade - MIN_MIX_SECONDS).coerceAtLeast(0.0) * ratio)
    } else if (rates != null) {
        fade = fade.coerceAtMost((inDuration - cue - ENTRY_ROOM_SECONDS) / ratio).coerceAtLeast(MIN_MIX_SECONDS)
    }

    val style = when {
        rates == null -> transitionStyle
        // Matched by the listener where Automix had kept them apart: a blend can hold the beats now.
        lockable && transitionStyle == TransitionStyle.DJ_FILTER -> TransitionStyle.DJ_BLEND
        else -> transitionStyle
    }
    // Song 2 coming in partway into the mix: Song 1 plays alone, at full volume, for the
    // lead-in, already gliding its tempo; the blend proper starts when Song 2 does, on the
    // same glide curve. The engine sees an ordinary mix from there, with Song 2 at its 0:00.
    val lead = if (cue < 0.0) (-cue / ratio).coerceAtMost((fade - MIN_MIX_SECONDS).coerceAtLeast(0.0)) else 0.0
    val glideAll = glide ?: 1.0
    val atEntry = if (lead > 0.0) glideFactor(glideAll, (lead / fade).toFloat()) else 1.0
    val blend = fade - lead
    return copy(
        transitionStart = start + lead,
        transitionEnd = start + fade,
        fadeSeconds = blend,
        transitionBeats = if (blend != fadeSeconds && beatSeconds > 0.0) (blend / beatSeconds).roundToInt() else transitionBeats,
        incomingCueTime = if (lead > 0.0) 0.0 else cue,
        leadInSeconds = lead,
        outgoingPlaybackRate = outRate * atEntry,
        incomingPlaybackRate = inRate * atEntry,
        phaseLock = if (rates == null) phaseLock else lockable,
        glideTo = glideAll / atEntry,
        outMuted = p.outMuted,
        inMuted = p.inMuted,
        transitionStyle = style,
        filterSweep = if (style == TransitionStyle.DJ_BLEND && transitionStyle == TransitionStyle.DJ_FILTER) 0.0 else filterSweep,
    )
}
