package app.shift.player.playback

/**
 * Where a Mix it preview is: off, getting both songs ready, or playing [progress]
 * (0..1) of the way through. Shared so the player's mix view can show it.
 */
data class MixItPreviewState(
    val active: Boolean = false,
    val preparing: Boolean = false,
    val progress: Float = 0f,
    /** The last preview could not start or stopped on an error. */
    val failed: Boolean = false,
)
