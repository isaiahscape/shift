package app.shift.player.ui.navigation

import app.shift.player.ui.components.FloatingBarAutoHide
import app.shift.player.ui.components.CoverTaps
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.EnterExitState
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import app.shift.player.data.model.DetailPage
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** What is on screen with [entries] and the release pages [details] over [tab]. */
internal fun pageOnTop(entries: List<RouteEntry>, details: List<String>, tab: Int): AppDestination {
    val top = entries.lastOrNull()?.takeIf { details.size <= it.detailDepth }
    val depth = entries.count { it.route !is AppRoute.ArtistShelf } + details.size
    return when {
        top != null && top.route !is AppRoute.ArtistShelf -> AppDestination.Route(top, depth)
        details.isNotEmpty() -> AppDestination.Release(details.last(), depth)
        else -> AppDestination.Tab(tab)
    }
}

/**
 * What one step back would show: the same answer [AppNavigator.pop] comes to.
 * Null when there is nothing to go back to, and where the step ends on an
 * artist's "Show all", which is that artist's page drawn another way and not a
 * page to be looked at from here.
 */
internal fun pageUnder(entries: List<RouteEntry>, details: List<String>, tab: Int, startTab: Int): AppDestination? {
    val closesRelease = details.size > (entries.lastOrNull()?.detailDepth ?: 0)
    if (!closesRelease && entries.isEmpty()) {
        return if (tab != startTab) AppDestination.Tab(startTab) else null
    }
    val left = if (closesRelease) entries else entries.dropLast(1)
    val leftDetails = if (closesRelease) details.dropLast(1) else details
    val shelf = left.lastOrNull()?.takeIf { leftDetails.size <= it.detailDepth }?.route is AppRoute.ArtistShelf
    return if (shelf) null else pageOnTop(left, leftDetails, tab)
}

/** The pages changing places, and how they do it where they don't just slide: see [PageStage]. */
@Stable
internal class PageBack(
    val transition: Transition<AppDestination>,
    private val hand: BackHand,
    val taps: CoverTaps,
    private val startTab: Int,
) {
    private val stages = HashMap<String, PageStage>()
    private val changes = PageChanges(taps) { stages[it]?.targetInSight() == true }

    /** Where [page] lies among the others: see [AppDestination.layer]. */
    fun layerOf(page: AppDestination): Float = page.layer(startTab)

    /** The change that is on, or null at rest. */
    private fun changeNow(): PageChange? {
        if (transition.currentState == transition.targetState) return null
        val segment = transition.segment
        return changes.between(segment.initialState, segment.targetState, swiped = segment.targetState == hand.toward)
    }

    /**
     * For a page a finger is taking away, or one that comes out of a cover or goes
     * back into it; null for any other change. Both pages stay whole: what moves
     * them is [pageMotion].
     */
    fun AnimatedContentTransitionScope<AppDestination>.ownSpec(): ContentTransform? {
        changeNow()?.takeIf { it.swiped || it.flier != null } ?: return null
        return ContentTransform(
            targetContentEnter = EnterTransition.None,
            initialContentExit = ExitTransition.KeepUntilTransitionsFinished,
            targetContentZIndex = layerOf(targetState),
        )
    }

    /** What moves [page], for as long as it is composed. [shown] is its own part of the change. */
    @Composable
    fun stageOf(page: AppDestination, shown: Transition<EnterExitState>): PageStage {
        val progress = shown.animateFloat(
            transitionSpec = {
                val change = changeNow()
                when {
                    change == null -> snap()
                    // The seeking gives it its pace, and only counts the length.
                    change.swiped -> tween(GESTURE_MS, easing = LinearEasing)
                    change.flier == page.key -> CoverSpec
                    else -> snap()
                }
            },
            label = "page",
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        val stage = remember(page.key, progress) { PageStage(page.key, progress, changes, hand) }
        DisposableEffect(stage) {
            stages[stage.key] = stage
            onDispose { if (stages[stage.key] === stage) stages.remove(stage.key) }
        }
        return stage
    }

    fun rest() = changes.rest()
}

@Stable
internal class BackHand {
    /** The page a gesture is on its way to, until the pages have come to rest. */
    var toward by mutableStateOf<AppDestination?>(null)
    var fromRight = false

    /** How far the page has been pulled, 0 to 1. Kept after the finger has let go, for the page to go on from. */
    var reach by mutableFloatStateOf(0f)

    /** How far up or down from where it began the finger is. */
    var lift by mutableFloatStateOf(0f)

    /** The finger is still down, so nothing else may move the pages. */
    var down = false

    /** Counts the gestures that were let go of without going back. */
    var letGo by mutableIntStateOf(0)
}

/**
 * Switches between pages, and answers Back with [onBack] while [enabled].
 *
 * A back gesture lifts the page off the one under it, and it follows the finger
 * as a window does on Android. Let go, it goes away, into the cover it was opened
 * from if it was; taken back, it returns. A back button, and [still] for "Reduce
 * animation", only go back.
 *
 * Composed where a plain back handler would be: whatever registers after it is
 * asked first.
 */
@Composable
internal fun rememberPageBack(
    navigator: AppNavigator,
    details: List<DetailPage>,
    tab: Int,
    startTab: Int,
    enabled: Boolean,
    still: Boolean,
    onBack: () -> Unit,
): PageBack {
    val ids = details.map { it.browseId }
    val current = pageOnTop(navigator.entries, ids, tab)
    val onTop by rememberUpdatedState(current)
    val under by rememberUpdatedState(pageUnder(navigator.entries, ids, tab, startTab))
    val goBack by rememberUpdatedState(onBack)
    val noMotion by rememberUpdatedState(still)

    val state = remember { SeekableTransitionState(current) }
    val hand = remember { BackHand() }
    val transition = rememberTransition(state, label = "content")
    val taps = remember { CoverTaps() }
    val window = LocalWindowInfo.current.containerSize
    SideEffect {
        taps.window = window
        taps.still = still
    }
    val pages = remember(transition, hand, taps, startTab) { PageBack(transition, hand, taps, startTab) }
    LaunchedEffect(pages) {
        snapshotFlow { state.currentState == state.targetState }.collect { if (it) pages.rest() }
    }

    PredictiveBackHandler(enabled = enabled) { events ->
        val target = under?.takeUnless { noMotion }
        val from = onTop
        var followed = false
        try {
            coroutineScope {
                // Never waited for, or a swipe could be stuck behind one that is.
                var seek: Job? = null
                var began = 0f
                events.collect { event ->
                    // A button press comes with no distance: that one keeps the usual motion.
                    if (target == null || event.progress <= 0f) return@collect
                    if (!followed) {
                        followed = true
                        began = event.touchY
                        hand.fromRight = event.swipeEdge == BackEventCompat.EDGE_RIGHT
                        hand.toward = target
                        hand.down = true
                    }
                    hand.reach = HAND_EASING.transform(event.progress.coerceIn(0f, 1f))
                    // The navigation bar's back button, held, moves the page with no finger to follow.
                    hand.lift = (event.touchY - began).takeUnless { it.isNaN() } ?: 0f
                    // A bar that is up doesn't time out under the finger.
                    if (FloatingBarAutoHide.visible) FloatingBarAutoHide.show()
                    if (seek != null) return@collect
                    seek = launch {
                        // A page goes on settling after it looks to have arrived. Swiped back by
                        // then, it is put in its place first: until it is, the one under it is
                        // still the page these are moving from, and there is nothing to go back to.
                        if (state.currentState != from) state.snapTo(from)
                        // Only to have the page under it there. The finger moves them, not this.
                        state.seekTo(0f, target)
                    }
                }
                seek?.cancel()
            }
            hand.down = false
            goBack()
        } catch (e: CancellationException) {
            hand.down = false
            if (followed) hand.letGo++
            throw e
        }
    }

    LaunchedEffect(current, hand.letGo) {
        if (state.currentState != current) {
            state.animateTo(current, if (current == hand.toward) tween(LEAVE_MS, easing = LinearEasing) else null)
        } else if (state.targetState != current || hand.reach > 0f) {
            val along = if (state.targetState != current) state.fraction else 0f
            val reach = hand.reach
            animate(1f, 0f, animationSpec = tween(SETTLE_MS, easing = FastOutSlowInEasing)) { value, _ ->
                if (hand.down) return@animate
                hand.reach = reach * value
                if (along > 0f && value > 0f) launch { state.seekTo(along * value) }
            }
            // Caught again on its way back: the new gesture has it now.
            if (hand.down) return@LaunchedEffect
            state.snapTo(current)
        }
        if (hand.down) return@LaunchedEffect
        hand.toward = null
        hand.reach = 0f
    }
    return pages
}

/** Android's own: quick to answer the finger, and slower the further it goes. */
private val HAND_EASING = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)

/** How long a page that was let go of takes. Even: [PageStage] gives each part of it a pace of its own. */
private const val LEAVE_MS = 420

/** Only the proportions of it count: a finger sets the pace. */
private const val GESTURE_MS = 300
private const val SETTLE_MS = 220
