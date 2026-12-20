package app.shift.player.data

import app.shift.player.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentlyAddedTest {

    private fun song(id: String, album: String?, added: Long?, title: String = id) = Song(
        videoId = id,
        title = title,
        artist = "Artist",
        thumbnailUrl = null,
        albumName = album,
        localDateAddedSeconds = added,
    )

    private fun RecentEntry.name(): String = when (this) {
        is RecentEntry.Release -> "album:${group.title}"
        is RecentEntry.Track -> "song:${song.videoId}"
    }

    @Test
    fun `an album is one card holding all of it`() {
        val songs = listOf(
            song("a1", "Record", 100),
            song("a2", "Record", 300),
            // Added long ago, and still part of the album its card opens.
            song("a3", "Record", null),
        )
        val recent = recentlyAdded(songs)
        val release = recent.entries.single() as RecentEntry.Release
        assertEquals("Record", release.group.title)
        assertEquals(300L, release.addedSeconds)
        assertEquals(setOf("a1", "a2", "a3"), release.group.songs.map { it.videoId }.toSet())
        assertEquals(release.group.songs, recent.tracks)
    }

    @Test
    fun `a song with no album or alone on one is a card of its own`() {
        val songs = listOf(song("loose", null, 200), song("only", "Single", 100))
        assertEquals(listOf("song:loose", "song:only"), recentlyAdded(songs).entries.map { it.name() })
    }

    @Test
    fun `the newest comes first and a song without a date is left out`() {
        val songs = listOf(
            song("old", null, 10),
            song("b1", "Beta", 50),
            song("b2", "Beta", 40),
            song("new", null, 90),
            song("undated", null, null),
            song("zero", null, 0),
            song("u1", "Undated album", null),
            song("u2", "Undated album", null),
        )
        assertEquals(
            listOf("song:new", "album:Beta", "song:old"),
            recentlyAdded(songs).entries.map { it.name() },
        )
    }

    @Test
    fun `cards added together stand by name`() {
        val songs = listOf(song("z", null, 5, title = "Zebra"), song("a", null, 5, title = "apple"))
        assertEquals(listOf("song:a", "song:z"), recentlyAdded(songs).entries.map { it.name() })
    }

    @Test
    fun `a tapped song plays from its own place in the grid`() {
        val songs = listOf(
            song("first", null, 300),
            song("c1", "Gamma", 200),
            song("c2", "Gamma", 200),
            song("last", null, 100),
        )
        val recent = recentlyAdded(songs)
        assertEquals(4, recent.tracks.size)
        val tracks = recent.entries.filterIsInstance<RecentEntry.Track>()
        assertEquals(listOf(0, 3), tracks.map { it.queueIndex })
        tracks.forEach { assertSame(it.song, recent.tracks[it.queueIndex]) }
    }

    @Test
    fun `no more cards than asked for, each with a key of its own`() {
        val songs = List(10) { song("same", null, 100L + it) } + song("x1", "X", 1) + song("x2", "X", 1)
        val recent = recentlyAdded(songs, limit = 4)
        assertEquals(4, recent.entries.size)
        assertEquals(4, recent.entries.map { it.key }.toSet().size)
        assertTrue(recent.entries.all { it is RecentEntry.Track })
    }

    @Test
    fun `nothing dated is nothing to show`() {
        assertSame(RecentlyAdded.EMPTY, recentlyAdded(listOf(song("a", "A", null), song("b", null, 0))))
        assertSame(RecentlyAdded.EMPTY, recentlyAdded(emptyList()))
    }
}
