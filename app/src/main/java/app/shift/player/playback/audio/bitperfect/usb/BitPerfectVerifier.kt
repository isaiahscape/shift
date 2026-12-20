package app.shift.player.playback.audio.bitperfect.usb

import dev.usbdac.BitPerfectBlocker
import dev.usbdac.BitPerfectState

/**
 * Debounces `usbdac`'s [BitPerfectState] for the Direct USB status light.
 *
 * `PAYLOAD_UNVERIFIED` is normal during the first ~1.5 s of a stream and during digital silence,
 * so it is treated as "still verifying" unless it persists for [payloadGraceNs] while
 * `playedFrames` is advancing. All other blockers take effect immediately.
 */
internal class BitPerfectVerifier(
    private val payloadGraceNs: Long = DEFAULT_PAYLOAD_GRACE_NS,
) {
    data class Verdict(val verified: Boolean, val blocker: String?)

    private var payloadUnverifiedSinceNs: Long = 0L
    private var lastPlayedFrames: Long = -1L
    private var lastVerified: Boolean = false

    fun reset() {
        payloadUnverifiedSinceNs = 0L
        lastPlayedFrames = -1L
        lastVerified = false
    }

    fun evaluate(state: BitPerfectState, playedFrames: Long, nowNs: Long): Verdict {
        val advanced = lastPlayedFrames >= 0L && playedFrames > lastPlayedFrames
        lastPlayedFrames = playedFrames
        return when (state) {
            is BitPerfectState.Verified -> {
                payloadUnverifiedSinceNs = 0L
                lastVerified = true
                Verdict(verified = true, blocker = null)
            }
            is BitPerfectState.NotVerified -> {
                val blocker = state.blocker ?: BitPerfectBlocker.UNKNOWN
                if (blocker == BitPerfectBlocker.PAYLOAD_UNVERIFIED) {
                    if (!advanced) {
                        // Digital silence or startup before the bus has moved: keep the previous
                        // light state so quiet passages never flicker.
                        return Verdict(verified = lastVerified, blocker = null)
                    }
                    if (payloadUnverifiedSinceNs == 0L) {
                        payloadUnverifiedSinceNs = nowNs
                    }
                    if (nowNs - payloadUnverifiedSinceNs < payloadGraceNs) {
                        return Verdict(verified = lastVerified, blocker = null)
                    }
                    lastVerified = false
                    Verdict(verified = false, blocker = BLOCKER_PAYLOAD_UNVERIFIED)
                } else {
                    payloadUnverifiedSinceNs = 0L
                    lastVerified = false
                    Verdict(verified = false, blocker = blocker.toWireKey())
                }
            }
            else -> {
                payloadUnverifiedSinceNs = 0L
                lastVerified = false
                Verdict(verified = false, blocker = BLOCKER_UNKNOWN)
            }
        }
    }

    companion object {
        const val DEFAULT_PAYLOAD_GRACE_NS = 2_000_000_000L

        const val BLOCKER_LOST_FRAMES = "lost_frames"
        const val BLOCKER_FORMAT_CHANGED = "format_changed"
        const val BLOCKER_CLOCK_UNVERIFIED = "clock_unverified"
        const val BLOCKER_SOFTWARE_GAIN = "software_gain"
        const val BLOCKER_UNSYNCHRONIZED = "unsynchronized_async"
        const val BLOCKER_FEEDBACK_UNLOCKED = "feedback_unlocked"
        const val BLOCKER_PAYLOAD_UNVERIFIED = "payload_unverified"
        const val BLOCKER_NO_STREAM = "no_stream"
        const val BLOCKER_UNKNOWN = "unknown"

        private fun BitPerfectBlocker.toWireKey(): String = when (this) {
            BitPerfectBlocker.LOST_FRAMES -> BLOCKER_LOST_FRAMES
            BitPerfectBlocker.FORMAT_CHANGED -> BLOCKER_FORMAT_CHANGED
            BitPerfectBlocker.CLOCK_UNVERIFIED -> BLOCKER_CLOCK_UNVERIFIED
            BitPerfectBlocker.SOFTWARE_GAIN -> BLOCKER_SOFTWARE_GAIN
            BitPerfectBlocker.UNSYNCHRONIZED_ASYNC -> BLOCKER_UNSYNCHRONIZED
            BitPerfectBlocker.FEEDBACK_UNLOCKED -> BLOCKER_FEEDBACK_UNLOCKED
            BitPerfectBlocker.PAYLOAD_UNVERIFIED -> BLOCKER_PAYLOAD_UNVERIFIED
            BitPerfectBlocker.NO_STREAM -> BLOCKER_NO_STREAM
            BitPerfectBlocker.UNKNOWN -> BLOCKER_UNKNOWN
        }
    }
}
