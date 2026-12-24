package app.shift.player.playback.audio.bitperfect

import app.shift.player.ui.screens.dacVolumeText
import app.shift.player.playback.audio.bitperfect.usb.UsbVolume
import app.shift.player.ui.screens.dacPressDb
import app.shift.player.ui.screens.signedDb
import app.shift.player.ui.screens.snapDb
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DacDecibelsTest {
    private val dac = UsbVolume.Snapshot(available = true, minDb = -60.0, maxDb = 0.0, currentDb = -30.0, stepDb = 0.5)

    /** Well after any change another test made. */
    private fun later() = System.nanoTime() + 60_000_000_000L

    @After
    fun noDac() {
        DacVolume.onSnapshot(null)
    }

    @Test
    fun theLevelReadBackCorrectsTheBarAndTheFigure() {
        DacVolume.onSnapshot(dac)
        assertEquals(0.5f, DacVolume.level.value!!, 1e-4f)
        // It settled a step lower than asked.
        DacVolume.onRead(-30.5, later())
        assertEquals(-30.5, DacVolume.readDb.value!!, 1e-9)
        assertEquals(29.5f / 60f, DacVolume.level.value!!, 1e-4f)
    }

    @Test
    fun silenceIsKeptAsSilence() {
        DacVolume.onSnapshot(dac)
        DacVolume.onRead(Double.NEGATIVE_INFINITY, later())
        assertEquals(Double.NEGATIVE_INFINITY, DacVolume.readDb.value!!, 0.0)
        assertEquals(0f, DacVolume.level.value!!, 0f)
    }

    @Test
    fun withoutADacThereIsNoReading() {
        DacVolume.onSnapshot(dac)
        DacVolume.onRead(-12.0, later())
        DacVolume.onSnapshot(null)
        assertNull(DacVolume.readDb.value)
        assertNull(DacVolume.level.value)
    }

    @Test
    fun theCardGivesTheLevelBeforeWhoSetsIt() {
        fun text(own: String?, read: Double? = null, software: Float? = null) =
            dacVolumeText(own, "Not on the DAC", read, 0.5, "Software volume", software)
        assertEquals("\u221230.0 dB · On the DAC", text("On the DAC", read = -30.0))
        assertEquals("On the DAC", text("On the DAC"))
        assertEquals("Not on the DAC", text(null))
        assertEquals("Software volume 40%", text(null, software = 0.4f))
        assertEquals("Software volume 40% · On the DAC", text("On the DAC", read = -30.0, software = 0.4f))
    }

    @Test
    fun theSignIsAlwaysShownExceptAtZero() {
        assertEquals("+3.0 dB", signedDb(3.0, 0.5))
        assertEquals("\u221223.5 dB", signedDb(-23.5, 0.5))
        assertEquals("0.0 dB", signedDb(0.0, 0.5))
        assertEquals("0.0 dB", signedDb(-0.0, 0.5))
        assertEquals("0.0 dB", signedDb(-0.004, 1.0 / 256))
        assertEquals("\u2212\u221e dB", signedDb(Double.NEGATIVE_INFINITY, 0.5))
    }

    @Test
    fun quarterStepsGetASecondDecimal() {
        assertEquals("\u221210.25 dB", signedDb(-10.25, 0.25))
        assertEquals("\u221210.0 dB", signedDb(-10.0, 1.0))
        assertEquals("\u221210.3 dB", signedDb(-10.26, 1.0 / 256))
    }

    @Test
    fun aPressIsTheDacsStepOrHalfADecibelOfFinerOnes() {
        assertEquals(1.0, dacPressDb(1.0), 1e-9)
        assertEquals(0.5, dacPressDb(0.5), 1e-9)
        assertEquals(0.5, dacPressDb(0.25), 1e-9)
        assertEquals(0.75, dacPressDb(0.375), 1e-9)
        assertEquals(0.5, dacPressDb(1.0 / 256), 1e-9)
        assertEquals(0.5, dacPressDb(0.0), 1e-9)
    }

    @Test
    fun aDragLandsOnTheDacsSteps() {
        assertEquals(-23.5, snapDb(-23.4, -60.0, 0.5), 1e-9)
        assertEquals(-24.0, snapDb(-23.9, -127.0, 1.0), 1e-9)
        assertEquals(-23.4, snapDb(-23.4, -60.0, 0.0), 1e-9)
    }
}
