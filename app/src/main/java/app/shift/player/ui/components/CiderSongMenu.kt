package app.shift.player.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import app.shift.player.R
import app.shift.player.data.cider.CiderAnswer
import app.shift.player.data.cider.CiderRemote
import app.shift.player.data.cider.CiderSongChange
import app.shift.player.data.cider.CiderSongStatus
import app.shift.player.data.model.Song
import app.shift.player.sharedui.resources.choose_lyrics_provider
import app.shift.player.ui.expressive.LocalMenuHasHeader
import app.shift.player.ui.expressive.MenuGroup
import app.shift.player.ui.expressive.MenuHeader
import app.shift.player.ui.expressive.MenuIcons
import app.shift.player.ui.expressive.MenuRow
import app.shift.player.ui.expressive.menuPageTransform
import app.shift.player.ui.expressive.rememberMenuStill
import app.shift.player.ui.player.PlayerBackHandler
import app.shift.player.ui.player.PlayerPlatform
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import app.shift.player.sharedui.resources.Res as SharedRes
import org.jetbrains.compose.resources.stringResource as sharedStringResource

/**
 * The player's menu while it is Cider's: what can be done to its song in the
 * listener's Apple Music, and Shift's own settings for showing it. Nothing here
 * takes the song for one of Shift's, which [SongActionsMenu] is about.
 */
@Composable
internal fun CiderSongMenu(
    song: Song,
    lyricsProvider: LyricsProviderMenuState,
    onLyricsOffset: () -> Unit,
    onNowPlayingLayout: () -> Unit,
    onOpenCider: () -> Unit,
    onDismiss: () -> Unit,
) {
    var choosingLyrics by remember(song.videoId) { mutableStateOf(false) }
    val still = rememberMenuStill()
    val dismiss by rememberUpdatedState(onDismiss)
    // Cider is told "the song playing", so the menu must not outlive the one it was opened on.
    LaunchedEffect(song.videoId) {
        CiderRemote.latest.first { it != null && (it.title != song.title || it.artist != song.artist) }
        dismiss()
    }
    PlayerBackHandler(enabled = choosingLyrics) { choosingLyrics = false }

    AnimatedContent(
        targetState = choosingLyrics,
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = { menuPageTransform(still = still, growFrom = null, shrinkTo = null) },
        label = "ciderMenuPage",
    ) { lyrics ->
        if (lyrics) {
            LyricsProviderPage(
                currentSource = lyricsProvider.currentSource,
                states = lyricsProvider.states,
                onSelect = lyricsProvider.onSelect,
                onBack = { choosingLyrics = false },
            )
        } else {
            Column(Modifier.fillMaxWidth()) {
                if (LocalMenuHasHeader.current) {
                    MenuHeader(artworkUrl = song.thumbnailUrl, subtitle = song.artist, trailing = {}) { colors ->
                        ExplicitSongTitle(
                            song = song,
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = colors.content,
                            badgeColor = colors.contentDim,
                        )
                    }
                }
                MenuGroup {
                    AppleMusicRows(song, onDismiss)
                    MenuRow(stringResource(R.string.now_playing_layout), MenuIcons.Layout, onNowPlayingLayout)
                    MenuRow(
                        label = sharedStringResource(SharedRes.string.choose_lyrics_provider),
                        icon = MenuIcons.Lyrics,
                        value = lyricsProvider.currentSource?.label,
                        onClick = { choosingLyrics = true },
                    )
                    MenuRow(stringResource(R.string.lyrics_offset), MenuIcons.Offset, onLyricsOffset)
                    MenuRow(stringResource(R.string.cider_settings), MenuIcons.Info, onOpenCider)
                }
            }
        }
    }
}

/** Love, suggest less and the library. They change the listener's Apple Music, and only where the computer is in reach. */
@Composable
private fun AppleMusicRows(song: Song, onDismiss: () -> Unit) {
    val inReach = remember(song.videoId) { CiderRemote.latest.value?.canControl == true }
    if (!inReach) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember(song.videoId) { mutableStateOf<CiderSongStatus?>(null) }
    var removing by remember(song.videoId) { mutableStateOf(false) }
    LaunchedEffect(song.videoId) {
        status = (CiderRemote.songStatus(song.title, song.artist) as? CiderAnswer.Ok)?.value
    }
    // Shown at once and taken back if Cider would not have it.
    val change: (CiderSongChange, CiderSongStatus, CiderSongStatus) -> Unit = { asked, before, next ->
        status = next
        scope.launch {
            if (!CiderRemote.change(asked, song.title, song.artist)) {
                status = status?.without(before, next)
                PlayerPlatform.host.showMessage(context.getString(R.string.cider_change_failed))
            }
        }
    }
    val known = status
    val loved = known?.rating == 1
    val disliked = known?.rating == -1
    MenuRow(
        label = stringResource(R.string.cider_love),
        icon = if (loved) MenuIcons.Star else MenuIcons.StarOutline,
        enabled = known != null,
        onClick = {
            known?.let { change(if (loved) CiderSongChange.ClearRating else CiderSongChange.Love, it, it.copy(rating = if (loved) 0 else 1)) }
        },
        modifier = Modifier.semantics { toggleableState = ToggleableState(loved) },
    )
    MenuRow(
        label = stringResource(R.string.cider_dislike),
        icon = MenuIcons.Hide,
        enabled = known != null,
        onClick = {
            if (disliked) {
                known?.let { change(CiderSongChange.ClearRating, it, it.copy(rating = 0)) }
            } else {
                // Cider goes on to the next song by itself. Not in this menu's scope, which ends here.
                CiderRemote.dislike(song.title, song.artist) {
                    PlayerPlatform.host.showMessage(context.getString(R.string.cider_change_failed))
                }
                onDismiss()
            }
        },
        modifier = Modifier.semantics { toggleableState = ToggleableState(disliked) },
    )
    val saved = known?.inLibrary == true
    // Only a song that is there can be asked about: adding it may have failed since the first tap.
    val confirming = removing && saved
    MenuRow(
        // Asked twice, as the song leaves the library's playlists with it.
        label = stringResource(
            when {
                confirming -> R.string.cider_library_confirm
                saved -> R.string.cider_library_remove
                else -> R.string.cider_library_add
            },
        ),
        icon = if (saved) MenuIcons.RemoveFromPlaylist else MenuIcons.AddToPlaylist,
        iconTint = if (confirming) MaterialTheme.colorScheme.error else null,
        enabled = known != null,
        onClick = {
            when {
                known == null -> Unit
                !saved -> {
                    removing = false
                    change(CiderSongChange.AddToLibrary, known, known.copy(inLibrary = true))
                }
                !confirming -> removing = true
                else -> {
                    removing = false
                    change(CiderSongChange.RemoveFromLibrary, known, known.copy(inLibrary = false))
                }
            }
        },
    )
}
