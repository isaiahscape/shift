package app.shift.player.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Neutral bridge that lets the player screen ask the host app to open the
 * shared pop-up queue sheet and adopt the app's live motion scheme without
 * coupling `/ui/player/` to app chrome.
 */
object PlayerQueueBridge {
    @Volatile
    private var openHandler: (() -> Unit)? = null

    @Volatile
    private var closeHandler: (() -> Unit)? = null

    @Volatile
    private var dismissPlayerHandler: (() -> Unit)? = null

    var appMotionScheme: MotionScheme? by mutableStateOf(null)

    fun attach(
        onOpen: () -> Unit,
        onClose: () -> Unit,
        onDismissPlayer: () -> Unit = {},
    ) {
        openHandler = onOpen
        closeHandler = onClose
        dismissPlayerHandler = onDismissPlayer
    }

    fun detach() {
        openHandler = null
        closeHandler = null
        dismissPlayerHandler = null
    }

    fun open(): Boolean {
        val handler = openHandler ?: return false
        handler()
        return true
    }

    fun close() {
        closeHandler?.invoke()
    }

    fun dismissPlayer() {
        dismissPlayerHandler?.invoke()
    }

    @Composable
    fun WrapWithAppMotion(content: @Composable () -> Unit) {
        val scheme = appMotionScheme
        if (scheme != null) {
            MaterialTheme(motionScheme = scheme, content = content)
        } else {
            content()
        }
    }
}
