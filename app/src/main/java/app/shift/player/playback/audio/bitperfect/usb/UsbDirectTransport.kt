package app.shift.player.playback.audio.bitperfect.usb

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.media.AudioDeviceInfo
import app.shift.player.data.AppDiagnostics
import app.shift.player.data.settings.AppSettings
import app.shift.player.playback.audio.bitperfect.BitPerfectDriver
import app.shift.player.playback.audio.bitperfect.BitPerfectPcm
import app.shift.player.playback.audio.bitperfect.BitPerfectTransport
import app.shift.player.playback.audio.bitperfect.BitPerfectTransportException
import app.shift.player.playback.audio.bitperfect.DacMemory
import app.shift.player.playback.audio.bitperfect.DacVolume
import app.shift.player.playback.audio.bitperfect.FailureKind
import app.shift.player.playback.audio.bitperfect.HealthSnapshot
import app.shift.player.playback.audio.bitperfect.OutputDiagnostics
import app.shift.player.playback.audio.bitperfect.TransportFailure
import app.shift.player.playback.audio.bitperfect.TransportState
import app.shift.player.playback.audio.bitperfect.UsbVolumeMode
import app.shift.player.playback.audio.bitperfect.VolumeKind
import app.shift.player.playback.audio.bitperfect.VolumeScaling
import app.shift.player.playback.audio.bitperfect.WriteResult
import app.shift.player.playback.audio.bitperfect.nextTransportGeneration
import dev.usbdac.ClockReadbackPolicy
import dev.usbdac.DacConfig
import dev.usbdac.DacErrorCode
import dev.usbdac.DacEvent
import dev.usbdac.DacException
import dev.usbdac.HandBack
import dev.usbdac.QuirkPolicy
import dev.usbdac.StartupVolume
import dev.usbdac.StreamRequest
import dev.usbdac.StreamState
import dev.usbdac.UsbQueueProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Direct USB output backed by `dev.usbdac` (`johnneerdael/usbdac`, GPL-3.0-only).
 *
 * The sink drives one transport at a time from the playback thread. Blocking session
 * operations (`open`, `negotiate`, `reconfigure`, `close`) run off the main thread.
 */
internal class UsbDirectTransport private constructor(
    private val session: DacSessionPort,
    @Volatile private var stream: OpenedStream?,
    private val rawDescriptors: ByteArray?,
    val usbDeviceId: Int,
    override val deviceName: String,
    private val currentPlan: UsbDescriptors.Plan?,
    private val volumePort: DacVolumePort?,
    /** The scaling in force; [stream] already has its gain. */
    val scaling: VolumeScaling,
    initialLevel: Float,
    initialGain: Double,
    private val keepAliveSpeaker: AudioDeviceInfo?,
    val usbIds: String,
    private val config: DacConfig,
    private val clockNs: () -> Long,
    private val ownsLease: Boolean = true,
) : BitPerfectTransport {

    /** The setup the DAC is streaming on, in fixed tokens, for diagnostics. */
    val setupLabel: String
        get() = buildSetupLabel(currentPlan, stream?.format)

    override val driver = BitPerfectDriver.USB_DIRECT
    override val sampleRate: Int = checkNotNull(stream).format.sampleRate
    override val channelCount: Int = checkNotNull(stream).format.channels
    override val outputBits: Int = checkNotNull(stream).format.subslotBytes * 8
    override val validBits: Int = checkNotNull(stream).format.validBits
    override val bufferSizeFrames: Long =
        (config.bufferCapacityMs.toLong() * sampleRate.toLong() / 1_000L).coerceAtLeast(1L)

    override val generation = nextTransportGeneration()
    override val selectedVolumeMode = when {
        scaling != VolumeScaling.NONE -> UsbVolumeMode.SOFTWARE
        volumePort != null -> UsbVolumeMode.HARDWARE
        else -> UsbVolumeMode.FIXED
    }
    override val appliedGain: Float
        get() = if (scaling != VolumeScaling.NONE) softwareGain.toFloat() else 1f

    /** Whether Shift's own volume scales the samples. */
    val softwareVolume: Boolean get() = scaling == VolumeScaling.APP

    /** Whether the DAC has a volume of its own, used here or not. */
    val hasHardwareVolume: Boolean get() = volumePort != null

    @Volatile private var failure: TransportFailure? = null
    @Volatile private var detached = false
    @Volatile private var closed = false
    @Volatile private var parked = false
    @Volatile private var lastFrames = 0L
    private var acceptedFrames = 0L
    private val progressWatchdog = UsbProgressWatchdog()
    private val verifier = BitPerfectVerifier()
    @Volatile private var lastVerdict = BitPerfectVerifier.Verdict(verified = false, blocker = null)
    private var playing = false
    val isOutputPlaying: Boolean get() = playing && !detached && !closed && !parked
    private var quiesced = true
    private var finalFrame: Long? = null
    private var drainDeadlineNs = 0L
    private var lastStatsPollNs = 0L
    private val feed = UsbFeedWatch()
    private val health = UsbHealth()

    private val eventScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val bitPerfectVerified: Boolean
        get() = lastVerdict.verified

    override val bitPerfectBlocker: String?
        get() = lastVerdict.blocker

    /** The level playback started at, saved for this DAC when it is new. */
    val startLevel: Float = initialLevel

    @Volatile private var softwareGain: Double = initialGain

    @Volatile var softwareLevel: Float = initialLevel
        set(value) {
            field = value
            if (softwareVolume) applyGain(BitPerfectPcm.softwareGain(value))
        }

    /** The phone's volume moved, as [gain]. Only under [VolumeScaling.SYSTEM]. */
    fun setSystemGain(gain: Double) {
        if (scaling == VolumeScaling.SYSTEM) applyGain(gain)
    }

    private fun applyGain(gain: Double) {
        if (gain == softwareGain) return
        softwareGain = gain
        // A parked DAC has no stream: [retune] gives the next one this gain.
        stream?.let { active -> runCatching { active.setGain(gain.toFloat()) } }
    }

    /**
     * When set, close writes this safe share of travel instead of asking `usbdac`
     * to restore the DAC's pre-open level (used when Android refused to control
     * media volume on this DAC). Null uses [HandBack.RESTORE_ORIGINAL].
     */
    @Volatile var releaseLevel: Float? = null

    /** The DAC's own volume, while that is what sets the loudness. */
    val volume: UsbVolume.Snapshot?
        get() = volumePort?.takeIf { scaling == VolumeScaling.NONE }?.let(::toSnapshot)

    init {
        eventScope.launch {
            session.events.collect { event ->
                when (event) {
                    is DacEvent.DeviceLost -> markDetached()
                    is DacEvent.StreamFailed -> {
                        val mapped = mapDacError(event.error, isOpen = false, isRetune = false)
                        latch(mapped.kind, mapped.message.orEmpty())
                    }
                    else -> Unit
                }
            }
        }
        // Read back by the library after each write, and when the DAC's own knob moves.
        volumePort?.takeIf { scaling == VolumeScaling.NONE }?.let { port ->
            eventScope.launch { port.state.collect { DacVolume.onRead(it.db) } }
        }
    }

    fun accepts(rate: Int, channels: Int, sourceBits: Int): Boolean =
        !detached && !closed && failure == null && sampleRate == rate &&
            (channelCount == channels || (channels == 1 && channelCount == 2)) &&
            validBits >= sourceBits

    fun setVolume(db: Double): UsbVolume.Snapshot {
        val vol = volumePort ?: throw IllegalStateException("USB hardware volume unavailable")
        check(!closed && !detached) { "USB output is closed" }
        check(scaling == VolumeScaling.NONE) { "The DAC is held open while Shift scales" }
        val clamped = db.coerceIn(vol.range.minDb, vol.range.maxDb)
        vol.setDb(clamped)
        return toSnapshot(vol, overrideDb = clamped)
    }

    fun markDetached() {
        detached = true
        latch(FailureKind.ROUTE_CHANGED, DETACHED_MESSAGE)
        clearDeviceSession(usbDeviceId)
    }

    override fun write(buffer: ByteBuffer, generation: Long, startFrame: Long): WriteResult {
        if (generation != this.generation || startFrame != acceptedFrames || finalFrame != null) {
            return WriteResult.Failed(TransportFailure(FailureKind.PROTOCOL, "Invalid USB write range"))
        }
        readFailure()?.let { return WriteResult.Failed(it) }
        val active = stream ?: return WriteResult.Failed(TransportFailure(FailureKind.IO, "USB output closed"))
        val frameBytes = (outputBits / 8) * channelCount
        if (frameBytes <= 0 || buffer.remaining() % frameBytes != 0) {
            return WriteResult.Failed(TransportFailure(FailureKind.PROTOCOL, "Unaligned USB write"))
        }
        if (!buffer.hasRemaining()) return WriteResult.Backpressure
        val slice = buffer.duplicate()
        val maxBytes = (minOf(slice.remaining(), MAX_WRITE) / frameBytes) * frameBytes
        if (maxBytes == 0) return WriteResult.Backpressure
        slice.limit(slice.position() + maxBytes)
        val writtenBytes = try {
            active.output.write(slice)
        } catch (error: DacException) {
            val mapped = mapDacError(error, isOpen = false, isRetune = false)
            return WriteResult.Failed(latch(mapped.kind, mapped.message.orEmpty()))
        } catch (error: IllegalStateException) {
            return WriteResult.Failed(latch(FailureKind.IO, error.message ?: "USB write failed"))
        }
        if (writtenBytes == 0) return WriteResult.Backpressure
        val frames = writtenBytes / frameBytes
        if (frames <= 0) return WriteResult.Backpressure
        if (acceptedFrames == lastFrames) progressWatchdog.reset(clockNs())
        acceptedFrames += frames
        quiesced = false
        if (playing) feed.onWrite(clockNs())
        return WriteResult.Accepted(frames)
    }

    override fun play() {
        val active = stream ?: return
        if (readFailure() != null) return
        try {
            active.output.play()
            SilentKeepAlive.start(keepAliveSpeaker)
            if (!playing) {
                progressWatchdog.reset(clockNs())
                feed.reset()
                // Only a real session has the library's thread behind it.
                if (ownsLease) UsbThreadHint.start(UsbDirectDevices.applicationContext(), android.os.Process.myTid())
            }
            playing = true
            quiesced = false
        } catch (error: DacException) {
            val mapped = mapDacError(error, isOpen = false, isRetune = false)
            latch(mapped.kind, mapped.message.orEmpty())
        }
    }

    override fun pause() {
        val active = stream
        if (active != null) SilentKeepAlive.pause()
        if (ownsLease && playing) UsbThreadHint.stop()
        playing = false
        drainDeadlineNs = 0L
        if (active != null && !closed && !parked && readFailure() == null) {
            runCatching { active.output.pause() }.onFailure { error ->
                if (error is DacException) {
                    val mapped = mapDacError(error, isOpen = false, isRetune = false)
                    latch(mapped.kind, mapped.message.orEmpty())
                }
            }
        }
    }

    override fun flush() {
        val active = stream ?: return
        SilentKeepAlive.pause()
        if (!quiesced && !closed && !parked && readFailure() == null) {
            try {
                active.output.flush()
            } catch (error: DacException) {
                val mapped = mapDacError(error, isOpen = false, isRetune = false)
                latch(mapped.kind, mapped.message.orEmpty())
                return
            }
        }
        quiesced = true
        playing = false
        lastFrames = 0L
        acceptedFrames = 0L
        finalFrame = null
        drainDeadlineNs = 0L
        verifier.reset()
        progressWatchdog.reset(clockNs())
        feed.reset()
    }

    override fun requestDrain(finalFrame: Long) {
        if (finalFrame != acceptedFrames) {
            latch(FailureKind.PROTOCOL, "Invalid USB drain boundary")
            return
        }
        val active = stream ?: return
        if (this.finalFrame == null && !closed && readFailure() == null) {
            try {
                active.output.drain()
                this.finalFrame = finalFrame
            } catch (error: DacException) {
                val mapped = mapDacError(error, isOpen = false, isRetune = false)
                latch(mapped.kind, mapped.message.orEmpty())
            }
        }
    }

    override fun healthCheck(): HealthSnapshot {
        val nowNs = clockNs()
        val active = stream
        if (closed || active == null) {
            return HealthSnapshot(
                generation = generation,
                state = if (readFailure() != null) TransportState.FAILED else TransportState.CLOSED,
                confirmedFrame = lastFrames,
                failureReason = readFailure(),
            )
        }
        // The end of the music leaves nothing more to write.
        if (playing && finalFrame == null) feed.onTick(nowNs)
        if (ownsLease && playing) UsbThreadHint.tick(nowNs)
        val rawPlayed = runCatching { active.output.playedFrames }.getOrDefault(lastFrames)
        val confirmed = rawPlayed.coerceIn(lastFrames, acceptedFrames)
        val advanced = confirmed > lastFrames
        lastFrames = confirmed

        lastVerdict = verifier.evaluate(active.output.bitPerfect.value, confirmed, nowNs)

        val streamState = active.state.value
        val mappedState = streamState.toTransportState()
        val hasPending = acceptedFrames > lastFrames
        val isActive = playing && (mappedState == TransportState.RUNNING || mappedState == TransportState.DRAINING)
        when (progressWatchdog.onTick(nowNs, isActive, hasPending, advanced)) {
            UsbProgressWatchdog.TickResult.STALL_REANCHORED -> {
                SilentKeepAlive.enableOnSchedulerStall(keepAliveSpeaker)
                AppDiagnostics.recordUsb("USB scheduler stall: healthCheck delayed at ${sampleRate}Hz")
            }
            UsbProgressWatchdog.TickResult.TIMED_OUT -> {
                latch(FailureKind.TIMEOUT, "USB output stalled")
            }
            UsbProgressWatchdog.TickResult.OK -> Unit
        }
        checkDrainDeadline(nowNs)
        maybeRecordStats(active, nowNs, force = false)

        val currentFailure = readFailure()
        val effectiveState = when {
            currentFailure != null -> TransportState.FAILED
            mappedState == TransportState.FAILED -> {
                latch(FailureKind.IO, "USB stream failed")
                TransportState.FAILED
            }
            finalFrame != null && (mappedState == TransportState.DRAINED || runCatching { active.output.isDrained }.getOrDefault(false)) ->
                TransportState.DRAINED
            else -> mappedState
        }
        return HealthSnapshot(
            generation = generation,
            state = effectiveState,
            confirmedFrame = lastFrames,
            failureReason = currentFailure,
        )
    }

    private fun checkDrainDeadline(nowNs: Long) {
        val end = finalFrame ?: return
        if (!playing || lastFrames >= end) return
        if (drainDeadlineNs == 0L) {
            drainDeadlineNs = nowNs + (end - lastFrames) * 1_000_000_000L / sampleRate +
                UsbProgressWatchdog.PROGRESS_TIMEOUT_NS
        }
        if (nowNs >= drainDeadlineNs) latch(FailureKind.TIMEOUT, "USB output drain timed out")
    }

    private fun maybeRecordStats(active: OpenedStream, nowNs: Long, force: Boolean) {
        if (!force && lastStatsPollNs != 0L && nowNs - lastStatsPollNs < STATS_POLL_INTERVAL_NS) return
        lastStatsPollNs = nowNs
        val stats = runCatching { active.stats() }.getOrNull() ?: return
        UsbBusQueue.onDepth(stats.adaptiveQueueUs)
        val line = health.next(stats, nowNs, force) { usbLost -> feed.cause(stats.bufferTargetMs, usbLost) }
        feed.roll()
        if (ownsLease) UsbThreadHint.onLateness(maxOf(stats.maxWorkerLoopGapUs, LATE_US) + stats.workerGapOver10ms)
        if (line != null) AppDiagnostics.recordUsb("$line at ${sampleRate}Hz/$validBits-bit")
    }

    /**
     * Stops the stream and closes it while keeping the session open so hardware volume
     * stays usable and [retune] can open a new format without giving the DAC back.
     */
    fun park(): Boolean {
        if (closed || detached || readFailure() != null) return false
        val active = stream ?: return true
        SilentKeepAlive.pause()
        maybeRecordStats(active, clockNs(), force = true)
        return runCatching {
            active.output.close()
            if (ownsLease) UsbThreadHint.stop()
            stream = null
            UsbBusQueue.onClosed()
            parked = true
            playing = false
            quiesced = true
        }.isSuccess
    }

    /**
     * Moves to another format on the same claimed session. This transport hands off
     * its session so closing it afterwards does nothing.
     */
    fun retune(rate: Int, channels: Int, sourceBits: Int, convert: Boolean): UsbDirectTransport {
        check(!closed && !detached) { "USB output is closed" }
        val candidates = buildCandidates(rawDescriptors, rate, channels, sourceBits, convert, currentPlan)
            .let { if (scaling != VolumeScaling.NONE) widerFirst(it) else it }
        if (candidates.isEmpty()) {
            throw BitPerfectTransportException(RATE_NOT_OFFERED, kind = FailureKind.FORMAT_REJECTED)
        }
        val requests = candidates.map { it.toStreamRequest() }
        val previous = stream
        val nextStream = try {
            if (previous != null && !parked) {
                session.reconfigure(previous, requests, RECONFIGURE_DRAIN_TIMEOUT_MS)
            } else {
                session.open(requests)
            }
        } catch (error: DacException) {
            throw mapDacError(error, isOpen = false, isRetune = true)
        }
        if (scaling != VolumeScaling.NONE) {
            // The DAC itself is open: a stream without its gain would play at full scale.
            try {
                nextStream.setGain(softwareGain.toFloat())
            } catch (error: DacException) {
                runCatching { nextStream.output.close() }
                throw mapDacError(error, isOpen = false, isRetune = true)
            }
        }
        val matchedPlan = candidates.firstOrNull {
            it.format.sampleRate == nextStream.format.sampleRate &&
                it.format.channels == nextStream.format.channels &&
                it.format.bits == nextStream.format.validBits
        } ?: candidates.firstOrNull()
        val next = UsbDirectTransport(
            session = session,
            stream = nextStream,
            rawDescriptors = rawDescriptors,
            usbDeviceId = usbDeviceId,
            deviceName = deviceName,
            currentPlan = matchedPlan,
            volumePort = session.volume ?: volumePort,
            scaling = scaling,
            initialLevel = softwareLevel,
            initialGain = softwareGain,
            keepAliveSpeaker = keepAliveSpeaker,
            usbIds = usbIds,
            config = config,
            clockNs = clockNs,
            ownsLease = ownsLease,
        )
        next.releaseLevel = releaseLevel
        // Hand off session ownership cleanly.
        eventScope.cancel()
        stream = null
        closed = true
        parked = false
        return next
    }

    override fun close() {
        if (closed) return
        closed = true
        eventScope.cancel()
        UsbBusQueue.onClosed()
        val closingStream = stream
        stream = null
        closingStream?.let { maybeRecordStats(it, clockNs(), force = true) }
        SilentKeepAlive.release()
        if (ownsLease) UsbThreadHint.stop()
        val closedAt = if (ownsLease) releases.begin(usbDeviceId) else 0L
        val handback = FutureTask { finishClose(closingStream, closedAt) }
        Thread(handback, "Shift-USB-Handback").apply { isDaemon = true }.start()
        try {
            handback.get(HANDBACK_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            AppDiagnostics.recordUsb("USB handback still running after $HANDBACK_TIMEOUT_MS ms")
            latch(FailureKind.TIMEOUT, "USB handback timed out")
        } catch (_: ExecutionException) {
            latch(FailureKind.IO, "USB handback failed")
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            latch(FailureKind.IO, "USB handback interrupted")
        }
    }

    private fun finishClose(closingStream: OpenedStream?, closedAt: Long) {
        try {
            closingStream?.let { runCatching { it.output.close() } }
            val safeLevel = releaseLevel
            val restoreOriginal = safeLevel == null && !detached
            if (safeLevel != null && !detached) {
                volumePort?.let { vol ->
                    runCatching { vol.setFraction(safeLevel.toDouble()) }
                        .onFailure { error ->
                            val detail = OutputDiagnostics.sanitize(error.message ?: error.javaClass.simpleName, 160)
                            AppDiagnostics.recordUsb("USB safe release level skipped on $usbIds: $detail")
                        }
                }
            }
            runCatching { session.close(restoreOriginal) }
                .onFailure { error ->
                    if (!detached) {
                        val detail = OutputDiagnostics.sanitize(error.message ?: error.javaClass.simpleName, 160)
                        AppDiagnostics.recordUsb("USB session close warning on $usbIds: $detail")
                    }
                }
        } finally {
            if (ownsLease) {
                releases.end(usbDeviceId, closedAt)
                leasedDevices.remove(usbDeviceId)
            }
        }
    }

    private fun readFailure(): TransportFailure? =
        if (detached) latch(FailureKind.ROUTE_CHANGED, DETACHED_MESSAGE) else failure

    private fun latch(kind: FailureKind, message: String): TransportFailure =
        failure ?: TransportFailure(kind, message).also { failure = it }

    private fun StreamState.toTransportState(): TransportState = when (this) {
        StreamState.BUFFERING -> TransportState.READY
        StreamState.PLAYING -> TransportState.RUNNING
        StreamState.PAUSED -> TransportState.PAUSED
        StreamState.DRAINING -> TransportState.DRAINING
        StreamState.DRAINED -> TransportState.DRAINED
        StreamState.FAILED -> TransportState.FAILED
        StreamState.CLOSED -> TransportState.CLOSED
    }

    companion object {
        private const val MAX_WRITE = 256 * 1024

        /** Music kept ready ahead of the DAC, whoever sets the volume. */
        internal const val RESERVE_MS = 250

        /**
         * As deep as the library itself goes after lost audio: 30 ms where the DAC is served every 125 us,
         * 32 ms elsewhere. Not deeper: packet sizes are fixed when queued, so the rate a DAC asks for
         * takes effect that much later, and another player's DACs drifted off at about 96 ms.
         */
        private const val DEEP_BUS_QUEUE_MS = 32

        /** The USB thread comes by every 1 to 2 ms; this long away is late. */
        private const val LATE_US = 8_000L
        private const val HANDBACK_TIMEOUT_MS = 850L
        private const val RECONFIGURE_DRAIN_TIMEOUT_MS = 5_000L
        private const val STATS_POLL_INTERVAL_NS = 500_000_000L
        private const val DETACHED_MESSAGE = "USB device disconnected"

        private val leasedDevices = ConcurrentHashMap.newKeySet<Int>()
        private val releases = UsbReleases(android.os.SystemClock::elapsedRealtime)
        private val openRetrySince = ConcurrentHashMap<Int, Long>()

        /** How long an open waits for a release in progress before the DAC counts as busy. */
        const val CLOSING_WAIT_MS = 3_000L
        const val CLOSING_MESSAGE = "usb_closing"
        const val CANNOT_OPEN_MESSAGE = "cannot_open_usb"
        private const val CANNOT_OPEN_RETRY_MS = 1_000L

        /** The error when the DAC's clock offers no matching rate. */
        const val RATE_NOT_OFFERED = "USB rate not offered"

        /** A parked DAC could not move to the next format. */
        const val RETUNE_FAILED = "usb_retune_failed"

        internal fun busyFailure(closingSinceMs: Long?, nowMs: Long): BitPerfectTransportException =
            if (closingSinceMs != null && nowMs - closingSinceMs < CLOSING_WAIT_MS) {
                BitPerfectTransportException(CLOSING_MESSAGE, awaitsHandback = true, retrySame = true)
            } else {
                BitPerfectTransportException("usb_busy")
            }

        internal fun clearDeviceSession(deviceId: Int) {
            openRetrySince.remove(deviceId)
        }

        internal fun resetLearnedRingCeiling() = Unit

        /**
         * With no scaling asked for, a DAC without a usable volume may only play once full scale is
         * agreed to. With nothing asked for, Shift's own volume stands in.
         */
        internal fun needsHardwareVolume(chosen: VolumeScaling?, allowFixedVolume: Boolean): Boolean =
            chosen == VolumeScaling.NONE && !allowFixedVolume

        private class StartedVolume(val scaling: VolumeScaling, val level: Float, val gain: Double)

        /**
         * Sets the loudness [stream] starts at, before any audio. Where Shift scales, the gain is in
         * place first and only then is the DAC's own volume, held low since it was claimed, opened
         * fully; a gain that fails throws with the DAC still low. Without scaling no gain is ever set.
         */
        private fun startVolume(
            session: DacSessionPort,
            stream: OpenedStream,
            chosen: VolumeScaling?,
            savedLevel: (VolumeKind) -> Float?,
            startCap: Float,
            alwaysCap: Boolean,
        ): StartedVolume {
            val control = session.volume
            fun level(kind: VolumeKind) = DacMemory.startLevel(savedLevel(kind), startCap, alwaysCap)
            val started = when (val scaling = VolumeScaling.resolve(chosen, control != null)) {
                VolumeScaling.NONE -> {
                    if (control == null) return StartedVolume(scaling, 1f, 1.0)
                    val start = level(VolumeKind.DIRECT_HARDWARE)
                    runCatching { control.setDb(DacVolume.dbOf(toSnapshot(control), start)) }
                    return StartedVolume(scaling, start, 1.0)
                }
                // Silent until the phone's volume is read, which is before playback starts.
                VolumeScaling.SYSTEM -> StartedVolume(scaling, level(VolumeKind.DIRECT_SYSTEM), 0.0)
                VolumeScaling.APP -> level(VolumeKind.DIRECT_SOFTWARE).let {
                    StartedVolume(scaling, it, BitPerfectPcm.softwareGain(it))
                }
            }
            stream.setGain(started.gain.toFloat())
            control?.let { runCatching { it.setDb(minOf(it.range.maxDb, 0.0)) } }
            return started
        }

        /** How much music waits on the USB bus with these settings, in milliseconds: what the listener's choice changes. */
        internal fun busQueueMs(profile: String, adaptive: Boolean): Int =
            buildDacConfig(requireHardwareVolume = false, queueProfile = profile, adaptiveQueue = adaptive).busQueueMs

        internal fun buildDacConfig(
            requireHardwareVolume: Boolean,
            queueProfile: String = AppSettings.usbQueueProfile.value,
            adaptiveQueue: Boolean = AppSettings.usbAdaptiveQueue.value,
        ): DacConfig {
            val base = DacConfig(
                requireHardwareVolume = requireHardwareVolume,
                startupVolume = StartupVolume.Attenuate(),
                handBack = HandBack.RESTORE_ORIGINAL,
                bufferTargetMs = RESERVE_MS,
                // The library keeps only 100 ms while it scales the samples, so a volume change is heard
                // sooner. A pause of the player's thread is then heard too.
                processingBufferTargetMs = RESERVE_MS,
                cancelInFlightOnFlush = AppSettings.usbCancelInFlightOnFlush.value,
                padded24Bit = if (AppSettings.usbPadded24Bit.value) true else null,
                adaptiveQueue = adaptiveQueue,
                quirkPolicy = if (AppSettings.usbExtendedQuirks.value) {
                    QuirkPolicy.SOURCE_BACKED
                } else {
                    QuirkPolicy.VERIFIED_ONLY
                },
                clockReadbackPolicy = if (AppSettings.usbAllowUnverifiedClock.value) {
                    ClockReadbackPolicy.ALLOW_UNUSABLE_AFTER_SUCCESSFUL_SET
                } else {
                    ClockReadbackPolicy.REQUIRE_VERIFIED
                },
                requireVerifiedRate = !AppSettings.usbAllowUnverifiedClock.value,
            )
            val profile = when (queueProfile) {
                "LOW_LATENCY" -> UsbQueueProfile.LOW_LATENCY
                "LOW_CPU" -> UsbQueueProfile.LOW_CPU
                else -> UsbQueueProfile.BALANCED
            }
            return deepQueue(base.withUsbQueueProfile(profile), profile)
        }

        /**
         * Queues about 30 ms on the bus from the start, the most the library ever goes to, unless the
         * listener chose low latency or turned the adaptive queue off. The library starts at 16 ms and
         * deepens only after lost audio, but an ordinary app gets no real-time thread: one that comes
         * back later than the queue lasts leaves the bus empty, the DAC mutes itself for a moment, and
         * nothing is counted as lost.
         */
        private fun deepQueue(config: DacConfig, profile: UsbQueueProfile): DacConfig =
            if (!config.adaptiveQueue || profile == UsbQueueProfile.LOW_LATENCY) {
                config
            } else {
                config.copy(
                    busQueueMs = DEEP_BUS_QUEUE_MS,
                    // Low CPU keeps its fewer, larger transfers.
                    transfersInFlight = if (profile == UsbQueueProfile.LOW_CPU) 8 else 16,
                )
            }

        fun open(
            context: Context,
            device: UsbDevice,
            rate: Int,
            channels: Int,
            sourceBits: Int,
            convert: Boolean,
            allowFixedVolume: Boolean,
            savedLevel: (VolumeKind) -> Float?,
            scaling: VolumeScaling?,
            keepAliveSpeaker: AudioDeviceInfo? = null,
            widerFirst: Boolean = false,
            startCap: Float = DacMemory.START_CAP,
            alwaysCap: Boolean = false,
            sessions: DacSessions = RealDacSessions,
            clockNs: () -> Long = System::nanoTime,
        ): UsbDirectTransport {
            val deviceId = device.deviceId
            if (!leasedDevices.add(deviceId)) {
                throw releases.busyFailure(deviceId)
            }
            val manager = context.getSystemService(UsbManager::class.java)
            val raw = try {
                val probe = manager?.openDevice(device)
                if (probe == null) {
                    val stillAttached = manager != null && UsbDirectDevices.audioDevice(manager) != null
                    val now = android.os.SystemClock.elapsedRealtime()
                    val firstAt = if (stillAttached) {
                        openRetrySince.putIfAbsent(deviceId, now) ?: now
                    } else {
                        openRetrySince.remove(deviceId)
                        0L
                    }
                    val canRetry = stillAttached && now - firstAt < CANNOT_OPEN_RETRY_MS
                    if (!canRetry) openRetrySince.remove(deviceId)
                    throw BitPerfectTransportException(
                        CANNOT_OPEN_MESSAGE,
                        awaitsHandback = canRetry,
                        retrySame = canRetry,
                    )
                }
                try {
                    probe.rawDescriptors ?: throw BitPerfectTransportException("no_descriptors")
                } finally {
                    probe.close()
                }
            } catch (error: Throwable) {
                leasedDevices.remove(deviceId)
                throw error
            }
            openRetrySince.remove(deviceId)

            val usbIds = "${UsbDescriptors.hex4(device.vendorId)}:${UsbDescriptors.hex4(device.productId)}"
            AppDiagnostics.noteUsbOpen(
                "usb=$usbIds request ${rate}Hz/${sourceBits}bit convert=${if (convert) "yes" else "no"}",
                usbIds,
            ) {
                runCatching { UsbDescriptors.parse(raw).summary() }.getOrDefault("descriptors unreadable")
            }

            // Turning 16-bit samples down inside 16 bits loses detail, so a wider format goes first.
            val scaled = scaling != null && scaling != VolumeScaling.NONE
            val candidates = plans(raw, rate, channels, sourceBits, convert, widerFirst || scaled)
            if (candidates.isEmpty()) {
                leasedDevices.remove(deviceId)
                throw BitPerfectTransportException("format", kind = FailureKind.FORMAT_REJECTED)
            }
            val config = buildDacConfig(needsHardwareVolume(scaling, allowFixedVolume))
            val session = try {
                sessions.open(context, device, config)
            } catch (error: DacException) {
                leasedDevices.remove(deviceId)
                throw mapDacError(error, isOpen = true, isRetune = false)
            } catch (error: Throwable) {
                leasedDevices.remove(deviceId)
                if (error is UnsatisfiedLinkError || error is Exception) {
                    throw BitPerfectTransportException("unsupported", error)
                }
                throw error
            }

            session.capabilities?.let { ConnectedDac.onOpened(context, deviceId, DacFacts.of(it)) }
            val requests = candidates.map { it.toStreamRequest() }
            val (openedStream, started) = try {
                val opened = session.open(requests)
                // Ensure a newly opened stream stays paused until playback actually starts.
                runCatching { opened.output.pause() }
                opened to startVolume(session, opened, scaling, savedLevel, startCap, alwaysCap)
            } catch (error: Throwable) {
                runCatching { session.close(restoreOriginal = true) }
                leasedDevices.remove(deviceId)
                if (error is DacException) {
                    throw mapDacError(error, isOpen = true, isRetune = false, claimed = true)
                }
                throw error
            }

            val matchedPlan = candidates.firstOrNull {
                it.format.sampleRate == openedStream.format.sampleRate &&
                    it.format.channels == openedStream.format.channels &&
                    it.format.bits == openedStream.format.validBits
            } ?: candidates.firstOrNull()

            return UsbDirectTransport(
                session = session,
                stream = openedStream,
                rawDescriptors = raw,
                usbDeviceId = deviceId,
                deviceName = ConnectedDac.nameOf(device) ?: session.productName,
                currentPlan = matchedPlan,
                volumePort = session.volume,
                scaling = started.scaling,
                initialLevel = started.level,
                initialGain = started.gain,
                keepAliveSpeaker = keepAliveSpeaker,
                usbIds = usbIds,
                config = config,
                clockNs = clockNs,
                ownsLease = true,
            )
        }

        /** Pure JVM entry point for unit tests with a fake [DacSessionPort]. */
        internal fun openWithSession(
            session: DacSessionPort,
            requests: List<StreamRequest>,
            usbDeviceId: Int = 1,
            deviceName: String = session.productName,
            usbIds: String = "0000:0000",
            rawDescriptors: ByteArray? = null,
            allowFixedVolume: Boolean = false,
            scaling: VolumeScaling? = null,
            savedLevel: (VolumeKind) -> Float? = { null },
            startCap: Float = DacMemory.START_CAP,
            alwaysCap: Boolean = false,
            config: DacConfig = DacConfig(
                requireHardwareVolume = needsHardwareVolume(scaling, allowFixedVolume),
                startupVolume = StartupVolume.Attenuate(),
                handBack = HandBack.RESTORE_ORIGINAL,
                quirkPolicy = QuirkPolicy.VERIFIED_ONLY,
            ),
            clockNs: () -> Long = System::nanoTime,
        ): UsbDirectTransport {
            val (stream, started) = try {
                val opened = session.open(requests)
                runCatching { opened.output.pause() }
                opened to startVolume(session, opened, scaling, savedLevel, startCap, alwaysCap)
            } catch (error: DacException) {
                runCatching { session.close(restoreOriginal = true) }
                throw mapDacError(error, isOpen = true, isRetune = false, claimed = true)
            }
            return UsbDirectTransport(
                session = session,
                stream = stream,
                rawDescriptors = rawDescriptors,
                usbDeviceId = usbDeviceId,
                deviceName = deviceName,
                currentPlan = null,
                volumePort = session.volume,
                scaling = started.scaling,
                initialLevel = started.level,
                initialGain = started.gain,
                keepAliveSpeaker = null,
                usbIds = usbIds,
                config = config,
                clockNs = clockNs,
                ownsLease = false,
            )
        }

        internal fun mapDacError(
            error: DacException,
            isOpen: Boolean,
            isRetune: Boolean,
            claimed: Boolean = false,
        ): BitPerfectTransportException = when (error.code) {
            DacErrorCode.BUSY,
            DacErrorCode.CLAIM,
            DacErrorCode.OPEN_FAILED,
            DacErrorCode.PERMISSION_DENIED,
            -> BitPerfectTransportException(
                CANNOT_OPEN_MESSAGE,
                error,
                FailureKind.IO,
                awaitsHandback = isOpen || claimed,
                retrySame = isOpen,
            )
            DacErrorCode.UNSUPPORTED -> if (isRetune) {
                BitPerfectTransportException(RATE_NOT_OFFERED, error, FailureKind.FORMAT_REJECTED, awaitsHandback = claimed)
            } else {
                BitPerfectTransportException("format", error, FailureKind.FORMAT_REJECTED, awaitsHandback = claimed)
            }
            DacErrorCode.IMPLICIT_FEEDBACK_UNSUPPORTED,
            DacErrorCode.CLOCK_UNVERIFIED,
            -> BitPerfectTransportException("unsupported", error, FailureKind.IO, awaitsHandback = true)
            DacErrorCode.VOLUME_UNAVAILABLE ->
                BitPerfectTransportException("volume_unavailable", error, FailureKind.IO, awaitsHandback = claimed)
            DacErrorCode.DEVICE_LOST ->
                BitPerfectTransportException(DETACHED_MESSAGE, error, FailureKind.ROUTE_CHANGED)
            DacErrorCode.CONTROL ->
                BitPerfectTransportException(error.detail.ifBlank { "USB control error" }, error, FailureKind.PROTOCOL)
            DacErrorCode.RECONFIGURE_DRAIN_TIMEOUT ->
                BitPerfectTransportException(error.detail.ifBlank { "USB drain timeout" }, error, FailureKind.TIMEOUT)
            DacErrorCode.RECONFIGURE_UNUSABLE ->
                BitPerfectTransportException(RETUNE_FAILED, error, FailureKind.IO, awaitsHandback = true, retrySame = true)
            DacErrorCode.TRANSFER,
            DacErrorCode.HOST_USB,
            -> BitPerfectTransportException(error.detail.ifBlank { "USB transfer error" }, error, FailureKind.IO)
            else ->
                BitPerfectTransportException(error.detail.ifBlank { error.message.orEmpty() }, error, FailureKind.IO)
        }

        internal fun toSnapshot(volume: DacVolumePort, overrideDb: Double? = null): UsbVolume.Snapshot {
            val range = volume.range
            val rawDb = overrideDb ?: volume.state.value.db
            val currentDb = if (rawDb.isFinite()) rawDb.coerceIn(range.minDb, range.maxDb) else range.minDb
            val original = volume.originalDb?.takeIf { it.isFinite() } ?: range.maxDb
            return UsbVolume.Snapshot(
                available = true,
                minDb = range.minDb,
                maxDb = range.maxDb,
                currentDb = currentDb,
                restoreLimitDb = original.coerceIn(range.minDb, range.maxDb),
                stepDb = range.resDb.coerceAtLeast(0.0),
            )
        }

        internal fun buildSetupLabel(
            plan: UsbDescriptors.Plan?,
            format: dev.usbdac.StreamFormat?,
        ): String {
            val base = plan?.let(::setupLabelOf) ?: format?.let {
                "alt ${it.altSetting}, ${it.sampleRate}Hz ${it.validBits}-bit in ${it.subslotBytes}-byte container"
            } ?: "USB Direct"
            if (format == null) return base
            val pacing = format.pacing.description
            val clock = format.clock?.description
            return buildString {
                append(base)
                append(", pacing=").append(pacing)
                if (!clock.isNullOrBlank()) append(", clock=").append(clock)
            }
        }

        internal fun setupLabelOf(plan: UsbDescriptors.Plan): String {
            val a = plan.alternate
            val f = plan.format
            val sync = when ((plan.data.attributes shr 2) and 3) {
                1 -> "async"
                2 -> "adaptive"
                3 -> "sync"
                else -> "none"
            }
            return "alt ${a.alternate}, ${f.sampleRate}Hz ${f.bits}-bit in ${f.subslot}-byte container, " +
                "${if (a.uac2) "UAC2" else "UAC1"}, sync=$sync, selectors=${a.selectors.size}, " +
                "multiplied=${if (a.multiplied) "yes" else "no"}, feedback=${if (plan.feedback != null) "yes" else "no"}"
        }

        private fun UsbDescriptors.Plan.toStreamRequest(): StreamRequest =
            StreamRequest.pcm(format.sampleRate, format.channels, format.bits)

        private fun buildCandidates(
            raw: ByteArray?,
            rate: Int,
            channels: Int,
            sourceBits: Int,
            convert: Boolean,
            current: UsbDescriptors.Plan?,
        ): List<UsbDescriptors.Plan> {
            raw ?: return emptyList()
            val all = plans(raw, rate, channels, sourceBits, convert)
            return if (current != null) keepCurrent(current, all, sourceBits) else all
        }

        /**
         * Every way the attached DAC could carry this stream, best first; only
         * unchanged without [convert].
         */
        fun plans(
            raw: ByteArray,
            rate: Int,
            channels: Int,
            sourceBits: Int,
            convert: Boolean,
            widerFirst: Boolean = false,
        ): List<UsbDescriptors.Plan> {
            val device = try {
                UsbDescriptors.parse(raw)
            } catch (_: UsbDescriptors.MalformedDescriptorException) {
                return emptyList()
            }
            val all = UsbDescriptors.dacFormats(device, rate, channels, sourceBits, convert)
                .mapNotNull { (alternate, format) -> UsbDescriptors.plan(alternate, format) }
            return (if (widerFirst) widerFirst(all) else all).take(32)
        }

        internal fun keepCurrent(
            current: UsbDescriptors.Plan,
            candidates: List<UsbDescriptors.Plan>,
            sourceBits: Int,
        ): List<UsbDescriptors.Plan> =
            if (current in candidates && current.format.bits >= sourceBits) {
                listOf(current) + (candidates - current)
            } else {
                candidates
            }

        internal fun widerFirst(plans: List<UsbDescriptors.Plan>): List<UsbDescriptors.Plan> {
            val first = plans.firstOrNull() ?: return plans
            val wider = plans.firstOrNull {
                it.format.sampleRate == first.format.sampleRate &&
                    it.format.channels == first.format.channels &&
                    it.format.encoding == first.format.encoding &&
                    it.format.subslot > first.format.subslot &&
                    it.format.bits >= first.format.bits
            } ?: return plans
            return listOf(wider) + (plans - wider)
        }
    }
}
