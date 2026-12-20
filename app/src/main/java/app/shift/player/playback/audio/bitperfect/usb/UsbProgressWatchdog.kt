package app.shift.player.playback.audio.bitperfect.usb

/**
 * Tracks Direct USB frame confirmation timeouts while distinguishing an OS scheduler
 * freeze (where `healthCheck()` itself was delayed by >1 s before waking up) from a
 * genuinely hung or unplugged DAC. Re-anchoring on wake-up is capped so a truly dead
 * device still times out cleanly.
 */
internal class UsbProgressWatchdog(
    private val timeoutNs: Long = PROGRESS_TIMEOUT_NS,
    private val schedulerStallGapNs: Long = SCHEDULER_STALL_GAP_NS,
    private val maxConsecutiveStalls: Int = MAX_CONSECUTIVE_STALLS,
) {
    private var lastCheckNs = 0L
    private var progressNs = 0L
    private var consecutiveStalls = 0

    enum class TickResult { OK, STALL_REANCHORED, TIMED_OUT }

    fun reset(nowNs: Long) {
        progressNs = nowNs
        lastCheckNs = nowNs
        consecutiveStalls = 0
    }

    fun onTick(nowNs: Long, playing: Boolean, hasPendingFrames: Boolean, advanced: Boolean): TickResult {
        val gapNs = if (lastCheckNs > 0L) nowNs - lastCheckNs else 0L
        lastCheckNs = nowNs
        if (!playing || !hasPendingFrames) {
            progressNs = nowNs
            consecutiveStalls = 0
            return TickResult.OK
        }
        if (advanced) {
            progressNs = nowNs
            consecutiveStalls = 0
            return TickResult.OK
        }
        if (progressNs == 0L) {
            progressNs = nowNs
            return TickResult.OK
        }
        if (gapNs > schedulerStallGapNs && consecutiveStalls < maxConsecutiveStalls) {
            consecutiveStalls++
            progressNs = nowNs
            return TickResult.STALL_REANCHORED
        }
        return if (nowNs - progressNs >= timeoutNs) TickResult.TIMED_OUT else TickResult.OK
    }

    companion object {
        const val PROGRESS_TIMEOUT_NS = 2_500_000_000L
        const val SCHEDULER_STALL_GAP_NS = 1_000_000_000L
        const val MAX_CONSECUTIVE_STALLS = 2
    }
}
