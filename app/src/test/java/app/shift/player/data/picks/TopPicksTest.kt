package app.shift.player.data.picks

import app.shift.player.data.model.Song
import app.shift.player.data.stats.RankedEntry
import app.shift.player.data.stats.RankedSong
import app.shift.player.ui.playableElsewhere
import app.shift.player.ui.stillInLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TopPicksTest {

    private fun file(id: String, artist: String, genre: String? = null, title: String = "Song $id") = Song(
        videoId = "content://media/$id",
        title = title,
        artist = artist,
        thumbnailUrl = null,
        localUri = "content://media/$id",
        localGenre = genre,
    )

    private fun heard(song: Song, plays: Int = 5, minutes: Int = 20) =
        RankedSong(song.copy(localUri = null, localGenre = null), minutes * 60_000L, plays)

    private fun resolver(library: List<Song>): (Song) -> Song? {
        val resolver = PickResolver(library) { null }
        return resolver::resolve
    }

    // ── What can be played ──────────────────────────────────────────────────

    @Test
    fun `a song in the library is found by its id`() {
        val song = file("1", "A")
        assertEquals(song, resolver(listOf(song))(song.copy(localUri = null)))
    }

    @Test
    fun `a moved file is found by its name and a deleted one is not`() {
        val moved = file("9", "A", title = "Same")
        val resolve = resolver(listOf(moved))
        assertEquals(moved, resolve(file("1", "a", title = " same ")))
        assertNull(resolve(file("1", "A", title = "Gone")))
    }

    @Test
    fun `a server song is not swapped for a file of the same name`() {
        val here = file("1", "A", title = "Same")
        assertNull(resolver(listOf(here))(Song("src:s::1", "Same", "A", null)))
    }

    private fun elsewhere(id: String, saved: Map<String, String> = emptyMap(), offline: Boolean = false, on: Boolean = true) =
        playableElsewhere(Song(id, "T", "A", null), saved, offline, webDav = on, smb = on) { on }

    @Test
    fun `a download plays from its file even offline`() {
        assertEquals("content://d/1", elsewhere("src:s::1", mapOf("src:s::1" to "content://d/1"), offline = true, on = false)?.localUri)
    }

    @Test
    fun `servers and shares need a network and to be set up`() {
        for (id in listOf("src:s::1", "smb://host/share/a.flac", "webdav:music/a.flac")) {
            assertEquals(id, elsewhere(id)?.videoId)
            assertNull(id, elsewhere(id, offline = true))
            assertNull(id, elsewhere(id, on = false))
        }
    }

    @Test
    fun `a file that is not in the library and a removed platform's song are dropped`() {
        assertNull(elsewhere("content://media/1"))
        assertNull(elsewhere("file:///sdcard/a.mp3"))
        assertNull(elsewhere("dQw4w9WgXcQ"))
    }

    @Test
    fun `an open page loses only the files that left the library`() {
        val kept = file("1", "A")
        val gone = file("2", "A")
        val server = Song("src:s::1", "T", "A", null)
        val download = Song("src:s::2", "T", "A", null, localUri = "content://d/2")
        val shown = listOf(gone, server, kept, download)
        assertEquals(
            listOf(server, kept, download),
            stillInLibrary(shown, listOf(kept), mapOf("src:s::2" to "content://d/2")),
        )
    }

    // ── On repeat ───────────────────────────────────────────────────────────

    @Test
    fun `on repeat goes by plays and then by time`() {
        val songs = (1..4).map { file("$it", "A$it") }
        val played = listOf(
            heard(songs[0], plays = 2, minutes = 90),
            heard(songs[1], plays = 7, minutes = 10),
            heard(songs[2], plays = 7, minutes = 30),
            heard(songs[3], plays = 1, minutes = 300),
        )
        assertEquals(listOf(songs[2], songs[1], songs[0]), onRepeatPicks(played, resolver(songs)))
    }

    @Test
    fun `on repeat stops at thirty and needs three`() {
        val songs = (1..40).map { file("$it", "A") }
        assertEquals(30, onRepeatPicks(songs.map { heard(it) }, resolver(songs)).size)
        assertTrue(onRepeatPicks(songs.take(2).map { heard(it) }, resolver(songs)).isEmpty())
        assertTrue(onRepeatPicks(songs.map { heard(it) }, resolver(emptyList())).isEmpty())
    }

    // ── Mixes ───────────────────────────────────────────────────────────────

    private val rock = (1..5).flatMap { a -> (1..12).map { file("r$a-$it", "Rock $a", "Rock") } }
    private val jazz = (1..5).flatMap { a -> (1..12).map { file("j$a-$it", "Jazz $a", "Jazz; Swing") } }

    private fun maker(played: List<Song>, library: List<Song>, day: Long = 1, ever: List<Song> = emptyList()) =
        MixMaker(played.map { heard(it) }, ever.map { heard(it) }, library, day, resolver(library))

    @Test
    fun `a mix is its artist and others of the same genre`() {
        // Three of each of the others: five more artists are needed to fill it.
        val more = (6..8).flatMap { a -> (1..4).map { file("r$a-$it", "Rock $a", "Rock") } }
        val mix = maker(rock.take(3), rock + more + jazz).mix("Rock 1")!!
        assertEquals(25, mix.songs.size)
        assertEquals("Rock 1", mix.songs.first().artist)
        assertEquals(10, mix.songs.count { it.artist == "Rock 1" })
        assertTrue(mix.songs.none { it.artist.startsWith("Jazz") })
        assertEquals(mix.songs.size, mix.songs.distinctBy { it.videoId }.size)
        assertTrue(mix.songs.groupBy { it.artist }.filterKeys { it != "Rock 1" }.values.all { it.size <= 3 })
    }

    @Test
    fun `a mix keeps for the day and changes with it`() {
        val played = rock.take(3)
        val today = maker(played, rock).mix("Rock 1")
        assertEquals(today, maker(played, rock).mix("Rock 1"))
        assertEquals("whatever order the library is in", today, maker(played, rock.reversed()).mix("Rock 1"))
        assertNotEquals(today, maker(played, rock, day = 2).mix("Rock 1"))
    }

    @Test
    fun `without genres a mix is filled from what is played`() {
        val library = (1..4).flatMap { a -> (1..5).map { file("$a-$it", "Artist $a") } }
        val mix = maker(library, library).mix("Artist 1")!!
        assertEquals(5 + 3 * 3, mix.songs.size)
        assertTrue(mix.songs.zipWithNext().none { (a, b) -> a.artist == b.artist })
    }

    @Test
    fun `too little for a mix makes none`() {
        val one = (1..30).map { file("$it", "Only") }
        assertNull("one artist alone", maker(one, one).mix("Only"))
        val few = (1..3).map { file("$it", "A", "Pop") } + (4..6).map { file("$it", "B", "Pop") }
        assertNull("six songs", maker(few, few).mix("A"))
        assertNull(maker(rock, rock).mix("Nobody"))
        assertTrue(maker(emptyList(), rock).all().isEmpty())
        assertTrue(MixMaker(rock.map { heard(it) }, emptyList(), emptyList(), 1, resolver(emptyList())).all().isEmpty())
    }

    @Test
    fun `there are six mixes at most, by the artists played most`() {
        val library = rock + jazz
        val played = library.mapIndexed { i, song -> heard(song, minutes = library.size - i) }
        val mixes = MixMaker(played, emptyList(), library, 1, resolver(library)).all()
        assertEquals(listOf("Rock 1", "Rock 2", "Rock 3", "Rock 4", "Rock 5", "Jazz 1"), mixes.map { it.artist })
    }

    @Test
    fun `lately leads and the rest of the history fills up`() {
        val mixes = maker(listOf(jazz.first()), rock + jazz, ever = listOf(rock.first())).all()
        assertEquals(listOf("Jazz 1", "Rock 1"), mixes.map { it.artist })
    }

    @Test
    fun `an unknown artist has no mix`() {
        val nameless = (1..12).map { file("n$it", "<unknown>", "Rock") }
        assertEquals(listOf("Rock 1"), maker(nameless + rock.first(), nameless + rock).all().map { it.artist })
    }

    @Test
    fun `a page id leads back to its mix`() {
        assertEquals("AC/DC: Live", TopPicks.mixArtist(TopPicks.mixId("AC/DC: Live")))
        assertNull(TopPicks.mixArtist(TopPicks.REPEAT_ID))
        assertTrue(TopPicks.isPick(TopPicks.REPEAT_ID))
        assertTrue(!TopPicks.isPick("local:all") && !TopPicks.isPick(null))
    }

    // ── Top artist ──────────────────────────────────────────────────────────

    @Test
    fun `the top artist is the first with a page`() {
        val artists = listOf("Unknown Artist", "No page", "Has page", "Later").map { RankedEntry(it, null, null, null, 1, 1) }
        val pick = topArtistPick(artists, { "id:${it.title}".takeIf { _ -> it.title != "No page" } }, { "cover:${it.title}" })
        assertEquals(PickArtist("Has page", "id:Has page", "cover:Has page"), pick)
        assertNull(topArtistPick(artists, { null }, { null }))
    }
}
