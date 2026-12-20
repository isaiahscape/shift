package app.shift.player.playback.audio.bitperfect.usb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbHearingGuardTest {
    @Test
    fun fadesOnlyAfterTriggerMinutesOfActivePlayback() {
        val guard = UsbHearingGuard(step = 0.02f, stepIntervalMs = 20_000L)
        var now = 0L

        assertNull(guard.onTick(now, directUsbActive = true, playing = true, currentLevel = 0.40f, enabled = true, triggerMinutes = 25, floor = 0.20f))
        now += 24 * 60_000L
        assertNull(guard.onTick(now, directUsbActive = true, playing = true, currentLevel = 0.40f, enabled = true, triggerMinutes = 25, floor = 0.20f))

        // 1 minute paused must not push us past the 25-minute trigger.
        now += 60_000L
        assertNull(guard.onTick(now, directUsbActive = true, playing = false, currentLevel = 0.40f, enabled = true, triggerMinutes = 25, floor = 0.20f))
        now += 30_000L
        assertNull(guard.onTick(now, directUsbActive = true, playing = true, currentLevel = 0.40f, enabled = true, triggerMinutes = 25, floor = 0.20f))

        // Another 30s active crosses 25 minutes -> first fade step fires.
        now += 30_000L
        val first = guard.onTick(now, directUsbActive = true, playing = true, currentLevel = 0.40f, enabled = true, triggerMinutes = 25, floor = 0.20f)
        assertEquals(0.38f, first!!, 0.0001f)
        assertTrue(guard.isFading)

        // Too soon for next step.
        now += 10_000L
        assertNull(guard.onTick(now, directUsbActive = true, playing = true, currentLevel = 0.38f, enabled = true, triggerMinutes = 25, floor = 0.20f))

        // After interval elapses, next step fires.
        now += 10_000L
        val second = guard.onTick(now, directUsbActive = true, playing = true, currentLevel = 0.38f, enabled = true, triggerMinutes = 25, floor = 0.20f)
        assertEquals(0.36f, second!!, 0.0001f)
    }

    @Test
    fun clampsAtFloorAndStopsWhenUserRaisesVolume() {
        val guard = UsbHearingGuard(step = 0.05f, stepIntervalMs = 10_000L)
        guard.onTick(0L, directUsbActive = true, playing = true, currentLevel = 0.23f, enabled = true, triggerMinutes = 15, floor = 0.20f)
        val clamped = guard.onTick(15 * 60_000L, directUsbActive = true, playing = true, currentLevel = 0.23f, enabled = true, triggerMinutes = 15, floor = 0.20f)
        assertEquals(0.20f, clamped!!, 0.0001f)
        assertNull(guard.onTick(15 * 60_000L + 20_000L, directUsbActive = true, playing = true, currentLevel = 0.20f, enabled = true, triggerMinutes = 15, floor = 0.20f))

        // Manual raise overrides the fade for the rest of this session.
        guard.onManualVolumeChange(0.35f)
        assertFalse(guard.isFading)
        assertNull(guard.onTick(15 * 60_000L + 40_000L, directUsbActive = true, playing = true, currentLevel = 0.35f, enabled = true, triggerMinutes = 15, floor = 0.20f))
    }

    @Test
    fun longPauseResetsAccumulatedTimeAndOverride() {
        val guard = UsbHearingGuard(step = 0.02f, stepIntervalMs = 10_000L, longPauseResetMs = 5 * 60_000L)
        guard.onTick(0L, directUsbActive = true, playing = true, currentLevel = 0.40f, enabled = true, triggerMinutes = 15, floor = 0.20f)
        assertEquals(0.38f, guard.onTick(15 * 60_000L, directUsbActive = true, playing = true, currentLevel = 0.40f, enabled = true, triggerMinutes = 15, floor = 0.20f)!!, 0.0001f)
        guard.onManualVolumeChange(0.45f)

        // Start pause, wait 5 minutes, resume -> fresh timer.
        assertNull(guard.onTick(15 * 60_000L + 1_000L, directUsbActive = true, playing = false, currentLevel = 0.45f, enabled = true, triggerMinutes = 15, floor = 0.20f))
        assertNull(guard.onTick(20 * 60_000L + 1_000L, directUsbActive = true, playing = false, currentLevel = 0.45f, enabled = true, triggerMinutes = 15, floor = 0.20f))
        assertEquals(0L, guard.listeningMs)
        assertNull(guard.onTick(20 * 60_000L + 2_000L, directUsbActive = true, playing = true, currentLevel = 0.45f, enabled = true, triggerMinutes = 15, floor = 0.20f))
        assertEquals(0.43f, guard.onTick(35 * 60_000L + 2_000L, directUsbActive = true, playing = true, currentLevel = 0.45f, enabled = true, triggerMinutes = 15, floor = 0.20f)!!, 0.0001f)
    }

    @Test
    fun fixedVolumeOrDisabledResetsSafely() {
        val guard = UsbHearingGuard()
        guard.onTick(0L, directUsbActive = true, playing = true, currentLevel = 0.40f, enabled = true, triggerMinutes = 15, floor = 0.20f)
        guard.onTick(10 * 60_000L, directUsbActive = true, playing = true, currentLevel = 0.40f, enabled = true, triggerMinutes = 15, floor = 0.20f)
        assertEquals(10 * 60_000L, guard.listeningMs)

        // Fixed-volume DAC reports null level -> resets cleanly.
        assertNull(guard.onTick(10 * 60_000L + 5_000L, directUsbActive = true, playing = true, currentLevel = null, enabled = true, triggerMinutes = 15, floor = 0.20f))
        assertEquals(0L, guard.listeningMs)
    }
}
