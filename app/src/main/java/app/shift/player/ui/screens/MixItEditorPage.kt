/*
 * Shift: the Mix it editor, where the listener shapes every Automix blend.
 *
 * The curve picture with its four fade handles is adapted from the Mix It
 * transition editor in Mochy Music by @realidkroo
 * (https://github.com/realidkroo/Mochy-Music, GPL-3.0;
 * ui/mixit/MixItWaveformDeck.kt), rebuilt on Shift's Material 3 Expressive
 * settings kit. See NOTICE.
 */

package app.shift.player.ui.screens

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.settings.AppSettings
import app.shift.player.playback.smart.MixItCurves
import app.shift.player.playback.smart.MixItInEffect
import app.shift.player.playback.smart.MixItLength
import app.shift.player.playback.smart.MixItOutEffect
import app.shift.player.playback.smart.MixItPreset
import app.shift.player.playback.smart.MixItShape
import app.shift.player.ui.expressive.CardGap
import app.shift.player.ui.expressive.ExpressiveChoice
import app.shift.player.ui.expressive.ExpressiveSwitch
import app.shift.player.ui.icons.SfIcons
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The Mix it row under Automix in Settings. Its own composable so the giant
 * settings list gains no collectors of its own.
 */
@Composable
internal fun MixItSettingsRow(enabled: Boolean, onOpen: () -> Unit) {
    val on by AppSettings.mixItEnabled.collectAsStateWithLifecycle()
    SettingsRow(
        icon = SfIcons.ShowChart,
        title = stringResource(R.string.mix_it),
        subtitle = stringResource(R.string.mix_it_subtitle),
        // On or Off only: a preset's name, measured before the title, squeezed it on narrow screens.
        value = stringResource(if (on) R.string.mix_it_on else R.string.off),
        enabled = enabled,
        onClick = onOpen,
    )
}

/** The Mix it page: on/off, the curve, presets, length, fades, effects and bass swap. */
@Composable
internal fun MixItEditorPage() {
    val on by AppSettings.mixItEnabled.collectAsStateWithLifecycle()
    val saved by AppSettings.mixIt.collectAsStateWithLifecycle()
    // What the controls show: follows the saved shape, and runs ahead of it while a
    // finger is down so dragging never writes settings on every frame.
    var draft by remember(saved) { mutableStateOf(saved) }
    val save: (MixItShape) -> Unit = { AppSettings.setMixIt(it) }
    val edit: (MixItShape) -> Unit = { save(it.copy(preset = null)) }

    SettingsGroup(topSpacing = 8.dp) {
        SettingsRow(
            icon = SfIcons.ShowChart,
            title = stringResource(R.string.mix_it_use),
            subtitle = stringResource(R.string.mix_it_subtitle),
            onClick = { AppSettings.setMixItEnabled(!on) },
            trailing = { ExpressiveSwitch(checked = on, onCheckedChange = AppSettings::setMixItEnabled) },
        )
    }

    Column(Modifier.alpha(if (on) 1f else 0.6f)) {
        SettingsGroup {
            MixItCurve(
                shape = draft,
                onDrag = { draft = it },
                onRelease = { edit(it) },
            )
        }

        SettingsGroup(header = stringResource(R.string.mix_it_presets)) {
            ExpressiveChoice(
                options = MixItPreset.entries.map { it.label() },
                selectedIndex = draft.preset?.ordinal ?: -1,
                onSelect = { save(MixItPreset.entries[it].shape(draft.length)) },
                modifier = Modifier.padding(ROW_INSET, 14.dp),
            )
        }

        SettingsGroup(header = stringResource(R.string.mix_it_length)) {
            ExpressiveChoice(
                options = MixItLength.entries.map { it.label() },
                selectedIndex = draft.length.ordinal,
                // Length is not part of a preset, so the preset stays picked.
                onSelect = { save(draft.copy(length = MixItLength.entries[it])) },
                modifier = Modifier.padding(ROW_INSET, 14.dp),
            )
        }

        SettingsGroup {
            FadeRangeRow(
                title = stringResource(R.string.mix_it_song1_fade),
                start = draft.outFadeStart,
                end = draft.outFadeEnd,
                onChange = { a, b -> draft = draft.copy(outFadeStart = a, outFadeEnd = b) },
                onDone = { edit(draft) },
            )
            CardGap()
            FadeRangeRow(
                title = stringResource(R.string.mix_it_song2_fade),
                start = draft.inFadeStart,
                end = draft.inFadeEnd,
                onChange = { a, b -> draft = draft.copy(inFadeStart = a, inFadeEnd = b) },
                onDone = { edit(draft) },
            )
        }

        SettingsGroup(footer = stringResource(R.string.mix_it_beat_note)) {
            SettingsRow(icon = SfIcons.Waves, title = stringResource(R.string.mix_it_song1_effect))
            ExpressiveChoice(
                options = MixItOutEffect.entries.map { it.label() },
                selectedIndex = draft.outEffect.ordinal,
                onSelect = { edit(draft.copy(outEffect = MixItOutEffect.entries[it])) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
            CardGap()
            SettingsRow(icon = SfIcons.Waves, title = stringResource(R.string.mix_it_song2_effect))
            ExpressiveChoice(
                options = MixItInEffect.entries.map { it.label() },
                selectedIndex = draft.inEffect.ordinal,
                onSelect = { edit(draft.copy(inEffect = MixItInEffect.entries[it])) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }

        SettingsGroup {
            SettingsRow(
                icon = SfIcons.GraphicEq,
                title = stringResource(R.string.mix_it_bass_swap),
                subtitle = stringResource(R.string.mix_it_bass_swap_subtitle),
                onClick = { edit(draft.copy(bassSwap = !draft.bassSwap)) },
                trailing = {
                    ExpressiveSwitch(
                        checked = draft.bassSwap,
                        onCheckedChange = { edit(draft.copy(bassSwap = it)) },
                    )
                },
            )
            if (draft.bassSwap) {
                CardGap()
                SwapPointRow(
                    swapAt = draft.swapAt,
                    effective = draft.effectiveSwapAt,
                    onChange = { draft = draft.copy(swapAt = it) },
                    onDone = { edit(draft) },
                    onAutomatic = { edit(draft.copy(swapAt = null)) },
                )
            }
        }
    }

    Box(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
        TextButton(onClick = AppSettings::resetMixIt) {
            Icon(SfIcons.Revert, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.mix_it_reset), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Which of the four fade points a finger holds. */
private enum class FadeHandle { OUT_START, OUT_END, IN_START, IN_END }

/**
 * The two faders across the blend: Song 1 falling, Song 2 rising, the bass
 * swap as a dashed line. Each fade's start and end is a handle to drag, kept
 * [MixItShape.MIN_GAP] apart as in Mochy Music's deck.
 */
@Composable
private fun MixItCurve(shape: MixItShape, onDrag: (MixItShape) -> Unit, onRelease: (MixItShape) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val songOne = scheme.primary
    val songTwo = scheme.tertiary
    val guide = scheme.onSurfaceVariant
    val ring = scheme.surfaceContainerHigh
    val height = if (LocalConfiguration.current.screenHeightDp < 400) 140.dp else 180.dp
    val current by rememberUpdatedState(shape)
    val onDragLatest by rememberUpdatedState(onDrag)
    val onReleaseLatest by rememberUpdatedState(onRelease)
    val description = stringResource(R.string.mix_it)

    Column(Modifier.padding(ROW_INSET, 14.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .semantics { contentDescription = description }
                .pointerInput(Unit) {
                    val pad = HANDLE_PAD.toPx()
                    val reach = HANDLE_REACH.toPx()
                    fun xOf(f: Float) = pad + f * (size.width - 2 * pad)
                    fun fractionAt(x: Float) = ((x - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f)
                    // Only a touch that lands on a handle is taken; anything else is left
                    // unconsumed, so the page around the card still scrolls under it.
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var working = current
                        val top = pad
                        val bottom = size.height - pad
                        val points = mapOf(
                            FadeHandle.OUT_START to Offset(xOf(working.outFadeStart), top),
                            FadeHandle.OUT_END to Offset(xOf(working.outFadeEnd), bottom),
                            FadeHandle.IN_START to Offset(xOf(working.inFadeStart), bottom),
                            FadeHandle.IN_END to Offset(xOf(working.inFadeEnd), top),
                        )
                        val handle = points.minByOrNull { (it.value - down.position).getDistance() }
                            ?.takeIf { (it.value - down.position).getDistance() <= reach }?.key
                            ?: return@awaitEachGesture
                        down.consume()
                        var moved = false
                        drag(down.id) { change ->
                            change.consume()
                            moved = true
                            working = working.moved(handle, fractionAt(change.position.x))
                            onDragLatest(working)
                        }
                        // A tap on a handle changes nothing, so it keeps the chosen preset.
                        if (moved) onReleaseLatest(working)
                    }
                }
                .drawWithCache {
                    val pad = HANDLE_PAD.toPx()
                    val left = pad
                    val right = size.width - pad
                    val top = pad
                    val bottom = size.height - pad
                    fun x(f: Float) = left + f * (right - left)
                    fun y(g: Float) = bottom - g * (bottom - top)
                    fun curve(gain: (Float) -> Float): Pair<Path, Path> {
                        val line = Path()
                        val fill = Path().apply { moveTo(left, bottom) }
                        for (i in 0..CURVE_POINTS) {
                            val f = i / CURVE_POINTS.toFloat()
                            val point = Offset(x(f), y(gain(f)))
                            if (i == 0) line.moveTo(point.x, point.y) else line.lineTo(point.x, point.y)
                            fill.lineTo(point.x, point.y)
                        }
                        fill.lineTo(right, bottom)
                        fill.close()
                        return line to fill
                    }
                    val (outLine, outFill) = curve { MixItCurves.outGain(shape, it) }
                    val (inLine, inFill) = curve { MixItCurves.inGain(shape, it) }
                    val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    val dash = Stroke(
                        width = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())),
                    )
                    val swapX = x(shape.effectiveSwapAt)
                    val dot = 8.dp.toPx()
                    val halo = 3.dp.toPx()
                    onDrawBehind {
                        drawLine(guide.copy(alpha = 0.25f), Offset(left, bottom), Offset(right, bottom), 1.dp.toPx())
                        drawLine(guide.copy(alpha = 0.25f), Offset(left, top), Offset(right, top), 1.dp.toPx())
                        drawPath(outFill, songOne.copy(alpha = 0.16f))
                        drawPath(inFill, songTwo.copy(alpha = 0.16f))
                        if (shape.bassSwap) {
                            drawLine(guide.copy(alpha = 0.6f), Offset(swapX, top), Offset(swapX, bottom), dash.width, pathEffect = dash.pathEffect)
                        }
                        drawPath(outLine, songOne, style = stroke)
                        drawPath(inLine, songTwo, style = stroke)
                        fun handle(at: Offset, color: Color) {
                            drawCircle(ring, dot + halo, at)
                            drawCircle(color, dot, at)
                        }
                        handle(Offset(x(shape.outFadeStart), top), songOne)
                        handle(Offset(x(shape.outFadeEnd), bottom), songOne)
                        handle(Offset(x(shape.inFadeStart), bottom), songTwo)
                        handle(Offset(x(shape.inFadeEnd), top), songTwo)
                    }
                },
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SongKey(stringResource(R.string.mix_it_song1), songOne)
            SongKey(stringResource(R.string.mix_it_song2), songTwo)
        }
    }
}

@Composable
private fun SongKey(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** [handle] moved to [fraction], kept inside its partner's [MixItShape.MIN_GAP]. */
private fun MixItShape.moved(handle: FadeHandle, fraction: Float): MixItShape {
    val gap = MixItShape.MIN_GAP
    return when (handle) {
        FadeHandle.OUT_START -> copy(outFadeStart = fraction.coerceIn(0f, (outFadeEnd - gap).coerceAtLeast(0f)))
        FadeHandle.OUT_END -> copy(outFadeEnd = fraction.coerceIn((outFadeStart + gap).coerceAtMost(1f), 1f))
        FadeHandle.IN_START -> copy(inFadeStart = fraction.coerceIn(0f, (inFadeEnd - gap).coerceAtLeast(0f)))
        FadeHandle.IN_END -> copy(inFadeEnd = fraction.coerceIn((inFadeStart + gap).coerceAtMost(1f), 1f))
    }
}

/** One fade's start and end as a range slider: the accessible twin of dragging the handles. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FadeRangeRow(
    title: String,
    start: Float,
    end: Float,
    onChange: (Float, Float) -> Unit,
    onDone: () -> Unit,
) {
    val colors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.primary,
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
    )
    Column(Modifier.padding(start = ROW_INSET, end = ROW_INSET, top = 12.dp, bottom = 4.dp)) {
        RowTitle(title, "${percent(start)} – ${percent(end)}")
        RangeSlider(
            value = start..end,
            onValueChange = { range ->
                // The thumb that moved keeps its partner MIN_GAP away.
                val gap = MixItShape.MIN_GAP
                if (abs(range.start - start) >= abs(range.endInclusive - end)) {
                    onChange(range.start.coerceAtMost(end - gap).coerceAtLeast(0f), end)
                } else {
                    onChange(start, range.endInclusive.coerceAtLeast(start + gap).coerceAtMost(1f))
                }
            },
            onValueChangeFinished = onDone,
            valueRange = 0f..1f,
            colors = colors,
        )
    }
}

/** Where the bass changes hands, or Automatic to follow the fades. */
@Composable
private fun SwapPointRow(
    swapAt: Float?,
    effective: Float,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
    onAutomatic: () -> Unit,
) {
    val colors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.primary,
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
    )
    Column(Modifier.padding(start = ROW_INSET, end = ROW_INSET, top = 12.dp, bottom = 4.dp)) {
        RowTitle(
            stringResource(R.string.mix_it_swap_point),
            if (swapAt == null) stringResource(R.string.mix_it_auto) else percent(effective),
        )
        Slider(
            value = effective,
            onValueChange = { onChange(it.coerceIn(MixItShape.SWAP_MIN, MixItShape.SWAP_MAX)) },
            onValueChangeFinished = onDone,
            valueRange = 0f..1f,
            colors = colors,
        )
        if (swapAt != null) {
            TextButton(onClick = onAutomatic, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.mix_it_auto), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun RowTitle(title: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

private fun percent(fraction: Float): String = "${(fraction * 100).roundToInt()}%"

@Composable
private fun MixItPreset.label(): String = stringResource(
    when (this) {
        MixItPreset.SMOOTH_BLEND -> R.string.mix_it_preset_smooth
        MixItPreset.CLUB_BASS_SWAP -> R.string.mix_it_preset_club
        MixItPreset.ECHO_DROP -> R.string.mix_it_preset_echo
        MixItPreset.FILTER_RIDE -> R.string.mix_it_preset_filter
    },
)

@Composable
private fun MixItLength.label(): String = when (this) {
    MixItLength.AUTO -> stringResource(R.string.mix_it_length_auto)
    else -> stringResource(R.string.mix_it_bars, phraseBars)
}

@Composable
private fun MixItOutEffect.label(): String = stringResource(
    when (this) {
        MixItOutEffect.FADE -> R.string.mix_it_effect_fade
        MixItOutEffect.ECHO -> R.string.mix_it_effect_echo
        MixItOutEffect.LOW_PASS -> R.string.mix_it_effect_low_pass
    },
)

@Composable
private fun MixItInEffect.label(): String = stringResource(
    when (this) {
        MixItInEffect.FADE -> R.string.mix_it_effect_fade
        MixItInEffect.HIGH_PASS -> R.string.mix_it_effect_high_pass
    },
)

private val HANDLE_PAD = 14.dp
private val HANDLE_REACH = 36.dp
private const val CURVE_POINTS = 64
