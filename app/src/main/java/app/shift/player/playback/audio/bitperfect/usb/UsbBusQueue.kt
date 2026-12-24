package app.shift.player.playback.audio.bitperfect.usb

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How much music waits on the USB bus of the stream that is open, for the page
 * that shows it. It can be more than was asked for: the library deepens it by
 * itself after lost audio.
 */
internal object UsbBusQueue {
    private val _ms = MutableStateFlow<Int?>(null)

    /** In milliseconds. Null without a stream, and while the library gives no depth. */
    val ms: StateFlow<Int?> = _ms.asStateFlow()

    fun onDepth(us: Long) {
        _ms.value = if (us > 0) ((us + 500) / 1_000).toInt().coerceAtLeast(1) else null
    }

    fun onClosed() {
        _ms.value = null
    }
}
