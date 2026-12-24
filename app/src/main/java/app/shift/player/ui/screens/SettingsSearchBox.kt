package app.shift.player.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * The search on Settings' main page. The page draws the field and the top bar
 * the button that opens it, so what they share is kept here.
 */
@Stable
class SettingsSearchBox internal constructor(query: String = "", opened: Boolean = false) {
    var query by mutableStateOf(query)
        private set
    private var opened by mutableStateOf(opened)

    /** Only a tap brings the keyboard up: not coming back to a search that was left open. */
    internal var focusWanted = false

    val open: Boolean get() = opened || query.isNotEmpty()

    fun toggle() {
        if (open) {
            close()
        } else {
            focusWanted = true
            opened = true
        }
    }

    /** Emptied by hand, the field stays to be typed into again. */
    internal fun type(text: String) {
        opened = true
        query = text
    }

    /** Takes the query along. */
    internal fun close() {
        focusWanted = false
        opened = false
        query = ""
    }

    internal companion object {
        val Saver: Saver<SettingsSearchBox, Any> = listSaver<SettingsSearchBox, Any>(
            save = { listOf(it.query, it.opened) },
            restore = { SettingsSearchBox(query = it[0] as String, opened = it[1] as Boolean) },
        )
    }
}

/**
 * The page's own search, saved with the page so it survives a trip into one of
 * the pages it found, and handed to [onShown] for as long as the page is up.
 */
@Composable
internal fun rememberSettingsSearchBox(onShown: ((SettingsSearchBox?) -> Unit)?): SettingsSearchBox {
    val box = rememberSaveable(saver = SettingsSearchBox.Saver) { SettingsSearchBox() }
    if (onShown != null) {
        DisposableEffect(box) {
            onShown(box)
            onDispose { onShown(null) }
        }
    }
    return box
}
