/*
 * Shift: Mix it's editing on the decks — where the mix starts and ends, where Song 2
 * comes in, the fade curves — with the rules every editor saves through. The decks
 * draw in the mix view's own look or the app's, by palette; the Mix it sheet is the
 * editor that holds them.
 *
 * Adapted from the Mix It transition editor in Mochy Music by @realidkroo
 * (https://github.com/realidkroo/Mochy-Music, GPL-3.0; ui/mixit/MixItWaveformDeck.kt,
 * ui/mixit/MixItEditorSheet.kt). See NOTICE.
 */

package app.shift.player.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.data.settings.MixTransitionView
import app.shift.player.playback.smart.MIX_IT_MAX_LENGTH_MS
import app.shift.player.playback.smart.MIX_IT_MIN_LENGTH_MS
import app.shift.player.playback.smart.MixItPair
import app.shift.player.playback.smart.MixItPairs
import app.shift.player.playback.smart.MixItShape
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Everything an editor changes for one upcoming mix: its pair's settings, the shared
 * shape, and how to save them, to the millisecond. Saving anything turns Mix it on — an
 * edit that changed nothing would only confuse.
 *
 * Positions read from what is saved first, then from the plan: a run of quick nudges
 * adds up even before the plan has caught up with the first of them.
 */
@Stable
class MixViewEditing internal constructor(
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

    /** The earliest Song 1's mix may start: a little past the playhead, so it can still be armed. */
    val earliestStart: Double get() = view.nowSeconds + MIN_AHEAD_SECONDS

    /** Where Song 1's mix starts, in seconds: as saved, or as planned. */
    val start: Double
        get() = pair.outStartSeconds?.takeIf { it >= earliestStart } ?: view.outStart

    /** How long the mix runs, in seconds: as saved, or as planned. */
    val length: Double
        get() = pair.lengthMs?.let { it / 1000.0 } ?: (view.outEnd - view.outStart)

    /** Where the mix ends on Song 1. */
    val end: Double get() = start + length

    /** Where Song 2 comes in, in seconds: as saved, or as planned. */
    val entry: Double get() = pair.inCueSeconds ?: view.inStart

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
        if (abs(seconds) < MIN_MOVE_SECONDS) return
        if (outgoing) moveWindow(seconds) else setEntry(entry + seconds)
    }

    /**
     * Song 1's mix from [start] to [end], to the millisecond: kept inside the song, ahead of
     * the playhead, and at least [MIX_IT_MIN_LENGTH_MS] long.
     */
    fun setWindow(start: Double, end: Double) {
        val duration = knownLength(view.outgoing.durationMs)
        val shortest = MIX_IT_MIN_LENGTH_MS / 1000.0
        val latestEnd = duration - END_ROOM_SECONDS
        // No room left for even the shortest mix ahead of the playhead: nothing to place.
        if (latestEnd - shortest < earliestStart) return
        val from = start.coerceIn(earliestStart, latestEnd - shortest)
        val to = end.coerceIn(from + shortest, latestEnd)
        val lengthMs = ((to - from) * 1000).roundToLong().coerceIn(MIX_IT_MIN_LENGTH_MS, MIX_IT_MAX_LENGTH_MS)
        savePair(pair.copy(outStartSeconds = from, lengthMs = lengthMs, bars = null))
    }

    /** Song 1's whole mix moved by [seconds], its length kept; it stops at either end rather than shrinking. */
    fun moveWindow(seconds: Double) {
        val duration = knownLength(view.outgoing.durationMs)
        val latestStart = duration - END_ROOM_SECONDS - length
        if (latestStart < earliestStart) return
        val from = (start + seconds).coerceIn(earliestStart, latestStart)
        if (abs(from - start) < MIN_MOVE_SECONDS) return
        setWindow(from, from + length)
    }

    /**
     * Where Song 2 comes in, to the millisecond. Below 0 the window starts before Song 2
     * does, which then comes in partway into the mix — at most up to the shortest mix
     * before the window's end.
     */
    fun setEntry(seconds: Double) {
        val duration = knownLength(view.incoming.durationMs)
        val ratio = (view.inEnd - view.inStart) / (view.outEnd - view.outStart).coerceAtLeast(0.001)
        val latest = (duration - length * ratio - 1.0).coerceAtLeast(0.0)
        val earliest = -(length - MIX_IT_MIN_LENGTH_MS / 1000.0).coerceAtLeast(0.0) * ratio
        savePair(pair.copy(inCueSeconds = seconds.coerceIn(earliest, latest)))
    }

    /** Nudges: the start alone, the end alone (the length follows), or Song 2's entry, by [seconds]. */
    fun nudgeStart(seconds: Double) = setWindow(start + seconds, end)
    fun nudgeEnd(seconds: Double) = setWindow(start, end + seconds)
    fun nudgeEntry(seconds: Double) = setEntry(entry + seconds)

    /** Back to Automix's own length, keeping where the mix starts. */
    fun automaticLength() = savePair(pair.copy(lengthMs = null, bars = null))

    fun reset() = host.resetPair(view.outId, view.inId)

    /**
     * A song's length in seconds; one not known yet (a fresh file not analysed or loaded)
     * is no limit here — playback keeps the mix inside the song once it knows.
     */
    private fun knownLength(durationMs: Long): Double =
        if (durationMs > 0L) durationMs / 1000.0 else UNKNOWN_LENGTH_SECONDS

    private companion object {
        /** Stands in for a length not known yet: far longer than any song. */
        const val UNKNOWN_LENGTH_SECONDS = 24.0 * 3600

        /** How far ahead of the playhead Song 1's mix may be put, so it can still be armed. */
        const val MIN_AHEAD_SECONDS = 8.0

        /** Room left after the mix so it ends before Song 1 does. */
        const val END_ROOM_SECONDS = 0.5

        /** A move smaller than a millisecond is no move. */
        const val MIN_MOVE_SECONDS = 0.001
    }
}

/** An editor's state for [view], from [host]; null when the platform has no Mix it. */
@Composable
fun rememberMixViewEditing(view: MixTransitionView, host: MixItHost?): MixViewEditing? {
    host ?: return null
    val pairs by host.pairs.collectAsStateWithLifecycle()
    val shape by host.shape.collectAsStateWithLifecycle()
    val enabled by host.enabled.collectAsStateWithLifecycle()
    val pair = pairs[MixItPairs.key(view.outId, view.inId)] ?: MixItPair()
    return MixViewEditing(host, view, pair, shape, enabled)
}
