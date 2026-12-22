package app.shift.player.ui.screens

import app.shift.player.playback.audio.bitperfect.usb.UsbHearingGuard
import org.junit.Assert.assertEquals
import org.junit.Test

class ShownIndexTest {
    @Test
    fun everyOfferedQueueProfileLightsItsOwnOption() {
        val profiles = listOf("LOW_LATENCY", "BALANCED", "LOW_CPU")
        profiles.forEachIndexed { index, profile ->
            assertEquals(index, profiles.shownIndex(profile, default = "BALANCED"))
        }
        assertEquals(1, profiles.shownIndex("SOMETHING_OLD", default = "BALANCED"))
    }

    @Test
    fun everyOfferedFadeTimeLightsItsOwnOption() {
        val minutes = UsbHearingGuard.TRIGGER_MINUTES_CHOICES
        minutes.forEachIndexed { index, value ->
            assertEquals(index, minutes.shownIndex(value, default = UsbHearingGuard.DEFAULT_TRIGGER_MINUTES))
        }
        // Saved by hand or an earlier version.
        assertEquals(minutes.indexOf(30), minutes.shownIndex(33, default = UsbHearingGuard.DEFAULT_TRIGGER_MINUTES))
    }

    @Test
    fun aMissingDefaultLightsTheFirst() {
        assertEquals(0, listOf(1, 2).shownIndex(9, default = 7))
    }
}
