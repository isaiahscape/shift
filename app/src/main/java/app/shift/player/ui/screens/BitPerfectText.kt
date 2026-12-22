package app.shift.player.ui.screens

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.shift.player.R
import app.shift.player.data.settings.BitPerfectMode
import app.shift.player.playback.audio.bitperfect.BitPerfectDriver
import app.shift.player.playback.audio.bitperfect.BitPerfectOutput
import app.shift.player.playback.audio.bitperfect.UsbVolumeMode
import app.shift.player.playback.audio.bitperfect.usb.BitPerfectVerifier

// The words for bit-perfect output, for every page that names a mode or says how it is doing.

@Composable
internal fun BitPerfectMode.localizedLabel(): String = stringResource(
    when (this) {
        BitPerfectMode.OFF -> R.string.off
        BitPerfectMode.USB_ANDROID -> R.string.bit_perfect_mode_usb_android
        BitPerfectMode.DAP_EXCLUSIVE -> R.string.bit_perfect_mode_dap_exclusive
        BitPerfectMode.USB_DIRECT -> R.string.bit_perfect_mode_usb_direct
    },
)

/** Whether this phone can use [this] at all, independent of what is plugged in. */
internal val BitPerfectMode.isSupported: Boolean
    get() = when (this) {
        BitPerfectMode.OFF -> true
        BitPerfectMode.USB_ANDROID -> Build.VERSION.SDK_INT >= 34
        BitPerfectMode.DAP_EXCLUSIVE -> Build.VERSION.SDK_INT >= 27
        BitPerfectMode.USB_DIRECT -> true
    }

@Composable
internal fun BitPerfectMode.description(): String = stringResource(
    when {
        this == BitPerfectMode.USB_ANDROID && !isSupported -> R.string.bit_perfect_requires_android_14
        this == BitPerfectMode.DAP_EXCLUSIVE && !isSupported -> R.string.bit_perfect_requires_android_8_1
        this == BitPerfectMode.OFF -> R.string.bit_perfect_mode_off_subtitle
        this == BitPerfectMode.USB_ANDROID -> R.string.bit_perfect_mode_usb_android_request
        this == BitPerfectMode.USB_DIRECT -> R.string.bit_perfect_mode_usb_direct_subtitle
        else -> R.string.bit_perfect_mode_dap_exclusive_subtitle
    },
)

/**
 * What the exclusive output is doing now, rather than what was asked of it:
 * a mode can be on while the playing track still goes through the mixer.
 */
@Composable
private fun bitPerfectSubtitle(mode: BitPerfectMode, status: BitPerfectOutput.Status): String = when {
    mode == BitPerfectMode.OFF || !mode.isSupported -> mode.description()
    status.active && status.dacLimited -> stringResource(
        R.string.bit_perfect_status_dac_limited,
        status.deviceName.orEmpty(),
        "%.1f".format(status.sampleRateHz / 1000.0),
        status.outputBits,
    )
    status.active && !status.exact -> stringResource(
        if (mode == BitPerfectMode.USB_ANDROID) R.string.bit_perfect_status_usb_pcm_changed
        else R.string.bit_perfect_status_inexact,
        status.deviceName.orEmpty(),
    )
    status.active -> stringResource(
        R.string.bit_perfect_status_active,
        status.deviceName.orEmpty(),
        "%.1f".format(status.sampleRateHz / 1000.0),
        status.outputBits,
    )
    mode == BitPerfectMode.USB_ANDROID && status.fallbackReason == BitPerfectOutput.NO_ANDROID_MIXER_PROFILE ->
        stringResource(R.string.bit_perfect_usb_no_profiles)
    mode == BitPerfectMode.USB_ANDROID && status.fallbackReason == BitPerfectOutput.ANDROID_MIXER_FORMAT_MISMATCH ->
        stringResource(R.string.bit_perfect_usb_format_mismatch)
    mode == BitPerfectMode.USB_ANDROID && status.fallbackReason == BitPerfectOutput.ANDROID_MIXER_REJECTED ->
        stringResource(R.string.bit_perfect_usb_request_failed)
    status.fallbackReason == "exclusive_unavailable" -> stringResource(R.string.bit_perfect_standard_output)
    status.fallbackReason != null -> stringResource(R.string.bit_perfect_status_unavailable, status.fallbackReason)
    mode == BitPerfectMode.USB_ANDROID -> stringResource(R.string.bit_perfect_status_usb_waiting)
    else -> stringResource(R.string.bit_perfect_status_waiting)
}

/** What bit-perfect is doing, in one line: the same on its Settings row and on Home. */
@Composable
internal fun bitPerfectSummary(
    mode: BitPerfectMode,
    status: BitPerfectOutput.Status,
    softwareVolume: Boolean,
    outputName: String,
): String = when {
    mode == BitPerfectMode.OFF -> stringResource(R.string.bit_perfect_off_summary)
    // Shift's own volume or the phone's: either way the samples are scaled.
    (softwareVolume || (status.active && status.selectedVolumeMode == UsbVolumeMode.SOFTWARE)) &&
        status.driver == BitPerfectDriver.USB_DIRECT.label ->
        stringResource(R.string.usb_volume_software_inexact)
    status.active && status.driver == BitPerfectDriver.USB_DIRECT.label &&
        !status.dacOutputVerified && status.blocker != null -> {
        val reason = bitPerfectBlockerText(status.blocker)
        "${bitPerfectSubtitle(mode, status)} · $reason"
    }
    status.dacOutputVerified || status.exclusiveOutputVerified || status.androidMixerOutputVerified ||
        status.fallbackReason != null -> bitPerfectSubtitle(mode, status)
    outputName.isNotBlank() -> "${stringResource(R.string.bit_perfect_standard_output)} · $outputName"
    else -> bitPerfectSubtitle(mode, status)
}

@Composable
internal fun bitPerfectBlockerText(blocker: String): String = stringResource(
    bitPerfectBlockerRes(blocker),
)

internal fun bitPerfectBlockerRes(blocker: String): Int = when (blocker) {
    BitPerfectVerifier.BLOCKER_LOST_FRAMES -> R.string.bit_perfect_reason_lost_frames
    BitPerfectVerifier.BLOCKER_FORMAT_CHANGED -> R.string.bit_perfect_reason_format_changed
    BitPerfectVerifier.BLOCKER_CLOCK_UNVERIFIED -> R.string.bit_perfect_reason_clock_unverified
    BitPerfectVerifier.BLOCKER_SOFTWARE_GAIN -> R.string.bit_perfect_reason_software_gain
    BitPerfectVerifier.BLOCKER_UNSYNCHRONIZED -> R.string.bit_perfect_reason_unsynchronized
    BitPerfectVerifier.BLOCKER_FEEDBACK_UNLOCKED -> R.string.bit_perfect_reason_feedback_unlocked
    BitPerfectVerifier.BLOCKER_PAYLOAD_UNVERIFIED -> R.string.bit_perfect_reason_payload_unverified
    else -> R.string.bit_perfect_reason_unknown
}
