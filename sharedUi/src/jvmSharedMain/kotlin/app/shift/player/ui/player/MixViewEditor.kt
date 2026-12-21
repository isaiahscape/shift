/*
 * Shift: Mix it, edited right in the mix view — the decks dragged to move where the
 * mix starts, the fade curves' ends dragged to reshape them, the length on the bars
 * pill, and the tempo, band mutes and preview under the decks.
 *
 * Adapted from the Mix It transition editor in Mochy Music by @realidkroo
 * (https://github.com/realidkroo/Mochy-Music, GPL-3.0; ui/mixit/MixItWaveformDeck.kt,
 * ui/mixit/MixItEditorSheet.kt). See NOTICE.
 */

package app.shift.player.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.data.settings.MixTransitionView
import app.shift.player.playback.MixItPreviewState
import app.shift.player.playback.smart.MIX_IT_MAX_BARS
import app.shift.player.playback.smart.MixItBand
import app.shift.player.playback.smart.MixItPair
import app.shift.player.playback.smart.MixItPairs
import app.shift.player.playback.smart.MixItShape
import app.shift.player.playback.smart.MixItTempo
import app.shift.player.sharedui.resources.*
import org.jetbrains.compose.resources.stringResource
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Everything the mix view edits, for one upcoming mix: its pair's settings, the shared
 * shape, and how to save them. Saving anything turns Mix it on — an edit that changed
 * nothing would only confuse.
 */
@Stable
internal class MixViewEditing(
    private val host: MixItHost,
    val view: MixTransitionView,
    val pair: MixItPair,
    val shape: MixItShape,
    private val enabled: Boolean,
) {
    /** Mix it is on, so the curves on the decks are its shape and its handles can be shown on them. */
    val mixItOn: Boolean get() = enabled

    /** Only the mix coming up: one that is playing can no longer change. */
    val editable: Boolean get() = view.editable && view.outId.isNotEmpty() && view.inId.isNotEmpty()

    fun savePair(updated: MixItPair) {
        if (!editable) return
        host.savePair(view.outId, view.inId, updated)
        if (!enabled) host.setEnabled(true)
    }

    fun saveShape(updated: MixItShape) {
        host.saveShape(updated)
        if (!enabled) host.setEnabled(true)
    }

    /** Song 1 or Song 2 moved by [seconds] (positive: later), saved on its own timeline. */
    fun shift(outgoing: Boolean, seconds: Double) {
        if (abs(seconds) < 0.05) return
        // A song whose length is not known yet has no end to keep the mix inside.
        if ((if (outgoing) view.outgoing.durationMs else view.incoming.durationMs) <= 0L) return
        if (outgoing) {
            val latest = (view.outgoing.durationMs / 1000.0 - (view.outEnd - view.outStart) - 0.5)
            val earliest = view.nowSeconds + MIN_AHEAD_SECONDS
            if (latest < earliest) return
            savePair(pair.copy(outStartSeconds = (view.outStart + seconds).coerceIn(earliest, latest)))
        } else {
            val latest = (view.incoming.durationMs / 1000.0 - (view.inEnd - view.inStart) - 1.0).coerceAtLeast(0.0)
            savePair(pair.copy(inCueSeconds = (view.inStart + seconds).coerceIn(0.0, latest)))
        }
    }

    /** The length as the pill shows it: the pair's bars, or the planned mix's rounded to bars. */
    val shownBars: Int get() = pair.bars ?: (view.beats / 4f).roundToInt().coerceIn(1, MIX_IT_MAX_BARS)

    fun setBars(bars: Int?) = savePair(pair.copy(bars = bars?.coerceIn(1, MIX_IT_MAX_BARS)))

    fun startPreview() = host.startPreview()
    fun stopPreview() = host.stopPreview()
    fun openMore() = host.openMore()
    fun reset() = host.resetPair(view.outId, view.inId)

    private companion object {
        /** How far ahead of the playhead Song 1's mix may be put, so it can still be armed. */
        const val MIN_AHEAD_SECONDS = 8.0
    }
}

/** The mix view's editing state for [view], from [host]; null when the platform has no Mix it. */
@Composable
internal fun rememberMixViewEditing(view: MixTransitionView, host: MixItHost?): MixViewEditing? {
    host ?: return null
    val pairs by host.pairs.collectAsStateWithLifecycle()
    val shape by host.shape.collectAsStateWithLifecycle()
    val enabled by host.enabled.collectAsStateWithLifecycle()
    val pair = pairs[MixItPairs.key(view.outId, view.inId)] ?: MixItPair()
    return MixViewEditing(host, view, pair, shape, enabled)
}

/** Under the decks: the tempo, the band mutes, and preview / reset / more. */
@Composable
internal fun MixViewControls(editing: MixViewEditing, preview: MixItPreviewState) {
    val view = editing.view
    val pair = editing.pair
    val usable = editing.editable
    Column(
        Modifier
            .fillMaxWidth()
            .alpha(if (usable) 1f else 0.4f)
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Tempo: both BPMs, then how they meet.
        if (view.outgoing.bpm > 0 && view.incoming.bpm > 0) {
            Text(
                text = stringResource(Res.string.mix_view_bpm_glide, bpmText(view.outgoing.bpm), bpmText(view.incoming.bpm)),
                color = SecondaryText,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ChipRow {
            val tempo = pair.effectiveTempo
            TempoChip(Res.string.mix_view_tempo_blend, tempo == MixItTempo.BLEND, usable) { editing.savePair(pair.copy(tempo = MixItTempo.BLEND)) }
            TempoChip(Res.string.mix_view_tempo_match1, tempo == MixItTempo.MATCH_SONG_1, usable) { editing.savePair(pair.copy(tempo = MixItTempo.MATCH_SONG_1)) }
            TempoChip(Res.string.mix_view_tempo_match2, tempo == MixItTempo.MATCH_SONG_2, usable) { editing.savePair(pair.copy(tempo = MixItTempo.MATCH_SONG_2)) }
            TempoChip(Res.string.mix_view_tempo_original, tempo == MixItTempo.ORIGINAL, usable) { editing.savePair(pair.copy(tempo = MixItTempo.ORIGINAL)) }
        }
        // Mute: each song's lows, mids and highs, switched at the swap.
        MuteRow(Res.string.mix_view_song1, pair.outMuted, usable) { editing.savePair(pair.copy(outMuted = it)) }
        MuteRow(Res.string.mix_view_song2, pair.inMuted, usable) { editing.savePair(pair.copy(inMuted = it)) }
        ChipRow {
            if (preview.active) {
                MixChip(stringResource(Res.string.mix_view_stop), selected = true, enabled = true, onClick = editing::stopPreview)
            } else {
                MixChip(stringResource(Res.string.mix_view_preview), selected = false, enabled = usable, onClick = editing::startPreview)
            }
            if (!pair.isDefault) {
                MixChip(stringResource(Res.string.mix_view_reset), selected = false, enabled = usable, onClick = editing::reset)
            }
            MixChip(stringResource(Res.string.mix_view_more), selected = false, enabled = true, onClick = editing::openMore)
        }
        if (preview.active) {
            PreviewLine(if (preview.preparing) -1f else preview.progress)
        }
    }
}

/** The bars pill, opened: shorter, the length, longer, and back to Automix's own. */
@Composable
internal fun LengthStepper(editing: MixViewEditing) {
    val bars = editing.shownBars
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        MixChip("−", selected = false, enabled = bars > 1) { editing.setBars(bars - 1) }
        Text(
            text = if (bars == 1) stringResource(Res.string.mix_view_one_bar) else stringResource(Res.string.mix_view_bars, bars),
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        MixChip("+", selected = false, enabled = bars < MIX_IT_MAX_BARS) { editing.setBars(bars + 1) }
        MixChip(stringResource(Res.string.mix_view_auto), selected = editing.pair.bars == null, enabled = true) { editing.setBars(null) }
    }
}

@Composable
private fun MuteRow(label: org.jetbrains.compose.resources.StringResource, muted: Set<MixItBand>, enabled: Boolean, onChange: (Set<MixItBand>) -> Unit) {
    ChipRow {
        Text(
            text = stringResource(Res.string.mix_view_mute) + " · " + stringResource(label),
            color = SecondaryText,
            fontSize = 13.sp,
            maxLines = 1,
            modifier = Modifier.padding(end = 4.dp),
        )
        for ((band, name) in listOf(
            MixItBand.LOWS to Res.string.mix_view_lows,
            MixItBand.MIDS to Res.string.mix_view_mids,
            MixItBand.HIGHS to Res.string.mix_view_highs,
        )) {
            MixChip(stringResource(name), selected = band in muted, enabled = enabled) {
                onChange(if (band in muted) muted - band else muted + band)
            }
        }
    }
}

@Composable
private fun TempoChip(label: org.jetbrains.compose.resources.StringResource, selected: Boolean, enabled: Boolean, onClick: () -> Unit) =
    MixChip(stringResource(label), selected, enabled, onClick)

/** A row of chips that scrolls sideways when it does not fit, so no label ever wraps. */
@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

/** The mix view's chip: the bars pill's grey, white when chosen. */
@Composable
internal fun MixChip(text: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        color = if (selected) Color(0xFF151515) else Color.White,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Color.White else ChipColor)
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** The preview's progress, or a sweep while both songs get ready ([progress] < 0). */
@Composable
private fun PreviewLine(progress: Float) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(ChipColor),
    ) {
        if (progress >= 0f && progress > 0.001f) {
            Spacer(
                Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .height(3.dp)
                    .background(FaderColor),
            )
        }
    }
    Spacer(Modifier.width(1.dp))
}

private fun bpmText(bpm: Double): String =
    if (abs(bpm - bpm.roundToInt()) < 0.05) bpm.roundToInt().toString() else String.format(Locale.ROOT, "%.1f", bpm)
