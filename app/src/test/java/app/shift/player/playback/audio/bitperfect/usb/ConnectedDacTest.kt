package app.shift.player.playback.audio.bitperfect.usb

import android.media.AudioFormat
import app.shift.player.ui.screens.dacDepths
import app.shift.player.ui.screens.dacNumber
import app.shift.player.ui.screens.dacRates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectedDacTest {
    private fun describe(
        maker: String? = "MOONDROP",
        product: String? = "DAWN PRO2",
        protocol: Int? = 0x20,
        facts: DacFacts? = null,
        descriptorDepths: List<Int> = emptyList(),
        androidRates: List<Int> = emptyList(),
        androidDepths: List<Int> = emptyList(),
        ownVolume: Boolean? = null,
        only: Boolean = true,
    ) = ConnectedDac.describe(
        maker, product, "35d8:011d", protocol, only, facts, descriptorDepths, androidRates, androidDepths, ownVolume,
    )

    @Test
    fun theMakerIsNamedOnceInTheDacsOwnSpelling() {
        assertEquals("MOONDROP DAWN PRO2", ConnectedDac.displayName("MOONDROP", "DAWN PRO2"))
        assertEquals("TRN Black Pearl", ConnectedDac.displayName("TRN", "TRN Black Pearl"))
        assertEquals("trn Black Pearl", ConnectedDac.displayName("TRN", "trn Black Pearl"))
        assertEquals("Moondrop Dawn Pro", ConnectedDac.displayName("  Moondrop ", " Dawn   Pro "))
    }

    @Test
    fun aMissingMakerOrACompanysFullNameLeavesTheProduct() {
        assertEquals("Black Pearl", ConnectedDac.displayName(null, "Black Pearl"))
        assertEquals("Black Pearl", ConnectedDac.displayName(" ", "Black Pearl"))
        assertEquals("USB Headphone Set", ConnectedDac.displayName("C-Media Electronics Inc.", "USB Headphone Set"))
    }

    @Test
    fun aDacWithoutAProductNameHasNoneOfItsOwn() {
        assertNull(ConnectedDac.displayName("TRN", null))
        assertNull(ConnectedDac.displayName("TRN", "  "))
        assertEquals("USB DAC", describe(product = null).name)
    }

    @Test
    fun theAudioClassComesFromTheInterfaceProtocol() {
        assertEquals("1.0", ConnectedDac.audioClass(0x00))
        assertEquals("2.0", ConnectedDac.audioClass(0x20))
        assertEquals("3.0", ConnectedDac.audioClass(0x30))
        assertNull(ConnectedDac.audioClass(0x7f))
        assertNull(ConnectedDac.audioClass(null))
    }

    @Test
    fun beforeAccessOnlyWhatAndroidTellsIsShown() {
        val dac = describe(androidRates = listOf(96_000, 48_000, 48_000), androidDepths = listOf(16, 24))
        assertEquals(listOf(48_000, 96_000), dac.sampleRatesHz)
        assertEquals(listOf(16, 24), dac.bitDepths)
        assertNull(dac.volume)
        assertEquals(emptyList<Int>(), describe().sampleRatesHz)
    }

    @Test
    fun whatTheDacAnsweredItselfComesFirst() {
        val own = DacVolumeInfo.Own(-60.0, 0.0)
        val dac = describe(
            facts = DacFacts(listOf(44_100, 768_000), listOf(32, 16), own),
            descriptorDepths = listOf(24),
            androidRates = listOf(48_000),
            androidDepths = listOf(16),
            ownVolume = false,
        )
        assertEquals(listOf(44_100, 768_000), dac.sampleRatesHz)
        assertEquals(listOf(16, 32), dac.bitDepths)
        assertEquals(own, dac.volume)
    }

    @Test
    fun aVolumeKnownFromBeforeHasNoRangeYet() {
        assertEquals(DacVolumeInfo.Own(), describe(ownVolume = true).volume)
        assertEquals(DacVolumeInfo.None, describe(ownVolume = false).volume)
    }

    @Test
    fun androidsFloatEncodingIsNoDepthOfTheDac() {
        val encodings = listOf(
            AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT,
            AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED,
        )
        assertEquals(listOf(16, 24, 32), ConnectedDac.depthsOf(encodings))
    }

    @Test
    fun brokenDescriptorsGiveNoDepths() {
        assertEquals(emptyList<Int>(), ConnectedDac.playbackDepths(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun ratesDepthsAndDecibelsReadPlainly() {
        assertEquals("44.1, 48, 352.8, 768 kHz", dacRates(listOf(44_100, 48_000, 352_800, 768_000)))
        assertEquals("16, 24, 32-bit", dacDepths(listOf(16, 24, 32)))
        assertNull(dacRates(emptyList()))
        assertNull(dacDepths(emptyList()))
        assertEquals("-60", dacNumber(-60.0))
        assertEquals("-63.5", dacNumber(-63.5))
        assertEquals("0", dacNumber(-0.0))
    }
}
