package app.shift.player.ui.expressive

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.OfflinePlaylists
import app.shift.player.data.model.Song
import app.shift.player.data.settings.AppSettings
import app.shift.player.playback.PlaybackPosition
import app.shift.player.ui.components.BarAutoHide
import app.shift.player.ui.components.BottomTab
import app.shift.player.ui.components.ExplicitSongTitle
import app.shift.player.ui.components.FadingLine
import app.shift.player.ui.components.FloatingBarAutoHide
import app.shift.player.ui.components.LIST_CARD_OUTER
import app.shift.player.ui.components.MiniPlayerArtwork
import app.shift.player.ui.components.MiniPlayerPull
import app.shift.player.ui.components.floatingBarInsets
import app.shift.player.ui.components.miniPlayerGestures
import app.shift.player.ui.components.playerDockArt
import app.shift.player.ui.haptics.Haptic
import app.shift.player.ui.haptics.rememberHaptics
import app.shift.player.ui.player.PlayerDock
import app.shift.player.ui.player.PlayerPlayPauseGlyph
import app.shift.player.ui.player.rememberPlayerPlayPauseMotion
import app.shift.player.ui.theme.CoverColors
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Either side of the floating bar and the mini player. */
private val BARS_GUTTER = 16.dp
private val BARS_GAP = 8.dp

/** How far the bar stands off [floatingBarInsets]. */
private val BARS_LIFT = 6.dp
private val BARS_SHADOW = 10.dp

/** What the mini player shows and does. One object, so the bars below take it whole. */
internal class MiniPlayerControls(
    val song: Song?,
    val isPlaying: Boolean,
    val isLoading: Boolean,
    val position: PlaybackPosition,
    val durationMs: Long,
    val onPlayPause: () -> Unit,
    val onNext: () -> Unit,
    val onPrevious: () -> Unit,
    val onExpand: () -> Unit,
    /** Listening in a party whose host holds the controls. */
    val locked: Boolean,
    val onBlocked: () -> Unit,
    val dock: PlayerDock?,
    val pull: MiniPlayerPull?,
    /** False while the open player covers the bars. */
    val active: Boolean,
    val autoMixArtwork: (@Composable (String?, Modifier) -> Unit)?,
    /** Null for a song that cannot be liked: its button is there, and still. */
    val onToggleLike: (() -> Unit)?,
)

/**
 * The floating navigation bar and the mini player over it, both in the colours
 * of the cover. [sideBySide] puts them in one row on a wide, short window.
 *
 * The navigation bar goes when it has stood a while and comes back with the
 * page's scrolling (see [BarAutoHide]), and is not drawn at all where
 * [showTabs] is false. The mini player stays, and takes the room the bar leaves.
 */
@Composable
internal fun ExpressiveBars(
    tabs: List<BottomTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    onActiveTabTap: () -> Unit,
    mini: MiniPlayerControls,
    sideBySide: Boolean,
    /** False on Settings and the pages opened from it, which are left by going back. */
    showTabs: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = rememberCoverColors(mini.song)
    // The mini player is the cover's own deep colour on a light page too.
    val deep = rememberCoverColors(mini.song, deep = true)
    // The queue stands on the mini player, where the tabs would be.
    val tabsUp = tabsShown(showTabs) && !MiniQueue.open
    // Nothing is left up under the open player, or when there is no song to queue after.
    LaunchedEffect(mini.active, mini.song == null) {
        if (!mini.active || mini.song == null) MiniQueue.open = false
    }
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val frame = modifier
        .fillMaxWidth()
        .windowInsetsPadding(floatingBarInsets)
        .padding(start = BARS_GUTTER, end = BARS_GUTTER, bottom = BARS_LIFT)
    // The gap to the mini player goes and comes with the bar, as padding on it:
    // spacing between the two would stay behind when the bar has gone. Unclipped
    // and shadowless while fading, or the fade's offscreen layer would cut the
    // bar's shadow into a flat rectangle.
    if (sideBySide && mini.song != null) {
        Row(
            modifier = frame,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(
                visible = tabsUp,
                enter = if (reduceAnimation) {
                    EnterTransition.None
                } else {
                    expandHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec(), clip = false) +
                        fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec())
                },
                exit = if (reduceAnimation) {
                    ExitTransition.None
                } else {
                    shrinkHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec(), clip = false) +
                        fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec())
                },
            ) {
                NavigationBar(
                    tabs, selectedIndex, onTabSelected, onActiveTabTap, colors,
                    shadowElevation = rememberNavShadow(reduceAnimation),
                    modifier = Modifier.padding(end = BARS_GAP),
                )
            }
            ExpressiveMiniPlayer(mini.song, mini, deep, Modifier.weight(1f).zIndex(1f))
        }
    } else {
        Column(
            modifier = frame,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            mini.song?.let { ExpressiveMiniPlayer(it, mini, deep, Modifier.fillMaxWidth().zIndex(1f)) }
            AnimatedVisibility(
                visible = tabsUp,
                enter = if (reduceAnimation) {
                    EnterTransition.None
                } else {
                    expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec(), clip = false) +
                        fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec())
                },
                exit = if (reduceAnimation) {
                    ExitTransition.None
                } else {
                    shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec(), clip = false) +
                        fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec())
                },
            ) {
                NavigationBar(
                    tabs, selectedIndex, onTabSelected, onActiveTabTap, colors,
                    shadowElevation = rememberNavShadow(reduceAnimation),
                    modifier = Modifier.padding(top = if (mini.song != null) BARS_GAP else 0.dp),
                )
            }
        }
    }
}

/**
 * Drop shadow elevation for the navigation bar. Held at 0 while the bar is
 * fading in or out so the fade's offscreen layer never clips the shadow into a
 * flat rectangle, then eased back in once settled.
 */
@Composable
private fun AnimatedVisibilityScope.rememberNavShadow(reduceAnimation: Boolean): Dp {
    val settled = transition.currentState == EnterExitState.Visible &&
        transition.targetState == EnterExitState.Visible
    val animated by animateDpAsState(
        targetValue = if (settled) BARS_SHADOW else 0.dp,
        animationSpec = if (settled && !reduceAnimation) tween(160) else snap(),
        label = "navShadow",
    )
    return if (settled) animated else 0.dp
}

/**
 * Whether the navigation bar is up: never where it is not [allowed], and
 * otherwise until it has stood for a while with the page still. Counts out
 * that wait, and composes its caller again only when the bar comes or goes.
 */
@Composable
private fun tabsShown(allowed: Boolean): Boolean {
    val bar = FloatingBarAutoHide
    // Someone finding their way by touch needs the tabs where they were.
    val byTouch = rememberTouchExploration()
    LaunchedEffect(bar.pending) {
        if (!bar.pending) return@LaunchedEffect
        // Every scroll moves the time it is counted from, so it is read again
        // after each sleep rather than once.
        while (true) {
            val left = bar.lastMovedAt + BarAutoHide.HIDE_AFTER_MS - bar.now()
            if (left <= 0L) break
            delay(left)
        }
        bar.hide()
    }
    return allowed && (bar.visible || byTouch)
}

/** Whether TalkBack's touch exploration is on, as it is switched. */
@Composable
private fun rememberTouchExploration(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var on by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { on = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return on
}

/** A floating slab in [color], read as it is drawn. */
private fun Modifier.barSurface(
    shape: RoundedCornerShape,
    shadowElevation: Dp = BARS_SHADOW,
    color: () -> Color,
): Modifier =
    shadow(shadowElevation, shape)
        .clip(shape)
        .drawBehind { drawRect(color()) }

private val NAV_SHAPE = RoundedCornerShape(percent = 50)
private val NAV_PADDING = 7.dp
private val TAB_HEIGHT = 48.dp

/** A tab with only its glyph showing. */
private val TAB_CLOSED = 52.dp
private val TAB_GLYPH = 24.dp

/** The bar of tabs, top to bottom, and so a tab that stands beside it. */
private val NAV_HEIGHT = TAB_HEIGHT + NAV_PADDING * 2

/**
 * The navigation: the bar of tabs, and beside it, as a button of its own, any
 * tab that stands apart ([BottomTab.standsOut], Search). The two are one set of
 * tabs to whoever uses them: one is open at a time, across both.
 */
@Composable
private fun NavigationBar(
    tabs: List<BottomTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    onActiveTabTap: () -> Unit,
    colors: State<CoverColors>,
    shadowElevation: Dp,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    // Each as its place among all the tabs, which is what the caller knows them by.
    val inBar = remember(tabs) { tabs.indices.filter { !tabs[it].standsOut } }
    val apart = remember(tabs) { tabs.indices.filter { tabs[it].standsOut } }
    val barTabs = remember(tabs, inBar) { inBar.map { tabs[it] } }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(BARS_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavigationPill(
            tabs = barTabs,
            selectedIndex = inBar.indexOf(selectedIndex),
            onTabSelected = { place -> inBar.getOrNull(place)?.let(onTabSelected) },
            onActiveTabTap = onActiveTabTap,
            colors = colors,
            shadowElevation = shadowElevation,
            // Kept clear of the room the buttons beside it need, so a long name
            // gives way before they are pushed off the screen.
            modifier = Modifier.layout { measurable, constraints ->
                val kept = (NAV_HEIGHT + BARS_GAP).roundToPx() * apart.size
                val placeable = measurable.measure(
                    if (constraints.hasBoundedWidth) {
                        constraints.copy(maxWidth = (constraints.maxWidth - kept).coerceAtLeast(constraints.minWidth))
                    } else {
                        constraints
                    },
                )
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            },
        )
        apart.forEach { index ->
            StandaloneTab(
                tab = tabs[index],
                selected = index == selectedIndex,
                colors = colors,
                shadowElevation = shadowElevation,
                onClick = {
                    if (index == selectedIndex) onActiveTabTap() else haptics.play(Haptic.Select)
                    onTabSelected(index)
                },
            )
        }
    }
}

/**
 * A tab that stands beside the bar: a round button as tall as it, in the
 * selected tab's own strong colour while it is the one open.
 */
@Composable
private fun StandaloneTab(
    tab: BottomTab,
    selected: Boolean,
    colors: State<CoverColors>,
    shadowElevation: Dp,
    onClick: () -> Unit,
) {
    val on = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "standaloneTab",
    )
    Box(
        modifier = Modifier
            .size(NAV_HEIGHT)
            .barSurface(NAV_SHAPE, shadowElevation) { lerp(colors.value.barPill, colors.value.play, on.value) }
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics { contentDescription = tab.label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberVectorPainter(tab.icon),
            tint = { lerp(colors.value.content, colors.value.onPlay, on.value) },
            contentDescription = null,
            modifier = Modifier.size(TAB_GLYPH),
        )
    }
}

/**
 * The tabs, in a bar only as wide as they are. The selected one opens into a
 * pill with its name, in the bar's strongest colour; the others are a glyph.
 * With none of them open ([selectedIndex] below zero: the open tab is one that
 * stands beside the bar) the pill fades where it last stood and they all close.
 *
 * One number, where the pill is, drives all of it: the tabs either side of it
 * open and close by how near it is, and the pill lies across the two. It travels
 * on the theme's spring and can be dragged along. Read in layout and drawing
 * only, so nothing is composed again on the way.
 */
@Composable
private fun NavigationPill(
    tabs: List<BottomTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    onActiveTabTap: () -> Unit,
    colors: State<CoverColors>,
    shadowElevation: Dp,
    modifier: Modifier = Modifier,
) {
    if (tabs.isEmpty()) return
    val haptics = rememberHaptics()
    var rowWidth by remember { mutableIntStateOf(0) }
    val step = rowWidth / tabs.size.toFloat()
    val rightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl

    // Where the pill stands, or last stood while none of these tabs is open.
    val rested = remember { intArrayOf(0) }
    if (selectedIndex >= 0) rested[0] = selectedIndex.coerceAtMost(tabs.lastIndex)
    // Where a finger has taken the pill, in tabs, while one is on it.
    var dragged by remember { mutableFloatStateOf(Float.NaN) }
    val place = animateFloatAsState(
        targetValue = if (dragged.isNaN()) rested[0].toFloat() else dragged,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "tabPill",
    )
    // How much of the pill there is: none while the open tab is not one of these.
    val shown = animateFloatAsState(
        targetValue = if (selectedIndex >= 0 || !dragged.isNaN()) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "tabPillShown",
    )
    val currentStep by rememberUpdatedState(step)
    val currentIndex by rememberUpdatedState(selectedIndex)
    val currentRest by rememberUpdatedState(rested[0])
    val currentSelect by rememberUpdatedState(onTabSelected)
    val last = tabs.lastIndex

    Layout(
        content = {
            Box(
                Modifier.drawBehind {
                    drawRoundRect(
                        color = colors.value.play,
                        cornerRadius = CornerRadius(size.height / 2),
                        alpha = shown.value.coerceIn(0f, 1f),
                    )
                },
            )
            tabs.forEachIndexed { index, tab ->
                NavigationTab(
                    tab = tab,
                    selected = index == selectedIndex,
                    openness = { (shown.value * (1f - abs(place.value - index))).coerceIn(0f, 1f) },
                    colors = colors,
                    onClick = {
                        if (index == selectedIndex) onActiveTabTap() else haptics.play(Haptic.Select)
                        onTabSelected(index)
                    },
                )
            }
        },
        modifier = modifier
            .barSurface(NAV_SHAPE, shadowElevation) { colors.value.bar }
            .padding(NAV_PADDING)
            .selectableGroup()
            .onSizeChanged { rowWidth = it.width }
            .pointerInput(last, rightToLeft) {
                var at = 0f
                var ticked = 0
                detectHorizontalDragGestures(
                    onDragStart = {
                        at = currentRest.toFloat()
                        ticked = currentRest
                    },
                    onDragCancel = { dragged = Float.NaN },
                    onDragEnd = {
                        val landed = at.roundToInt()
                        if (landed != currentIndex) currentSelect(landed)
                        dragged = Float.NaN
                    },
                ) { change, delta ->
                    if (currentStep <= 0f) return@detectHorizontalDragGestures
                    change.consume()
                    val forward = if (rightToLeft) -delta else delta
                    at = (at + forward / currentStep).coerceIn(0f, last.toFloat())
                    dragged = at
                    if (at.roundToInt() != ticked) {
                        ticked = at.roundToInt()
                        haptics.play(Haptic.Tick)
                    }
                }
            },
    ) { measurables, constraints ->
        val height = TAB_HEIGHT.roundToPx()
        val closed = TAB_CLOSED.roundToPx()
        val room = (constraints.maxWidth - closed * last).coerceAtLeast(closed)
        val open = measurables.drop(1).map { it.maxIntrinsicWidth(height).coerceIn(closed, room) }
        // The spring passes both ends; the tabs can't, so past them only the pill moves.
        val at = place.value.coerceIn(0f, last.toFloat())
        val there = shown.value.coerceIn(0f, 1f)
        val widths = open.mapIndexed { index, width ->
            lerp(closed, width, (there * (1f - abs(at - index))).coerceIn(0f, 1f))
        }
        val starts = widths.runningFold(0, Int::plus)

        val before = at.toInt()
        val after = (before + 1).coerceAtMost(last)
        val between = at - before
        val pillX = lerp(starts[before], starts[after], between) + ((place.value - at) * closed).roundToInt()
        // As wide as the tab under it, which closes as the pill fades.
        val pillWidth = lerp(closed, lerp(open[before], open[after], between), there)
        val pill = measurables[0].measure(Constraints.fixed(pillWidth, height))
        val placed = measurables.drop(1).mapIndexed { index, tab -> tab.measure(Constraints.fixed(widths[index], height)) }
        layout(starts.last(), height) {
            pill.placeRelative(pillX, 0)
            placed.forEachIndexed { index, tab -> tab.placeRelative(starts[index], 0) }
        }
    }
}

/** A glyph with its name after it, showing as much of the name as [openness] has made room for. */
@Composable
private fun NavigationTab(
    tab: BottomTab,
    selected: Boolean,
    openness: () -> Float,
    colors: State<CoverColors>,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(NAV_SHAPE)
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                // The travelling pill is the answer to a tap; a ripple under it is a second one.
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics { contentDescription = tab.label }
            .wrapContentWidth(Alignment.Start, unbounded = true)
            .padding(start = (TAB_CLOSED - TAB_GLYPH) / 2, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = rememberVectorPainter(tab.icon),
            tint = { lerp(colors.value.contentDim, colors.value.onPlay, openness()) },
            contentDescription = null,
            modifier = Modifier.size(TAB_GLYPH),
        )
        Text(
            text = tab.label,
            color = { colors.value.onPlay },
            style = MaterialTheme.typography.labelLargeEmphasized,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .padding(start = 8.dp)
                .graphicsLayer { alpha = openness() }
                // The tab says it already, open or not.
                .clearAndSetSemantics { },
        )
    }
}

/** The same corner as a list of cards; the cover inside runs parallel to it. */
private val MINI_CORNER = LIST_CARD_OUTER
private val MINI_SHAPE = RoundedCornerShape(MINI_CORNER)
private val MINI_ART = 46.dp
private val MINI_ART_CORNER = 10.dp
private val MINI_PADDING = 10.dp

/** The play button beside the card: as tall as the card is with its cover in it. */
private val MINI_PLAY = MINI_ART + MINI_PADDING * 2

/** One of the card's own buttons, and the gap between two of them. */
private val MINI_ACTION = 34.dp
private val MINI_ACTION_GAP = 6.dp

/** The least the song's name is left with before a button gives way to it. */
private val MINI_NAME_ROOM = 56.dp

/** The ring round the play button: how far in from its edge, and how thick. */
private val PLAY_RING_INSET = 5.dp
private val PLAY_RING_STROKE = 3.5.dp

/**
 * How many of the card's buttons there is room for in [inner], what the card
 * has inside its padding: both, or on a very narrow card the queue alone, the
 * heart going before the song's name is squeezed under [MINI_NAME_ROOM].
 */
internal fun miniActionCount(inner: Dp): Int {
    val fixed = MINI_ART + 12.dp + 8.dp + MINI_NAME_ROOM
    val each = MINI_ACTION + MINI_ACTION_GAP
    return ((inner - fixed + MINI_ACTION_GAP) / each).toInt().coerceIn(1, 2)
}

/**
 * The mini player as what the player grows out of and shrinks back into: says
 * where it is and in what [color], and gives a little as the player lands in it.
 */
@Composable
private fun Modifier.playerDockBar(dock: PlayerDock?, color: () -> Color): Modifier {
    if (dock == null) return this
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val give = remember { Animatable(1f) }
    DisposableEffect(dock) {
        onDispose { placed[0]?.let(dock::releaseMiniBar) }
    }
    val before = remember(dock) { dock.landings }
    LaunchedEffect(dock.landings) {
        if (dock.landings == before) return@LaunchedEffect
        // Pushed rather than set to a size, so it leaves from where the player left it.
        give.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.45f, stiffness = 520f, visibilityThreshold = 0.0005f),
            initialVelocity = LANDING_PUSH,
        )
    }
    return this
        .onGloballyPositioned { coordinates ->
            placed[0] = coordinates
            dock.reportMiniBar(coordinates, MINI_CORNER, color)
        }
        .graphicsLayer {
            scaleX = give.value
            scaleY = give.value
        }
}

/** How hard the player lands in the bar, in its own sizes a second: a dip of about two hundredths. */
private const val LANDING_PUSH = -0.8f

/** The song playing now: tap or pull it up for the player, swipe it for the next song. */
@Composable
private fun ExpressiveMiniPlayer(
    song: Song,
    mini: MiniPlayerControls,
    colorState: State<CoverColors>,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val playPauseMotion = rememberPlayerPlayPauseMotion(
        isPlaying = mini.isPlaying,
        active = mini.active && !mini.isLoading,
        reduceMotion = reduceAnimation,
    )
    val colors = colorState.value
    // The card says what is playing and carries the queue's buttons; the play
    // button beside it is a disc of its own, with how far in the song is drawn
    // round it. Skipping is a swipe along the card.
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                // Ahead of the surface, so a pull lifts the whole of it.
                .miniPlayerGestures(
                    pull = mini.pull,
                    onNext = {
                        haptics.play(Haptic.SkipNext)
                        mini.onNext()
                    },
                    onPrevious = {
                        haptics.play(Haptic.SkipPrevious)
                        mini.onPrevious()
                    },
                    locked = mini.locked,
                    onBlocked = mini.onBlocked,
                    lifts = mini.dock == null,
                )
                .playerDockBar(mini.dock) { colorState.value.mini }
                .barSurface(MINI_SHAPE) { colorState.value.mini }
                .clickable(onClick = mini.onExpand)
                .padding(start = 11.dp, end = 12.dp, top = MINI_PADDING, bottom = MINI_PADDING),
        ) {
            val actions = miniActionCount(maxWidth)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val artShape = RoundedCornerShape(MINI_ART_CORNER)
                Box(
                    Modifier
                        .size(MINI_ART)
                        .playerDockArt(mini.dock, MINI_ART_CORNER)
                        .clip(artShape)
                        .background(colors.raised),
                ) {
                    MiniPlayerArtwork(song, mini.autoMixArtwork, dock = mini.dock)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    ExplicitSongTitle(
                        song = song,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.content,
                        badgeColor = colors.contentDim,
                        fadeOverflow = true,
                    )
                    FadingLine(
                        text = song.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.contentDim,
                    )
                }
                Spacer(Modifier.width(8.dp))
                MiniActions(mini, colorState, count = actions)
            }
        }
        Spacer(Modifier.width(BARS_GAP))
        PlayButton(mini, colorState, onTap = playPauseMotion::onTap) {
            PlayerPlayPauseGlyph(
                motion = playPauseMotion,
                play = Icons.Rounded.PlayArrow,
                pause = Icons.Rounded.Pause,
                playPainter = rememberVectorPainter(Icons.Rounded.PlayArrow),
                pausePainter = rememberVectorPainter(Icons.Rounded.Pause),
                contentDescription = stringResource(if (mini.isPlaying) R.string.pause else R.string.play),
                tint = colors.onPlay,
                modifier = Modifier.size(30.dp),
            )
        }
    }
}

/**
 * The card's own buttons: the heart, lit while the song is liked, and the
 * queue, lit while the queue is up. Shuffle and repeat are the player's.
 */
@Composable
private fun MiniActions(mini: MiniPlayerControls, colors: State<CoverColors>, count: Int) {
    // Read here rather than handed down: it is the app's own holder, and what
    // the bars are given is kept to what only their caller knows.
    val likedFiles by OfflinePlaylists.liked.collectAsStateWithLifecycle()
    val liked = mini.song?.localUri?.let { it in likedFiles } == true
    Row(horizontalArrangement = Arrangement.spacedBy(MINI_ACTION_GAP)) {
        if (count >= 2) {
            MiniAction(
                icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                description = stringResource(R.string.like),
                lit = liked,
                enabled = mini.onToggleLike != null,
                colors = colors,
                onClick = { mini.onToggleLike?.invoke() },
            )
        }
        MiniAction(
            icon = Icons.AutoMirrored.Rounded.QueueMusic,
            description = stringResource(R.string.queue),
            lit = MiniQueue.open,
            enabled = true,
            colors = colors,
            onClick = { MiniQueue.open = !MiniQueue.open },
        )
    }
}

/** One of them: a small square in the card's raised colour, in the play button's own when it is [lit]. */
@Composable
private fun MiniAction(
    icon: ImageVector,
    description: String,
    lit: Boolean,
    enabled: Boolean,
    colors: State<CoverColors>,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val on = animateFloatAsState(
        targetValue = if (lit) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "miniAction",
    )
    Box(
        modifier = Modifier
            .size(MINI_ACTION)
            .clip(pressShape(interaction, resting = 11.dp, pressed = 7.dp))
            .drawBehind { drawRect(lerp(colors.value.pill, colors.value.play, on.value)) }
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    haptics.play(Haptic.Tap)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberVectorPainter(icon),
            tint = {
                lerp(colors.value.onPill, colors.value.onPlay, on.value).copy(alpha = if (enabled) 1f else 0.4f)
            },
            contentDescription = description,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * A disc beside the mini player, as tall as it, with how far into the song it
 * is drawn as a ring just inside its edge. Read as it is drawn: a tick of the
 * clock redraws the ring and nothing else.
 */
@Composable
private fun PlayButton(
    mini: MiniPlayerControls,
    colors: State<CoverColors>,
    onTap: () -> Unit,
    glyph: @Composable () -> Unit,
) {
    val haptics = rememberHaptics()
    Box(
        modifier = Modifier
            .size(MINI_PLAY)
            .shadow(BARS_SHADOW, CircleShape)
            .clip(CircleShape)
            .drawBehind {
                val ink = colors.value.onPlay
                drawRect(colors.value.play)
                val stroke = PLAY_RING_STROKE.toPx()
                val inset = PLAY_RING_INSET.toPx() + stroke / 2f
                val ring = Size(size.width - inset * 2f, size.height - inset * 2f)
                val corner = Offset(inset, inset)
                drawArc(
                    color = ink,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = corner,
                    size = ring,
                    alpha = 0.16f,
                    style = Stroke(width = stroke),
                )
                val played = if (mini.durationMs > 0L) {
                    (mini.position.positionMs / mini.durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                if (played > 0f) {
                    drawArc(
                        color = ink,
                        startAngle = -90f,
                        sweepAngle = 360f * played,
                        useCenter = false,
                        topLeft = corner,
                        size = ring,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
            }
            .clickable(
                enabled = !mini.isLoading,
                role = Role.Button,
                onClick = {
                    haptics.play(if (mini.isPlaying) Haptic.Pause else Haptic.Resume)
                    onTap()
                    mini.onPlayPause()
                },
            ),
        contentAlignment = Alignment.Center,
    ) { glyph() }
}

