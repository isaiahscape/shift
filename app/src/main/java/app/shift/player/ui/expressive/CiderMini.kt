package app.shift.player.ui.expressive

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.data.cider.CiderRemote
import app.shift.player.playback.fromCider
import app.shift.player.playback.rememberCiderTransport
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The same mini player with its buttons going to Cider, while it is Cider's song that it shows. */
@Composable
internal fun MiniPlayerControls.orCider(): MiniPlayerControls {
    if (!song.fromCider) return this
    val transport = rememberCiderTransport()
    val canControl by remember { CiderRemote.latest.map { it?.canControl == true }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(CiderRemote.latest.value?.canControl == true)
    return MiniPlayerControls(
        song = song,
        isPlaying = isPlaying,
        isLoading = isLoading,
        position = position,
        durationMs = durationMs,
        onPlayPause = transport::playPause,
        onNext = transport::next,
        onPrevious = transport::previous,
        onExpand = onExpand,
        locked = !canControl,
        onBlocked = transport.blocked,
        dock = dock,
        pull = pull,
        active = active,
        autoMixArtwork = null,
        onToggleLike = null,
    )
}
