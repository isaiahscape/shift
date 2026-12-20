package app.shift.player

import app.shift.player.data.metadata.applemusic.AmSong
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
}
