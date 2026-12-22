package app.shift.player.playback.audio.bitperfect.usb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UsbThreadHintTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun thread(id: String, name: String?) {
        val task = File(folder.root, id).apply { mkdirs() }
        if (name != null) File(task, "comm").writeText("$name\n")
    }

    @Test
    fun onlyTheLibrarysOutputThreadIsFound() {
        thread("101", "main")
        thread("205", "usbdac-output")
        thread("206", "usbdac-events")
        // Gone between the listing and the reading.
        thread("207", null)
        assertEquals(listOf(205), UsbThreadHint.outputThreads(folder.root))
    }

    @Test
    fun noThreadsIsNoError() {
        assertEquals(emptyList<Int>(), UsbThreadHint.outputThreads(File(folder.root, "missing")))
    }

    @Test
    fun aThreadOnTimeHoldsTheCpuAndALateOneAsksForMore() {
        assertFalse(UsbThreadHint.isLate(lateness = 3, seen = 3))
        assertTrue(UsbThreadHint.isLate(lateness = 4, seen = 3))
        // A new stream counts from zero again.
        assertFalse(UsbThreadHint.isLate(lateness = 0, seen = 9))
        assertTrue(UsbThreadHint.workNs(late = true) > UsbThreadHint.workNs(late = false))
    }
}
