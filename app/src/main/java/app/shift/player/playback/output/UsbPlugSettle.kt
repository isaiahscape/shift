package app.shift.player.playback.output

import app.shift.player.playback.audio.bitperfect.route.AndroidWarmup
import app.shift.player.playback.audio.bitperfect.usb.UsbDirectDevices

/**
 * Turns the burst of events one plugged DAC makes (USB, Android's output, access allowed, and all of
 * them again for a DAC that drops off and comes back) into a single change of output. Until it says
 * so the song plays on through Android, which moves it to the DAC by itself. Runs on one thread.
 */
internal class UsbPlugSettle {
    enum class Step {
        /** No plug is waiting for a decision. */
        IDLE,
        WAIT,
        /** The players stay; the route is applied to them. */
        ROUTE,
        /** An output only new players can use is there. */
        REBUILD,
    }

    /** What can be seen of the DAC now. */
    data class View(
        /** An exclusive output plays already: a song that began meanwhile took it. */
        val exclusivePlaying: Boolean,
        /** The mode and the listener's pick call for an exclusive output. */
        val exclusiveWanted: Boolean,
        val direct: Boolean,
        val permitted: Boolean,
        /** Access is being asked for, or about to be. */
        val awaitingAnswer: Boolean,
        val androidListed: Boolean,
        val androidOffersExclusive: Boolean,
    )

    private var deviceId: Int? = null
    private var attachedAtMs = 0L
    private var firstAttachAtMs = 0L
    private var attaches = 0
    private var listedAtMs: Long? = null
    private var permittedAtMs: Long? = null
    private var droppedAtMs: Long? = null

    val pending: Boolean get() = deviceId != null

    /** [id] is attached. The same one reported twice counts once. */
    fun onAttached(id: Int, nowMs: Long) {
        if (deviceId == id) return
        val cameBack = pending || droppedAtMs?.let { nowMs - it < LIMIT_MS } == true
        if (!cameBack) {
            attaches = 0
            firstAttachAtMs = nowMs
        }
        attaches++
        deviceId = id
        attachedAtMs = nowMs
        listedAtMs = null
        permittedAtMs = null
        droppedAtMs = null
    }

    /** The DAC left. True when it had not been taken up yet, so nothing was playing for it. */
    fun onDetached(nowMs: Long): Boolean {
        val waited = pending
        if (waited) droppedAtMs = nowMs
        deviceId = null
        return waited
    }

    /** New players came for another reason: they get the same time to take the DAC up themselves. */
    fun onPlayersReplaced(nowMs: Long) {
        if (pending) attachedAtMs = nowMs
    }

    /** Whether the DAC is still settling, or dropped off while it was: its outputs come and go. */
    fun isUnsettled(nowMs: Long): Boolean = pending || droppedAtMs?.let { nowMs - it < LIMIT_MS } == true

    fun step(nowMs: Long, view: View): Step {
        if (!pending) return Step.IDLE
        val since = nowMs - attachedAtMs
        if (view.androidListed && listedAtMs == null) listedAtMs = nowMs
        if (view.permitted && permittedAtMs == null) permittedAtMs = nowMs
        return when {
            view.exclusivePlaying -> Step.IDLE
            since < SETTLE_MS -> Step.WAIT
            view.exclusiveWanted && view.direct && view.permitted -> Step.REBUILD
            // However long the dialog stays up: the answer decides.
            view.exclusiveWanted && view.direct && view.awaitingAnswer -> Step.WAIT
            view.exclusiveWanted && view.androidOffersExclusive -> Step.REBUILD
            !view.exclusiveWanted && view.androidListed -> Step.ROUTE
            since >= LIMIT_MS -> Step.ROUTE
            else -> Step.WAIT
        }.also { if (it != Step.WAIT) deviceId = null }
    }

    /** How long until the next look: a dialog may stay up for minutes. */
    fun pollMs(nowMs: Long): Long = if (nowMs - attachedAtMs < LIMIT_MS) POLL_MS else SLOW_POLL_MS

    /** The plug in one line for the log, in fixed tokens and numbers; times count from the first attach. */
    fun summary(nowMs: Long, step: Step): String {
        fun at(ms: Long?) = ms?.let { "+${it - firstAttachAtMs}ms" } ?: "no"
        return "plug: attaches=$attaches listed=${at(listedAtMs)} allowed=${at(permittedAtMs)} " +
            "change=${at(nowMs)} by=${step.name.lowercase(java.util.Locale.ROOT)}"
    }

    companion object {
        const val SETTLE_MS = UsbDirectDevices.ATTACH_SETTLE_MS

        /** Android's own wait for a newly attached device; what it offers by then is all there is. */
        const val LIMIT_MS = AndroidWarmup.WINDOW_MS
        const val POLL_MS = 250L
        const val SLOW_POLL_MS = 1_000L
    }
}
