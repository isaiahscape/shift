package app.shift.player.playback.audio.bitperfect

import app.shift.player.data.settings.BitPerfectMode
import app.shift.player.playback.audio.bitperfect.route.RouteCandidate
import app.shift.player.playback.audio.bitperfect.route.RoutePlan
import app.shift.player.playback.audio.bitperfect.route.RouteSkip
import app.shift.player.playback.audio.bitperfect.route.RouteStep
import app.shift.player.playback.audio.bitperfect.route.SkipReason
import app.shift.player.playback.audio.bitperfect.usb.UsbDescriptors
import app.shift.player.playback.audio.bitperfect.usb.UsbDescriptors.Alternate
import app.shift.player.playback.audio.bitperfect.usb.UsbDescriptors.ClockSelector
import app.shift.player.playback.audio.bitperfect.usb.UsbDescriptors.Device
import app.shift.player.playback.audio.bitperfect.usb.UsbDescriptors.Endpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputDiagnosticsTest {
    @Test
    fun nativeMessageSplitsReasonFromAttempts() {
        val (reason, attempts) = OutputDiagnostics.splitNative("USB startup timed out | c0:44100/24/alt1=USB error@set-rate;")
        assertEquals("USB startup timed out", reason)
        assertEquals("c0:44100/24/alt1=USB error@set-rate;", attempts)
        assertEquals("USB rate not offered" to null, OutputDiagnostics.splitNative("USB rate not offered"))
    }

    @Test
    fun sanitizeKeepsFixedCodesAndBoundsLength() {
        assertEquals("a1:b;c", OutputDiagnostics.sanitize("a1:b;c\n?#<>"))
        assertFalse(OutputDiagnostics.sanitize("user@example <tag> \u0000 é").contains("<"))
        assertEquals(10, OutputDiagnostics.sanitize("a".repeat(100), 10).length)
    }

    @Test
    fun openFailureLineNamesCodeKindAndAttempts() {
        val cause = IllegalStateException("usb_x | c0:96000/24/alt2=USB clock rate could not be verified@clock-valid;")
        val error = BitPerfectTransportException("unsupported", cause, FailureKind.IO, awaitsHandback = true)
        val line = OutputDiagnostics.openFailureLine(BitPerfectDriver.USB_DIRECT, 96_000, 24, false, error)
        assertTrue(line.contains("USB_DIRECT 96000Hz/24bit convert=no"))
        assertTrue(line.contains("code=unsupported, kind=IO, awaitsHandback=yes"))
        assertTrue(line.contains("attempts=c0:96000/24/alt2=USB clock rate could not be verified@clock-valid;"))
    }

    @Test
    fun fallbackNoteUsesFirstFaultOrErrorClass() {
        val fault = FaultNote(1_000, "USB_DIRECT", "IO", "USB worker failed")
        val error = BitPerfectTransportException("x", kind = FailureKind.IO)
        assertEquals(
            "fell back to normal output 640 ms after the first fault: driver=USB_DIRECT, kind=IO, code=USB worker failed",
            fallbackNote(fault, error, 1_640),
        )
        assertTrue(fallbackNote(null, error, 5).contains("kind=IO"))
    }

    @Test
    fun silentKeepAliveStartsProactivelyOnAndroid14PlusAndVivo() {
        assertTrue(app.shift.player.playback.audio.bitperfect.usb.SilentKeepAlive.shouldStartProactively(34, "Samsung"))
        assertTrue(app.shift.player.playback.audio.bitperfect.usb.SilentKeepAlive.shouldStartProactively(36, "Google"))
        assertTrue(app.shift.player.playback.audio.bitperfect.usb.SilentKeepAlive.shouldStartProactively(31, "vivo"))
        assertTrue(app.shift.player.playback.audio.bitperfect.usb.SilentKeepAlive.shouldStartProactively(33, "iQOO"))
        assertFalse(app.shift.player.playback.audio.bitperfect.usb.SilentKeepAlive.shouldStartProactively(33, "Google"))
    }

    @Test
    fun androidUsbDetailNamesMixerStatusRatesAndVolume() {
        val line = OutputDiagnostics.androidUsbDetail(
            usbIds = "20b1:3008",
            mixerStatus = "bitperfect 0 of 2",
            mixer = null,
            encodings = listOf("float", "32"),
            profiles = listOf("32@44100,48000,88200"),
            directDepths = setOf(32, 24),
            opened = 32,
            rateListed = "yes",
            volume = "7/15",
            guardEngaged = false,
        )
        assertEquals(
            "android usb usb=20b1:3008, mixer=bitperfect 0 of 2, encodings=[float,32], " +
                "profiles=[32@44100,48000,88200], directDepths=[24,32], opened=32, rateListed=yes, volume=7/15, " +
                "mediaGuard=off",
            line,
        )
    }

    @Test
    fun underrunLinesAreReportedOnFirstAndOnGrowth() {
        assertFalse(OutputDiagnostics.shouldReportUnderruns(0, 0))
        assertTrue(OutputDiagnostics.shouldReportUnderruns(1, 0))
        assertFalse(OutputDiagnostics.shouldReportUnderruns(3, 1))
        assertTrue(OutputDiagnostics.shouldReportUnderruns(6, 1))
        assertEquals(
            "AudioTrack underruns: 2 on DIRECT_PCM 44100Hz/24bit, 120 ms after open",
            OutputDiagnostics.audioTrackUnderrunLine("DIRECT_PCM", 44_100, 24, 2, 120),
        )
    }

    @Test
    fun slowStartLineSplitsTheWait() {
        assertEquals(
            "slow start: USB_DIRECT took 1916 ms from open to first audio " +
                "(open to play 600 ms, play to audio 1316 ms, lead-in silence 500 ms)",
            OutputDiagnostics.slowStartLine("USB_DIRECT", 1916, 600, 1316, 500),
        )
    }

    @Test
    fun encodingNamesAreBitsOrFloat() {
        assertEquals("16", OutputDiagnostics.encodingName(android.media.AudioFormat.ENCODING_PCM_16BIT))
        assertEquals("float", OutputDiagnostics.encodingName(android.media.AudioFormat.ENCODING_PCM_FLOAT))
        assertEquals("24", OutputDiagnostics.encodingName(21))
        assertEquals("32", OutputDiagnostics.encodingName(22))
        assertEquals("x99", OutputDiagnostics.encodingName(99))
    }

    @Test
    fun snapshotIsEmptyUntilAnOpenHappens() {
        OutputDiagnostics.resetForTest()
        assertEquals("", OutputDiagnostics.snapshot())
        OutputDiagnostics.noteOpened(BitPerfectDriver.USB_DIRECT, "USB_DIRECT usb=1234:abcd")
        assertTrue(OutputDiagnostics.snapshot().contains("opens: USB_DIRECT 1"))
        assertTrue(OutputDiagnostics.snapshot().contains("last open: USB_DIRECT usb=1234:abcd"))
        OutputDiagnostics.resetForTest()
    }

    @Test
    fun deviceSummaryIsBoundedAndHasNoNames() {
        val data = Endpoint(address = 0x01, attributes = 0x05, maxPacket = 392, interval = 1)
        val feedback = Endpoint(address = 0x81, attributes = 0x11, maxPacket = 4, interval = 4)
        val alternates = (1..10).map {
            Alternate(
                alternate = it, uac2 = true, clock = 5, channels = 2, bits = 24, subslot = 3, pcm = true,
                endpoints = listOf(data, feedback), selectors = listOf(ClockSelector(7, 2, false)), multiplied = it == 1,
            )
        }
        val summary = Device(vendor = 0x152a, product = 0x8750, alternates = alternates).summary()
        assertTrue(summary.startsWith("usb=152a:8750 uac2 10 alts a1[24/3 2ch ep1 sync1 pkt392 int1 fb81/4 clk5 sel7:2 mul]"))
        assertTrue(summary.contains("+2 more"))
        assertTrue(summary.length <= 600)
        assertEquals("0001", UsbDescriptors.hex4(1))
    }
    @Test
    fun theLadderListsEveryStepWithItsReason() {
        val plan = RoutePlan(
            BitPerfectMode.USB_DIRECT,
            listOf(
                RouteStep.Skip(RouteSkip(BitPerfectDriver.USB_DIRECT, SkipReason.PERMISSION_NEEDED)),
                RouteStep.Skip(RouteSkip(BitPerfectDriver.DIRECT_PCM, SkipReason.UNSUPPORTED, bits = 24)),
                RouteStep.Try(RouteCandidate(BitPerfectDriver.DIRECT_PCM, "android:7", 44_100, 2, 32, false)),
                RouteStep.Try(RouteCandidate(BitPerfectDriver.USB_DIRECT, "usb", 44_100, 2, 16, true)),
            ),
        )
        assertEquals(
            listOf("USB_DIRECT:PERMISSION_NEEDED", "DIRECT_PCM:UNSUPPORTED@24b", "DIRECT_PCM@44100/32", "USB_DIRECT@44100/16c"),
            OutputDiagnostics.ladder(plan),
        )
    }

    @Test
    fun normalOutputWithADacAttachedSaysWhyInFixedCodesAndIsWrittenOncePerCause() {
        OutputDiagnostics.resetForTest()
        app.shift.player.data.AppDiagnostics.resetUsbForTest()
        val line = OutputDiagnostics.normalWithDacLine(
            reason = "no output of the plan can open", configured = "USB_ANDROID", effective = "OFF",
            picked = "PHONE", newest = "USB", sdk = 34, androidListed = false, directPermission = null,
            ladder = listOf("ANDROID_MIXER:UNSUPPORTED", "DIRECT_PCM:FAILED@24b"),
        )
        assertEquals(
            "normal output with a DAC attached: reason=no output of the plan can open, configured=USB_ANDROID, " +
                "effective=OFF, picked=PHONE, newest=USB, sdk=34, androidUsbListed=no, directPermission=unknown, " +
                "ladder=ANDROID_MIXER:UNSUPPORTED;DIRECT_PCM:FAILED@24b",
            line,
        )
        OutputDiagnostics.recordOnce(line)
        OutputDiagnostics.recordOnce(line)
        assertEquals(1, app.shift.player.data.AppDiagnostics.usbSection().lines().count { it.contains("normal output with a DAC attached") })
    }

    @Test
    fun theLineSaysWhatAndroidAnsweredForTheAndroidSteps() {
        val detail = OutputDiagnostics.androidSkipDetail(
            mixerStatus = "bitperfect 0 of 3", mixerHasFormat = false,
            directProbe = linkedMapOf(16 to false, 24 to false, 32 to true), activeRoute = "PHONE",
        )
        assertEquals("mixer bitperfect 0 of 3|mixerFormat no|probe 16=no 24=no 32=yes|route PHONE", detail)
        val line = OutputDiagnostics.normalWithDacLine(
            reason = "no output of the plan can open", configured = "USB_ANDROID", effective = "USB_ANDROID",
            picked = "none", newest = "USB", sdk = 37, androidListed = true, directPermission = false,
            ladder = listOf("ANDROID_MIXER:UNSUPPORTED", "DIRECT_PCM:UNSUPPORTED"), android = detail,
        )
        assertTrue(line.endsWith(", android=$detail"))
    }

    @Test
    fun theAndroidDetailSaysUnknownWhereAndroidWasNotAsked() {
        assertEquals(
            "mixer unavailable (api)|mixerFormat unknown|probe none|route USB",
            OutputDiagnostics.androidSkipDetail("unavailable (api)", null, emptyMap(), "USB"),
        )
    }

    @Test
    fun usbProgressWatchdogToleratesSchedulerStallWakeupButStillTimesOutDeadDac() {
        val watchdog = app.shift.player.playback.audio.bitperfect.usb.UsbProgressWatchdog()
        val ok = app.shift.player.playback.audio.bitperfect.usb.UsbProgressWatchdog.TickResult.OK
        val reanchored = app.shift.player.playback.audio.bitperfect.usb.UsbProgressWatchdog.TickResult.STALL_REANCHORED
        val timedOut = app.shift.player.playback.audio.bitperfect.usb.UsbProgressWatchdog.TickResult.TIMED_OUT
        val s = 1_000_000_000L
        watchdog.reset(s)

        // Normal tick with advance.
        assertEquals(ok, watchdog.onTick(nowNs = 2 * s, playing = true, hasPendingFrames = true, advanced = true))

        // OS freezes process for 52.5 s; first wake-up tick has no confirmed advance yet -> re-anchor, no timeout.
        val wakeup = 54_500_000_000L
        assertEquals(reanchored, watchdog.onTick(nowNs = wakeup, playing = true, hasPendingFrames = true, advanced = false))

        // Next tick 200 ms later advances -> stall counter resets cleanly.
        assertEquals(ok, watchdog.onTick(nowNs = wakeup + 200_000_000L, playing = true, hasPendingFrames = true, advanced = true))

        // Genuinely hung DAC: regular 500 ms ticks without advance time out at 2.5 s.
        var t = wakeup + 200_000_000L
        repeat(4) {
            t += 500_000_000L
            assertEquals(ok, watchdog.onTick(nowNs = t, playing = true, hasPendingFrames = true, advanced = false))
        }
        t += 500_000_000L
        assertEquals(timedOut, watchdog.onTick(nowNs = t, playing = true, hasPendingFrames = true, advanced = false))

        // Repeated OS stalls with zero advance cap at 2 grace re-anchors and trip on the 3rd stall.
        watchdog.reset(s)
        assertEquals(reanchored, watchdog.onTick(nowNs = 5 * s, playing = true, hasPendingFrames = true, advanced = false))
        assertEquals(reanchored, watchdog.onTick(nowNs = 10 * s, playing = true, hasPendingFrames = true, advanced = false))
        assertEquals(timedOut, watchdog.onTick(nowNs = 15 * s, playing = true, hasPendingFrames = true, advanced = false))
    }
}
