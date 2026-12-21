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
import app.shift.player.playback.smart.MIX_IT_MAX_BARS
import app.shift.player.playback.smart.MixItBand
import app.shift.player.playback.smart.MixItPair
import app.shift.player.playback.smart.MixItPairs
import app.shift.player.playback.smart.MixItTempo
import app.shift.player.playback.smart.mixItBeatSeconds
import app.shift.player.playback.smart.mixItRates
import app.shift.player.playback.smart.mixItStepSeconds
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
        onDispose {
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

    Column(Modifier.alpha(if (on) 1f else 0.6f)) {
        PairSections(view, enabled = view.editable)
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

/** Both songs' decks as the mix stands, on the player's own dark deck card. */
@Composable
private fun Decks(view: MixTransitionView) {
    val progress = AppSettings.smartMixProgress.collectAsStateWithLifecycle()
    val shortScreen = LocalConfiguration.current.screenHeightDp < 400
    Box(
        Modifier
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .fillMaxWidth()
            .clip(DeckShape)
            .background(DeckColor)
            .padding(vertical = if (shortScreen) 8.dp else 14.dp),
    ) {
        // The same draggable waveforms as the mix view; the sheet has its own controls below.
        MixViewContent(view, progress, live = !view.editable, mixIt = PlayerPlatform.host.mixIt, controls = false)
    }
}

/** Where it starts, its length, the BPM mixer and the preview: this pair's own. */
@Composable
private fun PairSections(view: MixTransitionView, enabled: Boolean) {
    val pairs by AppSettings.mixItPairs.collectAsStateWithLifecycle()
    val pair = pairs[MixItPairs.key(view.outId, view.inId)] ?: MixItPair()
    val save: (MixItPair) -> Unit = { AppSettings.setMixItPair(view.outId, view.inId, it) }
    val outSeconds = view.outgoing.durationMs / 1000.0
    val inSeconds = view.incoming.durationMs / 1000.0
    val fade = view.outEnd - view.outStart
    val beat = mixItBeatSeconds(0.0, view.outgoing.bpm)
    // One bar of each song once its tempo is known; two seconds before that.
    val step = mixItStepSeconds(view.outgoing.bpm)
    val inStep = mixItStepSeconds(view.incoming.bpm)
    val earliest = view.nowSeconds + MIN_AHEAD_SECONDS

    SettingsGroup(header = stringResource(R.string.mix_it_where_it_starts)) {
        Column(Modifier.alpha(if (enabled) 1f else 0.45f)) {
            StartRow(
                label = stringResource(R.string.mix_it_song1_starts_at, clock(view.outStart)),
                deck = view.outgoing,
                windowStart = view.outStart,
                windowEnd = view.outEnd,
                playhead = view.nowSeconds,
                range = earliest..(outSeconds - fade - 0.5).coerceAtLeast(earliest),
                step = step,
                enabled = enabled && outSeconds > 0.0,
                onSet = { save(pair.copy(outStartSeconds = it)) },
            )
            CardGap()
            StartRow(
                label = stringResource(R.string.mix_it_song2_comes_in_at, clock(view.inStart)),
                deck = view.incoming,
                windowStart = view.inStart,
                windowEnd = view.inEnd,
                playhead = null,
                range = 0.0..(inSeconds - (view.inEnd - view.inStart) - 1.0).coerceAtLeast(0.0),
                step = inStep,
                enabled = enabled && inSeconds > 0.0,
                onSet = { save(pair.copy(inCueSeconds = it)) },
            )
        }
    }

    SettingsGroup(header = stringResource(R.string.mix_it_length)) {
        LengthRow(pair.bars, fade, beat, enabled) { save(pair.copy(bars = it)) }
    }

    SettingsGroup(header = stringResource(R.string.mix_it_bpm_mixer)) {
        BpmMixer(view, pair.effectiveTempo, enabled) { save(pair.copy(tempo = it)) }
    }

    SettingsGroup(header = stringResource(R.string.mix_it_mute), footer = stringResource(R.string.mix_it_mute_subtitle)) {
        MuteRow(stringResource(R.string.mix_it_song1), pair.outMuted, enabled) { save(pair.copy(outMuted = it)) }
        CardGap()
        MuteRow(stringResource(R.string.mix_it_song2), pair.inMuted, enabled) { save(pair.copy(inMuted = it)) }
    }

    PreviewRow(enabled)

    if (!pair.isDefault) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextButton(onClick = { AppSettings.resetMixItPair(view.outId, view.inId) }) {
                Icon(SfIcons.Revert, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.mix_it_reset_pair), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * One song's whole-song strip with the mix on it: drag along it, or step a bar at a
 * time, to move where the mix sits. Saved on release; the decks follow on the next plan.
 */
@Composable
private fun StartRow(
    label: String,
    deck: MixDeck,
    windowStart: Double,
    windowEnd: Double,
    playhead: Double?,
    range: ClosedFloatingPointRange<Double>,
    step: Double,
    enabled: Boolean,
    onSet: (Double) -> Unit,
) {
    val duration = deck.durationMs / 1000.0
    var dragged by remember(windowStart) { mutableStateOf<Double?>(null) }
    // A drag that lands back where it was (snapped to the same downbeat, or with Mix it
    // off) never changes [windowStart]: let it go after a moment instead of sticking.
    var released by remember { mutableStateOf(0) }
    LaunchedEffect(released) {
        if (released == 0) return@LaunchedEffect
        delay(SETTLE_MS)
        dragged = null
    }
    val shown = dragged ?: windowStart
    val span = windowEnd - windowStart
    Column(Modifier.padding(start = ROW_INSET, end = ROW_INSET, top = 12.dp, bottom = 12.dp)) {
        RowTitle(label, "")
        Spacer(Modifier.height(10.dp))
        SongStrip(
            overview = deck.overview,
            duration = duration,
            start = shown,
            end = shown + span,
            playhead = playhead,
            enabled = enabled,
            onDrag = { dragged = it.coerceIn(range) },
            onRelease = {
                dragged?.let(onSet)
                released++
            },
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { onSet((windowStart - step).coerceIn(range)) },
                enabled = enabled && windowStart - step >= range.start - 0.01,
            ) { Text(stringResource(R.string.mix_it_earlier), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            FilledTonalButton(
                onClick = { onSet((windowStart + step).coerceIn(range)) },
                enabled = enabled && windowStart + step <= range.endInclusive + 0.01,
            ) { Text(stringResource(R.string.mix_it_later), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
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

/** Automatic, or a number of bars of Song 1 — as long as both songs have room for. */
@Composable
private fun LengthRow(bars: Int?, fade: Double, beat: Double, enabled: Boolean, onSet: (Int?) -> Unit) {
    val shownBars = bars ?: (fade / (4 * beat)).roundToInt().coerceIn(1, MIX_IT_MAX_BARS)
    var dragging by remember(bars) { mutableStateOf<Float?>(null) }
    val value = dragging ?: shownBars.toFloat()
    val colors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.primary,
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
    )
    Column(Modifier.alpha(if (enabled) 1f else 0.45f).padding(start = ROW_INSET, end = ROW_INSET, top = 12.dp, bottom = 8.dp)) {
        ExpressiveChoice(
            options = listOf(
                stringResource(R.string.mix_it_length_auto),
                stringResource(R.string.mix_it_bars, value.roundToInt()),
            ),
            selectedIndex = if (bars == null) 0 else 1,
            onSelect = { if (enabled) onSet(if (it == 0) null else shownBars) },
        )
        Spacer(Modifier.height(6.dp))
        RowTitle(stringResource(R.string.mix_it_bars, value.roundToInt()), clock(value.roundToInt() * 4 * beat))
        Slider(
            value = value,
            onValueChange = { dragging = it.roundToInt().toFloat() },
            onValueChangeFinished = { dragging?.let { onSet(it.roundToInt()) } },
            valueRange = 1f..MIX_IT_MAX_BARS.toFloat(),
            enabled = enabled,
            colors = colors,
        )
    }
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

private fun clock(seconds: Double): String {
    val whole = seconds.coerceAtLeast(0.0).roundToInt()
    return String.format(Locale.ROOT, "%d:%02d", whole / 60, whole % 60)
}

private fun bpm(value: Double): String =
    if (abs(value - value.roundToInt()) < 0.05) value.roundToInt().toString() else String.format(Locale.ROOT, "%.1f", value)

private val SHEET_MAX_WIDTH = 640.dp
private val STRIP_HEIGHT = 52.dp
private val DeckShape = RoundedCornerShape(28.dp)

/** The player's deck card colour, so the decks read as they do in the mix view. */
private val DeckColor = Color(0xFF0D0D0D)

/** How far ahead of the playhead Song 1's mix may be put, so it can still be armed. */
private const val MIN_AHEAD_SECONDS = 8.0

/** How long a released drag is shown before the strip follows the saved mix again. */
private const val SETTLE_MS = 1_200L

/** How long the sheet waits on a first plan before saying there is nothing to mix into. */
private const val NOTHING_WAIT_MS = 2_500L
