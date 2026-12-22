package app.shift.player.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.AndroidEmbeddedExternalSurface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.shift.player.data.settings.AppSettings
import kotlinx.coroutines.delay

/**
 * Diffuse's picture of the playing song, faded in with its first frame. Nothing
 * at all while the setting is off, Diffuse is missing, or it gave no picture:
 * whatever is under this stays the backdrop.
 *
 * It runs only while the player is in front; Diffuse is let go of otherwise.
 */
@Composable
internal fun DiffuseBackdrop(modifier: Modifier) {
    val wanted by AppSettings.fluidBackground.collectAsStateWithLifecycle()
    if (!wanted) return
    val context = LocalContext.current
    val component = remember(context) { DiffuseLink.refresh(context) } ?: return
    val state by DiffuseLink.state.collectAsStateWithLifecycle()
    if (state != DiffuseLink.State.READY) return

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var live by remember { mutableStateOf(false) }
    val shown = animateFloatAsState(
        targetValue = if (live) 1f else 0f,
        animationSpec = tween(durationMillis = 480),
        label = "fluidBackdrop",
    )
    BoxWithConstraints(modifier) {
        val (width, height) = fluidFrameSize(constraints.maxWidth, constraints.maxHeight) ?: return@BoxWithConstraints
        key(width, height) {
            AndroidEmbeddedExternalSurface(
                // Never quite at nothing: a layer at zero is not drawn at all, and
                // the surface to hand over only comes to be when it is.
                modifier = Modifier.stretchedFrom(width, height) { shown.value.coerceAtLeast(ALMOST_NOTHING) },
                isOpaque = true,
            ) {
                onSurface { surface, _, _ ->
                    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        // Diffuse can stop by itself, or miss one start: it is asked again for as
                        // long as this is on screen, less often while it gives nothing.
                        var wait = RETRY_MS
                        while (DiffuseLink.state.value == DiffuseLink.State.READY) {
                            val played = try {
                                DiffuseLink.stream(context, component, surface, width, height) { live = true }
                            } finally {
                                live = false
                            }
                            if (played) wait = RETRY_MS
                            delay(wait)
                            wait = (wait * 2).coerceAtMost(MAX_RETRY_MS)
                        }
                    }
                }
            }
        }
        // The words on it are white, whatever brightness Diffuse is set to.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }.background(Shade))
    }
}

/**
 * Lays this out at [width] by [height] pixels and draws it stretched over all the
 * room there is. The surface is then the size Diffuse draws at by being that
 * size: a `surfaceSize` of its own is lost when the app comes back from the home
 * screen, where Android sets the surface to the view's size without a word, and
 * the picture sat small in the bottom corner of it.
 */
private fun Modifier.stretchedFrom(width: Int, height: Int, alpha: () -> Float): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(Constraints.fixed(width, height))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeWithLayer(0, 0) {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = constraints.maxWidth / width.toFloat()
                scaleY = constraints.maxHeight / height.toFloat()
                this.alpha = alpha()
            }
        }
    }

private const val ALMOST_NOTHING = 1f / 255f
private const val RETRY_MS = 1_000L
private const val MAX_RETRY_MS = 30_000L

private val Shade = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.34f),
    0.5f to Color.Black.copy(alpha = 0.26f),
    1f to Color.Black.copy(alpha = 0.36f),
)
