package app.shift.player.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.data.cider.CiderRemote
import app.shift.player.data.model.LikeStatus
import app.shift.player.data.model.Song
import app.shift.player.data.settings.NowPlayingLayout
import app.shift.player.playback.PlayerReads
import app.shift.player.playback.rememberCiderTransport
import app.shift.player.ui.MainViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Now Playing as Cider's: the same screen, with its controls going to the
 * computer. What is about music on this phone (likes, playlists) has nothing to act on here and does nothing.
 */
@Composable
internal fun CiderNowPlaying(
    song: Song,
    player: PlayerReads,
    viewModel: MainViewModel,
    layout: NowPlayingLayout,
    windowWidth: Dp,
    windowHeight: Dp,
    accountName: String?,
    lyricsOffsetOpen: Boolean,
    onDismissLyricsOffset: () -> Unit,
    onOpenLayoutPicker: () -> Unit,
    onToggleRotate: (() -> Unit)?,
    onOpenMenu: () -> Unit,
    /** Cider's page: its connection is what there is to change about it. */
    onOpenCider: () -> Unit,
    onListenTogether: () -> Unit,
) {
    val transport = rememberCiderTransport()
    val shuffle by remember { CiderRemote.latest.map { it?.shuffle == true }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(CiderRemote.latest.value?.shuffle == true)
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val lyricsSource by viewModel.lyricsSource.collectAsStateWithLifecycle()
    val lyricsProviderStates by viewModel.lyricsProviderStates.collectAsStateWithLifecycle()
    val lyricsChecked by viewModel.lyricsChecked.collectAsStateWithLifecycle()

    NowPlayingScreen(
        // Without the album page the app links a song to: here there is nowhere to go from it.
        song = song.copy(albumId = null),
        layout = layout,
        onOpenLayoutPicker = onOpenLayoutPicker,
        onToggleRotate = onToggleRotate,
        accountName = accountName,
        windowWidth = windowWidth,
        windowHeight = windowHeight,
        isPlaying = player.isPlaying,
        isLoading = player.isLoading,
        position = player.position,
        durationMs = player.durationMs,
        queue = player.queue,
        queueIndex = player.queueIndex,
        hasPrevious = player.hasPrevious,
        hasNext = player.hasNext,
        repeatMode = player.repeatMode,
        shuffleEnabled = shuffle,
        likeStatus = LikeStatus.INDIFFERENT,
        onToggleLike = {},
        onPlayPause = transport::playPause,
        onNext = transport::next,
        onPrevious = transport::previous,
        // Cider starts the song over once it is three seconds in.
        previousRestarts = { player.position.positionMs > 3_000L },
        currentPlaybackSong = { player.song },
        onBlockedControl = transport.blocked,
        onSeek = transport::seek,
        onSeekFraction = transport::seekFraction,
        onToggleShuffle = transport::toggleShuffle,
        onCycleRepeat = transport::cycleRepeat,
        onJumpTo = transport::jumpTo,
        onRemoveFromQueue = transport::remove,
        onMoveInQueue = transport::move,
        onClearQueue = {},
        onOpenMenu = onOpenMenu,
        onOpenAlbum = {},
        onOpenArtist = { _, _ -> },
        onOpenPlaybackSource = onOpenCider,
        onListenTogether = onListenTogether,
        lyrics = lyrics?.takeIf { it == viewModel.lyricsOf(song.videoId) },
        lyricsSource = lyricsSource,
        lyricsProviderStates = lyricsProviderStates,
        onSelectLyricsProvider = viewModel::selectLyricsProvider,
        lyricsUnavailable = lyricsChecked && lyrics.isNullOrEmpty(),
        lyricsOffsetOpen = lyricsOffsetOpen,
        onDismissLyricsOffset = onDismissLyricsOffset,
    )
}
