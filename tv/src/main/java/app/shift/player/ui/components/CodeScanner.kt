package app.shift.player.ui.components

import androidx.compose.runtime.Composable

/** A TV has no camera to point at a code. */
internal class CodeScanner {
    suspend fun scan(): String? = null
}

@Composable
internal fun rememberCodeScanner(): CodeScanner? = null
