package app.shift.player.playback.audio.bitperfect.usb

import app.shift.player.playback.audio.bitperfect.FailureKind
import app.shift.player.playback.audio.bitperfect.BitPerfectPcm
import app.shift.player.playback.audio.bitperfect.TransportState
import app.shift.player.playback.audio.bitperfect.UsbVolumeMode
import app.shift.player.playback.audio.bitperfect.VolumeKind
import app.shift.player.playback.audio.bitperfect.VolumeScaling
import app.shift.player.playback.audio.bitperfect.WriteResult
import dev.usbdac.BitPerfectState
import dev.usbdac.DacErrorCode
import dev.usbdac.DacEvent
import dev.usbdac.DacException
import dev.usbdac.DacStreamStats
import dev.usbdac.LinkSpeed
import dev.usbdac.PcmOutput
import dev.usbdac.StreamEncoding
import dev.usbdac.StreamFormat
import dev.usbdac.StreamRequest
import dev.usbdac.StreamState
import dev.usbdac.SyncType
import dev.usbdac.VolumeRange
import dev.usbdac.VolumeState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class UsbDirectTransportTest {

    private class FakeVolume(
        override val range: VolumeRange = VolumeRange(minDb = -60.0, maxDb = 0.0, resDb = 0.5),
        initialDb: Double = -20.0,
        override val originalDb: Double? = -10.0,
        private val log: MutableList<String> = mutableListOf(),
    ) : DacVolumePort {
        private val _state = MutableStateFlow(VolumeState(initialDb, 0.5, false))
        override val state: StateFlow<VolumeState> = _state
        var lastSetDb: Double? = null
        var lastSetFraction: Double? = null

        override fun setDb(db: Double) {
            lastSetDb = db
            log += "db"
            _state.value = VolumeState(db, 0.5, false)
        }

        override fun setFraction(fraction: Double) {
            lastSetFraction = fraction
        }
    }

    private class FakePcmOutput(
        var maxAcceptBytes: Int = Int.MAX_VALUE,
        var writeError: DacException? = null,
    ) : PcmOutput {
        override var writableBytes: Int = 4096
        override var isDrained: Boolean = false
        override var playedFrames: Long = 0L
        override var latencyFrames: Long = 0L
        val bitPerfectFlow = MutableStateFlow<BitPerfectState>(BitPerfectState.Verified)
        override val bitPerfect: StateFlow<BitPerfectState> = bitPerfectFlow
        var closed = false
        var flushed = false
        var drainRequested = false
        var lastWrittenBytes = 0

        override fun write(buffer: ByteBuffer): Int {
            writeError?.let { throw it }
            val take = minOf(buffer.remaining(), maxAcceptBytes)
            buffer.position(buffer.position() + take)
            lastWrittenBytes = take
            return take
        }

        override fun play() = Unit
        override fun pause() = Unit
        override fun flush() {
            flushed = true
            playedFrames = 0L
            isDrained = false
        }

        override fun drain() {
            drainRequested = true
        }

        override fun close() {
            closed = true
        }
    }

    private class FakeSession(
        override val productName: String = "Test DAC",
        override val volume: DacVolumePort? = FakeVolume(),
        val output: FakePcmOutput = FakePcmOutput(),
        var reconfigureError: DacException? = null,
        var openError: DacException? = null,
        val log: MutableList<String> = mutableListOf(),
    ) : DacSessionPort {
        /** Every gain asked for, in order, over all the streams this session opened. */
        val gains = mutableListOf<Float>()
        var gainError: DacException? = null

        private fun setGain(gain: Float) {
            gainError?.let { throw it }
            gains += gain
            log += "gain"
        }

        val stateFlow = MutableStateFlow(StreamState.BUFFERING)
        val eventsFlow = MutableSharedFlow<DacEvent>(replay = 1, extraBufferCapacity = 8)
        override val events: Flow<DacEvent> = eventsFlow
        var closed = false
        var lastRestoreOriginal: Boolean? = null

        private fun format(): StreamFormat {
            val constructor = StreamFormat::class.java.declaredConstructors.first()
            constructor.isAccessible = true
            // Fallback using reflection to avoid relying on internal constructor ordering across SDK bumps
            return fakeStreamFormat()
        }

        override fun open(candidates: List<StreamRequest>): OpenedStream {
            openError?.let { throw it }
            val req = candidates.first()
            val fmt = fakeStreamFormat(req.sampleRate, req.channels, req.bitDepth)
            return OpenedStream(output, stateFlow, fmt, ::emptyStats, ::setGain)
        }

        override fun reconfigure(
            current: OpenedStream,
            candidates: List<StreamRequest>,
            drainTimeoutMs: Long,
        ): OpenedStream {
            reconfigureError?.let { throw it }
            val req = candidates.first()
            return OpenedStream(
                output, stateFlow, fakeStreamFormat(req.sampleRate, req.channels, req.bitDepth), ::emptyStats, ::setGain,
            )
        }

        override fun close(restoreOriginal: Boolean) {
            closed = true
            lastRestoreOriginal = restoreOriginal
        }
    }

    @Test
    fun writeLeavesCallerCursorUntouchedAndHandlesBackpressureAndPartialAccept() {
        val output = FakePcmOutput(maxAcceptBytes = 0)
        val session = FakeSession(output = output)
        val transport = UsbDirectTransport.openWithSession(
            session = session,
            requests = listOf(StreamRequest.pcm(48_000, 2, 24)),
        )
        val frameBytes = (transport.outputBits / 8) * transport.channelCount
        val buf = ByteBuffer.allocate(frameBytes * 8)
        val initialPos = buf.position()

        // 0 accepted bytes -> Backpressure, cursor unchanged.
        val bp = transport.write(buf, transport.generation, 0L)
        assertEquals(WriteResult.Backpressure, bp)
        assertEquals(initialPos, buf.position())

        // Partial accept of 3 frames -> Accepted(3), caller cursor unchanged.
        output.maxAcceptBytes = frameBytes * 3
        val partial = transport.write(buf, transport.generation, 0L)
        assertEquals(WriteResult.Accepted(3), partial)
        assertEquals(initialPos, buf.position())

        // Stale generation rejected.
        val stale = transport.write(buf, transport.generation + 99L, 3L)
        assertTrue(stale is WriteResult.Failed && stale.reason.kind == FailureKind.PROTOCOL)
        transport.close()
    }

    @Test
    fun flushResetsPlayedFramesAndDrainReachesDrained() {
        val output = FakePcmOutput()
        val session = FakeSession(output = output)
        val transport = UsbDirectTransport.openWithSession(
            session = session,
            requests = listOf(StreamRequest.pcm(48_000, 2, 16)),
        )
        val frameBytes = (transport.outputBits / 8) * transport.channelCount
        val buf = ByteBuffer.allocate(frameBytes * 4)
        assertEquals(WriteResult.Accepted(4), transport.write(buf, transport.generation, 0L))
        transport.play()
        session.stateFlow.value = StreamState.PLAYING
        output.playedFrames = 2L
        assertEquals(2L, transport.healthCheck().confirmedFrame)

        transport.flush()
        assertTrue(output.flushed)
        assertEquals(0L, transport.healthCheck().confirmedFrame)

        assertEquals(WriteResult.Accepted(4), transport.write(buf, transport.generation, 0L))
        transport.play()
        transport.requestDrain(4L)
        assertTrue(output.drainRequested)
        output.playedFrames = 4L
        output.isDrained = true
        session.stateFlow.value = StreamState.DRAINED
        assertEquals(TransportState.DRAINED, transport.healthCheck().state)
        transport.close()
    }

    private fun open(session: FakeSession, scaling: VolumeScaling?, saved: Float? = null, agreed: Boolean = false) =
        UsbDirectTransport.openWithSession(
            session = session,
            requests = listOf(StreamRequest.pcm(48_000, 2, 24)),
            allowFixedVolume = agreed,
            scaling = scaling,
            savedLevel = { saved },
        )

    @Test
    fun noScalingOnlySendsVolumeCommands() {
        for (choice in listOf(VolumeScaling.NONE, null)) {
            val volume = FakeVolume()
            val session = FakeSession(volume = volume)
            val transport = open(session, choice, saved = 0.5f)
            assertEquals(UsbVolumeMode.HARDWARE, transport.selectedVolumeMode)
            assertEquals(-30.0, volume.lastSetDb!!, 1e-6)
            transport.setVolume(-12.0)
            transport.softwareLevel = 0.2f
            transport.setSystemGain(0.1)
            assertEquals(-12.0, volume.lastSetDb!!, 1e-6)
            assertTrue("no gain, not even 1.0", session.gains.isEmpty())
            assertEquals(1f, transport.appliedGain)
            transport.close()
        }
    }

    @Test
    fun noScalingWithoutADacVolumeIsAFixedLevelWithNoGain() {
        val session = FakeSession(volume = null)
        val transport = open(session, VolumeScaling.NONE, saved = 0.2f, agreed = true)
        assertEquals(UsbVolumeMode.FIXED, transport.selectedVolumeMode)
        assertTrue(session.gains.isEmpty())
        assertEquals(1f, transport.appliedGain)
        transport.close()
        assertTrue("full scale has to be agreed to", UsbDirectTransport.needsHardwareVolume(VolumeScaling.NONE, false))
        assertFalse(UsbDirectTransport.needsHardwareVolume(VolumeScaling.NONE, true))
        assertFalse(UsbDirectTransport.needsHardwareVolume(null, false))
    }

    @Test
    fun aDacWithoutAVolumeStartsOnShiftsOwnWhenNothingIsChosen() {
        val session = FakeSession(volume = null)
        val transport = open(session, null)
        assertEquals(VolumeScaling.APP, transport.scaling)
        assertEquals(listOf(BitPerfectPcm.softwareGain(0.4f).toFloat()), session.gains)
        transport.close()
    }

    @Test
    fun theGainIsInPlaceBeforeTheDacIsOpenedFully() {
        for (choice in listOf(VolumeScaling.APP, VolumeScaling.SYSTEM)) {
            val log = mutableListOf<String>()
            val volume = FakeVolume(log = log)
            val session = FakeSession(volume = volume, log = log)
            val asked = mutableListOf<VolumeKind>()
            val transport = UsbDirectTransport.openWithSession(
                session = session,
                requests = listOf(StreamRequest.pcm(48_000, 2, 24)),
                scaling = choice,
                savedLevel = { asked += it; 0.5f },
            )
            assertEquals(listOf("gain", "db"), log)
            assertEquals(0.0, volume.lastSetDb!!, 1e-6)
            assertEquals(UsbVolumeMode.SOFTWARE, transport.selectedVolumeMode)
            assertNull("the DAC's volume is not the control", transport.volume)
            assertTrue(transport.hasHardwareVolume)
            val kind = if (choice == VolumeScaling.APP) VolumeKind.DIRECT_SOFTWARE else VolumeKind.DIRECT_SYSTEM
            assertEquals(listOf(kind), asked)
            transport.close()
            assertEquals("the DAC gets its own level back", true, session.lastRestoreOriginal)
        }
    }

    @Test
    fun systemIsSilentUntilThePhonesVolumeIsRead() {
        val session = FakeSession()
        val transport = open(session, VolumeScaling.SYSTEM, saved = 0.9f)
        assertEquals(listOf(0f), session.gains)
        transport.softwareLevel = 1f
        assertEquals("only the phone sets it", listOf(0f), session.gains)
        transport.setSystemGain(0.25)
        assertEquals(0.25f, session.gains.last())
        transport.close()
    }

    @Test
    fun aGainThatFailsNeverOpensTheDacFully() {
        val volume = FakeVolume()
        val session = FakeSession(volume = volume)
        session.gainError = DacException(DacErrorCode.INVALID_STATE, "no gain")
        assertTrue(runCatching { open(session, VolumeScaling.APP) }.isFailure)
        assertNull(volume.lastSetDb)
        assertTrue(session.closed)
        assertEquals(true, session.lastRestoreOriginal)
    }

    @Test
    fun parkClosesStreamWithoutClosingSession() {
        val output = FakePcmOutput()
        val session = FakeSession(output = output)
        val transport = UsbDirectTransport.openWithSession(
            session = session,
            requests = listOf(StreamRequest.pcm(48_000, 2, 24)),
        )
        assertTrue(transport.park())
        assertTrue(output.closed)
        assertFalse(session.closed)
        assertTrue(transport.volume?.available == true)
        transport.close()
        assertTrue(session.closed)
        assertEquals(true, session.lastRestoreOriginal)
    }

    @Test
    fun deviceLostEventLatchesRouteChanged() {
        val session = FakeSession()
        val transport = UsbDirectTransport.openWithSession(
            session = session,
            requests = listOf(StreamRequest.pcm(48_000, 2, 24)),
        )
        session.eventsFlow.tryEmit(DacEvent.DeviceLost)
        var snap = transport.healthCheck()
        val deadline = System.currentTimeMillis() + 1_000L
        while (snap.state != TransportState.FAILED && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
            snap = transport.healthCheck()
        }
        assertEquals(TransportState.FAILED, snap.state)
        assertEquals(FailureKind.ROUTE_CHANGED, snap.failureReason?.kind)
        transport.close()
    }

    @Test
    fun errorTableMapsAllDacErrorCodes() {
        val cases = listOf(
            DacErrorCode.BUSY to UsbDirectTransport.CANNOT_OPEN_MESSAGE,
            DacErrorCode.CLAIM to UsbDirectTransport.CANNOT_OPEN_MESSAGE,
            DacErrorCode.OPEN_FAILED to UsbDirectTransport.CANNOT_OPEN_MESSAGE,
            DacErrorCode.PERMISSION_DENIED to UsbDirectTransport.CANNOT_OPEN_MESSAGE,
            DacErrorCode.UNSUPPORTED to "format",
            DacErrorCode.IMPLICIT_FEEDBACK_UNSUPPORTED to "unsupported",
            DacErrorCode.CLOCK_UNVERIFIED to "unsupported",
            DacErrorCode.VOLUME_UNAVAILABLE to "volume_unavailable",
            DacErrorCode.RECONFIGURE_UNUSABLE to UsbDirectTransport.RETUNE_FAILED,
        )
        for ((code, expectedMessage) in cases) {
            val mapped = UsbDirectTransport.mapDacError(
                DacException(code, "detail"),
                isOpen = true,
                isRetune = false,
            )
            assertEquals(code.name, expectedMessage, mapped.message)
        }
        assertEquals(
            UsbDirectTransport.RATE_NOT_OFFERED,
            UsbDirectTransport.mapDacError(
                DacException(DacErrorCode.UNSUPPORTED, "nope"),
                isOpen = false,
                isRetune = true,
            ).message,
        )
        assertEquals(
            FailureKind.ROUTE_CHANGED,
            UsbDirectTransport.mapDacError(
                DacException(DacErrorCode.DEVICE_LOST, "gone"),
                isOpen = false,
                isRetune = false,
            ).kind,
        )
        assertEquals(
            FailureKind.PROTOCOL,
            UsbDirectTransport.mapDacError(
                DacException(DacErrorCode.CONTROL, "stall"),
                isOpen = false,
                isRetune = false,
            ).kind,
        )
        assertEquals(
            FailureKind.TIMEOUT,
            UsbDirectTransport.mapDacError(
                DacException(DacErrorCode.RECONFIGURE_DRAIN_TIMEOUT, "timeout"),
                isOpen = false,
                isRetune = true,
            ).kind,
        )
    }

    @Test
    fun volumeSnapshotClampsInfiniteDbAndPreservesRange() {
        val vol = FakeVolume(
            range = VolumeRange(minDb = -64.0, maxDb = 0.0, resDb = 0.5),
            initialDb = Double.NEGATIVE_INFINITY,
            originalDb = -12.0,
        )
        val snap = UsbDirectTransport.toSnapshot(vol)
        assertTrue(snap.available)
        assertEquals(-64.0, snap.minDb, 0.0)
        assertEquals(0.0, snap.maxDb, 0.0)
        assertEquals(-64.0, snap.currentDb, 0.0)
        assertEquals(-12.0, snap.restoreLimitDb, 0.0)
        assertEquals(0.5, snap.stepDb, 0.0)
    }

    @Test
    fun releaseLevelWritesSafeFractionWithoutRestoringOriginal() {
        val vol = FakeVolume()
        val session = FakeSession(volume = vol)
        val transport = UsbDirectTransport.openWithSession(
            session = session,
            requests = listOf(StreamRequest.pcm(48_000, 2, 24)),
        )
        transport.releaseLevel = 0.6f
        transport.close()
        assertEquals(0.6, vol.lastSetFraction ?: -1.0, 1e-4)
        assertEquals(false, session.lastRestoreOriginal)
    }

    private companion object {
        fun fakeStreamFormat(
            sampleRate: Int = 48_000,
            channels: Int = 2,
            bits: Int = 24,
        ): StreamFormat {
            val subslot = if (bits <= 16) 2 else 4
            val ctor = StreamFormat::class.java.declaredConstructors.first { it.parameterCount >= 18 }
            ctor.isAccessible = true
            val args = arrayOfNulls<Any?>(ctor.parameterCount)
            args[0] = 1L // formatId
            args[1] = StreamEncoding.PCM
            args[2] = null // dsdBitRate
            args[3] = sampleRate
            args[4] = channels
            args[5] = bits // validBits
            args[6] = subslot // subslotBytes
            args[7] = subslot * channels // bytesPerFrame
            args[8] = sampleRate // counterRateHz
            args[9] = 1 // interfaceNumber
            args[10] = 1 // altSetting
            args[11] = 1 // endpointAddress
            args[12] = SyncType.ASYNCHRONOUS
            args[13] = true // explicitFeedback
            args[14] = LinkSpeed.HIGH
            args[15] = 125 // serviceIntervalUs
            args[16] = false // rateDiffersFromRequest
            if (args.size > 17) args[17] = dev.usbdac.Pacing.Unknown
            if (args.size > 18) args[18] = null
            if (args.size > 19) args[19] = emptyList<Any>()
            return ctor.newInstance(*args) as StreamFormat
        }

        fun emptyStats(): DacStreamStats {
            val ctor = DacStreamStats::class.java.declaredConstructors.maxByOrNull { it.parameterCount }!!
            ctor.isAccessible = true
            val params = ctor.parameterTypes
            val args = Array<Any?>(params.size) { i ->
                when (params[i]) {
                    Int::class.javaPrimitiveType -> 0
                    Long::class.javaPrimitiveType -> 0L
                    Double::class.javaPrimitiveType -> 0.0
                    Float::class.javaPrimitiveType -> 1f
                    Boolean::class.javaPrimitiveType -> false
                    else -> null
                }
            }
            return ctor.newInstance(*args) as DacStreamStats
        }
    }
}
