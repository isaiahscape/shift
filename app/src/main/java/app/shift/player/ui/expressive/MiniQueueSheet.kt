package app.shift.player.ui.expressive

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.DisposableEffect
import app.shift.player.ui.components.PlayerQueueBridge
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.session.MediaController
import app.shift.player.R
import app.shift.player.data.model.Song
import app.shift.player.data.model.artworkAt
import app.shift.player.data.settings.AppSettings
import app.shift.player.playback.fromCider
import app.shift.player.playback.rememberCiderTransport
import app.shift.player.playback.PlayerReads
import app.shift.player.playback.jumpInQueue
import app.shift.player.playback.setQueueDragActive
import app.shift.player.sharedui.resources.Res as SharedRes
import app.shift.player.sharedui.resources.next_in_queue
import app.shift.player.sharedui.resources.up_next
import app.shift.player.ui.components.ExplicitSongTitle
import app.shift.player.ui.components.PAGE_GUTTER
import app.shift.player.ui.components.SearchPlayingBars
import app.shift.player.ui.components.floatingBarInsets
import app.shift.player.ui.components.horizontalSafeInsets
import app.shift.player.ui.components.rememberRemoteArtworkUrl
import app.shift.player.ui.components.uniqueKeys
import app.shift.player.ui.graphics.rememberCompactArtworkRequest
import app.shift.player.ui.theme.CoverColors
import coil3.compose.AsyncImage
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Whether the queue is up over the page. Opened and closed by the mini
 * player's queue button; read by the bars, which put the tabs away under it,
 * and by [MiniQueueSheet], which draws it. One holder for both, so the app's
 * root keeps nothing for it.
 */
internal object MiniQueue {
    var open by mutableStateOf(false)
    /** Separate state for the same queue panel when opened above the expanded player. */
    var playerOpen by mutableStateOf(false)
}

/** How much of the window's height the queue takes, and on a window too short for that to leave a list. */
private const val PANEL_HEIGHT = 0.6f
private const val PANEL_HEIGHT_SHORT = 0.94f
private const val SHORT_WINDOW_DP = 520
private val PANEL_SHAPE = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** One row of the queue. A fixed height: a drag is counted out in rows. */
private val QUEUE_ROW = 64.dp
private val QUEUE_ART = 46.dp
private const val QUEUE_ART_PX = 160

/** What the mini player takes of the panel's foot: itself, its lift off the edge, and some air. */
private val MINI_PLAYER_ROOM = 86.dp

/** Where the cover gives no colour dark enough to read white type on. */
private val PANEL_FALLBACK = Color(0xFF1B1B1F)

private val INK = Color.White.copy(alpha = 0.95f)
private val INK_DIM = Color.White.copy(alpha = 0.62f)

/**
 * The queue, risen from the mini player over whatever page is up: what is
 * playing, and what comes after it, each row to be tapped or carried to another
 * place by its handle. The page dims behind it; a tap there, the cross, back or
 * the queue button again puts it away. The mini player stays at its foot.
 *
 * Called from among the bars, ahead of them, so it is drawn under them and over
 * everything else; it takes no room there, and lays itself out across the whole
 * window from wherever that is ([acrossWindow]).
 */
@Composable
internal fun MiniQueueSheet(
    player: PlayerReads,
    controller: MediaController?,
    /** A party whose host holds the controls: the queue is there to be read. */
    controlsLocked: Boolean,
) {
    val open = MiniQueue.open && player.song != null
    QueueSheetOverlay(
        open = open,
        onDismiss = { MiniQueue.open = false },
        player = player,
        controller = controller,
        controlsLocked = controlsLocked,
        overPlayer = false,
        modifier = Modifier.acrossWindow(),
    )
}

/**
 * Same pop-up queue sheet mounted inside the expanded player window so skins
 * like Stage reuse the exact same panel without leaving the mini-bar gap.
 */
@Composable
internal fun PlayerQueueSheet(
    player: PlayerReads,
    controller: MediaController?,
    controlsLocked: Boolean,
) {
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    DisposableEffect(backDispatcher) {
        PlayerQueueBridge.attach(
            onOpen = { MiniQueue.playerOpen = true },
            onClose = { MiniQueue.playerOpen = false },
            onDismissPlayer = { backDispatcher?.onBackPressed() },
        )
        onDispose {
            PlayerQueueBridge.detach()
            MiniQueue.playerOpen = false
        }
    }
    LaunchedEffect(player.song == null) {
        if (player.song == null) MiniQueue.playerOpen = false
    }
    val open = MiniQueue.playerOpen && player.song != null
    QueueSheetOverlay(
        open = open,
        onDismiss = { MiniQueue.playerOpen = false },
        player = player,
        controller = controller,
        controlsLocked = controlsLocked,
        overPlayer = true,
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun QueueSheetOverlay(
    open: Boolean,
    onDismiss: () -> Unit,
    player: PlayerReads,
    controller: MediaController?,
    controlsLocked: Boolean,
    overPlayer: Boolean,
    modifier: Modifier,
) {
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val motion = MaterialTheme.motionScheme
    var dragFraction by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(open) {
        if (!open) dragFraction = 0f
    }
    BackHandler(enabled = open, onBack = onDismiss)
    Box(modifier) {
        AnimatedVisibility(
            visible = open,
            enter = if (reduceAnimation) EnterTransition.None else fadeIn(motion.defaultEffectsSpec()),
            exit = if (reduceAnimation) ExitTransition.None else fadeOut(motion.defaultEffectsSpec()),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = (1f - dragFraction * 0.7f).coerceIn(0f, 1f) }
                    .background(Color.Black.copy(alpha = 0.36f))
                    .pointerInput(Unit) { detectTapGestures { onDismiss() } },
            )
        }
        AnimatedVisibility(
            visible = open,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = if (reduceAnimation) {
                EnterTransition.None
            } else {
                slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.fastEffectsSpec())
            },
            exit = if (reduceAnimation) {
                ExitTransition.None
            } else {
                slideOutVertically(motion.fastSpatialSpec()) { it } + fadeOut(motion.fastEffectsSpec())
            },
        ) {
            QueuePanel(
                player = player,
                controller = controller,
                locked = controlsLocked,
                overPlayer = overPlayer,
                reduceAnimation = reduceAnimation,
                onDragFraction = { dragFraction = it },
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun QueuePanel(
    player: PlayerReads,
    controller: MediaController?,
    locked: Boolean,
    overPlayer: Boolean,
    reduceAnimation: Boolean,
    onDragFraction: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val song = player.song ?: return
    val colors = rememberCoverColors(song, deep = true)
    val scope = rememberCoroutineScope()
    val motion = MaterialTheme.motionScheme
    val density = LocalDensity.current
    val dismissCapPx = with(density) { 140.dp.toPx() }
    val flingVelocityPx = with(density) { 720.dp.toPx() }
    val dragOffset = remember { Animatable(0f) }
    var panelHeightPx by remember { mutableFloatStateOf(1f) }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnDragFraction by rememberUpdatedState(onDragFraction)

    fun updateDragFraction(px: Float) {
        currentOnDragFraction((px / panelHeightPx).coerceIn(0f, 1f))
    }

    fun settleDrag(velocityY: Float) {
        val threshold = minOf(panelHeightPx * 0.22f, dismissCapPx)
        if (dragOffset.value >= threshold || velocityY >= flingVelocityPx) {
            currentOnDragFraction(0f)
            currentOnDismiss()
        } else {
            scope.launch {
                if (reduceAnimation) {
                    dragOffset.snapTo(0f)
                } else {
                    dragOffset.animateTo(0f, motion.defaultSpatialSpec())
                }
                currentOnDragFraction(0f)
            }
        }
    }

    val pullToDismissScroll = remember(reduceAnimation) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0f && dragOffset.value > 0f) {
                    val consumed = available.y.coerceAtLeast(-dragOffset.value)
                    val next = (dragOffset.value + consumed).coerceAtLeast(0f)
                    scope.launch { dragOffset.snapTo(next) }
                    updateDragFraction(next)
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    val next = (dragOffset.value + available.y).coerceAtLeast(0f)
                    scope.launch { dragOffset.snapTo(next) }
                    updateDragFraction(next)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragOffset.value > 0f) {
                    settleDrag(available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    val cider = rememberCiderTransport()
    val queue = player.queue
    val index = player.queueIndex
    val upcoming = remember(queue, index) { if (index < 0) emptyList() else queue.drop(index + 1) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(
                if (LocalConfiguration.current.screenHeightDp < SHORT_WINDOW_DP) PANEL_HEIGHT_SHORT else PANEL_HEIGHT,
            )
            .onSizeChanged { panelHeightPx = it.height.toFloat().coerceAtLeast(1f) }
            .graphicsLayer { translationY = dragOffset.value }
            .nestedScroll(pullToDismissScroll)
            .clip(PANEL_SHAPE)
            .drawBehind { drawRect(panelFill(colors.value)) }
            // A tap on the panel is the panel's, not the dimmed page's under it.
            .pointerInput(Unit) { detectTapGestures { } }
            .pointerInput(reduceAnimation) {
                val tracker = VelocityTracker()
                var totalDragY = 0f
                detectVerticalDragGestures(
                    onDragStart = {
                        totalDragY = 0f
                        tracker.resetTracking()
                    },
                    onDragCancel = { settleDrag(0f) },
                    onDragEnd = { settleDrag(tracker.calculateVelocity().y) },
                    onVerticalDrag = { change, dragAmount ->
                        val next = (dragOffset.value + dragAmount).coerceAtLeast(0f)
                        if (next != dragOffset.value || dragAmount > 0f) {
                            change.consume()
                            totalDragY += dragAmount
                            tracker.addPosition(change.uptimeMillis, Offset(0f, totalDragY))
                            scope.launch { dragOffset.snapTo(next) }
                            updateDragFraction(next)
                        }
                    },
                )
            }
            // As padding, not as insets to take: the bars this is called from
            // have taken those already, and the panel is not inside them.
            .padding(horizontalSafeInsets.asPaddingValues())
            .padding(horizontal = PAGE_GUTTER),
    ) {
        Box(
            Modifier
                .padding(top = 10.dp, bottom = 6.dp)
                .align(Alignment.CenterHorizontally)
                .size(width = 36.dp, height = 4.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.3f)),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = org.jetbrains.compose.resources.stringResource(SharedRes.string.up_next) + " \u2022 " +
                    stringResource(R.string.queue) + " (" +
                    pluralStringResource(R.plurals.song_count_plural, upcoming.size, upcoming.size) + ")",
                style = MaterialTheme.typography.titleLarge,
                color = INK,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { onDismiss() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.close),
                    tint = INK,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        QueueLabel(stringResource(R.string.now_playing))
        QueueRow(song = song, enabled = false, onClick = {}) {
            Box(Modifier.size(width = 44.dp, height = 48.dp), contentAlignment = Alignment.Center) {
                if (player.isPlaying) {
                    SearchPlayingBars()
                } else {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = INK_DIM, modifier = Modifier.size(22.dp))
                }
            }
        }
        if (upcoming.isNotEmpty()) {
            QueueLabel(org.jetbrains.compose.resources.stringResource(SharedRes.string.next_in_queue))
        }
        UpcomingRows(
            songs = upcoming,
            first = index + 1,
            locked = locked,
            onJump = { at -> if (song.fromCider) cider.jumpTo(at) else controller?.jumpInQueue(at, queue, scope) },
            onMove = { from, to -> if (song.fromCider) cider.move(from, to) else controller?.moveMediaItem(from, to) },
            onDragActive = { active -> controller?.setQueueDragActive(active) },
            modifier = Modifier.weight(1f),
        )
        val bottomRoom = if (overPlayer) {
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 12.dp
        } else {
            MINI_PLAYER_ROOM + floatingBarInsets.asPaddingValues().calculateBottomPadding()
        }
        Spacer(Modifier.height(bottomRoom))
    }
}

/**
 * As large as the window and laid over all of it, from wherever this is called,
 * while taking no room of its own there: the caller's layout is as it was.
 * Where it stands in the window is read back once it has been placed.
 */
@Composable
private fun Modifier.acrossWindow(): Modifier {
    var window by remember { mutableStateOf(IntSize.Zero) }
    var at by remember { mutableStateOf(IntOffset.Zero) }
    return onGloballyPositioned { coordinates ->
        window = coordinates.findRootCoordinates().size
        at = coordinates.positionInRoot().round()
    }.layout { measurable, _ ->
        val placeable = measurable.measure(Constraints.fixed(window.width, window.height))
        layout(0, 0) { placeable.place(-at.x, -at.y) }
    }
}

/** The cover's deep colour, or a plain dark one where the bar's colours are the light theme's own. */
private fun panelFill(colors: CoverColors): Color =
    colors.bar.takeIf { it.luminance() < 0.2f } ?: PANEL_FALLBACK

@Composable
private fun QueueLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = INK_DIM,
        modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
    )
}

/**
 * What is still to play, each row [first] and on in the player's own queue.
 *
 * A row carried by its handle moves under the finger while the rows it passes
 * step aside; let go, it is put down there at once and the player is told, so
 * the list never waits on the player to look right. If the player has not come
 * round to the same order shortly after, its own is shown again.
 */
@Composable
private fun UpcomingRows(
    songs: List<Song>,
    first: Int,
    locked: Boolean,
    onJump: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onDragActive: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var shown by remember(songs) { mutableStateOf(songs) }
    // By what is in them: the player hands over a new list that says the same.
    val settled = shown === songs || shown == songs
    LaunchedEffect(shown, songs) {
        if (!settled) {
            delay(SETTLE_MS)
            shown = songs
        }
    }
    val keys = remember(shown) { uniqueKeys(shown) { it.queueEntryId ?: it.videoId } }
    var carried by remember(songs) { mutableIntStateOf(-1) }
    var travel by remember(songs) { mutableFloatStateOf(0f) }
    val rowPx = with(LocalDensity.current) { QUEUE_ROW.toPx() }
    val target = if (carried < 0) -1 else (carried + (travel / rowPx).roundToInt()).coerceIn(0, shown.lastIndex)
    val stepAside = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    LazyColumn(modifier = modifier) {
        items(count = shown.size, key = { keys[it] }) { at ->
            val aside by animateFloatAsState(
                targetValue = when {
                    carried < 0 || at == carried -> 0f
                    at in (carried + 1)..target -> -rowPx
                    at in target until carried -> rowPx
                    else -> 0f
                },
                // Put down, the rows are already where they belong: no way back to travel.
                animationSpec = if (carried < 0) snap() else stepAside,
                label = "queueStepAside",
            )
            QueueRow(
                song = shown[at],
                enabled = !locked && settled && carried < 0,
                onClick = { onJump(first + at) },
                lifted = at == carried,
                modifier = Modifier
                    .zIndex(if (at == carried) 1f else 0f)
                    .graphicsLayer { translationY = if (at == carried) travel else aside },
            ) {
                DragHandle(
                    enabled = !locked && settled,
                    onStart = {
                        carried = at
                        travel = 0f
                        onDragActive(true)
                    },
                    onDrag = { travel += it },
                    onEnd = {
                        if (carried >= 0 && target >= 0 && target != carried) {
                            val from = carried
                            shown = shown.toMutableList().apply { add(target, removeAt(from)) }
                            onMove(first + from, first + target)
                        }
                        carried = -1
                        travel = 0f
                        onDragActive(false)
                    },
                )
            }
        }
    }
}

/** How long a row put down is shown in its new place before the player's own order is believed again. */
private const val SETTLE_MS = 1_500L

@Composable
private fun DragHandle(enabled: Boolean, onStart: () -> Unit, onDrag: (Float) -> Unit, onEnd: () -> Unit) {
    val start by rememberUpdatedState(onStart)
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    Box(
        modifier = Modifier
            .size(width = 44.dp, height = 48.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGestures(
                    onDragStart = { start() },
                    onDragEnd = { end() },
                    onDragCancel = { end() },
                    onDrag = { change, amount ->
                        change.consume()
                        drag(amount.y)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.DragHandle,
            contentDescription = stringResource(R.string.drag_to_reorder),
            tint = INK.copy(alpha = if (enabled) 0.8f else 0.3f),
            modifier = Modifier.size(24.dp),
        )
    }
}

/** A song of the queue: its cover, name and artist, how long it runs, and whatever [trailing] puts at its end. */
@Composable
private fun QueueRow(
    song: Song,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    lifted: Boolean = false,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(QUEUE_ROW)
            .clip(RoundedCornerShape(16.dp))
            .background(if (lifted) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = rememberCompactArtworkRequest(rememberRemoteArtworkUrl(song)?.artworkAt(QUEUE_ART_PX), QUEUE_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(QUEUE_ART)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.08f)),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            ExplicitSongTitle(song = song, style = MaterialTheme.typography.titleMedium, color = INK)
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = INK_DIM,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        song.durationText?.takeIf { it.isNotBlank() }?.let { length ->
            Text(
                text = length,
                style = MaterialTheme.typography.bodyMedium,
                color = INK_DIM,
                maxLines = 1,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
        trailing()
    }
}
