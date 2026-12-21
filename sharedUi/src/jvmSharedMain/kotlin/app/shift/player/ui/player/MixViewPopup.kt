package app.shift.player.ui.player

import androidx.compose.animation.AnimatedVisibility
import app.shift.player.playback.smart.formatMixTime
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import app.shift.player.playback.smart.withHandle
import app.shift.player.playback.smart.MixItShape
import app.shift.player.playback.smart.MixItHandle
import app.shift.player.playback.smart.MixItCurves
import app.shift.player.playback.smart.mixBlendAt
import app.shift.player.playback.smart.mixWindowAt
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import app.shift.player.ui.graphics.toImageBitmap
import app.shift.player.ui.graphics.forPixelAccess
import coil3.request.SuccessResult
import coil3.request.ImageRequest
import coil3.compose.LocalPlatformContext
import coil3.SingletonImageLoader
import app.shift.player.data.settings.MixDeck
import app.shift.player.data.settings.MixTransitionView
import app.shift.player.data.settings.gridBeats
import app.shift.player.sharedui.resources.*
import app.shift.player.ui.components.optimizedHazeEffect
import app.shift.player.ui.utils.containSheetGestures
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val PopupShape = RoundedCornerShape(24.dp)
private val ScrimColor = Color.Black.copy(alpha = 0.6f)
private val PopupColor = Color(0xFF0D0D0D)
private val PopupMaxWidth = 480.dp

/** The decks' geometry: the whole well, each deck, and the gap between them. */
private val DecksHeight = 288.dp
private val DeckHeight = 110.dp
private val DeckTop = 16.dp
private val DeckBottomInset = 34.dp

/** The DJ deck palette: lows, mids, highs, the transition frame and the faders. */
private val LowColor = Color(0xFF2E45E6)
private val MidColor = Color(0xFFE08B35)
private val HighColor = Color(0xFFF1DDC4)

/** One deck's waveform layers, lows outermost. */
private class WaveColors(val low: Color, val mid: Color, val high: Color)

/** The reference palette, until a cover's own colours are in. */
private val DefaultWaveColors = WaveColors(LowColor, MidColor, HighColor)
private val FrameColor = Color(0xFF3A9BDC)
internal val FaderColor = Color(0xFFF2C230)
private val PanelColor = Color(0xFF1E1E1E)
internal val ChipColor = Color(0xFF2A2A2A)
internal val SecondaryText = Color.White.copy(alpha = 0.55f)

/**
 * The colours the decks are drawn in. [Dj] is the mix view's own; the Mix it editor
 * passes one made from the app's theme, so the same decks — and their gestures — sit in
 * either look.
 */
@Immutable
class MixDeckPalette(
    val panel: Color,
    val frame: Color,
    val fader: Color,
    val grip: Color,
    val gripOutline: Color,
    val beatLine: Color,
    val title: Color,
    val subtitle: Color,
    val chip: Color,
    val chipText: Color,
    val playhead: Color,
    /** Fixed waveform colours — lows, mids, highs — or null to take them from each cover. */
    val waves: List<Color>? = null,
    /** Each song's own beat and bar lines across its whole deck, instead of the faint marks inside the frame. */
    val wholeGrid: Boolean = false,
    /** How bright the waveform stays outside the mix window: 1 for not dimmed. */
    val outsideAlpha: Float = 1f,
    /** Full-height lines on the frame's start and end, so they read against any waveform. */
    val edgeLines: Boolean = false,
    /** A wider line under the fade curve, so it reads against any waveform; null for none. */
    val faderOutline: Color? = null,
    /** The live time readout while a deck or edge is dragged; null for none. */
    val tag: Color? = null,
    val tagText: Color = Color.White,
    /** A soft fill over the mix window between its start and end, so it reads as a band; null for none. */
    val windowTint: Color? = null,
) {
    companion object {
        val Dj = MixDeckPalette(
            panel = PanelColor,
            frame = FrameColor,
            fader = FaderColor,
            grip = Color.White,
            gripOutline = PopupColor,
            beatLine = Color.White,
            title = Color.White,
            subtitle = SecondaryText,
            chip = ChipColor,
            chipText = Color.White,
            playhead = Color.White,
        )
    }
}

/**
 * Where the blend sits across the deck's width. Matches the controller's
 * MIX_VIEW_CONTEXT: the waveforms cover the overlap plus 0.24 of it either side.
 */
private const val ContextFraction = 0.24f
private const val BoxStart = ContextFraction / (1f + 2f * ContextFraction)
private const val BoxEnd = 1f - BoxStart

/** Opacity of audio either side of the blend that is not sounding: the incoming lead-in, the outgoing tail. */
private const val SilentAlpha = 0.32f

/**
 * The Automix mix view: both tracks' waveforms, lows in blue, mids orange and
 * highs cream, laid over each other where the blend overlaps them, with the
 * faders the blend rides drawn in yellow and the playhead moving through it.
 *
 * A popup card over a dimmed player, opened from the "Mixing" label or the
 * player's menu. [view] is held by the caller while it closes, and is null
 * while a popup opened by hand waits on its first plan; [visible] is what opens
 * and closes it.
 */
@OptIn(ExperimentalHazeMaterialsApi::class, ExperimentalHazeApi::class)
@Composable
internal fun MixViewPopup(
    view: MixTransitionView?,
    visible: Boolean,
    /** False once the blend has finished: the popup stays up on its last frame, without a playhead. */
    live: Boolean,
    hazeState: HazeState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** Mix it editing, when the platform has it; the view is read-only without. */
    mixIt: MixItHost? = null,
) {
    val progress = PlayerSettings.smartMixProgress.collectAsStateWithLifecycle()
    // The card scrolls inside the screen on a short one.
    val maxCardHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } - 48.dp
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(visible) { shown = visible }
    val scrimAlpha by animateFloatAsState(if (shown) 1f else 0f, tween(200), label = "mixViewScrim")
    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (visible) {
                    Modifier
                        .containSheetGestures()
                        .clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() },
                            onClick = onDismiss,
                        )
                } else {
                    Modifier
                },
            )
            .background(ScrimColor.copy(alpha = ScrimColor.alpha * scrimAlpha)),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(tween(180)) + scaleIn(tween(220, easing = FastOutSlowInEasing), initialScale = 0.92f),
            exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.95f),
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = PopupMaxWidth)
                    .fillMaxWidth()
                    .heightIn(max = maxCardHeight.coerceAtLeast(240.dp))
                    .padding(horizontal = 26.dp)
                    .clip(PopupShape)
                    .then(
                        if (reduceDynamicBlur) {
                            Modifier.background(PopupColor)
                        } else {
                            Modifier
                                .optimizedHazeEffect(
                                    state = hazeState,
                                    style = HazeMaterials.regular(PopupColor),
                                ) {
                                    // Laid beside the player, never in it, so every
                                    // one of its sources — see [liveMenuFrost].
                                    canDrawArea = { true }
                                }
                                .background(PopupColor.copy(alpha = 0.94f))
                        },
                    )
                    // Taps on the card are the card's, not the scrim's.
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {},
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MixViewContent(view ?: PlaceholderView, progress, live, mixIt = mixIt.takeIf { view != null })
            }
        }
    }
}

/** What the popup draws before its first plan lands: two decks of nothing yet, both still being worked out. */
private val PlaceholderDeck = MixDeck(
    title = "",
    artist = "",
    artworkUrl = null,
    bpm = 0.0,
    key = "",
    durationMs = 0L,
    waveStart = 0.0,
    waveEnd = 0.0,
    analysing = true,
)
private val PlaceholderView = MixTransitionView(
    outgoing = PlaceholderDeck,
    incoming = PlaceholderDeck,
    outStart = 0.0,
    outEnd = 1.0,
    inStart = 0.0,
    inEnd = 1.0,
    beats = 0,
    beatMarks = FloatArray(0),
    fadeOut = FloatArray(0),
    fadeIn = FloatArray(0),
)

/** The popup's body: the outgoing track, both decks, the incoming track. */
@Composable
fun MixViewContent(
    view: MixTransitionView,
    progress: State<Float>,
    live: Boolean = true,
    /** Mix it editing on the decks: the app's Mix it sheet passes it; the mix view itself is read-only. */
    mixIt: MixItHost? = null,
    palette: MixDeckPalette = MixDeckPalette.Dj,
) {
    val sweep = rememberSkeletonSweep(
        view.outgoing.analysing || view.incoming.analysing || view.outgoing.decoding || view.incoming.decoding,
    )
    val editing = rememberMixViewEditing(view, mixIt)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        DeckHeader(view.outgoing, sweep, palette, Modifier.padding(horizontal = 14.dp))
        Spacer(Modifier.height(12.dp))
        MixDecks(view, progress, live, sweep, palette, editing)
        Spacer(Modifier.height(12.dp))
        DeckHeader(view.incoming, sweep, palette, Modifier.padding(horizontal = 14.dp))
    }
}

/** The skeletons' sweep, 0..1, running only while something on the card is still coming. */
@Composable
private fun rememberSkeletonSweep(active: Boolean): State<Float> {
    val reduceMotion by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    if (!active || reduceMotion) return remember { mutableFloatStateOf(0f) }
    return rememberInfiniteTransition(label = "mixSkeleton").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(SKELETON_SWEEP_MS, easing = LinearEasing)),
        label = "mixSkeletonSweep",
    )
}

private const val SKELETON_SWEEP_MS = 1400

/** The skeletons' grey on the dark card, and the highlight that sweeps across it. */
private val SkeletonBase = Color.White.copy(alpha = 0.08f)
private val SkeletonHighlight = Color.White.copy(alpha = 0.18f)

/** The highlight band across [width] at [sweep]: used by waveform skeleton drawing. */
private fun skeletonBrush(width: Float, sweep: Float): Brush {
    val band = (width * 0.5f).coerceAtLeast(1f)
    val startX = -band + sweep * (width + band * 2f)
    return Brush.horizontalGradient(
        colors = listOf(SkeletonBase, SkeletonHighlight, SkeletonBase),
        startX = startX,
        endX = startX + band,
    )
}

/** A placeholder block, caching the gradient once per size and translating in draw. */
@Composable
private fun SkeletonBlock(sweep: State<Float>, modifier: Modifier, shape: Shape = RoundedCornerShape(4.dp)) {
    Box(
        modifier
            .clip(shape)
            .drawWithCache {
                val band = (size.width * 0.5f).coerceAtLeast(1f)
                val brush = Brush.horizontalGradient(
                    colors = listOf(SkeletonBase, SkeletonHighlight, SkeletonBase),
                    startX = 0f,
                    endX = band,
                )
                val bandSize = Size(band, size.height)
                onDrawBehind {
                    drawRect(SkeletonBase)
                    val startX = -band + sweep.value * (size.width + band * 2f)
                    translate(left = startX) {
                        drawRect(brush = brush, size = bandSize)
                    }
                }
            },
    )
}

@Composable
private fun DeckHeader(deck: MixDeck, sweep: State<Float>, palette: MixDeckPalette, modifier: Modifier = Modifier) {
    // Only the placeholder has no title: a real track always knows its own name.
    val unknown = deck.title.isEmpty() && deck.analysing
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (unknown) {
            SkeletonBlock(sweep, Modifier.size(46.dp), RoundedCornerShape(6.dp))
        } else {
            AsyncImage(
                model = deck.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.08f)),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (unknown) {
                SkeletonBlock(sweep, Modifier.fillMaxWidth(0.62f).height(15.dp))
                Spacer(Modifier.height(7.dp))
                SkeletonBlock(sweep, Modifier.fillMaxWidth(0.38f).height(12.dp))
            } else {
                Text(
                    text = deck.title,
                    color = palette.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = deck.artist,
                    color = palette.subtitle,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        // Still being analysed: the tempo and key it will have, as skeletons,
        // beside whatever duration is already known.
        if (deck.analysing) {
            Column(horizontalAlignment = Alignment.End) {
                SkeletonBlock(sweep, Modifier.width(48.dp).height(13.dp))
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SkeletonBlock(sweep, Modifier.width(24.dp).height(15.dp))
                    if (deck.durationMs > 0L) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = formatDeckDuration(deck.durationMs),
                            color = palette.subtitle,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        } else {
            DeckNumbers(deck, palette)
        }
    }
}

/** A measured deck's tempo, key and length, right-aligned beside its title. */
@Composable
private fun DeckNumbers(deck: MixDeck, palette: MixDeckPalette) {
    Column(horizontalAlignment = Alignment.End) {
        if (deck.bpm > 0) {
            Text(
                text = stringResource(Res.string.mix_view_bpm, deck.bpm.roundToInt()),
                color = palette.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(5.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            camelotOf(deck.key)?.let { camelot ->
                Text(
                    text = camelot.code,
                    color = Color(0xFF151515),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(camelot.color)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = formatDeckDuration(deck.durationMs),
                color = palette.subtitle,
                fontSize = 13.sp,
            )
        }
    }
}

/** The two waveform decks, the transition frame across them, and the blend's length under them. */
@Composable
private fun MixDecks(
    view: MixTransitionView,
    progress: State<Float>,
    live: Boolean,
    sweep: State<Float>,
    palette: MixDeckPalette,
    editing: MixViewEditing? = null,
) {
    val coverOut = rememberWaveColors(view.outgoing.artworkUrl)
    val coverIn = rememberWaveColors(view.incoming.artworkUrl)
    val fixed = palette.waves?.takeIf { it.size >= 3 }?.let { WaveColors(it[0], it[1], it[2]) }
    val outColors = fixed ?: coverOut
    val inColors = fixed ?: coverIn
    val pending = view.outgoing.analysing || view.incoming.analysing
    // Mix it: how far a finger has moved each mix window or edge (px) until the plan catches
    // up, and the shape being reshaped. Right is always later in the song.
    // What the finger is moving now, so the tag shows that and not a drag still settling.
    var dragging by remember { mutableStateOf<String?>(null) }
    // The frame's edges as a finger holds them, px from where they stand.
    var outLeft by remember { mutableFloatStateOf(0f) }
    var outRight by remember { mutableFloatStateOf(0f) }
    var inLeft by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(view.outStart, view.outEnd) {
        outLeft = 0f
        outRight = 0f
    }
    LaunchedEffect(view.inStart) {
        inLeft = 0f
    }
    // Another pair of songs: nothing held for the last one carries over.
    LaunchedEffect(view.outId, view.inId) {
        dragging = null
        outLeft = 0f
        outRight = 0f
        inLeft = 0f
    }
    // A release that changes nothing (snapped back to the same beat, held at an end) never
    // moves the plan: the deck slides home after a moment instead of staying displaced.
    var released by remember { mutableIntStateOf(0) }
    // Every touch and every move restarts the wait, so nothing is reset under a finger.
    var touches by remember { mutableIntStateOf(0) }
    LaunchedEffect(released, touches) {
        if (released == 0) return@LaunchedEffect
        delay(SETTLE_MS)
        dragging = null
        outLeft = 0f
        outRight = 0f
        inLeft = 0f
    }
    var draft by remember { mutableStateOf<MixItShape?>(null) }
    var shaping by remember { mutableStateOf(false) }
    // The reshaped curve stays until the plan draws it, never while a finger is still on it.
    LaunchedEffect(view.fadeOut, view.fadeIn) { if (!shaping) draft = null }
    val canEdit = editing?.editable == true
    // A blend starting mid-drag ends the edit: nothing it held is left on the decks.
    LaunchedEffect(canEdit) {
        if (canEdit) return@LaunchedEffect
        dragging = null
        outLeft = 0f
        outRight = 0f
        inLeft = 0f
        draft = null
        shaping = false
    }
    val latestEditing by rememberUpdatedState(editing)
    val measurer = rememberTextMeasurer()
    val tagStyle = TextStyle(color = palette.tagText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(DecksHeight),
    ) {
        val width = maxWidth
        val panelStart = width * BoxStart
        val panelWidth = width * (BoxEnd - BoxStart)
        // The grey well behind the overlap, from above the top deck to under the chip.
        Box(
            Modifier
                .offset(x = panelStart, y = 0.dp)
                .width(panelWidth)
                .height(DecksHeight - 20.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.panel.copy(alpha = 0.85f)),
        )
        val shown = draft
        // Across the whole window: before a lead-in's end Song 1 is full and Song 2 not in yet.
        val outFader = shown?.let { shape ->
            FloatArray(FADER_POINTS) {
                val blend = mixBlendAt(view.leadIn, it / (FADER_POINTS - 1f))
                if (blend < 0f) 1f else MixItCurves.outGain(shape, blend)
            }
        }
        val inFader = shown?.let { shape ->
            FloatArray(FADER_POINTS) {
                val blend = mixBlendAt(view.leadIn, it / (FADER_POINTS - 1f))
                if (blend < 0f) 0f else MixItCurves.inGain(shape, blend)
            }
        }
        Canvas(
            Modifier
                .fillMaxSize()
                .then(
                    if (canEdit) {
                        Modifier.pointerInput(view.outId, view.inId) {
                            mixDeckGestures(
                                editing = { latestEditing },
                                // A drag on a deck moves its mix window along the song: right is later.
                                onDeckDrag = { outgoing, px ->
                                    touches++
                                    if (outgoing) {
                                        dragging = "outFrame"
                                        outLeft += px
                                        outRight += px
                                    } else {
                                        dragging = "inFrame"
                                        inLeft += px
                                    }
                                },
                                onDeckRelease = { outgoing ->
                                    latestEditing?.let { e ->
                                        val v = e.view
                                        val width = size.width.toFloat()
                                        if (outgoing) {
                                            // Where the window is drawn, not a step on top of an unsettled save.
                                            val target = v.outStart + dragToSeconds(outLeft, deckSecondsPerPx(v.outStart, v.outEnd, width))
                                            e.moveWindow(target - e.start)
                                        } else {
                                            e.setEntry(v.inStart + dragToSeconds(inLeft, deckSecondsPerPx(v.inStart, v.inEnd, width)))
                                        }
                                    }
                                    released++
                                },
                                onEdgeDrag = { edge, px ->
                                    touches++
                                    dragging = edge.name
                                    when (edge) {
                                        FrameEdge.OUT_LEFT -> outLeft += px
                                        FrameEdge.OUT_RIGHT -> outRight += px
                                        FrameEdge.IN_LEFT -> inLeft += px
                                    }
                                },
                                gripOffsets = { Triple(outLeft, outRight, inLeft) },
                                onTouch = { touches++ },
                                onEdgeRelease = { edge ->
                                    latestEditing?.let { e ->
                                        val v = e.view
                                        val width = size.width.toFloat()
                                        // An edge moved along its song: only that end of the mix moves with it.
                                        when (edge) {
                                            // Both edges where they are drawn, the other one included.
                                            FrameEdge.OUT_LEFT, FrameEdge.OUT_RIGHT -> {
                                                val spp = deckSecondsPerPx(v.outStart, v.outEnd, width)
                                                e.setWindow(v.outStart + dragToSeconds(outLeft, spp), v.outEnd + dragToSeconds(outRight, spp))
                                            }
                                            FrameEdge.IN_LEFT ->
                                                e.setEntry(v.inStart + dragToSeconds(inLeft, deckSecondsPerPx(v.inStart, v.inEnd, width)))
                                        }
                                    }
                                    released++
                                },
                                onShape = {
                                    shaping = true
                                    draft = it
                                },
                                onShapeRelease = { shape ->
                                    shaping = false
                                    latestEditing?.saveShape(shape)
                                },
                            )
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            val deckHeight = DeckHeight.toPx()
            val topDeck = DeckTop.toPx()
            val bottomDeck = size.height - DeckBottomInset.toPx() - deckHeight
            drawDeck(
                view, outgoing = true, top = topDeck, height = deckHeight, colors = outColors, sweep = sweep,
                faderOverride = outFader, frameLeftShift = outLeft, frameRightShift = outRight,
                palette = palette,
            )
            drawDeck(
                view, outgoing = false, top = bottomDeck, height = deckHeight, colors = inColors, sweep = sweep,
                // Song 2's whole window moves with its entry: its length is Song 1's.
                faderOverride = inFader, frameLeftShift = inLeft, frameRightShift = inLeft, palette = palette,
            )
            // The frame's edges as grips: where Song 1's mix starts and ends, where Song 2 comes in.
            if (canEdit) {
                val grip = Size(5.dp.toPx(), 26.dp.toPx())
                val corner = CornerRadius(2.5.dp.toPx())
                for ((_, at) in frameGrips(size.width, topDeck, bottomDeck, deckHeight, outLeft, outRight, inLeft)) {
                    drawRoundRect(palette.gripOutline, Offset(at.x - grip.width / 2f - 1.5.dp.toPx(), at.y - grip.height / 2f - 1.5.dp.toPx()),
                        Size(grip.width + 3.dp.toPx(), grip.height + 3.dp.toPx()), corner)
                    drawRoundRect(palette.grip, Offset(at.x - grip.width / 2f, at.y - grip.height / 2f), grip, corner)
                }
            }
            // The fade curves' ends, as handles, while the mix can still be reshaped — and only
            // while Mix it is on, when the curves drawn are its own and the handles sit on them.
            if (canEdit && editing?.mixItOn == true) {
                val shape = shown ?: editing?.shape
                if (shape != null) {
                    val left = size.width * BoxStart
                    val boxWidth = size.width * (BoxEnd - BoxStart)
                    for ((_, at) in fadeHandles(shape, view.leadIn, left, boxWidth, topDeck, bottomDeck, deckHeight)) {
                        drawCircle(palette.gripOutline, radius = 8.dp.toPx(), center = at)
                        drawCircle(palette.fader, radius = 5.5.dp.toPx(), center = at)
                    }
                }
            }
            // Where a drag will land, to the millisecond, over the deck being dragged.
            val tagColor = palette.tag
            if (canEdit && tagColor != null) {
                val outSpp = deckSecondsPerPx(view.outStart, view.outEnd, size.width)
                val inSpp = deckSecondsPerPx(view.inStart, view.inEnd, size.width)
                val left = size.width * BoxStart
                val right = size.width * BoxEnd
                val landing: Triple<Double, Float, Float>? = when (dragging) {
                    FrameEdge.OUT_LEFT.name -> Triple(view.outStart + outLeft * outSpp, left + outLeft, topDeck)
                    FrameEdge.OUT_RIGHT.name -> Triple(view.outEnd + outRight * outSpp, right + outRight, topDeck)
                    "outFrame" -> Triple(view.outStart + outLeft * outSpp, left + outLeft, topDeck)
                    FrameEdge.IN_LEFT.name -> Triple(view.inStart + inLeft * inSpp, left + inLeft, bottomDeck)
                    "inFrame" -> Triple(view.inStart + inLeft * inSpp, left + inLeft, bottomDeck)
                    else -> null
                }
                landing?.let { (seconds, x, deckTop) ->
                    // Song 2 may come in partway into the mix, shown as a minus time; Song 1 may not.
                    val shown = if (deckTop == topDeck) seconds.coerceAtLeast(0.0) else seconds
                    val text = measurer.measure(formatMixTime(shown), tagStyle)
                    val pad = 6.dp.toPx()
                    val w = text.size.width + pad * 2
                    val h = text.size.height + pad
                    val tagLeft = (x - w / 2f).coerceIn(0f, (size.width - w).coerceAtLeast(0f))
                    val tagTop = deckTop + 4.dp.toPx()
                    drawRoundRect(tagColor, Offset(tagLeft, tagTop), Size(w, h), CornerRadius(h / 2f))
                    drawText(text, topLeft = Offset(tagLeft + pad, tagTop + pad / 2f))
                }
            }
            // The playhead, through both decks at once: they are the same moment.
            // Gone once the blend is over rather than parked at its end.
            if (live) {
                // Through the blend, which a lead-in starts partway across the window.
                val x = size.width * (BoxStart + (BoxEnd - BoxStart) * mixWindowAt(view.leadIn, progress.value.coerceIn(0f, 1f)))
                drawLine(
                    color = palette.playhead.copy(alpha = 0.9f),
                    start = Offset(x, topDeck - 6.dp.toPx()),
                    end = Offset(x, bottomDeck + deckHeight + 6.dp.toPx()),
                    strokeWidth = 1.5.dp.toPx(),
                )
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(x = width * ((BoxStart + BoxEnd) / 2f) - width / 2)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.chip)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (pending) {
                // The blend's length is the planner's guess until both tracks are measured.
                SkeletonBlock(sweep, Modifier.width(44.dp).height(13.dp))
            } else {
                val bars = (view.beats / 4f).roundToInt().coerceAtLeast(1)
                Text(
                    text = when {
                        view.beats <= 0 -> stringResource(Res.string.mix_view_seconds, (view.outEnd - view.outStart).roundToInt())
                        bars == 1 -> stringResource(Res.string.mix_view_one_bar)
                        else -> stringResource(Res.string.mix_view_bars, bars)
                    },
                    color = palette.chipText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

/** The frame's draggable edges: where Song 1's mix starts and ends, and where Song 2 comes in. */
internal enum class FrameEdge { OUT_LEFT, OUT_RIGHT, IN_LEFT }

/** Where each frame grip sits, its edge moved by a finger's [outLeft], [outRight] or [inLeft] px. */
private fun frameGrips(
    width: Float,
    topDeck: Float,
    bottomDeck: Float,
    deckHeight: Float,
    outLeft: Float,
    outRight: Float,
    inLeft: Float,
): List<Pair<FrameEdge, Offset>> {
    val left = width * BoxStart
    val right = width * BoxEnd
    // High on the frame, clear of the fade handles, which sit on the centre line and the floor.
    val rise = deckHeight * GRIP_HEIGHT_FRACTION
    return listOf(
        FrameEdge.OUT_LEFT to Offset(left + outLeft, topDeck + rise),
        FrameEdge.OUT_RIGHT to Offset(right + outRight, topDeck + rise),
        FrameEdge.IN_LEFT to Offset(left + inLeft, bottomDeck + rise),
    )
}

/** A drag of [dx] px along a deck as seconds of its song: right is later, always. */
internal fun dragToSeconds(dx: Float, secondsPerPx: Double): Double = dx * secondsPerPx

/**
 * A deck's seconds per pixel: it shows the blend [start]..[end] plus [ContextFraction] of it
 * either side across [widthPx]. 0 when there is nothing to measure.
 */
internal fun deckSecondsPerPx(start: Double, end: Double, widthPx: Float): Double {
    val span = (end - start) * (1 + 2 * ContextFraction)
    return if (widthPx > 0f && span > 0.0 && span.isFinite()) span / widthPx else 0.0
}

/** Points the fade curves are drawn at while a finger reshapes them. */
private const val FADER_POINTS = 64

/** How far down a deck the frame grips sit: near its top, away from the fade handles. */
private const val GRIP_HEIGHT_FRACTION = 0.22f

/** How long a released deck drag is shown before the deck follows the saved mix again. */
private const val SETTLE_MS = 1_200L

/** Where each of the four fade handles sits on the decks: across the blend, after any [lead]-in. */
private fun fadeHandles(
    shape: MixItShape,
    lead: Float,
    left: Float,
    boxWidth: Float,
    topDeck: Float,
    bottomDeck: Float,
    deckHeight: Float,
): List<Pair<MixItHandle, Offset>> {
    fun x(blend: Float) = left + boxWidth * mixWindowAt(lead, blend)
    return listOf(
        // Song 1 falls from its centre line to its floor; Song 2 rises from its floor to its centre line.
        MixItHandle.OUT_START to Offset(x(shape.outFadeStart), topDeck + deckHeight / 2f),
        MixItHandle.OUT_END to Offset(x(shape.outFadeEnd), topDeck + deckHeight),
        MixItHandle.IN_START to Offset(x(shape.inFadeStart), bottomDeck + deckHeight),
        MixItHandle.IN_END to Offset(x(shape.inFadeEnd), bottomDeck + deckHeight / 2f),
    )
}

/**
 * The decks' gestures: a touch on a fade handle drags it; a sideways drag on a deck slides
 * that song under the frame. Anything else — a vertical swipe, a tap — is left for the card
 * to scroll or the scrim to close.
 */
private suspend fun PointerInputScope.mixDeckGestures(
    editing: () -> MixViewEditing?,
    onDeckDrag: (outgoing: Boolean, px: Float) -> Unit,
    onDeckRelease: (outgoing: Boolean) -> Unit,
    onShape: (MixItShape) -> Unit,
    onShapeRelease: (MixItShape) -> Unit,
    onEdgeDrag: (FrameEdge, px: Float) -> Unit,
    onEdgeRelease: (FrameEdge) -> Unit,
    /** Where a finger left each edge (outLeft, outRight, inLeft), so grips are grabbed where drawn. */
    gripOffsets: () -> Triple<Float, Float, Float>,
    onTouch: () -> Unit,
) {
    val reach = 28.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val e = editing() ?: return@awaitEachGesture
        onTouch()
        val deckHeight = DeckHeight.toPx()
        val topDeck = DeckTop.toPx()
        val bottomDeck = size.height - DeckBottomInset.toPx() - deckHeight
        val left = size.width * BoxStart
        val boxWidth = size.width * (BoxEnd - BoxStart)
        // The nearest grip or fade handle within reach, if any: the frame's edges always, the
        // fade handles only while Mix it is on, which is when they are drawn.
        val (outLeftAt, outRightAt, inLeftAt) = gripOffsets()
        val edges = frameGrips(size.width.toFloat(), topDeck, bottomDeck, deckHeight, outLeftAt, outRightAt, inLeftAt)
        val lead = e.view.leadIn
        val handles = if (!e.mixItOn) emptyList() else fadeHandles(e.shape, lead, left, boxWidth, topDeck, bottomDeck, deckHeight)
        val nearestEdge = edges.minByOrNull { (it.second - down.position).getDistance() }
            ?.takeIf { (it.second - down.position).getDistance() <= reach }
        val nearestHandle = handles.minByOrNull { (it.second - down.position).getDistance() }
            ?.takeIf { (it.second - down.position).getDistance() <= reach }
        val edgeWins = nearestEdge != null && (nearestHandle == null ||
            (nearestEdge.second - down.position).getDistance() <= (nearestHandle.second - down.position).getDistance())
        if (edgeWins && nearestEdge != null) {
            down.consume()
            var moved = false
            drag(down.id) { change ->
                change.consume()
                moved = true
                onEdgeDrag(nearestEdge.first, change.positionChange().x)
            }
            if (moved) onEdgeRelease(nearestEdge.first)
            return@awaitEachGesture
        }
        val handle = nearestHandle?.first
        if (handle != null) {
            down.consume()
            var working = e.shape
            var moved = false
            drag(down.id) { change ->
                change.consume()
                moved = true
                working = working.withHandle(handle, mixBlendAt(lead, (change.position.x - left) / boxWidth))
                onShape(working)
            }
            if (moved) onShapeRelease(working)
            return@awaitEachGesture
        }
        val outgoing = when (down.position.y) {
            in topDeck..(topDeck + deckHeight) -> true
            in bottomDeck..(bottomDeck + deckHeight) -> false
            else -> return@awaitEachGesture
        }
        var dragged = false
        val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
            change.consume()
            dragged = true
            onDeckDrag(outgoing, over)
        } ?: return@awaitEachGesture
        horizontalDrag(slop.id) { change ->
            onDeckDrag(outgoing, change.positionChange().x)
            change.consume()
        }
        if (dragged) onDeckRelease(outgoing)
    }
}

/**
 * One deck: the waveform across the whole width, its frame over the blend,
 * the beat grid inside the frame and the fader line along it.
 *
 * The outgoing frame is open on the left — the track was already playing — and
 * the incoming one on the right, where it plays on; the fader runs along the
 * frame's edge between full (the centre line) and silent (its floor).
 */
private fun DrawScope.drawDeck(
    view: MixTransitionView,
    outgoing: Boolean,
    top: Float,
    height: Float,
    colors: WaveColors,
    sweep: State<Float>,
    /** How far this deck has been dragged, in px, before its new plan lands. */
    shift: Float = 0f,
    /** The fade curve a finger is reshaping, drawn in place of the planned one. */
    faderOverride: FloatArray? = null,
    /** How far a finger has moved the frame's left and right edges, in px. */
    frameLeftShift: Float = 0f,
    frameRightShift: Float = 0f,
    palette: MixDeckPalette = MixDeckPalette.Dj,
) {
    val deck = if (outgoing) view.outgoing else view.incoming
    val boxLeft = size.width * BoxStart
    val boxRight = size.width * BoxEnd
    val boxWidth = boxRight - boxLeft
    val centre = top + height / 2f
    val floor = top + height
    val half = height / 2f * 0.86f
    val fader = faderOverride ?: if (outgoing) view.fadeOut else view.fadeIn

    // The editor's mix window as a lit band between its start and end, moving with a drag.
    palette.windowTint?.let { tint ->
        val from = boxLeft + frameLeftShift
        val to = boxRight + frameRightShift
        if (to > from) drawRect(tint, Offset(from, top), Size(to - from, height))
    }

    // The span of this track the popup shows: the blend plus its context either side.
    val (gridStart, gridEnd) = if (outgoing) view.outStart to view.outEnd else view.inStart to view.inEnd
    val gridContext = (gridEnd - gridStart) * ContextFraction
    val gridShownStart = gridStart - gridContext
    val gridPps = size.width / ((gridEnd - gridStart) + 2 * gridContext)
    if (palette.wholeGrid && deck.beatSeconds > 0.0 && gridPps > 0.0 && gridPps.isFinite()) {
        // The editor: this song's own beats and bars across the whole deck, moving with it.
        val from = gridShownStart - shift / gridPps
        val to = from + size.width / gridPps
        fun x(t: Double) = ((t - gridShownStart) * gridPps).toFloat() + shift
        clipRect(0f, top, size.width, floor) {
            val beatColor = palette.beatLine.copy(alpha = 0.22f)
            // Never over the silence before a song starts or after it ends.
            val songEnd = if (deck.durationMs > 0L) deck.durationMs / 1000.0 else Double.MAX_VALUE
            for (n in gridBeats(deck.firstBeat, deck.beatSeconds, maxOf(from, 0.0), minOf(to, songEnd))) {
                val at = x(deck.firstBeat + n * deck.beatSeconds)
                drawLine(beatColor, Offset(at, top), Offset(at, floor), 1.dp.toPx())
            }
            for (bar in deck.downbeats) {
                if (bar < from || bar > to || bar < 0f || bar > songEnd) continue
                drawLine(palette.beatLine.copy(alpha = 0.45f), Offset(x(bar.toDouble()), top), Offset(x(bar.toDouble()), floor), 1.5.dp.toPx())
            }
        }
    } else clipRect(boxLeft, top, boxRight, floor) {
        view.beatMarks.forEachIndexed { index, mark ->
            val x = boxLeft + boxWidth * mark
            drawLine(
                color = palette.beatLine.copy(alpha = if (index % 4 == 0) 0.14f else 0.06f),
                start = Offset(x, top),
                end = Offset(x, floor),
                strokeWidth = 1.dp.toPx(),
            )
        }
    }

    val bins = deck.low.size
    // The span of this track the popup shows: the blend plus its context either side.
    val (blendStart, blendEnd) = if (outgoing) view.outStart to view.outEnd else view.inStart to view.inEnd
    val context = (blendEnd - blendStart) * ContextFraction
    val shownStart = blendStart - context
    val pxPerSecond = (size.width / ((blendEnd - blendStart) + 2 * context)).toFloat()
    if (bins > 0 && deck.waveEnd > deck.waveStart) {
        val secondsPerBin = (deck.waveEnd - deck.waveStart) / bins
        val column = (secondsPerBin * pxPerSecond).toFloat()
        val swap = view.bassSwapAt
        for (bin in 0 until bins) {
            val x = ((deck.waveStart + bin * secondsPerBin - shownStart) * pxPerSecond).toFloat() + shift
            if (x + column < 0f || x > size.width) continue
            val mid = x + column / 2f
            val inBlend = mid in boxLeft..boxRight
            val blend = ((mid - boxLeft) / boxWidth).coerceIn(0f, 1f)
            val silent = if (outgoing) mid > boxRight else mid < boxLeft
            val alpha = when {
                silent -> SilentAlpha
                inBlend -> 0.55f + 0.45f * sample(fader, blend)
                else -> 1f
            } * (if (inBlend) 1f else palette.outsideAlpha)
            // The low end belongs to one deck at a time across a bass swap.
            val lowsOn = when {
                swap < 0f || !inBlend -> true
                outgoing -> blend < swap
                else -> blend >= swap
            }
            val width = column + 0.6f
            if (lowsOn) bar(x, width, centre, deck.low[bin] * half, colors.low.copy(alpha = alpha))
            bar(x, width, centre, deck.mid[bin] * half, colors.mid.copy(alpha = alpha))
            bar(x, width, centre, deck.high[bin] * half, colors.high.copy(alpha = alpha))
        }
    } else if (deck.analysing || deck.decoding) {
        // Still being analysed or decoded: a skeleton of a waveform where this one will be.
        drawWaveSkeleton(centre, half, sweep.value)
    } else {
        // Nothing coming — the decode failed: a flat line where the waveform would be.
        drawLine(
            color = colors.mid.copy(alpha = 0.35f),
            start = Offset(0f, centre),
            end = Offset(size.width, centre),
            strokeWidth = 1.dp.toPx(),
        )
    }

    // The frame: top edge, and the side where this track starts or ends.
    val frame = Stroke(width = 2.5.dp.toPx(), join = StrokeJoin.Round)
    val frameLeft = boxLeft + frameLeftShift
    val frameRight = boxRight + frameRightShift
    val edge = Path().apply {
        if (outgoing) {
            moveTo(frameLeft, top)
            lineTo(frameRight, top)
            lineTo(frameRight, floor)
            // A start being dragged shows its own edge too.
            if (frameLeftShift != 0f) {
                moveTo(frameLeft, top)
                lineTo(frameLeft, floor)
            }
        } else {
            moveTo(frameLeft, floor)
            lineTo(frameLeft, top)
            lineTo(frameRight, top)
        }
    }
    drawPath(edge, palette.frame, style = frame)
    // The editor's start and end as full-height lines: where the mix begins on each song, and
    // where it ends on the song leaving.
    if (palette.edgeLines) {
        val line = 3.dp.toPx()
        drawLine(palette.frame, Offset(frameLeft, top), Offset(frameLeft, floor), line)
        if (outgoing) drawLine(palette.frame, Offset(frameRight, top), Offset(frameRight, floor), line)
    }

    // The fader, along the frame.
    if (fader.isNotEmpty()) {
        val line = Path()
        fader.forEachIndexed { index, level ->
            val x = boxLeft + boxWidth * index / (fader.size - 1).coerceAtLeast(1)
            val y = floor - (floor - centre) * level
            if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        palette.faderOutline?.let { outline ->
            drawPath(line, outline, style = Stroke(width = frame.width + 3.dp.toPx(), join = StrokeJoin.Round))
        }
        drawPath(line, palette.fader, style = frame)
    }
}

/**
 * A deck's waveform colours taken from its cover: the most vivid colour on the
 * outside (the lows), the colour furthest from it in hue in the middle, and a
 * pale tint of the first at the core. Each is lifted so it reads on the dark
 * card whatever the sleeve; a black-and-white sleeve gets greys.
 *
 * The reference palette holds until the cover's own colours are actually
 * known, then crossfades into them — never through a stand-in palette, which
 * is what made them look like they snapped in a few seconds late. Kept per
 * cover for the process, so reopening the popup on the same blend is instant.
 */
@Composable
private fun rememberWaveColors(artworkUrl: String?): WaveColors {
    val context = LocalPlatformContext.current
    var target by remember(artworkUrl) {
        mutableStateOf(artworkUrl?.let { WaveColorCache[it] } ?: DefaultWaveColors)
    }
    LaunchedEffect(artworkUrl) {
        val url = artworkUrl ?: return@LaunchedEffect
        if (WaveColorCache[url] != null) return@LaunchedEffect
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(128)
            .forPixelAccess()
            .build()
        val bitmap = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)
            ?.image?.toImageBitmap() ?: return@LaunchedEffect
        val colors = withContext(Dispatchers.Default) { waveColorsOf(artworkMeshColors(bitmap)) }
        WaveColorCache[url] = colors
        target = colors
    }
    val fade = tween<Color>(WAVE_COLOR_FADE_MS, easing = FastOutSlowInEasing)
    val low by animateColorAsState(target.low, fade, label = "waveLow")
    val mid by animateColorAsState(target.mid, fade, label = "waveMid")
    val high by animateColorAsState(target.high, fade, label = "waveHigh")
    return WaveColors(low, mid, high)
}

/** Cover colours already worked out, by artwork URL. Two covers a blend; a handful a session. */
private val WaveColorCache = java.util.concurrent.ConcurrentHashMap<String, WaveColors>()

/** How long a deck's waveform takes to crossfade into its cover's colours. */
private const val WAVE_COLOR_FADE_MS = 900

private fun waveColorsOf(colors: List<Color>): WaveColors {
    val hsv = colors.map { hsvOf(it) }
    if (hsv.isEmpty()) return DefaultWaveColors
    val vivid = hsv.maxBy { it[1] * (0.4f + it[2]) }
    // A sleeve with no real colour in it: draw it in greys rather than tint them.
    if (vivid[1] < GREY_SATURATION) {
        return WaveColors(Color(0xFF7D7D86), Color(0xFFB9B9C2), Color(0xFFF2F2F5))
    }
    val contrast = hsv
        .filter { it !== vivid && it[1] >= GREY_SATURATION }
        .maxByOrNull { hueDistance(it[0], vivid[0]) * it[1] }
        ?.takeIf { hueDistance(it[0], vivid[0]) >= MIN_HUE_GAP }
        ?.get(0)
        // Nothing far enough round the wheel: a neighbour of the main hue, so the layers still part.
        ?: ((vivid[0] + 40f) % 360f)
    return WaveColors(
        low = Color.hsv(vivid[0], vivid[1].coerceIn(0.55f, 0.9f), 0.88f),
        mid = Color.hsv(contrast, 0.62f, 0.95f),
        high = Color.hsv(vivid[0], 0.16f, 1f),
    )
}

/** Below this saturation a colour reads as grey. */
private const val GREY_SATURATION = 0.14f

/** The least hue gap, in degrees, that keeps the mids apart from the lows. */
private const val MIN_HUE_GAP = 35f

private fun hueDistance(a: Float, b: Float): Float {
    val d = kotlin.math.abs(a - b) % 360f
    return if (d > 180f) 360f - d else d
}

/** [color] as hue (degrees), saturation and value. */
private fun hsvOf(color: Color): FloatArray {
    val r = color.red
    val g = color.green
    val b = color.blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    val hue = when {
        delta == 0f -> 0f
        max == r -> 60f * (((g - b) / delta) % 6f)
        max == g -> 60f * ((b - r) / delta + 2f)
        else -> 60f * ((r - g) / delta + 4f)
    }.let { if (it < 0f) it + 360f else it }
    return floatArrayOf(hue, if (max == 0f) 0f else delta / max, max)
}

/**
 * Grey mirrored columns across the deck, of a made-up but steady shape, with
 * the skeletons' highlight sweeping through them — reads as "a waveform is
 * coming" where a flat line read as silence.
 */
private fun DrawScope.drawWaveSkeleton(centre: Float, half: Float, sweep: Float) {
    val brush = skeletonBrush(size.width, sweep)
    val column = 2.dp.toPx()
    val step = 4.dp.toPx()
    val corner = CornerRadius(column / 2f)
    var index = 0
    var x = 0f
    while (x < size.width) {
        val shape = 0.22f + 0.5f * abs(sin(index * 0.37f) * cos(index * 0.113f))
        val extent = half * shape
        drawRoundRect(brush, topLeft = Offset(x, centre - extent), size = Size(column, extent * 2f), cornerRadius = corner)
        x += step
        index++
    }
}

/** One mirrored column of a waveform layer. */
private fun DrawScope.bar(x: Float, width: Float, centre: Float, extent: Float, color: Color) {
    if (extent <= 0.3f) return
    drawRect(color, topLeft = Offset(x, centre - extent), size = Size(width, extent * 2f))
}

/** [curve] read at [at] 0..1, linearly between its samples. */
private fun sample(curve: FloatArray, at: Float): Float {
    if (curve.isEmpty()) return 1f
    val position = at * (curve.size - 1)
    val index = position.toInt().coerceIn(0, curve.size - 1)
    val next = (index + 1).coerceAtMost(curve.size - 1)
    return curve[index] + (curve[next] - curve[index]) * (position - index)
}

private fun formatDeckDuration(ms: Long): String {
    if (ms <= 0L) return ""
    val seconds = ms / 1000
    return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
}

private class Camelot(val code: String, val color: Color)

/** Pitch classes as the analyzer spells them, sharps and flats both. */
private val PitchClasses = mapOf(
    "C" to 0, "C♯" to 1, "D♭" to 1, "D" to 2, "D♯" to 3, "E♭" to 3, "E" to 4, "F" to 5,
    "F♯" to 6, "G♭" to 6, "G" to 7, "G♯" to 8, "A♭" to 8, "A" to 9, "A♯" to 10, "B♭" to 10, "B" to 11,
)

/** Camelot wheel numbers by pitch class: major keys are the B ring, minor keys the A ring. */
private val MajorCamelot = intArrayOf(8, 3, 10, 5, 12, 7, 2, 9, 4, 11, 6, 1)
private val MinorCamelot = intArrayOf(5, 12, 7, 2, 9, 4, 11, 6, 1, 8, 3, 10)

/** The wheel's hue for each number, 1 through 12. */
private val CamelotHues = floatArrayOf(165f, 135f, 100f, 55f, 30f, 10f, 345f, 310f, 280f, 245f, 215f, 190f)

/** "F minor" → 4A, tinted the way DJ software colours its key wheel; null for a key it cannot read. */
private fun camelotOf(key: String): Camelot? {
    val parts = key.trim().replace('#', '♯').replace('b', '♭').split(' ')
    if (parts.size != 2) return null
    val pitch = PitchClasses[parts[0].replaceFirstChar { it.uppercase() }] ?: return null
    val minor = when (parts[1].lowercase(Locale.ROOT)) {
        "minor" -> true
        "major" -> false
        else -> return null
    }
    val number = if (minor) MinorCamelot[pitch] else MajorCamelot[pitch]
    val hue = CamelotHues[number - 1]
    val color = if (minor) Color.hsv(hue, 0.32f, 0.93f) else Color.hsv(hue, 0.62f, 0.9f)
    return Camelot("$number${if (minor) "A" else "B"}", color)
}

/**
 * Whether the mix popup has been asked for. Set by tapping the "Mixing" label
 * under the scrubber, or "Automix overview" in the player's menu, and cleared
 * on dismiss. One player per process, so one flag.
 */
object MixViewRequest {
    var open by mutableStateOf(false)
}

/** How long the popup waits on a first plan before saying there is nothing to show. */
private const val PREVIEW_WAIT_MS = 2_500L

/**
 * Shows [MixViewPopup] while [MixViewRequest] asks for it: the blend in flight
 * if there is one, otherwise the next transition as planned. Stays up past the
 * end of a blend, on its last frame, until dismissed — a blend can be over in
 * a few seconds, and the popup closing on its own under a reader is worse.
 *
 * Opened by hand between blends, it asks the host for the plan and shows a
 * skeleton until the first one lands; a track still being analysed keeps its
 * skeleton in the plan, so what is missing reads as work in progress.
 *
 * Collects everything itself, so a blend's waveforms arriving recompose this
 * and not the player it is mounted in.
 */
@Composable
internal fun MixViewOverlay(hazeState: HazeState) {
    val blend by PlayerSettings.smartMixView.collectAsStateWithLifecycle()
    val preview by PlayerSettings.smartMixPreview.collectAsStateWithLifecycle()
    var held by remember { mutableStateOf<MixTransitionView?>(null) }
    // Whether [held] is a blend's: once one has been on screen its last frame
    // stays, rather than the popup jumping to the plan for the pair after it.
    var heldBlend by remember { mutableStateOf(false) }
    val open = MixViewRequest.open
    val currentBlend = blend
    val currentPreview = preview
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        PlayerSettings.setMixViewOpen(open)
        // A preview started here stops when the view closes.
        if (wasOpen && !open) PlayerPlatform.host.mixIt?.stopPreview()
        wasOpen = open
    }
    DisposableEffect(Unit) {
        onDispose {
            PlayerSettings.setMixViewOpen(false)
            // A preview started here does not outlive the view.
            if (MixViewRequest.open) PlayerPlatform.host.mixIt?.stopPreview()
        }
    }
    LaunchedEffect(currentBlend, currentPreview, open) {
        when {
            currentBlend != null -> {
                held = currentBlend
                heldBlend = true
            }
            !open -> {
                // Kept through the close animation, then let go.
                delay(240)
                held = null
                heldBlend = false
            }
            heldBlend -> Unit
            currentPreview != null -> held = currentPreview
        }
    }
    // Nothing to show after all: no next track, a party, a video — anything
    // that plans no transition. Said, rather than a skeleton left up forever.
    val unavailable = stringResource(Res.string.automix_overview_unavailable)
    LaunchedEffect(open, held == null) {
        if (!open || held != null) return@LaunchedEffect
        delay(PREVIEW_WAIT_MS)
        if (MixViewRequest.open && held == null) {
            MixViewRequest.open = false
            PlayerPlatform.host.showMessage(unavailable)
        }
    }
    PlayerBackHandler(enabled = open) { MixViewRequest.open = false }
    if (!open && held == null) return
    MixViewPopup(
        view = held,
        visible = open,
        live = currentBlend != null,
        hazeState = hazeState,
        onDismiss = { MixViewRequest.open = false },
    )
}
