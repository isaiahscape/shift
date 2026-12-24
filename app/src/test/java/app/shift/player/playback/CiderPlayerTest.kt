package app.shift.player.playback

import androidx.media3.common.Player
import app.shift.player.R
import app.shift.player.data.cider.CiderPlayback
import app.shift.player.data.cider.CiderProblem
import app.shift.player.data.cider.CiderQueue
import app.shift.player.data.cider.CiderRepeat
import app.shift.player.data.cider.CiderState
import app.shift.player.data.cider.CiderStatus
import app.shift.player.data.cider.CiderTrack
import app.shift.player.data.model.Song
import app.shift.player.ui.isUnavailable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CiderPlayerTest {
    private val position = PlaybackPosition()
    private val playback = CiderPlayback(
        status = CiderStatus.Playing,
        title = "Song",
        artist = "Artist",
        album = "Album",
        artworkUrl = "https://art.example/a.jpg",
        durationMs = 60_000,
        positionMs = 1_000,
        anchorMs = 0,
        repeat = CiderRepeat.One,
        canControl = true,
    )

    private fun CiderState.shown() = toPlayerState(position) { "text $it" }

    @Test
    fun `Cider's song is drawn like any other`() {
        val state = CiderState.Showing(playback).shown()!!
        assertEquals("Song", state.song!!.title)
        assertEquals("Album", state.song!!.albumName)
        assertTrue(state.isPlaying)
        assertEquals(60_000L, state.durationMs)
        assertEquals(Player.REPEAT_MODE_ONE, state.repeatMode)
        assertTrue(state.hasNext)
        assertSame(position, state.position)
    }

    @Test
    fun `it is never a song Shift could play, like or queue`() {
        val state = CiderState.Showing(playback).shown()!!
        assertTrue(state.song.fromCider)
        assertNull(state.song!!.localUri)
        assertTrue(state.queue.isEmpty())
        assertFalse(Song(videoId = "content://1", title = "Song", artist = "Artist", thumbnailUrl = null).fromCider)
        assertFalse((null as Song?).fromCider)
    }

    @Test
    fun `the same song keeps its id, and another has its own`() {
        val id = playback.toShownSong().videoId
        assertEquals(id, playback.copy(positionMs = 9_000, status = CiderStatus.Paused).toShownSong().videoId)
        assertNotEquals(id, playback.copy(title = "Other").toShownSong().videoId)
    }

    @Test
    fun `with only the link there is nothing to skip to`() {
        val state = CiderState.Showing(playback.copy(canControl = false)).shown()!!
        assertFalse(state.hasNext)
        assertFalse(state.hasPrevious)
    }

    @Test
    fun `the player stays up and says why there is no song`() {
        val idle = CiderState.NothingPlaying().shown()!!
        assertTrue(idle.song.fromCider)
        assertEquals("text ${R.string.cider_nothing_playing}", idle.song!!.artist)
        val lost = CiderState.Failed(CiderProblem.Unreachable).shown()!!
        assertEquals("text ${R.string.cider_unreachable}", lost.song!!.artist)
        assertFalse(lost.isPlaying)
        assertNull(CiderState.Loading.shown())
    }

    @Test
    fun `Cider's queue is shown around the song playing`() {
        val tracks = listOf("Before", "Song", "After").map { CiderTrack(it, "Artist", "Another album", null, 3_725_000) }
        val state = CiderState.Showing(playback).shown()!!
        val shown = state.withQueue(CiderQueue(first = 4, current = 5, tracks = tracks))
        assertEquals(1, shown.queueIndex)
        assertEquals(state.song!!.videoId, shown.queue[1].videoId)
        assertEquals("1:02:05", shown.queue[2].durationText)
        assertTrue(shown.queue.all { it.fromCider && it.localUri == null })
        // Between two songs the queue read last can be one that lacks the new one.
        assertTrue(state.withQueue(CiderQueue(0, 0, tracks.take(1))).queue.isEmpty())
        assertTrue(shown.withQueue(null).queue.isEmpty())
    }

    @Test
    fun `Shift still takes Cider's songs for ones it can't play`() {
        // Its rows are not dimmed for it, but this is what keeps them out of Shift's queue.
        assertTrue(isUnavailable(playback.toShownSong(), emptySet()))
    }

    @Test
    fun `Shift's queue is never measured against the one on screen`() {
        val source = File("src/main/java/app/shift/player/MainActivity.kt").readText()
        assertFalse(source.contains("player.queue.takeIf"))
        assertTrue(source.contains("player.ownQueue.takeIf"))
    }
}
