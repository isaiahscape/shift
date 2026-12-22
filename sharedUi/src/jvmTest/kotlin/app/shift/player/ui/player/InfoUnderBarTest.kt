package app.shift.player.ui.player

import app.shift.player.data.NerdStats
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InfoUnderBarTest {

    private fun stream(mimeType: String) =
        NerdStats.Snapshot(mimeType = mimeType, bitrateKbps = null, sampleRateHz = 48_000, channels = 2)

    private val flac = stream("audio/flac")
    private val mp3 = stream("audio/mpeg")
    private val atmos = stream("audio/eac3-joc")

    @Test
    fun `the format takes the badge's place once it is moved there`() {
        assertTrue(infoReplacesBadge(underBar = true, infoShown = true, stats = flac))
        assertTrue(infoReplacesBadge(underBar = true, infoShown = true, stats = mp3))
    }

    @Test
    fun `the badge stays without the switch or without audio information`() {
        assertFalse(infoReplacesBadge(underBar = false, infoShown = true, stats = flac))
        assertFalse(infoReplacesBadge(underBar = true, infoShown = false, stats = flac))
    }

    @Test
    fun `Dolby Atmos keeps its badge and an unknown format shows none`() {
        assertFalse(infoReplacesBadge(underBar = true, infoShown = true, stats = atmos))
        assertFalse(infoReplacesBadge(underBar = true, infoShown = true, stats = null))
    }
}
