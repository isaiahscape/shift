package app.shift.player.playback.audio.bitperfect.usb

import app.shift.player.data.settings.AppSettings
import dev.usbdac.DacStreamStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbFeedWatchTest {
    private fun ms(value: Long) = value * 1_000_000L

    /** Ticks every 10 ms with a write each time, over [range]. */
    private fun UsbFeedWatch.playNormally(range: LongRange) {
        for (at in range step 10) {
            onTick(ms(at))
            onWrite(ms(at))
        }
    }

    private fun UsbFeedWatch.token(usbLost: Boolean = false) = cause(250, usbLost).substringBefore(' ')

    @Test
    fun aHeldUpPlayerThreadIsNamed() {
        val feed = UsbFeedWatch()
        feed.playNormally(10L..500L)
        feed.onTick(ms(800))
        assertEquals("cause=player_thread threadGapMs=300 writeGapMs=300", feed.cause(250, usbLost = false))
    }

    @Test
    fun aThreadThatCameByWithNothingToWriteHadNoMusic() {
        val feed = UsbFeedWatch()
        feed.playNormally(10L..500L)
        for (at in 510L..900L step 10) feed.onTick(ms(at))
        assertEquals("cause=no_music", feed.token())
    }

    @Test
    fun aSteadyFeedLeavesTheUsbSideOrNothingToBlame() {
        val feed = UsbFeedWatch()
        feed.playNormally(10L..900L)
        assertEquals("cause=usb", feed.token(usbLost = true))
        assertEquals("cause=unknown", feed.token())
    }

    @Test
    fun aGapIsStillKnownOneStretchLaterAndThenForgotten() {
        val feed = UsbFeedWatch()
        feed.playNormally(10L..100L)
        feed.onTick(ms(500))
        feed.roll()
        feed.playNormally(510L..900L)
        assertEquals("cause=player_thread", feed.token())
        feed.roll()
        feed.roll()
        assertEquals("cause=unknown", feed.token())
    }

    @Test
    fun aPauseIsNotAGap() {
        val feed = UsbFeedWatch()
        feed.playNormally(10L..100L)
        feed.reset()
        feed.playNormally(60_000L..60_100L)
        assertEquals("cause=unknown", feed.token())
    }

    private fun UsbHealth.at(atMs: Long, stats: DacStreamStats, force: Boolean = false) =
        next(stats, ms(atMs), force) { lost -> "cause=test lost=$lost" }

    @Test
    fun healthIsSilentUntilSomethingIsCounted() {
        assertNull(UsbHealth().at(0, stats()))
        assertNull(UsbHealth().at(0, stats(), force = true))
    }

    @Test
    fun healthWritesOnlyWhenACountGoesUpAndNotTooOften() {
        val health = UsbHealth()
        assertTrue(health.at(0, stats(underruns = 1))!!.contains("underruns=1"))
        // The same counts later, whatever else moved.
        assertNull(health.at(60_000, stats(underruns = 1, effectiveRateHz = 48_001.0)))
        assertNotNull(health.at(61_000, stats(underruns = 2)))
        assertNull(health.at(61_500, stats(underruns = 9)))
        assertTrue(health.at(66_000, stats(underruns = 9))!!.contains("underruns=9"))
    }

    @Test
    fun theEndOfAStreamWritesWhatWasHeldBack() {
        val health = UsbHealth()
        health.at(0, stats(underruns = 1))
        assertNull(health.at(500, stats(underruns = 3)))
        assertTrue(health.at(600, stats(underruns = 3), force = true)!!.contains("underruns=3"))
    }

    @Test
    fun onlyAnUnderrunAsksForACause() {
        assertTrue(UsbHealth().at(0, stats(underruns = 1, lostFrames = 4))!!.endsWith("cause=test lost=true"))
        assertTrue(!UsbHealth().at(0, stats(lostFrames = 4))!!.contains("cause="))
    }

    @Test
    fun aThreadLaterThanTheQueueIsNamedOncePerLongerGap() {
        val health = UsbHealth()
        assertNull(health.at(0, stats(queueUs = 30_000, loopGapUs = 29_000)))
        assertTrue(
            health.at(10_000, stats(queueUs = 30_000, loopGapUs = 41_000))!!
                .contains("busEmpty=yes loopGapUs=41000 queueUs=30000"),
        )
        // The longest gap stands in the counters from then on.
        assertNull(health.at(20_000, stats(queueUs = 30_000, loopGapUs = 41_000)))
        assertNotNull(health.at(30_000, stats(queueUs = 30_000, loopGapUs = 55_000)))
    }

    @Test
    fun theBusQueueIsAsDeepAsItGoesUnlessChosenOtherwise() {
        val profile = AppSettings.usbQueueProfile.value
        val adaptive = AppSettings.usbAdaptiveQueue.value
        fun queue() = UsbDirectTransport.buildDacConfig(requireHardwareVolume = false)
            .let { it.busQueueMs to it.transfersInFlight }
        try {
            AppSettings.usbAdaptiveQueue.value = true
            AppSettings.usbQueueProfile.value = "BALANCED"
            assertEquals(32 to 16, queue())
            AppSettings.usbQueueProfile.value = "LOW_CPU"
            assertEquals(32 to 8, queue())
            AppSettings.usbQueueProfile.value = "LOW_LATENCY"
            assertEquals(8 to 8, queue())
            AppSettings.usbQueueProfile.value = "BALANCED"
            AppSettings.usbAdaptiveQueue.value = false
            assertEquals(16 to 8, queue())
        } finally {
            AppSettings.usbQueueProfile.value = profile
            AppSettings.usbAdaptiveQueue.value = adaptive
        }
    }

    @Test
    fun theDepthShownIsTheOneAskedFor() {
        assertEquals(8, UsbDirectTransport.busQueueMs("LOW_LATENCY", adaptive = true))
        assertEquals(32, UsbDirectTransport.busQueueMs("BALANCED", adaptive = true))
        assertEquals(32, UsbDirectTransport.busQueueMs("LOW_CPU", adaptive = true))
        assertEquals(16, UsbDirectTransport.busQueueMs("BALANCED", adaptive = false))
    }

    @Test
    fun aDepthIsOnlyThereWhileAStreamGivesOne() {
        UsbBusQueue.onDepth(30_000)
        assertEquals(30, UsbBusQueue.ms.value)
        UsbBusQueue.onDepth(0)
        assertNull(UsbBusQueue.ms.value)
        UsbBusQueue.onDepth(8_000)
        UsbBusQueue.onClosed()
        assertNull(UsbBusQueue.ms.value)
    }

    @Test
    fun aReleaseIsWaitedForOnOneClockHoweverLongThePhoneSlept() {
        var now = 900_000_000L
        val releases = UsbReleases { now }
        val began = releases.begin(5)
        now += 200
        assertEquals(UsbDirectTransport.CLOSING_MESSAGE, releases.busyFailure(5).message)
        // A release that began since is not ended by the earlier one.
        val again = releases.begin(5)
        releases.end(5, began)
        assertEquals(UsbDirectTransport.CLOSING_MESSAGE, releases.busyFailure(5).message)
        releases.end(5, again)
        assertEquals("usb_busy", releases.busyFailure(5).message)
    }

    @Test
    fun theReserveIsTheSameWhoeverSetsTheVolume() {
        val config = UsbDirectTransport.buildDacConfig(requireHardwareVolume = false)
        assertEquals(UsbDirectTransport.RESERVE_MS, config.bufferTargetMs)
        assertEquals(UsbDirectTransport.RESERVE_MS, config.processingBufferTargetMs)
    }

    private companion object {
        fun stats(
            underruns: Long = 0,
            lostFrames: Long = 0,
            effectiveRateHz: Double = 48_000.0,
            queueUs: Long = 0,
            loopGapUs: Long = 0,
        ) = DacStreamStats(
            state = null, bitPerfect = false, bitPerfectBlocker = null, softwareGain = 1f,
            underruns = underruns, lostFrames = lostFrames, shortPackets = 0, zeroPackets = 0, urbTimeouts = 0,
            completedTransfers = 0, framesWritten = 0, framesCompleted = 0, playedFrames = 0,
            latencyFrames = 0, latencyMs = 0.0, queuedFrames = 0, bufferMs = 0, bufferTargetMs = 250,
            bufferCapacityMs = 500, transferQueueDepth = 0, lastTurnaroundUs = 0, maxTurnaroundUs = 0,
            lastSubmitGapUs = 0, maxSubmitGapUs = 0, effectiveRateHz = effectiveRateHz, feedbackActive = false,
            feedbackReports = 0, feedbackTimeouts = 0, feedbackErrors = 0, feedbackRejected = 0,
            feedbackAgeMs = null, feedbackRateHz = null, feedbackStale = false,
            adaptiveQueueUs = queueUs, maxWorkerLoopGapUs = loopGapUs,
        )
    }
}
