package app.shift.player.playback

import app.shift.player.playback.audio.bitperfect.FailureKind
import app.shift.player.playback.audio.bitperfect.usb.UsbDirectDevices
import app.shift.player.playback.audio.bitperfect.usb.UsbDirectTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbDirectPermissionPolicyTest {

    @Test
    fun shouldRequestPermission_suppressesDuplicateFromSameSurfaceWithinWindow() {
        assertFalse(
            UsbDirectDevices.shouldRequestPermission(
                deviceId = 10,
                hasPermission = false,
                declinedIds = emptySet(),
                requestedDeviceId = 10,
                requestedAtMs = 1_000L,
                requestedFromForeground = true,
                callerIsForeground = true,
                nowMs = 5_000L,
                force = false,
            ),
        )
    }

    @Test
    fun shouldRequestPermission_allowsForegroundToSupersedeStalledBackgroundRequest() {
        assertTrue(
            UsbDirectDevices.shouldRequestPermission(
                deviceId = 10,
                hasPermission = false,
                declinedIds = emptySet(),
                requestedDeviceId = 10,
                requestedAtMs = 1_000L,
                requestedFromForeground = false,
                callerIsForeground = true,
                nowMs = 2_000L,
                force = false,
            ),
        )
    }

    @Test
    fun shouldRequestPermission_expiresStaleBackgroundRequestButNotActiveForegroundDialog() {
        assertTrue(
            UsbDirectDevices.shouldRequestPermission(
                deviceId = 10,
                hasPermission = false,
                declinedIds = emptySet(),
                requestedDeviceId = 10,
                requestedAtMs = 1_000L,
                requestedFromForeground = false,
                callerIsForeground = false,
                nowMs = 1_000L + UsbDirectDevices.REQUEST_STALE_MS,
                force = false,
            ),
        )
        assertFalse(
            UsbDirectDevices.shouldRequestPermission(
                deviceId = 10,
                hasPermission = false,
                declinedIds = emptySet(),
                requestedDeviceId = 10,
                requestedAtMs = 1_000L,
                requestedFromForeground = true,
                callerIsForeground = true,
                nowMs = 1_000L + UsbDirectDevices.REQUEST_STALE_MS + 60_000L,
                force = false,
            ),
        )
    }

    @Test
    fun shouldRequestPermission_forceOverridesDeclinedAndInFlight() {
        assertTrue(
            UsbDirectDevices.shouldRequestPermission(
                deviceId = 10,
                hasPermission = false,
                declinedIds = setOf(10),
                requestedDeviceId = 10,
                requestedAtMs = 1_000L,
                requestedFromForeground = true,
                callerIsForeground = true,
                nowMs = 1_500L,
                force = true,
            ),
        )
    }

    @Test
    fun shouldRequestPermission_newDeviceIdPromptsImmediatelyOnHotSwap() {
        assertTrue(
            UsbDirectDevices.shouldRequestPermission(
                deviceId = 22,
                hasPermission = false,
                declinedIds = setOf(10),
                requestedDeviceId = 10,
                requestedAtMs = 1_000L,
                requestedFromForeground = true,
                callerIsForeground = false,
                nowMs = 1_500L,
                force = false,
            ),
        )
    }

    @Test
    fun shouldRequestPermission_returnsFalseWhenAlreadyGranted() {
        assertFalse(
            UsbDirectDevices.shouldRequestPermission(
                deviceId = 10,
                hasPermission = true,
                declinedIds = emptySet(),
                requestedDeviceId = null,
                requestedAtMs = 0L,
                requestedFromForeground = false,
                callerIsForeground = true,
                nowMs = 5_000L,
                force = true,
            ),
        )
    }

    @Test
    fun mapDacError_distinguishesDeviceLostFromTransferFault() {
        assertEquals(
            FailureKind.ROUTE_CHANGED,
            UsbDirectTransport.mapDacError(
                dev.usbdac.DacException(dev.usbdac.DacErrorCode.DEVICE_LOST, "unplugged"),
                isOpen = false,
                isRetune = false,
            ).kind,
        )
        assertEquals(
            FailureKind.IO,
            UsbDirectTransport.mapDacError(
                dev.usbdac.DacException(dev.usbdac.DacErrorCode.TRANSFER, "transfer failed"),
                isOpen = false,
                isRetune = false,
            ).kind,
        )
    }
}
