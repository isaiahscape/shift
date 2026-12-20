package app.shift.player.playback.audio.bitperfect.usb

/**
 * Pure state machine for the USB DAC IEM hearing-protection fade.
 *
 * Accumulates time only while Direct USB is actively playing, pauses cleanly
 * when paused, resets after [LONG_PAUSE_RESET_MS] or on [reset], and yields
 * immediately if the listener manually turns volume up during a fade.
 */
internal class UsbHearingGuard(
    private val step: Float = STEP,
    private val stepIntervalMs: Long = STEP_INTERVAL_MS,
    private val longPauseResetMs: Long = LONG_PAUSE_RESET_MS,
) {
    private var lastTickMs: Long? = null
    private var activeListeningMs: Long = 0L
    private var pausedSinceMs: Long? = null
    private var lastFadeStepMs: Long? = null
    private var lastAppliedLevel: Float? = null
    private var overriddenForSession: Boolean = false

    val isFading: Boolean get() = lastFadeStepMs != null && !overriddenForSession
    val listeningMs: Long get() = activeListeningMs

    fun reset() {
        lastTickMs = null
        activeListeningMs = 0L
        pausedSinceMs = null
        lastFadeStepMs = null
        lastAppliedLevel = null
        overriddenForSession = false
    }

    /** Notifies the guard of an explicit listener volume change (never guard-driven fades). */
    fun onManualVolumeChange(newLevel: Float) {
        val applied = lastAppliedLevel ?: return
        if (lastFadeStepMs != null && newLevel > applied + OVERRIDE_EPSILON) {
            overriddenForSession = true
        }
    }

    /**
     * Advances the timer to [nowMs] and returns a lower target volume in `0f..1f`
     * when a fade step is due, or `null` when no change should be made.
     */
    fun onTick(
        nowMs: Long,
        directUsbActive: Boolean,
        playing: Boolean,
        currentLevel: Float?,
        enabled: Boolean,
        triggerMinutes: Int,
        floor: Float,
    ): Float? {
        if (!directUsbActive || !enabled || currentLevel == null) {
            reset()
            return null
        }

        val previous = lastTickMs
        lastTickMs = nowMs
        val delta = if (previous != null && nowMs > previous) nowMs - previous else 0L

        if (!playing) {
            val pausedAt = pausedSinceMs ?: nowMs.also { pausedSinceMs = it }
            if (nowMs - pausedAt >= longPauseResetMs) {
                activeListeningMs = 0L
                lastFadeStepMs = null
                lastAppliedLevel = null
                overriddenForSession = false
                pausedSinceMs = nowMs
            }
            return null
        }

        pausedSinceMs = null
        activeListeningMs += delta

        if (overriddenForSession) return null

        val triggerMs = triggerMinutes.coerceIn(MIN_TRIGGER_MINUTES, MAX_TRIGGER_MINUTES) * 60_000L
        if (activeListeningMs < triggerMs) return null

        val safeFloor = floor.coerceIn(MIN_FADE_FLOOR, MAX_FADE_FLOOR)
        if (currentLevel <= safeFloor + EPSILON) return null

        val lastStep = lastFadeStepMs
        if (lastStep != null && nowMs - lastStep < stepIntervalMs) return null

        val next = maxOf(safeFloor, currentLevel - step)
        if (next >= currentLevel - EPSILON) return null

        lastFadeStepMs = nowMs
        lastAppliedLevel = next
        return next
    }

    companion object {
        const val DEFAULT_STARTUP_CAP = 0.30f
        const val MIN_STARTUP_CAP = 0.10f
        const val MAX_STARTUP_CAP = 0.80f

        val TRIGGER_MINUTES_CHOICES = listOf(15, 20, 25, 30, 45, 60)
        const val DEFAULT_TRIGGER_MINUTES = 30
        const val MIN_TRIGGER_MINUTES = 1
        const val MAX_TRIGGER_MINUTES = 180

        const val DEFAULT_FADE_FLOOR = 0.20f
        const val MIN_FADE_FLOOR = 0.10f
        const val MAX_FADE_FLOOR = 0.50f

        const val STEP = 0.01f
        const val STEP_INTERVAL_MS = 20_000L
        const val LONG_PAUSE_RESET_MS = 5 * 60_000L
        private const val OVERRIDE_EPSILON = 0.015f
        private const val EPSILON = 0.0005f
    }
}
