package app.shift.player.playback.audio.bitperfect.usb

import dev.usbdac.BitPerfectBlocker
import dev.usbdac.BitPerfectState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BitPerfectVerifierTest {

    @Test
    fun payloadUnverifiedWaitsDuringStartupAndSilence() {
        val verifier = BitPerfectVerifier(payloadGraceNs = 2_000_000_000L)
        val pending = BitPerfectState.NotVerified(BitPerfectBlocker.PAYLOAD_UNVERIFIED, "checking")

        val t0 = verifier.evaluate(pending, playedFrames = 0L, nowNs = 0L)
        assertFalse(t0.verified)
        assertNull(t0.blocker)

        // Still at 0 frames (silence): no blocker raised even past grace.
        val t5 = verifier.evaluate(pending, playedFrames = 0L, nowNs = 5_000_000_000L)
        assertFalse(t5.verified)
        assertNull(t5.blocker)

        // Advances briefly within grace: still verifying.
        val t6 = verifier.evaluate(pending, playedFrames = 1_000L, nowNs = 6_000_000_000L)
        assertFalse(t6.verified)
        assertNull(t6.blocker)

        // Continuously advancing and unverified for >= 2 s: blocker raised.
        val t8 = verifier.evaluate(pending, playedFrames = 96_000L, nowNs = 8_000_000_000L)
        assertFalse(t8.verified)
        assertEquals(BitPerfectVerifier.BLOCKER_PAYLOAD_UNVERIFIED, t8.blocker)
    }

    @Test
    fun verifiedLightDoesNotFlickerOnQuietPassage() {
        val verifier = BitPerfectVerifier(payloadGraceNs = 2_000_000_000L)
        val ok = verifier.evaluate(BitPerfectState.Verified, playedFrames = 48_000L, nowNs = 1_000_000_000L)
        assertTrue(ok.verified)
        assertNull(ok.blocker)

        val quiet = BitPerfectState.NotVerified(BitPerfectBlocker.PAYLOAD_UNVERIFIED, "silence")
        val held = verifier.evaluate(quiet, playedFrames = 48_000L, nowNs = 10_000_000_000L)
        assertTrue(held.verified)
        assertNull(held.blocker)
    }

    @Test
    fun hardBlockersApplyImmediately() {
        val cases = listOf(
            BitPerfectBlocker.LOST_FRAMES to BitPerfectVerifier.BLOCKER_LOST_FRAMES,
            BitPerfectBlocker.FORMAT_CHANGED to BitPerfectVerifier.BLOCKER_FORMAT_CHANGED,
            BitPerfectBlocker.CLOCK_UNVERIFIED to BitPerfectVerifier.BLOCKER_CLOCK_UNVERIFIED,
            BitPerfectBlocker.SOFTWARE_GAIN to BitPerfectVerifier.BLOCKER_SOFTWARE_GAIN,
            BitPerfectBlocker.UNSYNCHRONIZED_ASYNC to BitPerfectVerifier.BLOCKER_UNSYNCHRONIZED,
            BitPerfectBlocker.FEEDBACK_UNLOCKED to BitPerfectVerifier.BLOCKER_FEEDBACK_UNLOCKED,
            BitPerfectBlocker.UNKNOWN to BitPerfectVerifier.BLOCKER_UNKNOWN,
        )
        for ((blocker, expected) in cases) {
            val verifier = BitPerfectVerifier()
            verifier.evaluate(BitPerfectState.Verified, playedFrames = 48_000L, nowNs = 0L)
            val verdict = verifier.evaluate(
                BitPerfectState.NotVerified(blocker, blocker.description),
                playedFrames = 48_000L,
                nowNs = 1_000L,
            )
            assertFalse(blocker.name, verdict.verified)
            assertEquals(blocker.name, expected, verdict.blocker)
        }
    }
}
