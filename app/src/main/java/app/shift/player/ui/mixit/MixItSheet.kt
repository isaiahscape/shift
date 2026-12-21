/*
 * Shift: the Mix it sheet, opened from the Now Playing menu — the upcoming mix laid
 * out on two decks, where it starts, its length, the BPM mixer, its sound, and a
 * preview.
 *
 * Adapted from the Mix It transition editor in Mochy Music by @realidkroo
 * (https://github.com/realidkroo/Mochy-Music, GPL-3.0; ui/mixit/MixItEditorSheet.kt,
 * ui/mixit/MixItWaveformDeck.kt), rebuilt on Shift's Material 3 Expressive parts.
 * See NOTICE.
 */

package app.shift.player.ui.mixit

import androidx.compose.foundation.background
import app.shift.player.playback.smart.MIX_IT_NUDGE_HELD_MS
import app.shift.player.playback.smart.MIX_IT_NUDGE_MS
import app.shift.player.playback.smart.formatMixSeconds
import app.shift.player.playback.smart.formatMixTime
import app.shift.player.ui.player.rememberMixViewEditing
import app.shift.player.ui.player.MixViewEditing
import app.shift.player.ui.player.MixDeckPalette
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.MixDeck
import app.shift.player.data.settings.MixTransitionView
import app.shift.player.playback.MixItPreviewer
import app.shift.player.playback.smart.MixItBand
import app.shift.player.playback.smart.MixItPair
import app.shift.player.playback.smart.MixItPairs
import app.shift.player.playback.smart.MixItTempo
import app.shift.player.playback.smart.mixItRates
import app.shift.player.ui.expressive.CardGap
import app.shift.player.ui.expressive.ExpressiveChoice
import app.shift.player.ui.expressive.ExpressiveSwitch
import app.shift.player.ui.icons.SfIcons
import app.shift.player.ui.player.MixViewContent
import app.shift.player.ui.player.MixViewRequest
import app.shift.player.ui.player.PlayerPlatform
import app.shift.player.ui.screens.ROW_INSET
import app.shift.player.ui.screens.SettingsGroup
import app.shift.player.ui.screens.SettingsRow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Whether the Mix it sheet has been asked for, from the Now Playing menu. One player, one flag. */
object MixItSheetRequest {
    var open by mutableStateOf(false)
}

/**
 * The Mix it sheet while [MixItSheetRequest] asks for it. Mounted once, by the app,
 * over the player; collects everything itself so nothing around it recomposes.
 */
@Composable
internal fun MixItSheetHost() {
    if (!MixItSheetRequest.open) return
    MixItSheet(onDismiss = { MixItSheetRequest.open = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MixItSheet(onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // The controller lays the next mix out only while someone is looking at it.
    DisposableEffect(Unit) {
        AppSettings.mixViewOpen.value = true
        AppSettings.mixItEditorOpen.value = true
        onDispose {
            AppSettings.mixItEditorOpen.value = false
            // Still open if the mix popup is (see AndroidPlayerHost.setMixViewOpen).
            AppSettings.mixViewOpen.value = MixViewRequest.open
            MixItPreviewer.stop()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = SHEET_MAX_WIDTH)
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp),
            ) {
                MixItSheetContent()
            }
        }
    }
}

@Composable
private fun MixItSheetContent() {
    val on by AppSettings.mixItEnabled.collectAsStateWithLifecycle()
    val blend by AppSettings.smartMixView.collectAsStateWithLifecycle()
    val preview by AppSettings.smartMixPreview.collectAsStateWithLifecycle()
    val view = blend ?: preview

    SettingsGroup(topSpacing = 0.dp) {
        SettingsRow(
            icon = SfIcons.ShowChart,
            title = stringResource(R.string.mix_it_use),
            onClick = { AppSettings.setMixItEnabled(!on) },
            trailing = { ExpressiveSwitch(checked = on, onCheckedChange = AppSettings::setMixItEnabled) },
        )
    }

    if (view == null) {
        NothingNext()
        return
    }

    Decks(view)

    val editing = rememberMixViewEditing(view, PlayerPlatform.host.mixIt) ?: return
    Column(Modifier.alpha(if (on) 1f else 0.6f)) {
        PairSections(view, editing)
        if (!view.editable) {
            Text(
                text = stringResource(R.string.mix_it_mixing_now),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = ROW_INSET + 16.dp, vertical = 10.dp),
            )
        }
        MixItSoundSection(enabled = true, header = stringResource(R.string.mix_it_sound))
    }
}

/** What the sheet says when no mix is coming: no next song, a party, bit-perfect output, a video. */
@Composable
private fun NothingNext() {
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(NOTHING_WAIT_MS)
        waited = true
    }
    Text(
        text = if (waited) stringResource(R.string.mix_it_nothing_next) else stringResource(R.string.mix_it_bpm_waiting),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = ROW_INSET + 16.dp, vertical = 24.dp),
    )
}

/** Both songs' decks as the mix stands, drawn in the app's colours on an Expressive card; drag them to edit. */
@Composable
private fun Decks(view: MixTransitionView) {
    val progress = AppSettings.smartMixProgress.collectAsStateWithLifecycle()
    val shortScreen = LocalConfiguration.current.screenHeightDp < 400
    Box(
        Modifier
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .fillMaxWidth()
            .clip(DeckShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(vertical = if (shortScreen) 8.dp else 14.dp),
    ) {
        MixViewContent(view, progress, live = !view.editable, mixIt = PlayerPlatform.host.mixIt, palette = themeDeckPalette())
    }
}

/**
 * The decks' colours from the theme. The waveforms are neutral greys so the marks stand out
 * whatever the accent — even a black-and-white one: the frame, its start and end lines and the
 * grips in primary, the fade curves in tertiary outlined against the waves, each song's own
 * beat grid across its deck, and the outside of the mix dimmed.
 */
@Composable
private fun themeDeckPalette(): MixDeckPalette {
    val c = MaterialTheme.colorScheme
    return remember(c) {
        val base = c.surfaceContainerHigh
        MixDeckPalette(
            panel = c.surfaceContainerHighest,
            frame = c.primary,
            fader = c.tertiary,
            grip = c.primary,
            gripOutline = c.surface,
            beatLine = c.onSurface,
            title = c.onSurface,
            subtitle = c.onSurfaceVariant,
            chip = c.secondaryContainer,
            chipText = c.onSecondaryContainer,
            playhead = c.onSurface,
            waves = listOf(
                lerp(base, c.onSurfaceVariant, 0.35f),
                lerp(base, c.onSurfaceVariant, 0.55f),
                lerp(base, c.onSurfaceVariant, 0.8f),
            ),
            wholeGrid = true,
            outsideAlpha = 0.4f,
            edgeLines = true,
            faderOutline = c.surface,
            tag = c.primaryContainer,
            tagText = c.onPrimaryContainer,
            windowTint = c.primary.copy(alpha = 0.14f),
        )
    }
}

/** Where it starts and ends, the BPM mixer, the mutes and the preview: this pair's own. */
@Composable
private fun PairSections(view: MixTransitionView, editing: MixViewEditing) {
    val enabled = editing.editable
    val pair = editing.pair
    val outSeconds = view.outgoing.durationMs / 1000.0
    val inSeconds = view.incoming.durationMs / 1000.0

    SettingsGroup(header = stringResource(R.string.mix_it_where_it_starts)) {
        Column(Modifier.alpha(if (enabled) 1f else 0.45f)) {
            TimeRow(
                text = stringResource(R.string.mix_it_starts_at, formatMixTime(editing.start)),
                enabled = enabled && outSeconds > 0.0,
                onNudge = editing::nudgeStart,
            )
            // The whole mix moves, its length kept, and stops at either end of the song.
            WholeSong(view.outgoing, editing.start, editing.end, view.nowSeconds, enabled && outSeconds > 0.0) {
                editing.moveWindow(it - editing.start)
            }
            CardGap()
            TimeRow(
                text = stringResource(
                    R.string.mix_it_ends_at,
                    formatMixTime(editing.end),
                    stringResource(R.string.mix_it_length_seconds, formatMixSeconds(editing.length)),
                ),
                enabled = enabled && outSeconds > 0.0,
                onNudge = editing::nudgeEnd,
            )
            if (pair.lengthMs != null) {
                TextButton(
                    onClick = editing::automaticLength,
                    enabled = enabled,
                    modifier = Modifier.padding(start = ROW_INSET - 8.dp),
                ) { Text(stringResource(R.string.mix_it_length_auto), maxLines = 1) }
            }
            CardGap()
            TimeRow(
                text = stringResource(R.string.mix_it_song2_comes_in_at, formatMixTime(editing.entry)),
                // Nudges work before Song 2's length is known; only its strip needs it.
                enabled = enabled,
                onNudge = editing::nudgeEntry,
            )
            WholeSong(view.incoming, editing.entry, editing.entry + (view.inEnd - view.inStart), null, enabled && inSeconds > 0.0) {
                editing.setEntry(it)
            }
        }
    }

    SettingsGroup(header = stringResource(R.string.mix_it_bpm_mixer)) {
        BpmMixer(view, pair.effectiveTempo, enabled) { editing.savePair(pair.copy(tempo = it)) }
    }

    SettingsGroup(header = stringResource(R.string.mix_it_mute), footer = stringResource(R.string.mix_it_mute_subtitle)) {
        MuteRow(stringResource(R.string.mix_it_song1), pair.outMuted, enabled) { editing.savePair(pair.copy(outMuted = it)) }
        CardGap()
        MuteRow(stringResource(R.string.mix_it_song2), pair.inMuted, enabled) { editing.savePair(pair.copy(inMuted = it)) }
    }

    PreviewRow(enabled)

    if (!pair.isDefault) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextButton(onClick = editing::reset) {
                Icon(SfIcons.Revert, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.mix_it_reset_pair), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A point's time to the millisecond, with an earlier / later nudge either side of nothing but itself. */
@Composable
private fun TimeRow(text: String, enabled: Boolean, onNudge: (Double) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = ROW_INSET, end = ROW_INSET - 4.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        NudgeButton("−", stringResource(R.string.mix_it_earlier), enabled, direction = -1, onNudge = onNudge)
        Spacer(Modifier.width(6.dp))
        NudgeButton("+", stringResource(R.string.mix_it_later), enabled, direction = 1, onNudge = onNudge)
    }
}

/**
 * Moves a point by [MIX_IT_NUDGE_MS] a tap, or [MIX_IT_NUDGE_HELD_MS] every [HOLD_REPEAT_MS]
 * while held past [HOLD_START_MS]. [onNudge] gets seconds, signed by [direction].
 */
@Composable
private fun NudgeButton(label: String, description: String, enabled: Boolean, direction: Int, onNudge: (Double) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var held by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(onNudge)
    LaunchedEffect(pressed) {
        if (!pressed) {
            // The click on release reads [held] first; after that it no longer applies.
            delay(HOLD_CLEAR_MS)
            held = false
            return@LaunchedEffect
        }
        held = false
        delay(HOLD_START_MS)
        held = true
        while (true) {
            latest(direction * MIX_IT_NUDGE_HELD_MS / 1000.0)
            delay(HOLD_REPEAT_MS)
        }
    }
    FilledTonalIconButton(
        onClick = {
            // A tap is one small step; a hold has already stepped on its own.
            if (!held) latest(direction * MIX_IT_NUDGE_MS / 1000.0)
            held = false
        },
        enabled = enabled,
        interactionSource = interaction,
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        // Only the button's description is read out, not the sign.
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.clearAndSetSemantics {})
    }
}

/** A song's whole-length strip with the mix on it, dragged to move it; saved on release. */
@Composable
private fun WholeSong(
    deck: MixDeck,
    start: Double,
    end: Double,
    playhead: Double?,
    enabled: Boolean,
    onSet: (Double) -> Unit,
) {
    val duration = deck.durationMs / 1000.0
    var dragged by remember(start) { mutableStateOf<Double?>(null) }
    var released by remember { mutableStateOf(0) }
    // Every move restarts the wait, so a new drag is never reset under the finger.
    var moves by remember { mutableStateOf(0) }
    LaunchedEffect(released, moves) {
        if (released == 0) return@LaunchedEffect
        delay(SETTLE_MS)
        dragged = null
    }
    val shown = dragged ?: start
    Box(Modifier.padding(start = ROW_INSET, end = ROW_INSET, top = 6.dp, bottom = 12.dp)) {
        SongStrip(
            overview = deck.overview,
            duration = duration,
            start = shown,
            end = shown + (end - start),
            playhead = playhead,
            enabled = enabled,
            onDrag = {
                moves++
                dragged = it.coerceIn(0.0, duration.coerceAtLeast(0.0))
            },
            onRelease = {
                dragged?.let(onSet)
                released++
            },
        )
    }
}

/**
 * The whole song as a loudness outline (a plain bar until it is analysed), with the
 * mix as a highlighted window and Song 1's playhead. Horizontal drags only, so the
 * sheet still scrolls under a vertical swipe.
 */
@Composable
private fun SongStrip(
    overview: FloatArray,
    duration: Double,
    start: Double,
    end: Double,
    playhead: Double?,
    enabled: Boolean,
    onDrag: (Double) -> Unit,
    onRelease: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val track = scheme.surfaceContainerHighest
    val bars = scheme.onSurfaceVariant.copy(alpha = 0.45f)
    val window = scheme.primary
    val now = scheme.tertiary
    val currentStart by rememberUpdatedState(start)
    val currentSpan by rememberUpdatedState(end - start)
    val drag by rememberUpdatedState(onDrag)
    val release by rememberUpdatedState(onRelease)
    Box(
        Modifier
            .fillMaxWidth()
            .height(STRIP_HEIGHT)
            .then(
                if (enabled && duration > 0.0) {
                    Modifier.pointerInput(duration) {
                        var grab = 0.0
                        var at = 0.0
                        detectHorizontalDragGestures(
                            onDragStart = { touch ->
                                val time = touch.x / size.width * duration
                                // Grabbed inside the window: it moves with the finger; outside: it jumps there.
                                grab = if (time in currentStart..(currentStart + currentSpan)) time - currentStart else 0.0
                                at = time - grab
                                drag(at)
                            },
                            onHorizontalDrag = { change, amount ->
                                change.consume()
                                at += amount / size.width * duration
                                drag(at)
                            },
                            onDragEnd = { release() },
                            onDragCancel = { release() },
                        )
                    }
                } else {
                    Modifier
                },
            )
            .drawWithCache {
                val radius = CornerRadius(10.dp.toPx())
                val barWidth = if (overview.isNotEmpty()) size.width / overview.size else 0f
                fun x(t: Double) = if (duration > 0.0) (t / duration).toFloat().coerceIn(0f, 1f) * size.width else 0f
                onDrawBehind {
                    drawRoundRect(track, cornerRadius = radius)
                    overview.forEachIndexed { i, level ->
                        val h = (0.12f + 0.78f * level) * size.height
                        drawRect(
                            bars,
                            topLeft = Offset(i * barWidth + barWidth * 0.15f, (size.height - h) / 2f),
                            size = Size(barWidth * 0.7f, h),
                        )
                    }
                    val left = x(start)
                    val right = maxOf(x(end), left + 4.dp.toPx())
                    drawRoundRect(window.copy(alpha = 0.28f), Offset(left, 0f), Size(right - left, size.height), radius)
                    drawRoundRect(window, Offset(left, 0f), Size(3.dp.toPx(), size.height), CornerRadius(2.dp.toPx()))
                    if (playhead != null && duration > 0.0) {
                        val p = x(playhead)
                        drawRect(now, Offset(p - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
                    }
                }
            },
    )
}


/** Both BPMs and the four ways their tempos can meet, with what that does to the songs. */
@Composable
private fun BpmMixer(view: MixTransitionView, tempo: MixItTempo, enabled: Boolean, onSet: (MixItTempo) -> Unit) {
    val outBpm = view.outgoing.bpm
    val inBpm = view.incoming.bpm
    val known = outBpm > 0.0 && inBpm > 0.0
    Column(Modifier.alpha(if (enabled) 1f else 0.45f).padding(start = ROW_INSET, end = ROW_INSET, top = 12.dp, bottom = 14.dp)) {
        Text(
            text = if (known) stringResource(R.string.mix_it_bpm_pair, bpm(outBpm), bpm(inBpm)) else stringResource(R.string.mix_it_bpm_waiting),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))
        // Selectable before the BPMs are in: the choice is saved, and applies once they are.
        ExpressiveChoice(
            options = listOf(
                stringResource(R.string.mix_it_tempo_blend),
                stringResource(R.string.mix_it_tempo_match1),
                stringResource(R.string.mix_it_tempo_match2),
                stringResource(R.string.mix_it_tempo_original),
            ),
            selectedIndex = TEMPO_CHOICES.indexOf(tempo),
            onSelect = { if (enabled) onSet(TEMPO_CHOICES[it]) },
        )
        if (known && tempo == MixItTempo.BLEND) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.mix_it_tempo_glides),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (known && (tempo == MixItTempo.MATCH_SONG_1 || tempo == MixItTempo.MATCH_SONG_2)) {
            val rates = mixItRates(tempo, outBpm, inBpm)
            val song = stringResource(if (tempo == MixItTempo.MATCH_SONG_1) R.string.mix_it_song2 else R.string.mix_it_song1)
            val rate = rates?.let { if (tempo == MixItTempo.MATCH_SONG_1) it.second else it.first }
            val percent = rate?.let { ((it - 1.0) * 100).roundToInt() }
            Spacer(Modifier.height(8.dp))
            Text(
                text = when {
                    rate == null -> stringResource(R.string.mix_it_tempo_too_far)
                    percent!! >= 0 -> stringResource(R.string.mix_it_tempo_faster, song, percent)
                    else -> stringResource(R.string.mix_it_tempo_slower, song, abs(percent))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** One song's band mutes: lows, mids and highs, each on or off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MuteRow(song: String, muted: Set<MixItBand>, enabled: Boolean, onSet: (Set<MixItBand>) -> Unit) {
    Column(Modifier.alpha(if (enabled) 1f else 0.45f).padding(start = ROW_INSET, end = ROW_INSET, top = 12.dp, bottom = 10.dp)) {
        RowTitle(song, "")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((band, label) in listOf(
                MixItBand.LOWS to R.string.mix_it_band_lows,
                MixItBand.MIDS to R.string.mix_it_band_mids,
                MixItBand.HIGHS to R.string.mix_it_band_highs,
            )) {
                FilterChip(
                    selected = band in muted,
                    onClick = { if (enabled) onSet(if (band in muted) muted - band else muted + band) },
                    label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    enabled = enabled,
                    border = null,
                )
            }
        }
    }
}

/** The tempo buttons, in the order they are shown. */
private val TEMPO_CHOICES = listOf(MixItTempo.BLEND, MixItTempo.MATCH_SONG_1, MixItTempo.MATCH_SONG_2, MixItTempo.ORIGINAL)

/** "Preview this mix": plays it on its own, then gives your music back. */
@Composable
private fun PreviewRow(enabled: Boolean) {
    val state by MixItPreviewer.state.collectAsStateWithLifecycle()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = ROW_INSET + 16.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.active) {
            FilledTonalButton(onClick = MixItPreviewer::stop) {
                Icon(SfIcons.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.mix_it_preview_stop), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(12.dp))
            if (state.preparing) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
            }
        } else {
            Button(onClick = { MixItPreviewer.start() }, enabled = enabled) {
                Icon(SfIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.mix_it_preview), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun bpm(value: Double): String =
    if (abs(value - value.roundToInt()) < 0.05) value.roundToInt().toString() else String.format(Locale.ROOT, "%.1f", value)

private val SHEET_MAX_WIDTH = 640.dp
private val STRIP_HEIGHT = 52.dp
private val DeckShape = RoundedCornerShape(28.dp)

/** A nudge held down: how long before it starts repeating, and how often it repeats. */
private const val HOLD_START_MS = 400L
private const val HOLD_REPEAT_MS = 120L

/** How long after release a hold still counts, so its release is not also a tap. */
private const val HOLD_CLEAR_MS = 300L

/** How long a released drag is shown before the strip follows the saved mix again. */
private const val SETTLE_MS = 1_200L

/** How long the sheet waits on a first plan before saying there is nothing to mix into. */
private const val NOTHING_WAIT_MS = 2_500L
