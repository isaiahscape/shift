package app.shift.player.ui.navigation

import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import app.shift.player.ui.components.CoverTap
import app.shift.player.ui.components.CoverTaps
import app.shift.player.ui.screens.CIDER_PAGE_ID
import kotlin.math.max
import kotlin.math.min

/**
 * How pages move when they are not just sliding. One opened from a cover grows
 * out of it: a block of the page's own colour, with the cover on its way to its
 * place on it, and the rest of the page coming in once there is room for it. Back
 * is the same the other way, and a finger swiping back takes it most of that way
 * itself. Any other page swiped away follows the finger as a card, the way
 * Android's own apps do.
 *
 * All of it is drawing. A page is laid out once, where it will stand, and its
 * layer is cut and moved; nothing is measured again on the way.
 */

/** The id a cover has for this page, where there can be one. */
internal val AppDestination.cover: String?
    get() = when (this) {
        is AppDestination.Release -> browseId
        is AppDestination.Route -> (entry.route as? AppRoute.CiderPlaylistPage)?.let { CIDER_PAGE_ID + it.playlist.id }
        is AppDestination.Tab -> null
    }

/**
 * Where a page lies among the others: always the same place, as a page that is still
 * there from the last change keeps the one it was given then. The tab Back ends on is
 * the lowest, as every other page can be swiped away from over it.
 */
internal fun AppDestination.layer(startTab: Int): Float =
    if (this is AppDestination.Tab && index == startTab) -1f else depth.toFloat()

/** One page making way for another. */
internal class PageChange(
    val from: String,
    val to: String,
    /** A finger is taking [from] away. */
    val swiped: Boolean,
    /** The page that comes out of [tap]'s cover, or goes back into it. Null when neither does. */
    val flier: String?,
    val tap: CoverTap?,
    private val asked: CoverTap?,
) {
    /** Come to rest. What it said still holds for a page not yet taken away, but not for the next change. */
    var over = false

    fun isStill(from: String, to: String, lastTap: CoverTap?): Boolean =
        !over && this.from == from && this.to == to && asked === lastTap
}

/** Works out how each change goes, and remembers which cover a page came from. */
internal class PageChanges(private val taps: CoverTaps, private val inSight: (String) -> Boolean) {
    private class Home(val tap: CoverTap, val page: String)

    private val homes = LinkedHashMap<String, Home>()

    var current: PageChange? = null
        private set

    /** The same answer however often it is asked during one change. */
    fun between(from: AppDestination, to: AppDestination, swiped: Boolean): PageChange {
        val last = taps.last
        current?.takeIf { it.isStill(from.key, to.key, last) }?.let { return it }
        val home = when {
            to.depth > from.depth -> {
                homes.remove(to.key)
                last?.takeIf { !taps.still && it.cover == to.cover && it.isFresh() }
                    ?.let { Home(it, from.key) }
                    ?.also {
                        homes[to.key] = it
                        if (homes.size > MOST_HOMES) homes.remove(homes.keys.first())
                    }
            }
            to.depth < from.depth -> homes[from.key]?.takeIf {
                !taps.still && it.page == to.key && it.tap.window == taps.window && inSight(from.key)
            }
            else -> null
        }
        val flier = if (home == null) null else if (to.depth > from.depth) to.key else from.key
        return PageChange(from.key, to.key, swiped, flier, home?.tap, last).also { current = it }
    }

    fun rest() {
        val done = current ?: return
        if (done.over) return
        done.over = true
        done.tap?.release()
    }

    private companion object {
        const val MOST_HOMES = 50
    }
}

/** One page as it is moved: how far in it is, and where its parts lie. */
@Stable
internal class PageStage(
    val key: String,
    /** 0 while it isn't there, 1 where it stands. */
    val progress: State<Float>,
    private val changes: PageChanges,
    private val hand: BackHand,
) {
    /** The page's place in the window, which it is moved from. */
    var outer: LayoutCoordinates? = null

    /** The page as it is moved: what is in it is measured in this. */
    var inner: LayoutCoordinates? = null

    /** The picture the cover becomes. */
    var target: LayoutCoordinates? = null

    /** How far in the page is. A swipe is counted evenly, so what it moves is given its pace here. */
    private fun along(change: PageChange): Float {
        val at = progress.value
        return when {
            !change.swiped -> at
            change.to == key -> LEAVE_EASING.transform(at)
            // On from where the finger has brought it.
            change.flier == key -> (1f - hand.reach * HAND_SHARE) * (1f - LEAVE_EASING.transform(1f - at))
            else -> 1f - LEAVE_EASING.transform(1f - at)
        }
    }

    /** Runs [block] with the cover this page is on its way from or to, and how far it is. Not at all while it isn't. */
    inline fun flying(block: (tap: CoverTap, at: Float) -> Unit) {
        val at = flight()
        val tap = flierTap()
        if (at < 1f && tap != null) block(tap, at)
    }

    fun flight(): Float = changes.current?.let(::along) ?: progress.value

    fun flierTap(): CoverTap? = changes.current?.takeIf { it.flier == key }?.tap

    /** Where [target] rests in the page. */
    fun targetRest(): Rect? {
        val page = inner?.takeIf { it.isAttached } ?: return null
        val picture = target?.takeIf { it.isAttached } ?: return null
        return Rect(page.localPositionOf(picture, Offset.Zero), picture.size.toSize())
    }

    /** The page can only go back into its cover while its picture is there to do it. */
    fun targetInSight(): Boolean {
        val rest = targetRest() ?: return false
        val page = inner ?: return false
        val shown = min(rest.bottom, page.size.height.toFloat()) - max(rest.top, 0f)
        return shown > rest.height * SIGHT
    }

    fun GraphicsLayerScope.move() {
        // Read first, so that a change that isn't worked out yet is drawn once it is.
        val even = progress.value
        val reach = hand.reach
        val lift = hand.lift
        val change = changes.current ?: return
        val at = along(change)
        val way = if (hand.fromRight) -1f else 1f
        when {
            change.flier == key -> {
                if (at >= 1f) return
                val card = outer?.takeIf { it.isAttached }?.positionInWindow()?.let { change.tap?.bounds?.translate(-it) }
                if (card == null) {
                    // Nowhere to come from yet: not there, rather than there all at once.
                    alpha = at
                    return
                }
                // Under a finger the page answers at once; on its own it fills the screen a little early.
                val open = if (change.swiped) at else (at * CUT_AHEAD).coerceAtMost(1f)
                cut(lerp(card, Rect(Offset.Zero, size), open), (change.tap?.corner ?: 0f) * (1f - open))
                alpha = (at / LANDING).coerceIn(0f, 1f)
            }
            change.swiped && change.from == key -> {
                if (at >= 1f && reach <= 0f) return
                hold(reach, way, lift)
                translationX += way * PAGE_ASIDE.toPx() * (1f - at)
                alpha = (1f - (1f - even) * FADE_PACE).coerceIn(0f, 1f)
                cut(Rect(Offset.Zero, size), PAGE_CORNER.toPx() * cornerShown(reach))
            }
            // Under a page that goes back into its cover it stands still and as it is, or the cover would miss.
            change.swiped && change.to == key && change.flier == null -> {
                if (at >= 1f) return
                val scale = 1f - (1f - HELD_SCALE) * reach * (1f - at)
                scaleX = scale
                scaleY = scale
                translationX = -way * PAGE_ASIDE.toPx() * (1f - at)
                cut(Rect(Offset.Zero, size), PAGE_CORNER.toPx() * (1f - at))
            }
        }
    }

    /** How dark the page under a swiped one is. */
    fun dim(): Float {
        val even = progress.value
        val change = changes.current?.takeIf { it.swiped && it.flier == null && it.to == key && even < 1f } ?: return 0f
        return DIM * (1f - along(change)).coerceIn(0f, 1f)
    }

    /** A page in the hand: a little smaller, towards the side the finger is going, and up or down with it. */
    private fun GraphicsLayerScope.hold(reach: Float, way: Float, lift: Float) {
        val scale = 1f - (1f - HELD_SCALE) * reach
        scaleX = scale
        scaleY = scale
        val margin = HELD_MARGIN.toPx() * reach
        translationX = way * (size.width * (1f - scale) / 2f - margin).coerceAtLeast(0f)
        translationY = (size.height * (1f - scale) / 2f - margin).coerceAtLeast(0f) *
            (lift / (size.height / 2f).coerceAtLeast(1f)).coerceIn(-1f, 1f)
    }

    private fun GraphicsLayerScope.cut(box: Rect, corner: Float) {
        clip = true
        shape = CutShape(RoundRect(box, CornerRadius(corner.coerceIn(0f, (box.minDimension / 2f).coerceAtLeast(0f)))))
    }
}

/** A corner comes up in the first quarter of the way. */
private fun cornerShown(along: Float): Float = (along * 4f).coerceIn(0f, 1f)

private data class CutShape(val bounds: RoundRect) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(bounds)
}

/** The page being composed, for [coverTarget] and [coverAside] inside it. */
internal val LocalPageStage = staticCompositionLocalOf<PageStage?> { null }

/** Moves the whole page. The first thing on it, before its background. */
internal fun Modifier.pageMotion(stage: PageStage): Modifier = this
    .onPlaced { stage.outer = it }
    .graphicsLayer { with(stage) { move() } }
    .onPlaced { stage.inner = it }
    .drawWithContent {
        drawContent()
        val dim = stage.dim()
        if (dim > 0f) drawRect(Color.Black, alpha = dim)
    }

/**
 * The picture at the head of a page, which the cover it was opened from becomes.
 * First on it, before its size and shadow. Lies over what follows it, as it
 * passes over that on the way.
 *
 * Where the rest of the page is in the same list as the picture, [veil] keeps it
 * out of sight until there is room for it: the page's colour, drawn between the
 * two. A picture behind its list leaves that to [coverAside].
 */
@Composable
internal fun Modifier.coverTarget(veil: Color? = null): Modifier {
    val stage = LocalPageStage.current ?: return this
    val mine = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(stage) {
        onDispose { if (stage.target === mine[0]) stage.target = null }
    }
    return this
        .zIndex(1f)
        .onPlaced {
            mine[0] = it
            stage.target = it
        }
        .drawBehind {
            if (veil == null) return@drawBehind
            stage.flying { _, at ->
                val page = stage.inner?.takeIf { it.isAttached } ?: return@flying
                val rest = stage.targetRest() ?: return@flying
                drawRect(veil, topLeft = -rest.topLeft, size = page.size.toSize(), alpha = 1f - asideShown(at))
            }
        }
        .graphicsLayer {
            stage.flying { tap, at ->
                val rest = stage.targetRest() ?: return@flying
                val card = tap.bounds.translate(-(stage.outer?.positionInWindow() ?: return@flying))
                val scale = lerp(coverScale(card.size, rest.size), 1f, at)
                scaleX = scale
                scaleY = scale
                translationX = lerp(card.center.x, rest.center.x, at) - rest.center.x
                translationY = lerp(card.center.y, rest.center.y, at) - rest.center.y
            }
        }
        .drawWithContent {
            drawContent()
            // The card's own picture over it at first: this one may still be loading, or be another photo.
            stage.flying { tap, at ->
                val picture = tap.picture ?: return@flying
                val strength = 1f - ((at - PICTURE_HELD) / PICTURE_FADE).coerceIn(0f, 1f)
                if (strength <= 0f || size.minDimension <= 0f) return@flying
                val card = picture.size.toSize()
                val zoom = lerp(1f / coverScale(card, size), coverScale(size, card), at)
                picture.alpha = strength
                withTransform({
                    translate((size.width - card.width * zoom) / 2f, (size.height - card.height * zoom) / 2f)
                    scale(zoom, zoom, Offset.Zero)
                }) { drawLayer(picture) }
            }
        }
}

/** What lies over the picture without being part of it: out of the way until the picture is nearly in place. */
@Composable
internal fun Modifier.coverAside(): Modifier {
    val stage = LocalPageStage.current ?: return this
    return graphicsLayer {
        stage.flying { _, at -> alpha = asideShown(at) }
    }
}

/** How much there is to see of a page's title, buttons and songs when it is [at] of the way open. */
internal fun asideShown(at: Float): Float = ((at - ASIDE_FROM) / ASIDE_FADE).coerceIn(0f, 1f)

/** How large [over] has to be drawn to cover [box]. */
internal fun coverScale(box: Size, over: Size): Float =
    if (over.width <= 0f || over.height <= 0f) 1f else max(box.width / over.width, box.height / over.height)

/** Quick off the card and slow into place. Timed, as a spring's long end left a sliver of the page under it showing. */
internal val CoverSpec = tween<Float>(durationMillis = 400, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))

/** The page has filled the screen a little before its picture has come to rest. */
private const val CUT_AHEAD = 1.06f

/** How much of the way back into its cover a whole swipe takes a page; letting go does the rest. */
private const val HAND_SHARE = 0.65f

/** Android's own measures for a window in the hand. */
private const val HELD_SCALE = 0.9f
private val HELD_MARGIN = 8.dp
private val PAGE_ASIDE = 96.dp
private val PAGE_CORNER = 28.dp

/** A page let go of sets off gently and is long in settling. */
private val LEAVE_EASING = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** It has faded out by a third of that time. */
private const val FADE_PACE = 3f
private const val DIM = 0.4f

/** The very last of the way into a cover, over which the page fades into the card: sooner, and both pictures show. */
private const val LANDING = 0.03f
private const val PICTURE_HELD = 0.35f
private const val PICTURE_FADE = 0.5f
private const val ASIDE_FROM = 0.5f
private const val ASIDE_FADE = 0.38f

/** How much of the picture has to be on screen for the page to go back into its cover. */
private const val SIGHT = 0.3f
