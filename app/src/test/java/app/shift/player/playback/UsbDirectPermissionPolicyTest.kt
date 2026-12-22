package app.shift.player.playback

import app.shift.player.playback.audio.bitperfect.FailureKind
import app.shift.player.playback.audio.bitperfect.usb.UsbDirectDevices
import app.shift.player.playback.audio.bitperfect.usb.UsbDirectTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbDirectPermissionPolicyTest {

    private fun asks(
        deviceId: Int = 10,
        hasPermission: Boolean = false,
        appOpen: Boolean = true,
        declinedIds: Set<Int> = emptySet(),
        requestedDeviceId: Int? = null,
        force: Boolean = false,
    ) = UsbDirectDevices.shouldRequestPermission(deviceId, hasPermission, appOpen, declinedIds, requestedDeviceId, force)

    @Test
    fun neverAsksOverAnotherApp() {
        assertFalse(asks(appOpen = false))
        assertFalse(asks(appOpen = false, force = true))
        assertTrue(asks(appOpen = true))
    }

    @Test
    fun asksOncePerAttachment() {
        assertFalse("its dialog is still up", asks(requestedDeviceId = 10))
        assertFalse("it was turned down", asks(declinedIds = setOf(10)))
        assertFalse("it was granted", asks(hasPermission = true, force = true))
    }

    @Test
    fun aReplugIsANewDeviceAndAsksAgain() {
        assertTrue(asks(deviceId = 22, declinedIds = setOf(10), requestedDeviceId = 10))
    }

    @Test
    fun choosingDirectUsbAsksEvenAfterACancel() {
        assertTrue(asks(declinedIds = setOf(10), requestedDeviceId = 10, force = true))
    }

    @Test
    fun aFreshlyPluggedDacIsLeftToSettle() {
        assertEquals(UsbDirectDevices.PROMPT_GRACE_MS, UsbDirectDevices.promptDelay(null))
        assertEquals(UsbDirectDevices.ATTACH_SETTLE_MS, UsbDirectDevices.promptDelay(0L))
        assertEquals(700L, UsbDirectDevices.promptDelay(500L))
        assertEquals(UsbDirectDevices.PROMPT_GRACE_MS, UsbDirectDevices.promptDelay(1_000L))
        assertEquals(UsbDirectDevices.PROMPT_GRACE_MS, UsbDirectDevices.promptDelay(60_000L))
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
