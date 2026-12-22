package app.shift.player

import app.shift.player.data.metadata.applemusic.AmSong
import app.shift.player.data.metadata.applemusic.AmSongName
import app.shift.player.data.model.BrowseType
import app.shift.player.data.model.DetailPage
import app.shift.player.data.model.Song
import app.shift.player.data.model.UiState
import app.shift.player.ui.applemusic.albumArtistOf
import app.shift.player.ui.applemusic.matchAll
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppleMusicInfoTest {

    private fun song(title: String, artist: String, duration: String? = "3:20") =
        Song(videoId = "id-$title", title = title, artist = artist, thumbnailUrl = null, durationText = duration)

    private fun page(subtitle: String, songs: List<Song>) = DetailPage(
        browseId = "local:album",
        title = "Record",
        subtitle = subtitle,
        thumbnailUrl = null,
        songs = UiState.Success(songs),
        type = BrowseType.ALBUM,
    )

    @Test
    fun theAlbumArtistIsWhatMostSongsCredit() {
        val songs = listOf(song("A", "Band"), song("B", "Band"), song("C", "Band feat. Guest"))
        assertEquals("Band", albumArtistOf(page("", songs), songs))
    }

    @Test
    fun withoutSongsTheSubtitleNamesTheArtist() {
        assertEquals("Band", albumArtistOf(page("Album • Band • 2016", emptyList()), emptyList()))
    }

    @Test
    fun aGenericCreditIsNotLookedUp() {
        val songs = listOf(song("A", "Various Artists"))
        assertNull(albumArtistOf(page("", songs), songs))
    }

    @Test
    fun topSongsMatchTheLibraryByTitleArtistAndLength() {
        val songs = listOf(song("Hit", "Band", "3:20"), song("Other", "Band", "4:00"))
        val apple = listOf(
            AmSong(title = "Hit", artist = "Band", durationMs = 200_000),
            AmSong(title = "Not Here", artist = "Band", durationMs = 200_000),
        )
        assertArrayEquals(intArrayOf(0, -1), matchAll(apple, songs))
    }

    @Test
    fun aSongNamedInItsOwnLanguageIsFoundByItsOriginalTitle() {
        val songs = listOf(song("Odd Dice", "millsage", "4:08"), song("青のすみか (Cover)", "millsage", "3:18"), song("残機", "ずっと真夜中でいいのに。", "3:20"))
        val apple = listOf(
            AmSong(title = "Where Our Blue Is (Cover)", artist = "millsage", durationMs = 198_000, id = "1"),
            AmSong(title = "Odd Dice", artist = "millsage", durationMs = 248_000, id = "2"),
            AmSong(title = "Narasu", artist = "millsage", durationMs = 232_000, id = "3"),
            AmSong(title = "Time Left", artist = "ZUTOMAYO", durationMs = 200_000, id = "4"),
        )
        val names = listOf(
            AmSongName("1", "青のすみか (Cover)", "millsage"),
            AmSongName("3", "鳴らす", "millsage"),
            AmSongName("4", "残機", "ずっと真夜中でいいのに。"),
        ).associateBy { it.id }
        assertArrayEquals(intArrayOf(-1, 0, -1, -1), matchAll(apple, songs))
        assertArrayEquals(intArrayOf(1, 0, -1, 2), matchAll(apple, songs, names))
    }
}
