package app.shift.player.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.shift.player.data.model.ROW_ART_PX
import app.shift.player.data.model.Song
import app.shift.player.data.model.artworkAt
import app.shift.player.data.settings.NowPlayingLayout
import app.shift.player.sharedui.resources.*
import app.shift.player.ui.components.menuAnchor
import app.shift.player.ui.graphics.rememberCompactArtworkRequest
import app.shift.player.ui.haptics.Haptic
import app.shift.player.ui.icons.ShiftIcons
import coil3.compose.AsyncImage
import org.jetbrains.compose.resources.stringResource

/**
 * What the lyrics lie on: [still], the blurred cover, where the layout has not
 * drawn it already, and the platform's moving picture over it once there is one.
 * Gone from the composition while the lyrics are, so nothing moves unseen.
 */
@Composable
internal fun LyricsBackdrop(
    visible: Boolean,
    reduceAnimation: Boolean,
    still: (@Composable (Modifier) -> Unit)?,
) {
    val shown = animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (reduceAnimation) snap() else tween(durationMillis = 280),
        label = "lyricsBackdrop",
    )
    val leaving by remember { derivedStateOf { shown.value > 0f } }
    if (!visible && !leaving) return
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }) {
        still?.invoke(Modifier.fillMaxSize())
        if (!reduceAnimation) PlayerPlatform.host.FluidBackdrop(Modifier.fillMaxSize())
    }
}

/** The song over its lyrics. Its cover is the way back to the player. */
@Composable
internal fun LyricsHeader(
    song: Song,
    liked: Boolean,
    canLike: Boolean,
    onFavorite: () -> Unit,
    onMenu: () -> Unit,
    onClose: () -> Unit,
    /** Where the cover is and how it steps aside as the player closes into the bar. */
    coverModifier: Modifier = Modifier,
) {
    val ink = LocalPlayerAccent.current
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    onClickLabel = stringResource(Res.string.close_lyrics),
                    role = Role.Button,
                    onClick = onClose,
                )
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = coverModifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(ink.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ShiftIcons.MusicNote,
                    contentDescription = null,
                    tint = ink.copy(alpha = 0.75f),
                    modifier = Modifier.size(22.dp),
                )
                AsyncImage(
                    model = rememberCompactArtworkRequest(
                        rememberRemoteArtworkUrl(song)?.artworkAt(ROW_ART_PX),
                        ROW_ART_PX,
                    ),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ink.copy(alpha = 0.74f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (canLike) {
            BottomGlyph(
                icon = if (liked) ShiftIcons.StarFilled else ShiftIcons.Star,
                contentDescription = stringResource(if (liked) Res.string.remove_from_liked else Res.string.like),
                onClick = onFavorite,
                haptic = if (liked) Haptic.ToggleOff else Haptic.ToggleOn,
                iconSize = 24.dp,
            )
        }
        Box(Modifier.menuAnchor()) {
            BottomGlyph(
                icon = Icons.Rounded.MoreHoriz,
                contentDescription = stringResource(Res.string.more),
                onClick = onMenu,
            )
        }
    }
}

/**
 * The controls under the lyrics: where the song is, and the transport between
 * the two playback modes. The volume and the rest of the player's foot stay with
 * the player, to leave the words their room.
 */
@Composable
internal fun LyricsDeck(
    shown: () -> Float,
    durationMs: Long,
    mixing: Boolean,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    isPlaying: Boolean,
    isLoading: Boolean,
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    /** The player these lyrics belong to, whose choice of label its progress bar keeps. */
    layout: NowPlayingLayout,
) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 10.dp)) {
        PlayerScrubber(
            shown = shown,
            durationMs = durationMs,
            mixing = mixing,
            transitionWindow = null,
            onScrub = onScrub,
            onScrubFinished = onScrubFinished,
        ) {
            PlaybackQualityLabel(Modifier.align(Alignment.Center).padding(horizontal = 8.dp), layout = layout)
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BottomGlyph(
                icon = ShiftIcons.Shuffle,
                contentDescription = stringResource(if (shuffleEnabled) Res.string.shuffle_on else Res.string.shuffle_off),
                onClick = onToggleShuffle,
                highlighted = shuffleEnabled,
                haptic = if (shuffleEnabled) Haptic.ToggleOff else Haptic.ToggleOn,
                tapWindowMs = SHUFFLE_TAP_WINDOW_MS,
            )
            Box(Modifier.weight(1f)) {
                TransportRow(
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    previousEnabled = previousEnabled,
                    nextEnabled = nextEnabled,
                    onPrevious = onPrevious,
                    onPlayPause = onPlayPause,
                    onNext = onNext,
                    compact = true,
                )
            }
            BottomGlyph(
                icon = if (repeatMode == RepeatModes.ONE) null else ShiftIcons.Repeat,
                label = if (repeatMode == RepeatModes.ONE) "1" else null,
                contentDescription = stringResource(
                    when (repeatMode) {
                        RepeatModes.ONE -> Res.string.repeat_one
                        RepeatModes.ALL -> Res.string.repeat_all
                        else -> Res.string.repeat_off
                    },
                ),
                onClick = onCycleRepeat,
                highlighted = repeatMode != RepeatModes.OFF,
                haptic = when (repeatMode) {
                    RepeatModes.OFF -> Haptic.ToggleOn
                    RepeatModes.ONE -> Haptic.ToggleOff
                    else -> Haptic.Select
                },
            )
        }
    }
}
