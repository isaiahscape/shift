package app.shift.player.ui.replay

import app.shift.player.data.model.Song
import app.shift.player.data.stats.RankedEntry
import app.shift.player.data.stats.RankedSong
import app.shift.player.data.stats.ReplayPeriod
import app.shift.player.data.stats.ReplaySummary
import org.junit.Assert.assertEquals
import org.junit.Test

class ReplaySectionIndexTest {

    private fun summary(songs: Int, artists: Int, albums: Int) = ReplaySummary(
        period = ReplayPeriod.ALL_TIME,
        label = "All time",
        totalMs = 1,
        totalPlays = 1,
        songs = List(songs) { RankedSong(Song("$it", "T$it", "A", null), 1, 1) },
        artists = List(artists) { RankedEntry("A$it", null, null, null, 1, 1) },
        albums = List(albums) { RankedEntry("B$it", null, null, null, 1, 1) },
        genres = emptyList(),
        hourOfDay = List(24) { 0L },
        busiestDay = null,
        busiestDayMs = 0,
        distinctSongs = songs,
        distinctArtists = artists,
        distinctAlbums = albums,
        since = null,
    )

    @Test
    fun `each card leads to its own part of the page`() {
        // Heading, cards, then five rows a chart with a title over and a gap under.
        val full = summary(9, 9, 9)
        assertEquals(
            listOf(2, 9, 16, 23),
            ReplaySection.entries.map { replaySectionIndex(full, it, hasYear = false) },
        )
    }

    @Test
    fun `the year's button moves them all down by one`() {
        val full = summary(9, 9, 9)
        assertEquals(
            listOf(3, 10, 17, 24),
            ReplaySection.entries.map { replaySectionIndex(full, it, hasYear = true) },
        )
    }

    @Test
    fun `a short chart and a missing one are counted as they are`() {
        val small = summary(2, 1, 0)
        assertEquals(6, replaySectionIndex(small, ReplaySection.ARTISTS, hasYear = false))
        assertEquals(9, replaySectionIndex(small, ReplaySection.HABITS, hasYear = false))
    }
}
