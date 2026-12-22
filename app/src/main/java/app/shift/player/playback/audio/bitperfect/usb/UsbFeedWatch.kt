package app.shift.player.playback.audio.bitperfect.usb

import dev.usbdac.DacStreamStats
import java.util.Locale

/**
 * Tells why a Direct USB stream ran dry: the player's thread was held up, it had no music to hand
 * over, or the USB side lost data. Watches the two gaps that empty the reserve, over the current
 * and the previous stretch of [roll], since a gap is counted a moment after it happened.
 */
internal class UsbFeedWatch {
    private var lastTickNs = 0L
    private var lastWriteNs = 0L
    private var tickGapNs = 0L
    private var writeGapNs = 0L
    private var earlierTickGapNs = 0L
    private var earlierWriteGapNs = 0L

    /** Playback starts, stops or jumps: time spent there is not a gap. */
    fun reset() {
        lastTickNs = 0L
        lastWriteNs = 0L
        tickGapNs = 0L
        writeGapNs = 0L
        earlierTickGapNs = 0L
        earlierWriteGapNs = 0L
    }

    /** The player's thread came by. */
    fun onTick(nowNs: Long) {
        if (lastTickNs != 0L) tickGapNs = maxOf(tickGapNs, nowNs - lastTickNs)
        if (lastWriteNs != 0L) writeGapNs = maxOf(writeGapNs, nowNs - lastWriteNs)
        lastTickNs = nowNs
    }

    /** The DAC's reserve took music. */
    fun onWrite(nowNs: Long) {
        if (lastWriteNs != 0L) writeGapNs = maxOf(writeGapNs, nowNs - lastWriteNs)
        lastWriteNs = nowNs
    }

    fun roll() {
        earlierTickGapNs = tickGapNs
        earlierWriteGapNs = writeGapNs
        tickGapNs = 0L
        writeGapNs = 0L
    }

    /** One fixed token and the gaps in milliseconds, for a stream whose reserve holds [reserveMs]. */
    fun cause(reserveMs: Long, usbLost: Boolean): String {
        val tickMs = maxOf(tickGapNs, earlierTickGapNs) / 1_000_000L
        val writeMs = maxOf(writeGapNs, earlierWriteGapNs) / 1_000_000L
        // A little less than the reserve is enough to empty one that was not full.
        val enough = reserveMs * 3 / 4
        val cause = when {
            tickMs >= enough -> "player_thread"
            writeMs >= enough -> "no_music"
            usbLost -> "usb"
            else -> "unknown"
        }
        return "cause=$cause threadGapMs=$tickMs writeGapMs=$writeMs"
    }
}

/**
 * The health lines of one stream: one when a count has gone up, and at most one in [MIN_GAP_NS], so
 * a long bad stretch does not push everything else out of the log. Also when the USB thread stayed
 * away for longer than the bus had audio queued: the DAC ran dry then, which no count shows.
 */
internal class UsbHealth {
    private var underruns = 0L
    private var lost = 0L
    private var timeouts = 0L
    private var loopGapUs = 0L
    private var lastLineNs: Long? = null

    /** [force] at the end of a stream, for counts that were held back. */
    fun next(stats: DacStreamStats, nowNs: Long, force: Boolean, cause: (usbLost: Boolean) -> String): String? {
        val queueUs = stats.adaptiveQueueUs
        val busEmpty = queueUs > 0 && stats.maxWorkerLoopGapUs > maxOf(queueUs, loopGapUs)
        if (!busEmpty && stats.underruns <= underruns && stats.lostFrames <= lost && stats.urbTimeouts <= timeouts) {
            return null
        }
        if (!force && lastLineNs?.let { nowNs - it < MIN_GAP_NS } == true) return null
        val usbLost = stats.lostFrames > lost || stats.urbTimeouts > timeouts
        val dry = stats.underruns > underruns
        underruns = stats.underruns
        lost = stats.lostFrames
        timeouts = stats.urbTimeouts
        loopGapUs = maxOf(loopGapUs, stats.maxWorkerLoopGapUs)
        lastLineNs = nowNs
        val rate = if (stats.effectiveRateHz.isFinite() && stats.effectiveRateHz > 0.0) {
            "%.1fHz".format(Locale.ROOT, stats.effectiveRateHz)
        } else {
            "n/a"
        }
        return "usbdac health: underruns=$underruns, lost=$lost, timeouts=$timeouts, " +
            "fbLocked=${stats.feedbackLocked}, effRate=$rate, maxGapUs=${stats.maxWorkerGapUs}, " +
            "buffer=${stats.bufferMs}/${stats.bufferTargetMs}ms, " +
            "busEmpty=${if (busEmpty) "yes" else "no"} loopGapUs=${stats.maxWorkerLoopGapUs} queueUs=$queueUs " +
            "late10=${stats.workerGapOver10ms} late50=${stats.workerGapOver50ms}" +
            if (dry) ", ${cause(usbLost)}" else ""
    }

    companion object {
        const val MIN_GAP_NS = 5_000_000_000L
    }
}

/** The DACs whose release is still under way, and since when. One clock for both ends of the wait. */
internal class UsbReleases(private val clockMs: () -> Long) {
    private val since = java.util.concurrent.ConcurrentHashMap<Int, Long>()

    fun begin(deviceId: Int): Long = clockMs().also { since[deviceId] = it }

    /** Ends the release that began at [startedAt], not one begun since. */
    fun end(deviceId: Int, startedAt: Long) {
        since.remove(deviceId, startedAt)
    }

    fun busyFailure(deviceId: Int) = UsbDirectTransport.busyFailure(since[deviceId], clockMs())
}
