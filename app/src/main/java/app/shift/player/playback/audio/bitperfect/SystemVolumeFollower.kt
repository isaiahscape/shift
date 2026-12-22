package app.shift.player.playback.audio.bitperfect

import kotlin.math.abs

/**
 * Follows the phone's media volume for [VolumeScaling.SYSTEM] without a loud surprise.
 *
 * Android keeps that volume per output. Once Direct USB holds the DAC, the phone shows another
 * output's, usually the speaker's, which may be at full. So a DAC starts no louder than
 * [startLevel], the phone being turned down to it, and until things have settled a jump up is
 * taken for Android changing outputs and turned down again. One step at a time is the listener.
 *
 * Pure: levels are 0..1 shares of the phone's range, and the caller reads and sets the phone.
 */
internal class SystemVolumeFollower(startLevel: Float, nowMs: Long) {

    /** The [level] to play at. [lowerPhone]: the phone is to be turned down to it. */
    data class Step(val level: Float, val lowerPhone: Boolean = false, val byListener: Boolean = false)

    private var ceiling = startLevel
    private var settledAtMs = nowMs + SETTLE_MS
    /** Heard at or below [ceiling] since it was set: until then a louder phone is not the listener's. */
    private var met = false
    private var last: Float? = null
    private var expected: Float? = null
    private var asked = 0

    /** An output came or went, so the phone may switch to another one's volume. */
    fun resettle(nowMs: Long) {
        last?.takeIf { it > 0f }?.let { ceiling = it }
        settledAtMs = nowMs + SETTLE_MS
        met = false
        asked = 0
    }

    /** The phone is about to be set to [level] by Shift, so that change is not the listener's. */
    fun expect(level: Float) {
        expected = level
    }

    /** The phone shows [phone], one press of a volume key being [press]. */
    fun follow(phone: Float, press: Float, nowMs: Long): Step {
        val settling = nowMs < settledAtMs
        val before = last
        val louder = phone > ceiling + EPSILON
        val onePress = before != null && phone - before <= press + EPSILON
        if (louder && !(met && (!settling || onePress))) {
            // Asked a few times only: a phone that refuses is played at the ceiling instead.
            val lower = asked < MAX_ASKS
            if (lower) asked++
            last = ceiling
            // Not the listener's until it has been seen to come down, however long that takes.
            met = false
            return Step(ceiling, lowerPhone = lower)
        }
        val own = expected?.let { abs(it - phone) <= EPSILON } == true
        val moved = before != null && abs(before - phone) > EPSILON
        val byListener = met && moved && !own && (!settling || onePress)
        // A muted phone proves nothing about how loud it will come back.
        if (phone > 0f) {
            met = true
            asked = 0
        }
        if (louder) ceiling = phone
        if (moved || own) expected = null
        last = phone
        return Step(phone, byListener = byListener)
    }

    companion object {
        /** How long Android is given to move to another output's volume. */
        const val SETTLE_MS = 3_000L
        private const val MAX_ASKS = 3
        private const val EPSILON = 0.001f

        /** [level] as a step the phone can show, out of [max]; never silent. */
        fun onPhone(level: Float, max: Int): Float =
            DacMemory.mediaIndex(level, max).coerceAtLeast(1).toFloat() / max.coerceAtLeast(1)
    }
}
