package app.shift.player.playback

import android.content.Context
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import app.shift.player.R
import app.shift.player.data.cider.CiderCommand
import app.shift.player.data.cider.CiderPlayback
import app.shift.player.data.cider.CiderProblem
import app.shift.player.data.cider.CiderQueue
import app.shift.player.data.cider.CiderRemote
import app.shift.player.data.cider.CiderRepeat
import app.shift.player.data.cider.CiderState
import app.shift.player.data.cider.CiderStatus
import app.shift.player.data.cider.CiderTrack
import app.shift.player.data.model.PlaybackSourceType
import app.shift.player.data.model.Song
import app.shift.player.ui.player.PlayerPlatform
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val CIDER_SONG_ID = "cider-"

/** Whether this only stands for what Cider is playing. Such a song has no file and never enters a queue. */
internal val Song?.fromCider: Boolean get() = this != null && isCiderSong(videoId)

internal fun isCiderSong(videoId: String): Boolean = videoId.startsWith(CIDER_SONG_ID)

/**
 * The player the screens draw: Shift's own, or Cider's while it is picked as
 * the output. The service is told nothing of Cider, so its queue, history,
 * scrobbles and party carry on knowing Shift's music alone.
 */
@Composable
fun rememberShownPlayer(controller: MediaController?): PlayerReads {
    val own = rememberPlayerReads(controller)
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val cider = remember { mutableStateOf<PlayerState?>(null) }

    // Collected here rather than read as state: nothing of it may recompose the caller.
    LaunchedEffect(lifecycle, context) {
        val position = PlaybackPosition()
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { followCider(context, position, cider) }
    }
    LaunchedEffect(controller) {
        val player = controller ?: return@LaunchedEffect
        CiderRemote.inPlayer.collectLatest { picked ->
            if (!picked) return@collectLatest
            player.pause()
            // Music started in Shift after that is Shift taking the player back.
            snapshotFlow { own.isPlaying }.dropWhile { it }.first { it }
            CiderRemote.leavePlayer()
        }
    }
    return remember(own) { PlayerReads(derivedStateOf { cider.value ?: own.value }, own) }
}

private suspend fun followCider(context: Context, position: PlaybackPosition, shown: MutableState<PlayerState?>) {
    CiderRemote.inPlayer.collectLatest { picked ->
        if (!picked) {
            shown.value = null
            return@collectLatest
        }
        if (shown.value == null) {
            position.report(0L)
            shown.value = idleCider(position, context.getString(R.string.cast_device_connecting)).copy(isLoading = true)
        }
        coroutineScope {
            launch { CiderRemote.keepQueue() }
            launch { CiderRemote.queue.collect { queue -> shown.value = shown.value?.withQueue(queue) } }
            launch { followSong(context, position, shown) }
        }
    }
}

private suspend fun followSong(context: Context, position: PlaybackPosition, shown: MutableState<PlayerState?>) {
    CiderRemote.state.collectLatest { state ->
        val next = state.toPlayerState(position) { context.getString(it) }?.withQueue(CiderRemote.queue.value)
            ?: return@collectLatest
        val playback = (state as? CiderState.Showing)?.playback
        val now = playback?.positionAt(SystemClock.elapsedRealtime()) ?: 0L
        // Anything but time passing is a jump, which is what lets the lyrics follow it backwards.
        if (shown.value?.song?.videoId != next.song?.videoId ||
            abs(now - position.expectedNow(shown.value?.isPlaying == true)) > JUMP_MS
        ) {
            position.seeks++
        }
        position.report(now, isPlaying = next.isPlaying)
        shown.value = next
        while (playback != null && next.isPlaying) {
            delay(TICK_MS)
            position.report(playback.positionAt(SystemClock.elapsedRealtime()), isPlaying = true)
        }
    }
}

private fun PlaybackPosition.expectedNow(playing: Boolean): Long =
    positionMs + if (playing) (System.nanoTime() - sampledAtNanos) / 1_000_000 else 0L

/** Null while there is no answer yet: whatever is up stays up. */
internal fun CiderState.toPlayerState(position: PlaybackPosition, text: (Int) -> String): PlayerState? = when (this) {
    CiderState.Loading -> null
    is CiderState.NothingPlaying -> idleCider(position, text(R.string.cider_nothing_playing))
    is CiderState.Failed -> idleCider(position, text(problem.message))
    is CiderState.Showing -> PlayerState(
        song = playback.toShownSong(),
        isPlaying = playback.status == CiderStatus.Playing,
        position = position,
        durationMs = playback.durationMs,
        repeatMode = when (playback.repeat) {
            CiderRepeat.Off -> Player.REPEAT_MODE_OFF
            CiderRepeat.One -> Player.REPEAT_MODE_ONE
            CiderRepeat.All -> Player.REPEAT_MODE_ALL
        },
        hasPrevious = playback.canControl,
        hasNext = playback.canControl,
    )
}

/**
 * With Cider's queue around the song playing. It is for the screens alone:
 * what Shift adds to its own is measured against [PlayerReads.ownQueue].
 */
internal fun PlayerState.withQueue(queue: CiderQueue?): PlayerState {
    val row = song?.let { queue?.rowOf(it.title, it.artist) } ?: -1
    if (queue == null || row < 0) return copy(queue = emptyList(), queueIndex = 0)
    return copy(queue = queue.shownSongs(), queueIndex = row)
}

/** The same list for the same queue: this is asked for with every answer of Cider's. */
private fun CiderQueue.shownSongs(): List<Song> {
    shownQueue?.let { (tracks, songs) -> if (tracks === this.tracks) return songs }
    return tracks.map { it.toShownSong() }.also { shownQueue = tracks to it }
}

@Volatile
private var shownQueue: Pair<List<CiderTrack>, List<Song>>? = null

/** Keeps the player up while Cider has no song, so that another output can still be picked in it. */
private fun idleCider(position: PlaybackPosition, notice: String) = PlayerState(
    song = Song(videoId = CIDER_SONG_ID + "idle", title = "Cider", artist = notice, thumbnailUrl = null),
    position = position,
)

/** By name, as that is all the player, the library and the queue agree on. */
private fun shownId(title: String, artist: String) = CIDER_SONG_ID + Integer.toHexString("$title\n$artist".hashCode())

internal fun CiderTrack.toShownSong() = Song(
    videoId = shownId(title, artist),
    title = title,
    artist = artist,
    thumbnailUrl = artworkUrl,
    durationText = durationMs.takeIf { it > 0 }?.let(::clock),
    albumName = album.ifEmpty { null },
)

private fun clock(ms: Long): String {
    val seconds = ms / 1_000
    val rest = "${seconds / 60 % 60}:${(seconds % 60).toString().padStart(2, '0')}"
    return if (seconds < 3_600) rest else "${seconds / 3_600}:${rest.padStart(5, '0')}"
}

internal fun CiderPlayback.toShownSong() = Song(
    videoId = shownId(title, artist),
    title = title,
    artist = artist,
    thumbnailUrl = artworkUrl,
    albumName = album.ifEmpty { null },
    playbackSource = "Cider",
    playbackSourceType = PlaybackSourceType.BROWSE,
)

@get:StringRes
internal val CiderProblem.message: Int
    get() = when (this) {
        CiderProblem.Unreachable -> R.string.cider_unreachable
        CiderProblem.LinkNotFound -> R.string.cider_link_not_found
        CiderProblem.Unsupported -> R.string.cider_unsupported
        CiderProblem.NotPaired -> R.string.cider_pair_again
        CiderProblem.NotAllowed -> R.string.cider_scan_again
    }

/** The player's buttons, sent to Cider. With only the public link there is nobody to send them to: [blocked] says so. */
internal class CiderTransport(val blocked: () -> Unit) {
    fun playPause() = send { CiderCommand.SetPlaying(it.status != CiderStatus.Playing) }
    fun next() = send { CiderCommand.Next }
    fun previous() = send { CiderCommand.Previous }
    fun seek(positionMs: Long) = send { CiderCommand.Seek(positionMs.coerceIn(0L, it.durationMs.coerceAtLeast(0L))) }
    fun seekFraction(fraction: Float) = send { CiderCommand.Seek((fraction.coerceIn(0f, 1f) * it.durationMs).toLong()) }
    fun toggleShuffle() = send { CiderCommand.SetShuffle(!it.shuffle) }
    fun cycleRepeat() = send {
        CiderCommand.SetRepeat(
            when (it.repeat) {
                CiderRepeat.Off -> CiderRepeat.All
                CiderRepeat.All -> CiderRepeat.One
                CiderRepeat.One -> CiderRepeat.Off
            },
        )
    }

    /** Rows of the queue as shown; Cider counts from the start of all of it. */
    fun jumpTo(row: Int) = send(row) { CiderCommand.Jump(it) }
    fun remove(row: Int) = send(row) { CiderCommand.Remove(it) }
    fun move(from: Int, to: Int) {
        val queue = CiderRemote.queue.value ?: return
        send { CiderCommand.Move(queue.first + from, queue.first + to) }
    }

    private fun send(row: Int, command: (Int) -> CiderCommand) {
        val queue = CiderRemote.queue.value ?: return
        send { command(queue.first + row) }
    }

    private fun send(command: (CiderPlayback) -> CiderCommand) {
        val playback = CiderRemote.latest.value?.takeIf { it.canControl }
        if (playback == null) blocked() else CiderRemote.send(command(playback))
    }
}

@Composable
internal fun rememberCiderTransport(): CiderTransport {
    val context = LocalContext.current
    return remember(context) {
        CiderTransport { PlayerPlatform.host.showMessage(context.getString(R.string.cider_view_only)) }
    }
}

private const val TICK_MS = 500L
private const val JUMP_MS = 1_500L
