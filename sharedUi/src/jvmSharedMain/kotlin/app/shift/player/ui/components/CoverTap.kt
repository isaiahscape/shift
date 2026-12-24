package app.shift.player.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize

/** A cover that was tapped: which page it opens, and where it sat, for that page to grow out of. */
class CoverTap(
    /** The browse id of the page behind it. */
    val cover: String,
    /** In the window. */
    val bounds: Rect,
    val corner: Float,
    /** The window it was in: turned or resized since, it is somewhere else. */
    val window: IntSize,
    private val at: Long = System.nanoTime(),
) {
    /** What it looked like, until the page has its own picture up. Recorded a frame after the tap. */
    var picture: GraphicsLayer? = null
        get() = field?.takeUnless { it.isReleased }
        internal set
    private var context: GraphicsContext? = null
    private var done = false

    /** Whether a page that opens now is opening from this tap. */
    fun isFresh(now: Long = System.nanoTime()): Boolean = now - at < FRESH_NANOS

    internal fun keep(layer: GraphicsLayer, from: GraphicsContext) {
        if (done) {
            from.releaseGraphicsLayer(layer)
        } else {
            picture = layer
            context = from
        }
    }

    /** Lets go of the picture; where it sat is still good for the way back. */
    fun release() {
        done = true
        picture?.let { context?.releaseGraphicsLayer(it) }
        picture = null
        context = null
    }

    private companion object {
        const val FRESH_NANOS = 1_000_000_000L
    }
}

/** The last cover tapped, handed from the card to whoever moves the pages. */
@Stable
class CoverTaps {
    var last: CoverTap? = null
        private set
    var window: IntSize = IntSize.Zero

    /** "Reduce animation": nothing grows, so nothing is written down. */
    var still: Boolean = false

    fun record(tap: CoverTap) {
        last?.release()
        last = tap
    }
}

/** Null where pages don't grow out of covers: the television's. */
val LocalCoverTaps = staticCompositionLocalOf<CoverTaps?> { null }

/** One card's cover: [coverSource] goes on the picture, [tapped] in the card's click, before it opens the page. */
@Stable
class CoverSource internal constructor(
    private val taps: CoverTaps?,
    private val cover: String?,
    private val corner: Dp,
    private val density: Density,
    internal val context: GraphicsContext,
) {
    internal var coordinates: LayoutCoordinates? = null
    internal var pending: CoverTap? = null

    /** Read while drawing, so that a tap asks for a frame to record. */
    internal var requests by mutableIntStateOf(0)
    internal var handled = 0

    fun tapped() {
        if (taps == null || cover == null || taps.still) return
        val place = coordinates?.takeIf { it.isAttached } ?: return
        val bounds = Rect(place.positionInWindow(), place.size.toSize())
        if (bounds.isEmpty) return
        val round = with(density) { corner.toPx() }.coerceAtMost(bounds.minDimension / 2f)
        val tap = CoverTap(cover, bounds, round, taps.window)
        taps.record(tap)
        pending = tap
        requests++
    }
}

/** For the card that opens the page [cover] is the id of. [corner] is its picture's; a circle's is [Dp.Infinity]. */
@Composable
fun rememberCoverSource(cover: String?, corner: Dp): CoverSource {
    val taps = LocalCoverTaps.current
    val density = LocalDensity.current
    val context = LocalGraphicsContext.current
    return remember(taps, cover, corner, density, context) { CoverSource(taps, cover, corner, density, context) }
}

/** Marks the picture [source] is about. Before the picture's own clip, so that what is recorded has its shape. */
fun Modifier.coverSource(source: CoverSource): Modifier = this
    .onPlaced { source.coordinates = it }
    .drawWithContent {
        drawContent()
        val request = source.requests
        if (request == source.handled) return@drawWithContent
        source.handled = request
        val tap = source.pending ?: return@drawWithContent
        source.pending = null
        val layer = source.context.createGraphicsLayer()
        layer.record { this@drawWithContent.drawContent() }
        tap.keep(layer, source.context)
    }
