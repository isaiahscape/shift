package app.shift.player.ui.screens

import android.os.SystemClock
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.cider.CiderCommand
import app.shift.player.data.cider.CiderPairing
import app.shift.player.data.cider.CiderPlayback
import app.shift.player.data.cider.CiderProblem
import app.shift.player.data.cider.CiderRemote
import app.shift.player.data.cider.CiderRepeat
import app.shift.player.data.cider.CiderState
import app.shift.player.data.cider.CiderStatus
import app.shift.player.data.cider.ciderLinkUrl
import app.shift.player.data.cider.ciderPcUrl
import app.shift.player.data.settings.AppSettings
import app.shift.player.ui.components.AlertAction
import app.shift.player.ui.components.AlertBody
import app.shift.player.ui.components.AlertButtons
import app.shift.player.ui.components.AlertHeader
import app.shift.player.ui.components.AlertScaffold
import app.shift.player.ui.components.PillTextField
import app.shift.player.ui.components.TextValueAlert
import app.shift.player.ui.components.thumbnailBorder
import app.shift.player.ui.expressive.CardGap
import app.shift.player.ui.graphics.rememberCompactArtworkRequest
import app.shift.player.ui.icons.SfIcons
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val ART_SIZE = 96.dp

/** How long a slider holds a value Cider has not confirmed. */
private const val CIDER_ANSWER_MS = 1_500L

/** What Cider, the desktop player, is playing, with its controls where the computer is paired and in reach. */
@Composable
fun CiderScreen(
    onEditLink: () -> Unit,
    onPair: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val link by AppSettings.ciderLink.collectAsStateWithLifecycle()
    val pc by AppSettings.ciderPc.collectAsStateWithLifecycle()
    val connected = link.isNotEmpty() || pc != null

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        SettingsPageTitle("Cider")
        if (connected) {
            SettingsGroup(topSpacing = 0.dp) { CiderNowPlaying() }
        }
        SettingsGroup(
            footer = stringResource(R.string.cider_footer),
            topSpacing = if (connected) 26.dp else 0.dp,
        ) {
            SettingsRow(
                icon = SfIcons.MusicNote,
                title = stringResource(if (link.isEmpty()) R.string.cider_add_link else R.string.cider_edit_link),
                subtitle = stringResource(R.string.cider_link_subtitle),
                onClick = onEditLink,
            )
            CardGap()
            SettingsRow(
                icon = SfIcons.PlayCircle,
                title = stringResource(R.string.cider_control),
                subtitle = if (pc == null) stringResource(R.string.cider_control_subtitle) else ciderPcStatus(),
                onClick = onPair,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** How the paired computer is doing, in the words of its row. */
@Composable
private fun ciderPcStatus(): String {
    val state by CiderRemote.state.collectAsStateWithLifecycle()
    val problem = (state as? CiderState.Failed)?.problem ?: state.pcProblem
    return stringResource(
        when (problem) {
            CiderProblem.NotPaired -> R.string.cider_pair_again
            CiderProblem.HttpBlocked -> R.string.cider_http_blocked
            CiderProblem.Unreachable -> R.string.cider_pc_away
            else -> if (state == CiderState.Loading) R.string.cast_device_connecting else R.string.connected
        },
    )
}

@Composable
private fun CiderNowPlaying() {
    val state by CiderRemote.state.collectAsStateWithLifecycle()
    when (val shown = state) {
        is CiderState.Showing -> CiderSong(shown.playback)
        CiderState.Loading -> CiderNotice(stringResource(R.string.cast_device_connecting))
        is CiderState.NothingPlaying -> CiderNotice(stringResource(R.string.cider_nothing_playing))
        is CiderState.Failed -> CiderNotice(
            stringResource(
                when (shown.problem) {
                    CiderProblem.Unreachable -> R.string.cider_unreachable
                    CiderProblem.LinkNotFound -> R.string.cider_link_not_found
                    CiderProblem.Unsupported -> R.string.cider_unsupported
                    CiderProblem.NotPaired -> R.string.cider_pair_again
                    CiderProblem.HttpBlocked -> R.string.cider_http_blocked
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
        if (playback.canControl) CiderControls(playback)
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
    var held by remember { mutableStateOf<Float?>(null) }
    val position = held?.let { (it * playback.durationMs).toLong() } ?: playback.positionAt(now)
    if (playback.canControl) {
        CiderSlider(
            value = position.toFloat() / playback.durationMs,
            label = stringResource(R.string.cider_seek),
            onHeld = { held = it },
            onChosen = { CiderRemote.send(CiderCommand.Seek((it * playback.durationMs).toLong())) },
        )
    } else {
        LinearProgressIndicator(
            progress = { position.toFloat() / playback.durationMs },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CiderDetail(DateUtils.formatElapsedTime(position / 1_000))
        // With controls, their own buttons say so.
        val modes = if (playback.canControl) emptyList() else listOfNotNull(
            stringResource(R.string.shuffle).takeIf { playback.shuffle },
            stringResource(R.string.repeat).takeIf { playback.repeat != CiderRepeat.Off },
        )
        Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            if (modes.isNotEmpty()) CiderDetail(modes.joinToString(" · "))
        }
        CiderDetail(DateUtils.formatElapsedTime(playback.durationMs / 1_000))
    }
}

/**
 * A slider that asks once, when it is let go. It then stays where it was put
 * until Cider has had time to answer, rather than jumping back and forth.
 */
@Composable
private fun CiderSlider(
    value: Float,
    label: String,
    onHeld: (Float?) -> Unit,
    onChosen: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var chosen by remember { mutableStateOf<Float?>(null) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(dragging) {
        if (!dragging && chosen != null) {
            delay(CIDER_ANSWER_MS)
            chosen = null
            onHeld(null)
        }
    }
    Slider(
        value = (chosen ?: value).coerceIn(0f, 1f),
        onValueChange = {
            dragging = true
            chosen = it
            onHeld(it)
        },
        onValueChangeFinished = {
            chosen?.let(onChosen)
            dragging = false
        },
        modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
    )
}

@Composable
private fun CiderControls(playback: CiderPlayback) {
    val playing = playback.status == CiderStatus.Playing
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CiderToggle(SfIcons.Shuffle, stringResource(R.string.shuffle), playback.shuffle) {
            CiderRemote.send(CiderCommand.SetShuffle(!playback.shuffle))
        }
        IconButton(onClick = { CiderRemote.send(CiderCommand.Previous) }) {
            Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.widget_previous), Modifier.size(32.dp))
        }
        FilledIconButton(onClick = { CiderRemote.send(CiderCommand.SetPlaying(!playing)) }) {
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(if (playing) R.string.pause else R.string.play),
            )
        }
        IconButton(onClick = { CiderRemote.send(CiderCommand.Next) }) {
            Icon(Icons.Rounded.SkipNext, stringResource(R.string.widget_next), Modifier.size(32.dp))
        }
        CiderToggle(
            icon = if (playback.repeat == CiderRepeat.One) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            label = stringResource(R.string.repeat),
            on = playback.repeat != CiderRepeat.Off,
        ) {
            val next = when (playback.repeat) {
                CiderRepeat.Off -> CiderRepeat.All
                CiderRepeat.All -> CiderRepeat.One
                CiderRepeat.One -> CiderRepeat.Off
            }
            CiderRemote.send(CiderCommand.SetRepeat(next))
        }
    }
    val volume = playback.volume
    if (volume != null) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(SfIcons.VolumeUp, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            CiderSlider(
                value = volume,
                label = stringResource(R.string.cider_volume),
                onHeld = {},
                onChosen = { CiderRemote.send(CiderCommand.SetVolume(it)) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CiderToggle(icon: ImageVector, label: String, on: Boolean, onToggle: () -> Unit) {
    IconToggleButton(checked = on, onCheckedChange = { onToggle() }) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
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

/** Where Shift is paired with, or parted from, the Cider on a computer. */
@Composable
fun CiderPairingAlert(onDismiss: () -> Unit) {
    BackHandler(onBack = onDismiss)
    val scope = rememberCoroutineScope()
    val saved = AppSettings.ciderPc.value
    var address by remember { mutableStateOf(saved?.address.orEmpty()) }
    // Leaving the alert cancels it, and with it the request to Cider.
    var pairing by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<CiderPairing.Reason?>(null) }
    val url = ciderPcUrl(address)
    val wrong = address.isNotBlank() && url == null
    val pair: () -> Unit = {
        if (url != null && !pairing) {
            failure = null
            pairing = true
            scope.launch {
                when (val result = CiderRemote.pair(url)) {
                    is CiderPairing.Paired -> {
                        AppSettings.setCiderPc(result.pc)
                        onDismiss()
                    }
                    is CiderPairing.Failed -> failure = result.reason
                }
                pairing = false
            }
        }
    }
    AlertScaffold(onDismiss = onDismiss) {
        AlertHeader(
            title = stringResource(R.string.cider_control),
            message = stringResource(
                when {
                    pairing -> R.string.cider_pair_waiting
                    wrong -> R.string.cider_address_invalid
                    else -> when (failure) {
                        null -> R.string.cider_pair_message
                        CiderPairing.Reason.Unreachable -> R.string.cider_pair_unreachable
                        CiderPairing.Reason.NotApproved -> R.string.cider_pair_denied
                        CiderPairing.Reason.Busy -> R.string.cider_pair_busy
                        CiderPairing.Reason.HttpBlocked -> R.string.cider_http_blocked
                    }
                },
            ),
            messageColor = if (!pairing && (wrong || failure != null)) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        AlertBody {
            PillTextField(
                value = address,
                onValueChange = {
                    address = it
                    failure = null
                },
                placeholder = "my-pc.local",
                enabled = !pairing,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { pair() }),
            )
        }
        AlertButtons {
            if (saved != null) {
                AlertAction(
                    label = stringResource(R.string.remove),
                    emphasised = false,
                    destructive = true,
                    enabled = !pairing,
                    onClick = {
                        AppSettings.setCiderPc(null)
                        onDismiss()
                    },
                    closes = true,
                )
            }
            AlertAction(label = stringResource(R.string.cancel), emphasised = false, onClick = onDismiss, closes = true)
            AlertAction(
                label = stringResource(R.string.cider_pair),
                emphasised = true,
                enabled = url != null && !pairing,
                onClick = pair,
            )
        }
    }
}
