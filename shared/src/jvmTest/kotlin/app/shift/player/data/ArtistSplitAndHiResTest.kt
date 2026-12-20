package app.shift.player.data

import app.shift.player.data.model.splitArtistCredits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistSplitAndHiResTest {

    @Test
    fun splitsCommaAmpersandAndFeaturedArtists() {
        assertEquals(listOf("Arthur Nery", "Kiyo"), splitArtistCredits("Arthur Nery & Kiyo"))
        assertEquals(listOf("Arthur Nery", "Kiyo"), splitArtistCredits("Arthur Nery, Kiyo"))
        assertEquals(
            listOf("Artist A", "Artist B", "Artist C"),
            splitArtistCredits("Artist A, Artist B & Artist C"),
        )
        assertEquals(
            listOf("Main Artist", "Guest One", "Guest Two"),
            splitArtistCredits("Main Artist feat. Guest One, Guest Two"),
        )
    }

    @Test
    fun preservesKnownBandsWithPunctuation() {
        assertEquals(listOf("Simon & Garfunkel"), splitArtistCredits("Simon & Garfunkel"))
        assertEquals(
            listOf("Earth, Wind & Fire", "Chicago"),
            splitArtistCredits("Earth, Wind & Fire, Chicago"),
        )
        assertEquals(
            listOf("Tyler, The Creator", "Frank Ocean"),
            splitArtistCredits("Tyler, The Creator & Frank Ocean"),
        )
        assertEquals(listOf("AC/DC"), splitArtistCredits("AC/DC"))
    }

    @Test
    fun hiResRequiresSampleRateStrictlyAbove48kHz() {
        fun snapshot(bitDepth: Int, sampleRateHz: Int) = NerdStats.Snapshot(
            mimeType = "audio/flac",
            container = "flac",
            bitDepth = bitDepth,
            sampleRateHz = sampleRateHz,
            bitrateKbps = 1_411,
            channels = 2,
        )
        assertFalse(snapshot(bitDepth = 16, sampleRateHz = 44_100).isHiRes)
        assertFalse(snapshot(bitDepth = 24, sampleRateHz = 44_100).isHiRes)
        assertFalse(snapshot(bitDepth = 24, sampleRateHz = 48_000).isHiRes)
        assertTrue(snapshot(bitDepth = 24, sampleRateHz = 88_200).isHiRes)
        assertTrue(snapshot(bitDepth = 24, sampleRateHz = 96_000).isHiRes)
        assertTrue(snapshot(bitDepth = 24, sampleRateHz = 192_000).isHiRes)
    }
}
