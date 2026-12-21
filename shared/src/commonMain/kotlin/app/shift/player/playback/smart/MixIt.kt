/*
 * Shift: Mix it, the listener's own shape for every Automix transition.
 *
 * Adapted from the Mix It transition editor in Mochy Music by @realidkroo
 * (https://github.com/realidkroo/Mochy-Music, GPL-3.0): the four fade points
 * inside the transition window and their equal-power curves
 * (mixit/MixItEngine.kt, crossmix/CrossmixStyles.kt), the presets
 * (mixit/MixItModels.kt) and the automatic bass-swap point
 * (ui/mixit/MixItWaveformDeck.kt). See NOTICE.
 *
 * This program is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by the Free
 * Software Foundation, either version 3 of the License, or (at your option)
 * any later version.
 */

package app.shift.player.playback.smart

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What happens to Song 1, the one leaving. */
@Serializable
enum class MixItOutEffect { FADE, ECHO, LOW_PASS }

/** What happens to Song 2, the one arriving. */
@Serializable
enum class MixItInEffect { FADE, HIGH_PASS }

/**
 * The listener's transition: where inside the blend each song's fader moves,
 * as fractions 0..1 of it, what effect each side gets, and where the bass
 * changes hands.
 *
 * Always read through [sanitized]: a stored value may come from an older
 * version, another device's backup or a damaged file.
 */
@Serializable
data class MixItShape(
    /** Where Song 1 starts fading down. */
    val outFadeStart: Float = DEFAULT_OUT_START,
    /** Where Song 1 reaches silence. */
    val outFadeEnd: Float = DEFAULT_OUT_END,
    /** Where Song 2 starts fading up. */
    val inFadeStart: Float = DEFAULT_IN_START,
    /** Where Song 2 reaches full volume. */
    val inFadeEnd: Float = DEFAULT_IN_END,
    val outEffect: MixItOutEffect = MixItOutEffect.FADE,
    val inEffect: MixItInEffect = MixItInEffect.FADE,
    val bassSwap: Boolean = true,
    /** Where the bass changes hands; null follows the fades ([autoSwapAt]). */
    val swapAt: Float? = null,
    /** The preset this shape still matches, or null once it has been edited. */
    val preset: MixItPreset? = null,
) {
    /** Every value finite and in range, each fade's end at least [MIN_GAP] after its start. */
    fun sanitized(): MixItShape {
        val outStart = fit(outFadeStart, 0f, 1f - MIN_GAP, DEFAULT_OUT_START)
        val outEnd = fit(outFadeEnd, outStart + MIN_GAP, 1f, DEFAULT_OUT_END)
        val inStart = fit(inFadeStart, 0f, 1f - MIN_GAP, DEFAULT_IN_START)
        val inEnd = fit(inFadeEnd, inStart + MIN_GAP, 1f, DEFAULT_IN_END)
        return copy(
            outFadeStart = outStart,
            outFadeEnd = outEnd,
            inFadeStart = inStart,
            inFadeEnd = inEnd,
            swapAt = swapAt?.let { fit(it, SWAP_MIN, SWAP_MAX, DEFAULT_SWAP) },
        )
    }

    /** The bass-swap point in force: the listener's, or the one the fades imply. */
    val effectiveSwapAt: Float
        get() = swapAt?.let { fit(it, SWAP_MIN, SWAP_MAX, DEFAULT_SWAP) }
            ?: autoSwapAt(outFadeStart, outFadeEnd, inFadeStart, inFadeEnd)

    companion object {
        /** The smallest distance between a fade's start and end, as in Mochy's handles. */
        const val MIN_GAP = 0.06f
        const val SWAP_MIN = 0.15f
        const val SWAP_MAX = 0.9f
        private const val DEFAULT_OUT_START = 0.12f
        private const val DEFAULT_OUT_END = 0.92f
        private const val DEFAULT_IN_START = 0.08f
        private const val DEFAULT_IN_END = 0.85f
        private const val DEFAULT_SWAP = 0.5f
    }
}

/**
 * Where the bass changes hands when the listener has not said: halfway
 * between the middles of the two fades.
 */
fun autoSwapAt(outStart: Float, outEnd: Float, inStart: Float, inEnd: Float): Float {
    val outMid = (outStart + outEnd) * 0.5f
    val inMid = (inStart + inEnd) * 0.5f
    val mid = (outMid + inMid) * 0.5f
    return if (mid.isFinite()) mid.coerceIn(MixItShape.SWAP_MIN, MixItShape.SWAP_MAX) else 0.5f
}

/** One-tap starting points; the values come from Mochy Music's Mix It presets. */
@Serializable
enum class MixItPreset(
    private val outFadeStart: Float,
    private val outFadeEnd: Float,
    private val inFadeStart: Float,
    private val inFadeEnd: Float,
    private val outEffect: MixItOutEffect,
    private val inEffect: MixItInEffect,
    private val bassSwap: Boolean,
    private val swapAt: Float,
) {
    SMOOTH_BLEND(0.20f, 0.95f, 0.05f, 0.80f, MixItOutEffect.FADE, MixItInEffect.FADE, true, 0.50f),
    CLUB_BASS_SWAP(0.52f, 0.98f, 0.02f, 0.48f, MixItOutEffect.FADE, MixItInEffect.HIGH_PASS, true, 0.50f),
    ECHO_DROP(0.55f, 0.82f, 0.72f, 0.92f, MixItOutEffect.ECHO, MixItInEffect.FADE, false, 0.78f),
    FILTER_RIDE(0.35f, 0.98f, 0.05f, 0.65f, MixItOutEffect.LOW_PASS, MixItInEffect.HIGH_PASS, true, 0.50f),
    ;

    /** This preset as a shape. */
    fun shape(): MixItShape = MixItShape(
        outFadeStart = outFadeStart,
        outFadeEnd = outFadeEnd,
        inFadeStart = inFadeStart,
        inFadeEnd = inFadeEnd,
        outEffect = outEffect,
        inEffect = inEffect,
        bassSwap = bassSwap,
        swapAt = swapAt,
        preset = this,
    ).sanitized()
}

/** The two faders of a Mix it blend, at [progress] 0..1 through it. */
object MixItCurves {
    /** Song 1: full until its fade starts, an equal-power fall to silence by its end. */
    fun outGain(shape: MixItShape, progress: Float): Float =
        cos(ramp(progress, shape.outFadeStart, shape.outFadeEnd) * HALF_PI)

    /** Song 2: silent until its fade starts, an equal-power rise to full by its end. */
    fun inGain(shape: MixItShape, progress: Float): Float {
        val p = if (progress.isFinite()) progress else 0f
        if (p < shape.inFadeStart) return 0f
        return sin(ramp(p, shape.inFadeStart, shape.inFadeEnd) * HALF_PI)
    }

    private const val HALF_PI = (PI / 2).toFloat()

    private fun ramp(x: Float, a: Float, b: Float): Float {
        val p = if (x.isFinite()) x else 0f
        return if (b <= a) (if (p >= b) 1f else 0f) else ((p - a) / (b - a)).coerceIn(0f, 1f)
    }
}

/** How a [MixItShape] is kept in settings: one JSON string, read back forgivingly. */
object MixItCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = false
    }

    fun encode(shape: MixItShape): String = json.encodeToString(MixItShape.serializer(), shape.sanitized())

    /** Null, blank or damaged text gives the default shape; never throws. */
    fun decode(raw: String?): MixItShape {
        if (raw.isNullOrBlank()) return MixItShape()
        return runCatching { json.decodeFromString(MixItShape.serializer(), raw) }
            .getOrDefault(MixItShape())
            .sanitized()
    }
}

/**
 * The planner's plan, reshaped by the listener's Mix it.
 *
 * Automix keeps the timing: where the blend starts and ends, where Song 2 is
 * cued, its speed and phase lock. Mix it decides the gesture. Effects ride
 * the beat (echo, filters, bass swap), so they are dropped when the pair has no grid, and
 * an echo is dropped when Song 1's file ends before its tail would, because
 * the repeats are made from Song 1's own audio. Blocked plans and album
 * play-through (gapless) are left as they are.
 */
fun TransitionPlan.withMixIt(shape: MixItShape, outgoingDurationSeconds: Double): TransitionPlan {
    if (blocked || transitionStyle == TransitionStyle.GAPLESS) return this
    val s = shape.sanitized()
    val grid = beatSeconds > 0.0
    // Filters, like echo and bass swap, ride the beat; without a grid Mix it fades only.
    val filtered = grid && (s.outEffect == MixItOutEffect.LOW_PASS || s.inEffect == MixItInEffect.HIGH_PASS)
    val style = when {
        filtered -> TransitionStyle.DJ_FILTER
        transitionStyle == TransitionStyle.DJ_BLEND -> TransitionStyle.DJ_BLEND
        else -> TransitionStyle.EQUAL_POWER
    }
    val echo = if (s.outEffect == MixItOutEffect.ECHO && grid) {
        val repeat = if (echoSeconds > 0.0) echoSeconds else beatSeconds
        val room = outgoingDurationSeconds - transitionEnd
        if (room.isFinite() && room >= echoTailSeconds(repeat)) repeat else 0.0
    } else {
        0.0
    }
    return copy(
        transitionStyle = style,
        filterVariant = if (filtered) FilterTransitionVariant.SWEEP else filterVariant,
        filterSweep = if (filtered) FILTER_SWEEP else 0.0,
        bassSwap = s.bassSwap && grid && style == TransitionStyle.DJ_BLEND,
        bassSwapFraction = s.effectiveSwapAt.toDouble(),
        echoSeconds = echo,
    )
}

private fun fit(value: Float, min: Float, max: Float, fallback: Float): Float {
    val hi = if (max < min) min else max
    return (if (value.isFinite()) value else fallback).coerceIn(min, hi)
}

/** One of the four fade points an editor lets the listener drag. */
enum class MixItHandle { OUT_START, OUT_END, IN_START, IN_END }

/** [handle] moved to [fraction] of the blend, kept [MixItShape.MIN_GAP] from its partner; no longer a preset. */
fun MixItShape.withHandle(handle: MixItHandle, fraction: Float): MixItShape {
    val gap = MixItShape.MIN_GAP
    val f = if (fraction.isFinite()) fraction else 0f
    val moved = when (handle) {
        MixItHandle.OUT_START -> copy(outFadeStart = f.coerceIn(0f, (outFadeEnd - gap).coerceAtLeast(0f)))
        MixItHandle.OUT_END -> copy(outFadeEnd = f.coerceIn((outFadeStart + gap).coerceAtMost(1f), 1f))
        MixItHandle.IN_START -> copy(inFadeStart = f.coerceIn(0f, (inFadeEnd - gap).coerceAtLeast(0f)))
        MixItHandle.IN_END -> copy(inFadeEnd = f.coerceIn((inFadeStart + gap).coerceAtMost(1f), 1f))
    }
    return moved.copy(preset = null)
}
