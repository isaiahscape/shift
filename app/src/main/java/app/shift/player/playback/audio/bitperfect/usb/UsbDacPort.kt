package app.shift.player.playback.audio.bitperfect.usb

import android.content.Context
import android.hardware.usb.UsbDevice
import dev.usbdac.DacCapabilities
import dev.usbdac.DacConfig
import dev.usbdac.DacErrorCode
import dev.usbdac.DacEvent
import dev.usbdac.DacException
import dev.usbdac.DacSession
import dev.usbdac.DacStream
import dev.usbdac.DacStreamStats
import dev.usbdac.DacVolume
import dev.usbdac.HandBack
import dev.usbdac.PcmOutput
import dev.usbdac.StreamFormat
import dev.usbdac.StreamRequest
import dev.usbdac.StreamState
import dev.usbdac.UsbDac
import dev.usbdac.VolumeRange
import dev.usbdac.VolumeState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Small seam around `dev.usbdac` so [UsbDirectTransport] can be unit-tested on the JVM
 * without loading `libusbdac.so`.
 */
internal interface DacSessionPort {
    val productName: String
    val volume: DacVolumePort?
    val events: Flow<DacEvent>

    /** What the DAC said it can do when it was opened. */
    val capabilities: DacCapabilities? get() = null

    /** Negotiates the first accepted request in [candidates] and opens a stream on it. */
    fun open(candidates: List<StreamRequest>): OpenedStream

    /**
     * Replaces [current] with the first accepted request in [candidates] on the same session.
     * Callers must handle [DacErrorCode.UNSUPPORTED] and [DacErrorCode.RECONFIGURE_UNUSABLE].
     */
    fun reconfigure(
        current: OpenedStream,
        candidates: List<StreamRequest>,
        drainTimeoutMs: Long,
    ): OpenedStream

    /** Closes any open stream and releases the USB interfaces back to Android. */
    fun close(restoreOriginal: Boolean)
}

internal class OpenedStream(
    val output: PcmOutput,
    val state: StateFlow<StreamState>,
    val format: StreamFormat,
    val stats: () -> DacStreamStats,
    val setGain: (Float) -> Unit,
)

internal interface DacVolumePort {
    val state: StateFlow<VolumeState>
    val range: VolumeRange
    val originalDb: Double?
    fun setDb(db: Double)
    fun setFraction(fraction: Double)
}

internal fun interface DacSessions {
    fun open(context: Context, device: UsbDevice, config: DacConfig): DacSessionPort
}

internal object RealDacSessions : DacSessions {
    override fun open(context: Context, device: UsbDevice, config: DacConfig): DacSessionPort {
        val info = UsbDac.describe(device)
            ?: throw DacException(DacErrorCode.UNSUPPORTED, "Device has no USB playback interface")
        return RealDacSessionPort(UsbDac.open(context, info, config))
    }
}

private class RealDacSessionPort(private val session: DacSession) : DacSessionPort {
    override val productName: String
        get() = session.info.productName

    override val volume: DacVolumePort?
        get() = session.volume?.let(::RealDacVolumePort)

    override val events: Flow<DacEvent>
        get() = session.events

    override val capabilities: DacCapabilities
        get() = session.capabilities

    override fun open(candidates: List<StreamRequest>): OpenedStream {
        var lastUnsupported: DacException? = null
        var negotiated: StreamFormat? = null
        for (request in candidates) {
            try {
                negotiated = session.negotiate(request)
                break
            } catch (error: DacException) {
                if (error.code == DacErrorCode.UNSUPPORTED) {
                    lastUnsupported = error
                    continue
                }
                throw error
            }
        }
        val format = negotiated
            ?: throw lastUnsupported ?: DacException(DacErrorCode.UNSUPPORTED, "No supported PCM format")
        val stream = session.openStream(format)
        return stream.toOpenedStream()
    }

    override fun reconfigure(
        current: OpenedStream,
        candidates: List<StreamRequest>,
        drainTimeoutMs: Long,
    ): OpenedStream {
        val dacStream = current.output as? DacStream
            ?: throw DacException(DacErrorCode.INVALID_STATE, "Current stream is not a DacStream")
        val limited = candidates.take(MAX_RECONFIGURE_CANDIDATES)
        if (limited.isEmpty()) {
            throw DacException(DacErrorCode.UNSUPPORTED, "No candidate formats for reconfigure")
        }
        val result = session.reconfigureCandidates(dacStream, limited, drainTimeoutMs)
        if (result.rolledBack) {
            val cause = result.rollbackCause
            runCatching { result.stream.close() }
            throw cause ?: DacException(DacErrorCode.RECONFIGURE_UNUSABLE, "Format change rolled back")
        }
        return result.stream.toOpenedStream()
    }

    override fun close(restoreOriginal: Boolean) {
        session.close(if (restoreOriginal) HandBack.RESTORE_ORIGINAL else HandBack.KEEP)
    }

    private fun DacStream.toOpenedStream(): OpenedStream = OpenedStream(
        output = this,
        state = state,
        format = format,
        stats = ::stats,
        setGain = ::setSoftwareGain,
    )

    private companion object {
        const val MAX_RECONFIGURE_CANDIDATES = 4
    }
}

private class RealDacVolumePort(private val volume: DacVolume) : DacVolumePort {
    override val state: StateFlow<VolumeState>
        get() = volume.state

    override val range: VolumeRange
        get() = volume.range

    override val originalDb: Double?
        get() = volume.originalDb

    override fun setDb(db: Double) {
        volume.setDb(db)
    }

    override fun setFraction(fraction: Double) {
        volume.setFraction(fraction)
    }
}
