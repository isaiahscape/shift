package app.shift.player.ui.screens

import android.os.SystemClock
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.cider.CiderPlayback
import app.shift.player.data.cider.CiderProblem
import app.shift.player.data.cider.CiderRemote
import app.shift.player.data.cider.CiderState
import app.shift.player.data.cider.CiderStatus
import app.shift.player.data.cider.ciderLinkUrl
import app.shift.player.data.settings.AppSettings
import app.shift.player.ui.components.TextValueAlert
import app.shift.player.ui.components.thumbnailBorder
import app.shift.player.ui.graphics.rememberCompactArtworkRequest
import app.shift.player.ui.icons.SfIcons
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay

private val ART_SIZE = 96.dp

/** What Cider, the desktop player, is playing. It only shows: the link has no controls. */
@Composable
fun CiderScreen(
    onEditLink: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val link by AppSettings.ciderLink.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        SettingsPageTitle("Cider")
        if (link.isNotEmpty()) {
            SettingsGroup(topSpacing = 0.dp) { CiderNowPlaying() }
        }
        SettingsGroup(
            footer = stringResource(R.string.cider_footer),
            topSpacing = if (link.isEmpty()) 0.dp else 26.dp,
        ) {
            SettingsRow(
                icon = if (link.isEmpty()) SfIcons.MusicNote else SfIcons.Pencil,
                title = stringResource(if (link.isEmpty()) R.string.tap_to_connect else R.string.cider_edit_link),
                onClick = onEditLink,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun CiderNowPlaying() {
    val state by CiderRemote.state.collectAsStateWithLifecycle()
    when (val shown = state) {
        is CiderState.Showing -> CiderSong(shown.playback)
        CiderState.Loading -> CiderNotice(stringResource(R.string.cast_device_connecting))
        CiderState.NothingPlaying -> CiderNotice(stringResource(R.string.cider_nothing_playing))
        is CiderState.Failed -> CiderNotice(
            stringResource(
                when (shown.problem) {
                    CiderProblem.Unreachable -> R.string.cider_unreachable
                    CiderProblem.LinkNotFound -> R.string.cider_link_not_found
                    CiderProblem.Unsupported -> R.string.cider_unsupported
                },
            ),
        )
    }
}

@Composable
private fun CiderNotice(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(ROW_INSET),
    )
}

@Composable
private fun CiderSong(playback: CiderPlayback) {
    Column(Modifier.fillMaxWidth().padding(ROW_INSET)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CiderArtwork(playback.artworkUrl)
            Spacer(Modifier.width(ICON_GAP))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        when (playback.status) {
                            CiderStatus.Playing -> R.string.cider_playing
                            CiderStatus.Paused -> R.string.cider_paused
                            CiderStatus.LastPlayed -> R.string.cider_last_played
                        },
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = playback.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                listOf(playback.artist, playback.album).filter { it.isNotBlank() }.forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (playback.status != CiderStatus.LastPlayed && playback.durationMs > 0) {
            Spacer(Modifier.height(16.dp))
            CiderProgress(playback)
        }
    }
}

@Composable
private fun CiderArtwork(url: String?) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(ART_SIZE)
            .clip(shape)
            .background(MaterialTheme.colorScheme.outlineVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = SfIcons.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
        )
        if (url != null) {
            AsyncImage(
                model = rememberCompactArtworkRequest(url, with(LocalDensity.current) { ART_SIZE.roundToPx() }),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().thumbnailBorder(shape),
            )
        }
    }
}

/** The only part that moves between two answers, so the only part redrawn. */
@Composable
private fun CiderProgress(playback: CiderPlayback) {
    var now by remember(playback) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(playback) {
        while (playback.status == CiderStatus.Playing) {
            now = SystemClock.elapsedRealtime()
            delay(500)
        }
    }
    val position = playback.positionAt(now)
    LinearProgressIndicator(
        progress = { position.toFloat() / playback.durationMs },
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CiderDetail(DateUtils.formatElapsedTime(position / 1_000))
        val modes = listOfNotNull(
            stringResource(R.string.shuffle).takeIf { playback.shuffle },
            stringResource(R.string.repeat).takeIf { playback.repeat },
        )
        Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            if (modes.isNotEmpty()) CiderDetail(modes.joinToString(" · "))
        }
        CiderDetail(DateUtils.formatElapsedTime(playback.durationMs / 1_000))
    }
}

@Composable
private fun CiderDetail(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Where the public link is pasted, changed or removed. */
@Composable
fun CiderLinkAlert(onDismiss: () -> Unit) {
    BackHandler(onBack = onDismiss)
    val saved = AppSettings.ciderLink.value
    var input by remember { mutableStateOf(saved) }
    val url = ciderLinkUrl(input)
    TextValueAlert(
        title = "Cider",
        message = stringResource(
            if (input.isNotBlank() && url == null) R.string.cider_link_invalid else R.string.cider_link_message,
        ),
        placeholder = stringResource(R.string.cider_link_placeholder),
        value = input,
        onValueChange = { input = it },
        onSave = {
            if (url != null) {
                AppSettings.setCiderLink(url.toString())
                onDismiss()
            }
        },
        onDismiss = onDismiss,
        saveEnabled = url != null,
        onRemove = if (saved.isEmpty()) null else {
            {
                AppSettings.setCiderLink("")
                onDismiss()
            }
        },
    )
}
