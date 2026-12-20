package app.shift.player.ui.player

import app.shift.player.data.NerdStats
import kotlin.test.Test
import kotlin.test.assertEquals

class StageFormatLabelTest {

    @Test
    fun formatsLosslessHiResWithBitDepthAndKhz() {
        val snap = NerdStats.Snapshot(
            mimeType = "audio/flac",
            bitrateKbps = null,
            sampleRateHz = 96_000,
            channels = 2,
            bitDepth = 24,
        )
        assertEquals("FLAC \u00B7 24-bit \u00B7 96 kHz", formatStageQualityLabel(snap))
    }

    @Test
    fun formatsCdQualityDecimalKhz() {
        val snap = NerdStats.Snapshot(
            mimeType = "audio/flac",
            bitrateKbps = null,
            sampleRateHz = 44_100,
            channels = 2,
            bitDepth = 16,
        )
        assertEquals("FLAC \u00B7 16-bit \u00B7 44.1 kHz", formatStageQualityLabel(snap))
    }

    @Test
    fun formatsLossyWithSampleRateAndDolbyAtmos() {
        val mp3 = NerdStats.Snapshot(
            mimeType = "audio/mpeg",
            bitrateKbps = 320,
            sampleRateHz = 48_000,
            channels = 2,
        )
        assertEquals("MP3 \u00B7 48 kHz", formatStageQualityLabel(mp3))

        val atmos = NerdStats.Snapshot(
            mimeType = "audio/eac3-joc",
            bitrateKbps = 768,
            sampleRateHz = 48_000,
            channels = 6,
        )
        assertEquals("Dolby Atmos \u00B7 48 kHz", formatStageQualityLabel(atmos))
    }

    @Test
    fun formatsContainerForDsdAndReturnsBlankWhenNull() {
        val dsf = NerdStats.Snapshot(
            mimeType = "audio/raw",
            bitrateKbps = null,
            sampleRateHz = 2_822_400,
            channels = 2,
            bitDepth = 1,
            container = "DSF",
        )
        assertEquals("DSF \u00B7 1-bit \u00B7 2.8224 MHz", formatStageQualityLabel(dsf))
        assertEquals("", formatStageQualityLabel(null))
    }
}
