/*
 * Stage layout and inline diffuse lyrics concept inspired by Mornye by zarzet
 * (https://github.com/mornyeapp/Mornye, LGPL-3.0-only).
 * Implemented independently in Jetpack Compose / Compose Multiplatform for Shift.
 * Licensed under the GNU General Public License v3.0 (see LICENSE and NOTICE).
 */
package app.shift.player.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.data.NerdStats
import app.shift.player.data.lyrics.LyricLine
import app.shift.player.data.model.Song
import app.shift.player.playback.BACK_RESTARTS_AFTER_MS
import app.shift.player.sharedui.resources.Res
import app.shift.player.sharedui.resources.audio_output
import app.shift.player.sharedui.resources.close
import app.shift.player.sharedui.resources.close_lyrics
import app.shift.player.sharedui.resources.more
import app.shift.player.sharedui.resources.open_lyrics
import app.shift.player.sharedui.resources.pause
import app.shift.player.sharedui.resources.play
import app.shift.player.sharedui.resources.queue
import app.shift.player.sharedui.resources.repeat_all
import app.shift.player.sharedui.resources.repeat_off
import app.shift.player.sharedui.resources.repeat_one
import app.shift.player.sharedui.resources.shuffle_off
import app.shift.player.sharedui.resources.shuffle_on
import app.shift.player.ui.components.ExplicitSongTitle
import app.shift.player.ui.components.menuAnchor
import app.shift.player.ui.haptics.Haptic
import app.shift.player.ui.haptics.rememberHaptics
import app.shift.player.ui.icons.ShiftIcons
import app.shift.player.ui.theme.isPerceptuallyNeutral
import app.shift.player.ui.theme.HideNavigationBar
import app.shift.player.ui.theme.stableStatusBarInsets
import coil3.compose.AsyncImage
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Extra state supplied only when [NowPlayingLayout.STAGE] is active. */
@Immutable
internal class StageNowPlayingData(
    val shuffleEnabled: Boolean,
    val repeatMode: Int,
    val onToggleShuffle: () -> Unit,
    val onCycleRepeat: () -> Unit,
    val onOpenOutput: () -> Unit,
    val onOpenFullLyrics: () -> Unit,
    val onSeekMs: (Long) -> Unit,
    val volumeLevel: () -> Float,
    val onVolumeChange: (Float) -> Unit,
    val onVolumeChangeFinished: () -> Unit,
    val showVolumeBar: Boolean,
    val lyricsLines: List<LyricLine>,
    val lyricsSubLines: List<LyricLine>?,
    val lyricsPlayhead: LyricPlayhead?,
    val lyricsAdvancing: Boolean,
    val lyricsUnavailable: Boolean,
    val lyricsLoadingText: String,
    val showingTranslation: Boolean,
    val translationLoading: Boolean,
    val onToggleTranslation: (() -> Unit)?,
    val diffuseBackdrop: @Composable () -> Unit = {},
    /** Off in the layout preview: there is one moving picture, and it is the player's. */
    val fluidBackdrop: Boolean = true,
)

/** Palette derived strictly from the active artwork color, keeping neutral covers true gray. */
@Immutable
internal data class StagePalette(
    val base: Color,
    val accentPill: Color,
    val onAccentPill: Color,
    val tonalButton: Color,
    val onTonalButton: Color,
    val subtlePill: Color,
    val subtleText: Color,
    val activeTrack: Color,
    val inactiveTrack: Color,
    val dimText: Color,
)

internal fun stagePaletteFrom(raw: Color, solidPills: Boolean): StagePalette {
    val usable = raw.takeUnless { it == Color.Unspecified || it == Color.Transparent } ?: Color(0xFF9A9AA2)
    if (isPerceptuallyNeutral(usable)) {
        val neutralBase = Color(0xFF121214)
        val neutralAccent = Color(0xFFE6E6EA)
        return StagePalette(
            base = neutralBase,
            accentPill = neutralAccent,
            onAccentPill = Color(0xFF18181B),
            tonalButton = Color(0xFF2B2B30).copy(alpha = if (solidPills) 1f else 0.78f),
            onTonalButton = Color.White.copy(alpha = 0.94f),
            subtlePill = if (solidPills) Color(0xFF26262A) else Color.White.copy(alpha = 0.12f),
            subtleText = Color.White.copy(alpha = 0.88f),
            activeTrack = neutralAccent,
            inactiveTrack = Color.White.copy(alpha = 0.22f),
            dimText = Color.White.copy(alpha = 0.70f),
        )
    }
    val deep = lerp(Color(0xFF0A0A0D), usable, 0.16f)
    val accent = lerp(usable, Color.White, 0.66f)
    val onAccent = if (accent.luminance() > 0.45f) Color(0xFF141418) else Color.White
    val tonal = lerp(deep, usable, 0.34f).copy(alpha = if (solidPills) 1f else 0.72f)
    val subtle = if (solidPills) lerp(deep, Color.White, 0.14f) else Color.White.copy(alpha = 0.12f)
    return StagePalette(
        base = deep,
        accentPill = accent,
        onAccentPill = onAccent,
        tonalButton = tonal,
        onTonalButton = Color.White.copy(alpha = 0.94f),
        subtlePill = subtle,
        subtleText = Color.White.copy(alpha = 0.88f),
        activeTrack = accent,
        inactiveTrack = Color.White.copy(alpha = 0.22f),
        dimText = Color.White.copy(alpha = 0.70f),
    )
}

/**
 * Formats measured decoder telemetry for the Stage pill badge (e.g. "FLAC · 24-bit · 96 kHz").
 * Returns blank when no measurement exists so the pill stays hidden instead of guessing.
 */
internal fun formatStageQualityLabel(snapshot: NerdStats.Snapshot?): String {
    snapshot ?: return ""
    val parts = ArrayList<String>(3)
    val primary = when {
        snapshot.isDolbyAtmos -> "Dolby Atmos"
        !snapshot.container.isNullOrBlank() -> snapshot.container!!.uppercase()
        else -> NerdStats.codecLabel(snapshot.mimeType)
    }
    if (!primary.isNullOrBlank()) parts.add(primary)
    if (snapshot.isLossless) {
        snapshot.bitDepth?.takeIf { it > 0 }?.let { parts.add("$it-bit") }
        snapshot.sampleRateHz?.takeIf { it > 0 }?.let { hz ->
            parts.add(NerdStats.megahertzLabel(hz) ?: formatKhz(hz))
        }
    } else {
        snapshot.sampleRateHz?.takeIf { it > 0 }?.let { hz ->
            parts.add(NerdStats.megahertzLabel(hz) ?: formatKhz(hz))
        }
    }
    return parts.joinToString(" \u00B7 ")
}

private fun formatKhz(hz: Int): String {
    val tenths = (hz / 100.0).roundToInt()
    return if (tenths % 10 == 0) "${tenths / 10} kHz" else "${tenths / 10}.${tenths % 10} kHz"
}

@Composable
private fun animateStagePalette(target: StagePalette, reduceAnimation: Boolean): StagePalette {
    val spec = remember(reduceAnimation) {
        if (reduceAnimation) snap<Color>() else tween<Color>(durationMillis = 520, easing = FastOutSlowInEasing)
    }
    val base by animateColorAsState(target.base, spec, label = "stageBase")
    val accentPill by animateColorAsState(target.accentPill, spec, label = "stageAccentPill")
    val onAccentPill by animateColorAsState(target.onAccentPill, spec, label = "stageOnAccentPill")
    val tonalButton by animateColorAsState(target.tonalButton, spec, label = "stageTonalButton")
    val onTonalButton by animateColorAsState(target.onTonalButton, spec, label = "stageOnTonalButton")
    val subtlePill by animateColorAsState(target.subtlePill, spec, label = "stageSubtlePill")
    val subtleText by animateColorAsState(target.subtleText, spec, label = "stageSubtleText")
    val activeTrack by animateColorAsState(target.activeTrack, spec, label = "stageActiveTrack")
    val inactiveTrack by animateColorAsState(target.inactiveTrack, spec, label = "stageInactiveTrack")
    val dimText by animateColorAsState(target.dimText, spec, label = "stageDimText")
    return StagePalette(
        base = base,
        accentPill = accentPill,
        onAccentPill = onAccentPill,
        tonalButton = tonalButton,
        onTonalButton = onTonalButton,
        subtlePill = subtlePill,
        subtleText = subtleText,
        activeTrack = activeTrack,
        inactiveTrack = inactiveTrack,
        dimText = dimText,
    )
}

/** Coordinates transport-button skips with [StageSwipeableArtwork]'s slide animation. */
private class StageArtworkAnimator {
    private var animateNext: (() -> Unit)? = null
    private var animatePrevious: (() -> Unit)? = null

    fun bind(onNext: () -> Unit, onPrevious: () -> Unit) {
        animateNext = onNext
        animatePrevious = onPrevious
    }

    fun unbind() {
        animateNext = null
        animatePrevious = null
    }

    fun triggerNext(fallback: () -> Unit) {
        val handler = animateNext
        if (handler != null) handler() else fallback()
    }

    fun triggerPrevious(fallback: () -> Unit) {
        val handler = animatePrevious
        if (handler != null) handler() else fallback()
    }
}

private const val REPEAT_MODE_OFF = 0
private const val REPEAT_MODE_ALL = 2
private const val WIDE_LANDSCAPE_MIN_WIDTH_DP = 560
private const val COMPACT_LANDSCAPE_HEIGHT_DP = 440
private const val SCROLL_FALLBACK_HEIGHT_DP = 360
private const val COMPACT_PORTRAIT_WIDTH_DP = 360
private const val TABLET_MAX_WIDTH_DP = 1100
private const val SWIPE_COMMIT_FRACTION = 0.26f
private const val WAVE_CYCLES_PER_SEC = 0.72f

/**
 * Full-bleed Now Playing skin adopting Shift's live motion scheme, pull-down
 * mini-bar dock handoff, diffuse blurred artwork backdrop, wavy progress bar,
 * horizontal swipe-to-skip, morphing play/pause glyph, and inline synced lyrics.
 */
@Composable
internal fun StageNowPlaying(
    args: AlternateNowPlayingArgs,
    data: StageNowPlayingData,
) = PlayerPlatform.host.StageMotionWrap {
    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val showTotalDuration by PlayerSettings.showTotalDuration.collectAsStateWithLifecycle()
    val amoledPlayer by PlayerSettings.playerAmoledBlack.collectAsStateWithLifecycle()
    val stageDiffuse by PlayerSettings.stageDiffuseBackground.collectAsStateWithLifecycle()
    val showStageAudioInfo by remember {
        PlayerSettings.showAudioInfoFor(app.shift.player.data.settings.NowPlayingLayout.STAGE)
    }.collectAsStateWithLifecycle()
    val nerdStats by NerdStats.current.collectAsStateWithLifecycle()
    val targetPalette = remember(args.artworkBackdrop, reduceDynamicBlur, amoledPlayer) {
        val base = stagePaletteFrom(args.artworkBackdrop, solidPills = reduceDynamicBlur)
        if (amoledPlayer) base.copy(base = Color.Black) else base
    }
    val palette = animateStagePalette(targetPalette, reduceAnimation = args.reduceAnimation)
    val artworkAnimator = remember { StageArtworkAnimator() }
    val playPauseMotion = rememberPlayerPlayPauseMotion(
        isPlaying = args.isPlaying,
        active = !args.preview && !args.isLoading && args.pane == PlayerPane.Main,
        reduceMotion = args.reduceAnimation,
    )
    var inlineLyricsOpen by remember(args.song.videoId) { mutableStateOf(false) }
    val safeInsets = WindowInsets.safeDrawing.union(stableStatusBarInsets())
    PlayerBackHandler(enabled = inlineLyricsOpen && args.pane == PlayerPane.Main) {
        inlineLyricsOpen = false
    }
    // Inline lyrics are Stage's own, so the player's rule (landscape, or its
    // full lyrics) does not see them; ask for the same room here.
    HideNavigationBar(!args.preview && inlineLyricsOpen && args.pane == PlayerPane.Main)

    // Dock coordination so pulling down smoothly morphs Stage back into the mini player bar.
    val dock = args.dock
    var dockRoot by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var dockRestOrigin by remember { mutableStateOf<Offset?>(null) }
    var artworkSource by remember(args.pane, inlineLyricsOpen) { mutableStateOf<LayoutCoordinates?>(null) }
    val reportArtwork: (LayoutCoordinates) -> Unit = { coords ->
        if (dock != null && coords.isAttached && coords.size.width > 0 && coords.size.height > 0) {
            artworkSource = coords
        }
    }
    val isFullLyrics = args.pane == PlayerPane.Lyrics
    if (dock != null) {
        val ready = dockRestOrigin != null && artworkSource?.isAttached == true &&
            (isFullLyrics || (!inlineLyricsOpen && args.pane == PlayerPane.Main))
        SideEffect { if (dock.attached != ready) dock.attached = ready }
    }
    fun liveCoverAlpha(): Float {
        if (dock == null || !dock.hasMiniArt() || artworkSource?.isAttached != true) return 1f
        return if (dock.openFraction() >= 0.999f) 1f else 0f
    }

    // Respect full-screen queue pane when opened from Shift controls.
    if (args.pane == PlayerPane.Queue) {
        Box(Modifier.fillMaxSize().background(palette.base)) {
            args.queuePane(true)
        }
        return@StageMotionWrap
    }

    val openQueue: () -> Unit = { PlayerPlatform.host.openPlayerQueue() }
    val dismiss: () -> Unit = { PlayerPlatform.host.dismissPlayer() }
    val fallbackQualityLabel = remember(nerdStats) { formatStageQualityLabel(nerdStats) }
    val qualityLabel = if (showStageAudioInfo) {
        nerdStats?.describe() ?: fallbackQualityLabel
    } else {
        ""
    }
    val prevArtUrl = rememberRemoteArtworkUrl(args.previousSong)
    val nextArtUrl = rememberRemoteArtworkUrl(args.nextSong)

    BoxWithConstraints(
        modifier = args.modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                val offset = dock?.offset()?.toInt()?.toFloat() ?: return@onGloballyPositioned
                val origin = coordinates.localToScreen(Offset.Zero)
                if (origin.isSpecified) {
                    dockRoot = coordinates
                    dockRestOrigin = origin - Offset(0f, offset)
                }
            }
            .openLayoutOnHold(args.onOpenPicker),
    ) {
        val isWideLandscape = this@BoxWithConstraints.maxWidth > this@BoxWithConstraints.maxHeight &&
            this@BoxWithConstraints.maxWidth >= WIDE_LANDSCAPE_MIN_WIDTH_DP.dp
        // Background fades cleanly with the pull-down dock fraction.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val fraction = dock?.openFraction() ?: 1f
                    alpha = ((fraction - 0.14f) / 0.86f).coerceIn(0f, 1f)
                }
                .background(palette.base),
        ) {
            val isCompactPortrait = !isWideLandscape && this@BoxWithConstraints.maxWidth < COMPACT_PORTRAIT_WIDTH_DP.dp
            val isCompactLandscape = isWideLandscape && this@BoxWithConstraints.maxHeight < COMPACT_LANDSCAPE_HEIGHT_DP.dp
            val needsVerticalScroll = this@BoxWithConstraints.maxHeight < SCROLL_FALLBACK_HEIGHT_DP.dp
            val gutter = when {
                isWideLandscape -> 20.dp
                isCompactPortrait -> 16.dp
                else -> 24.dp
            }
            val frameWidth = if (this@BoxWithConstraints.maxWidth > TABLET_MAX_WIDTH_DP.dp) {
                TABLET_MAX_WIDTH_DP.dp
            } else {
                this@BoxWithConstraints.maxWidth
            }

            val motion = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = isFullLyrics,
                transitionSpec = {
                    if (args.reduceAnimation) {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    } else if (targetState) {
                        (fadeIn(motion.defaultEffectsSpec()) +
                            slideInVertically(motion.defaultSpatialSpec()) { it / 14 } +
                            scaleIn(motion.defaultSpatialSpec(), initialScale = 0.96f)) togetherWith
                            (fadeOut(motion.fastEffectsSpec()) +
                                scaleOut(motion.fastSpatialSpec(), targetScale = 0.97f))
                    } else {
                        (fadeIn(motion.defaultEffectsSpec()) +
                            scaleIn(motion.defaultSpatialSpec(), initialScale = 0.97f)) togetherWith
                            (fadeOut(motion.fastEffectsSpec()) +
                                slideOutVertically(motion.fastSpatialSpec()) { it / 16 })
                    }
                },
                label = "stagePaneTransition",
                modifier = Modifier.fillMaxSize(),
            ) { showingFullLyrics ->
                if (showingFullLyrics) {
                    StageFullLyricsPane(
                        args = args,
                        data = data,
                        palette = palette,
                        safeInsets = safeInsets,
                        gutter = gutter,
                        compactLandscape = isCompactLandscape,
                        frameWidth = frameWidth,
                        reduceDynamicBlur = reduceDynamicBlur,
                        alwaysDiffuse = stageDiffuse,
                        amoled = amoledPlayer,
                        liveCoverAlpha = ::liveCoverAlpha,
                        onReportArtwork = reportArtwork,
                    )
                } else if (isWideLandscape) {
                    StageLandscapeLayout(
                        args = args,
                        data = data,
                        palette = palette,
                        safeInsets = safeInsets,
                        gutter = gutter,
                        compact = isCompactLandscape,
                        frameWidth = frameWidth,
                        inlineLyricsOpen = inlineLyricsOpen,
                        onToggleInlineLyrics = { inlineLyricsOpen = !inlineLyricsOpen },
                        qualityLabel = qualityLabel,
                        showTotalDuration = showTotalDuration,
                        reduceDynamicBlur = reduceDynamicBlur,
                        alwaysDiffuse = stageDiffuse,
                        amoled = amoledPlayer,
                        prevArtUrl = prevArtUrl,
                        nextArtUrl = nextArtUrl,
                        playPauseMotion = playPauseMotion,
                        artworkAnimator = artworkAnimator,
                        liveCoverAlpha = ::liveCoverAlpha,
                        onReportArtwork = reportArtwork,
                        onDismiss = dismiss,
                        onOpenQueue = openQueue,
                    )
                } else {
                    StagePortraitLayout(
                        args = args,
                        data = data,
                        palette = palette,
                        safeInsets = safeInsets,
                        gutter = gutter,
                        compact = isCompactPortrait,
                        scrollable = needsVerticalScroll,
                        inlineLyricsOpen = inlineLyricsOpen,
                        onToggleInlineLyrics = { inlineLyricsOpen = !inlineLyricsOpen },
                        qualityLabel = qualityLabel,
                        showTotalDuration = showTotalDuration,
                        reduceDynamicBlur = reduceDynamicBlur,
                        alwaysDiffuse = stageDiffuse,
                        amoled = amoledPlayer,
                        prevArtUrl = prevArtUrl,
                        nextArtUrl = nextArtUrl,
                        playPauseMotion = playPauseMotion,
                        artworkAnimator = artworkAnimator,
                        liveCoverAlpha = ::liveCoverAlpha,
                        onReportArtwork = reportArtwork,
                        onDismiss = dismiss,
                        onOpenQueue = openQueue,
                    )
                }
            }
        }

        // Flying cover layer that morphs smoothly into the mini player bar during pull-down.
        if (dock != null && (isFullLyrics || !inlineLyricsOpen)) {
            StageDockFlyingCover(
                dock = dock,
                dockRoot = dockRoot,
                dockRestOrigin = dockRestOrigin,
                artworkSource = artworkSource,
                artwork = args.artwork,
                songId = args.song.videoId,
                isFullLyrics = isFullLyrics,
                isLandscape = isWideLandscape,
                baseColor = palette.base,
                endCorner = if (isFullLyrics) 7.dp else 0.dp,
                liveCoverAlpha = ::liveCoverAlpha,
            )
        }
    }
}

@Composable
private fun StageDockFlyingCover(
    dock: PlayerDock,
    dockRoot: LayoutCoordinates?,
    dockRestOrigin: Offset?,
    artworkSource: LayoutCoordinates?,
    artwork: Any?,
    songId: String,
    isFullLyrics: Boolean,
    isLandscape: Boolean,
    baseColor: Color,
    endCorner: Dp,
    liveCoverAlpha: () -> Float,
) {
    val coverModifier = Modifier
        .clearAndSetSemantics {}
        .layout { measurable, constraints ->
            val root = dockRoot
            val source = artworkSource
            val atRest = dockRestOrigin
            val offset = dock.offset()?.toInt()?.toFloat()
            val fraction = dock.openFraction()
            val frame = if (root != null && source != null && root.isAttached && source.isAttached &&
                atRest != null && offset != null && fraction < 1f
            ) {
                val sourceInRoot = root.localPositionOf(source, Offset.Zero)
                val origin = atRest + sourceInRoot
                val size = Size(source.size.width.toFloat(), source.size.height.toFloat())
                val expanded = Rect(origin, size)
                if (isFullLyrics) {
                    dock.artworkInFlight(expanded)
                } else {
                    // Track the pull-down gesture 1:1 instead of cubic ease-out so the
                    // full-bleed cover shrinks immediately into a floating card instead of
                    // staying pinned across the screen over the underlying library view.
                    dock.miniArtOnScreen()?.let { mini ->
                        androidx.compose.ui.geometry.lerp(mini, expanded.translate(0f, offset), fraction)
                    }
                }
            } else {
                null
            }
            if (frame == null || atRest == null || offset == null) {
                val invisible = measurable.measure(Constraints.fixed(0, 0))
                layout(0, 0) { invisible.place(0, 0) }
            } else {
                val at = frame.topLeft - atRest - Offset(0f, offset)
                val work = measurable.measure(
                    Constraints.fixed(
                        frame.width.roundToInt().coerceAtLeast(1),
                        frame.height.roundToInt().coerceAtLeast(1),
                    ),
                )
                layout(constraints.maxWidth, constraints.maxHeight) {
                    work.place(at.x.roundToInt(), at.y.roundToInt())
                }
            }
        }
        .graphicsLayer {
            val fraction = dock.openFraction()
            val roundRamp = ((1f - fraction) / 0.14f).coerceIn(0f, 1f)
            val midFlightRound = if (isFullLyrics) 0.dp else (sin(fraction * PI).toFloat().coerceAtLeast(0f) * 20f * roundRamp).dp
            shape = RoundedCornerShape(androidx.compose.ui.unit.lerp(dock.miniArtCorner(), endCorner, fraction) + midFlightRound)
            clip = true
            alpha = if (fraction < 0.999f) 1f else 0f
        }

    if (isFullLyrics) {
        LayoutArtwork(
            artwork = artwork,
            modifier = coverModifier,
            placeholder = dock.miniPainterFor(songId),
            trackId = songId,
        )
    } else {
        // Match StageSwipeableArtwork's TopCenter crop, top scrim, and alpha-mask
        // edge fade with zero per-frame recomposition or Brush allocations using
        // DstOut (transparent at top stays 100% opaque at every mask strength).
        val fadeOutMask = remember(isLandscape) {
            if (isLandscape) {
                Brush.horizontalGradient(
                    0.0f to Color.Transparent,
                    0.50f to Color.Transparent,
                    0.68f to Color.Black.copy(alpha = 0.24f),
                    0.82f to Color.Black.copy(alpha = 0.64f),
                    0.92f to Color.Black.copy(alpha = 0.90f),
                    0.97f to Color.Black,
                    1.0f to Color.Black,
                )
            } else {
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.44f to Color.Transparent,
                    0.62f to Color.Black.copy(alpha = 0.22f),
                    0.78f to Color.Black.copy(alpha = 0.60f),
                    0.90f to Color.Black.copy(alpha = 0.88f),
                    0.97f to Color.Black,
                    1.0f to Color.Black,
                )
            }
        }
        Box(
            coverModifier
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val maskStrength = ((dock.openFraction() - 0.50f) / 0.50f).coerceIn(0f, 1f)
                    if (maskStrength > 0.001f) {
                        drawRect(brush = fadeOutMask, alpha = maskStrength, blendMode = BlendMode.DstOut)
                    }
                },
        ) {
            AsyncImage(
                model = artwork,
                contentDescription = null,
                placeholder = dock.miniPainterFor(songId),
                alignment = Alignment.TopCenter,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(136.dp)
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        alpha = ((dock.openFraction() - 0.50f) / 0.50f).coerceIn(0f, 1f)
                    }
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.60f),
                            0.48f to Color.Black.copy(alpha = 0.42f),
                            0.80f to Color.Black.copy(alpha = 0.14f),
                            1f to Color.Transparent,
                        ),
                    ),
            )
        }
    }
}

@Composable
private fun StageDiffuseBackdrop(
    data: StageNowPlayingData,
    palette: StagePalette,
    reduceDynamicBlur: Boolean,
    reduceAnimation: Boolean,
    strong: Boolean,
    landscape: Boolean = false,
    alwaysDiffuse: Boolean = false,
    amoled: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val lift by animateFloatAsState(
        targetValue = if (strong || alwaysDiffuse) 1f else 0f,
        animationSpec = if (reduceAnimation) snap() else motion.defaultEffectsSpec(),
        label = "stageBackdropLift",
    )
    Box(modifier.fillMaxSize()) {
        if (amoled && !alwaysDiffuse) {
            Box(Modifier.fillMaxSize().background(Color.Black))
        } else if (!reduceDynamicBlur) {
            data.diffuseBackdrop()
            if (data.fluidBackdrop && !reduceAnimation && (strong || alwaysDiffuse || lift > 0.01f)) {
                PlayerPlatform.host.FluidBackdrop(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = if (alwaysDiffuse && !strong) 0.72f else lift },
                )
            }
            val scrim = when {
                amoled && alwaysDiffuse -> Brush.verticalGradient(
                    0.0f to Color.Black.copy(alpha = 0.28f),
                    0.48f to Color.Black.copy(alpha = 0.48f),
                    0.78f to Color.Black.copy(alpha = 0.80f),
                    1.0f to Color.Black,
                )
                alwaysDiffuse && !strong -> Brush.verticalGradient(
                    0.0f to palette.base.copy(alpha = 0.26f),
                    0.50f to palette.base.copy(alpha = 0.46f),
                    0.80f to palette.base.copy(alpha = 0.72f),
                    1.0f to palette.base.copy(alpha = 0.86f),
                )
                lift >= 0.999f -> Brush.verticalGradient(
                    0.0f to palette.base.copy(alpha = 0.24f),
                    0.55f to palette.base.copy(alpha = 0.52f),
                    0.74f to palette.base.copy(alpha = 0.88f),
                    1.0f to palette.base,
                )
                // Keep solid palette.base past the artwork boundary (0.45f landscape,
                // 0.60f portrait) while lifting smoothly into the full lyrics scrim.
                landscape && lift <= 0.001f -> Brush.horizontalGradient(
                    0.0f to palette.base.copy(alpha = 0.44f),
                    0.26f to palette.base.copy(alpha = 0.72f),
                    0.40f to palette.base,
                    1.0f to palette.base,
                )
                landscape -> Brush.verticalGradient(
                    0.0f to palette.base.copy(alpha = lerpFloat(0.44f, 0.24f, lift)),
                    0.55f to palette.base.copy(alpha = lerpFloat(0.82f, 0.52f, lift)),
                    0.74f to palette.base.copy(alpha = lerpFloat(1.0f, 0.88f, lift)),
                    1.0f to palette.base,
                )
                else -> Brush.verticalGradient(
                    0.0f to palette.base.copy(alpha = lerpFloat(0.48f, 0.24f, lift)),
                    0.34f to palette.base.copy(alpha = lerpFloat(0.72f, 0.40f, lift)),
                    0.56f to palette.base.copy(alpha = lerpFloat(1.0f, 0.54f, lift)),
                    0.74f to palette.base.copy(alpha = lerpFloat(1.0f, 0.88f, lift)),
                    1.0f to palette.base,
                )
            }
            Box(Modifier.fillMaxSize().background(scrim))
        } else {
            val topTint = lerp(palette.base, palette.accentPill, lerpFloat(0.08f, 0.16f, lift))
            val fallback = when {
                lift >= 0.999f -> Brush.verticalGradient(0f to topTint, 1f to palette.base)
                landscape && lift <= 0.001f -> Brush.horizontalGradient(0f to topTint, 0.40f to palette.base, 1f to palette.base)
                else -> Brush.verticalGradient(
                    0f to topTint,
                    lerpFloat(0.56f, 1.0f, lift).coerceIn(0.56f, 1.0f) to palette.base,
                    1f to palette.base,
                )
            }
            Box(Modifier.fillMaxSize().background(fallback))
        }
    }
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction.coerceIn(0f, 1f)

@Composable
private fun StageFullLyricsPane(
    args: AlternateNowPlayingArgs,
    data: StageNowPlayingData,
    palette: StagePalette,
    safeInsets: WindowInsets,
    gutter: Dp,
    compactLandscape: Boolean,
    frameWidth: Dp,
    reduceDynamicBlur: Boolean,
    alwaysDiffuse: Boolean,
    amoled: Boolean,
    liveCoverAlpha: () -> Float,
    onReportArtwork: (LayoutCoordinates) -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(palette.base),
        contentAlignment = Alignment.Center,
    ) {
        StageDiffuseBackdrop(
            data = data,
            palette = palette,
            reduceDynamicBlur = reduceDynamicBlur,
            reduceAnimation = args.reduceAnimation,
            strong = true,
            alwaysDiffuse = alwaysDiffuse,
            amoled = amoled,
        )
        Column(
            modifier = Modifier
                .widthIn(max = frameWidth)
                .fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clipToBounds()
                    .windowInsetsPadding(safeInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(
                        start = gutter,
                        end = gutter,
                        top = if (compactLandscape) 6.dp else DISMISS_STRIP_HEIGHT,
                    ),
            ) {
                args.lyricsChrome(
                    Modifier
                        .onGloballyPositioned(onReportArtwork)
                        .graphicsLayer { alpha = liveCoverAlpha() },
                )
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    args.lyricsPane(true)
                }
            }
            val fallbackReveal = remember { Animatable(1f) }
            SlidingPlayerDeck(
                visible = args.deckVisible,
                reveal = args.deckReveal ?: fallbackReveal,
                reduced = args.reduceAnimation,
                blockBehindTouches = true,
                modifier = Modifier.clipToBounds(),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(safeInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
                ) {
                    args.lyricsChrome(null)
                }
            }
        }
    }
}

@Composable
private fun StagePortraitLayout(
    args: AlternateNowPlayingArgs,
    data: StageNowPlayingData,
    palette: StagePalette,
    safeInsets: WindowInsets,
    gutter: Dp,
    compact: Boolean,
    scrollable: Boolean,
    inlineLyricsOpen: Boolean,
    onToggleInlineLyrics: () -> Unit,
    qualityLabel: String,
    showTotalDuration: Boolean,
    reduceDynamicBlur: Boolean,
    alwaysDiffuse: Boolean,
    amoled: Boolean,
    prevArtUrl: String?,
    nextArtUrl: String?,
    playPauseMotion: PlayerPlayPauseMotion,
    artworkAnimator: StageArtworkAnimator,
    liveCoverAlpha: () -> Float,
    onReportArtwork: (LayoutCoordinates) -> Unit,
    onDismiss: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val contentModifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(safeInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
        .let { if (scrollable) it.verticalScroll(rememberScrollState()) else it }
    val motion = MaterialTheme.motionScheme

    Box(Modifier.fillMaxSize()) {
        // Real diffuse blurred artwork sits behind the whole Stage screen and lifts up in lyrics mode.
        StageDiffuseBackdrop(
            data = data,
            palette = palette,
            reduceDynamicBlur = reduceDynamicBlur,
            reduceAnimation = args.reduceAnimation,
            strong = inlineLyricsOpen,
            alwaysDiffuse = alwaysDiffuse,
            amoled = amoled,
        )

        AnimatedContent(
            targetState = inlineLyricsOpen,
            transitionSpec = {
                if (args.reduceAnimation) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    (fadeIn(motion.defaultEffectsSpec()) +
                        scaleIn(motion.defaultSpatialSpec(), initialScale = 0.95f)) togetherWith
                        (fadeOut(motion.fastEffectsSpec()) +
                            scaleOut(motion.fastSpatialSpec(), targetScale = 0.94f) +
                            slideOutVertically(motion.fastSpatialSpec()) { -it / 20 })
                }
            },
            label = "stageUpperArt",
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.60f),
        ) { showingLyrics ->
            if (showingLyrics) {
                Spacer(Modifier.fillMaxSize())
            } else {
                StageSwipeableArtwork(
                    song = args.song,
                    artwork = args.artwork,
                    prevArtUrl = prevArtUrl,
                    nextArtUrl = nextArtUrl,
                    previousEnabled = args.previousEnabled,
                    nextEnabled = args.nextEnabled,
                    controlsLocked = args.controlsLocked,
                    isPlaying = args.isPlaying,
                    reduceAnimation = args.reduceAnimation,
                    baseColor = palette.base,
                    fadeFromRight = false,
                    liveCoverAlpha = liveCoverAlpha,
                    onPrevious = args.onSwipePrevious,
                    onNext = args.onNext,
                    onBlockedControl = args.onBlockedControl,
                    onReportArtwork = onReportArtwork,
                    artworkAnimator = artworkAnimator,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Column(modifier = contentModifier) {
            StageTopHeader(
                gutter = gutter,
                compact = compact,
                showExpandLyrics = inlineLyricsOpen,
                reduceAnimation = args.reduceAnimation,
                onExpandLyrics = data.onOpenFullLyrics,
                onDismiss = onDismiss,
                onOpenQueue = onOpenQueue,
                onMenu = args.onMenu,
                modifier = Modifier.fillMaxWidth(),
            )
            // Upper stage: swipeable artwork pass-through when closed, or Vinyl's Apple Music-style synced lyrics when open.
            Box(
                modifier = if (scrollable) {
                    Modifier.fillMaxWidth().height(180.dp)
                } else {
                    Modifier.fillMaxWidth().weight(1f)
                },
            ) {
                AnimatedContent(
                    targetState = inlineLyricsOpen,
                    transitionSpec = {
                        if (args.reduceAnimation) {
                            fadeIn(snap()) togetherWith fadeOut(snap())
                        } else if (targetState) {
                            (fadeIn(motion.defaultEffectsSpec()) +
                                slideInVertically(motion.defaultSpatialSpec()) { it / 12 } +
                                scaleIn(motion.defaultSpatialSpec(), initialScale = 0.96f)) togetherWith
                                fadeOut(motion.fastEffectsSpec())
                        } else {
                            fadeIn(motion.defaultEffectsSpec()) togetherWith
                                (fadeOut(motion.fastEffectsSpec()) +
                                    slideOutVertically(motion.fastSpatialSpec()) { it / 14 } +
                                    scaleOut(motion.fastSpatialSpec(), targetScale = 0.96f))
                        }
                    },
                    label = "stageLyricsSlot",
                    modifier = Modifier.fillMaxSize(),
                ) { showingLyrics ->
                    if (showingLyrics) {
                        StageInlineLyrics(
                            args = args,
                            gutter = gutter,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Spacer(Modifier.fillMaxSize())
                    }
                }
            }
            StageControlDeck(
                args = args,
                data = data,
                palette = palette,
                compact = compact,
                inlineLyricsOpen = inlineLyricsOpen,
                onToggleInlineLyrics = onToggleInlineLyrics,
                qualityLabel = qualityLabel,
                showTotalDuration = showTotalDuration,
                playPauseMotion = playPauseMotion,
                artworkAnimator = artworkAnimator,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = gutter)
                    .padding(top = 6.dp, bottom = if (compact) 14.dp else 20.dp),
            )
        }
    }
}

@Composable
private fun StageLandscapeLayout(
    args: AlternateNowPlayingArgs,
    data: StageNowPlayingData,
    palette: StagePalette,
    safeInsets: WindowInsets,
    gutter: Dp,
    compact: Boolean,
    frameWidth: Dp,
    inlineLyricsOpen: Boolean,
    onToggleInlineLyrics: () -> Unit,
    qualityLabel: String,
    showTotalDuration: Boolean,
    reduceDynamicBlur: Boolean,
    alwaysDiffuse: Boolean,
    amoled: Boolean,
    prevArtUrl: String?,
    nextArtUrl: String?,
    playPauseMotion: PlayerPlayPauseMotion,
    artworkAnimator: StageArtworkAnimator,
    liveCoverAlpha: () -> Float,
    onReportArtwork: (LayoutCoordinates) -> Unit,
    onDismiss: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        StageDiffuseBackdrop(
            data = data,
            palette = palette,
            reduceDynamicBlur = reduceDynamicBlur,
            reduceAnimation = args.reduceAnimation,
            strong = inlineLyricsOpen,
            landscape = true,
            alwaysDiffuse = alwaysDiffuse,
            amoled = amoled,
        )
        Row(
            modifier = Modifier
                .widthIn(max = frameWidth)
                .fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .weight(0.45f)
                    .fillMaxHeight(),
            ) {
                AnimatedContent(
                    targetState = inlineLyricsOpen,
                    transitionSpec = {
                        if (args.reduceAnimation) {
                            fadeIn(snap()) togetherWith fadeOut(snap())
                        } else if (targetState) {
                            (fadeIn(motion.defaultEffectsSpec()) +
                                slideInVertically(motion.defaultSpatialSpec()) { it / 14 } +
                                scaleIn(motion.defaultSpatialSpec(), initialScale = 0.96f)) togetherWith
                                (fadeOut(motion.fastEffectsSpec()) +
                                    scaleOut(motion.fastSpatialSpec(), targetScale = 0.95f))
                        } else {
                            (fadeIn(motion.defaultEffectsSpec()) +
                                scaleIn(motion.defaultSpatialSpec(), initialScale = 0.95f)) togetherWith
                                (fadeOut(motion.fastEffectsSpec()) +
                                    slideOutVertically(motion.fastSpatialSpec()) { it / 14 })
                        }
                    },
                    label = "stageLandscapeVisual",
                    modifier = Modifier.fillMaxSize(),
                ) { showingLyrics ->
                    if (showingLyrics) {
                        StageInlineLyrics(
                            args = args,
                            gutter = gutter,
                            modifier = Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(
                                    safeInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.Start),
                                )
                                .padding(top = if (compact) 40.dp else 52.dp),
                        )
                    } else {
                        StageSwipeableArtwork(
                            song = args.song,
                            artwork = args.artwork,
                            prevArtUrl = prevArtUrl,
                            nextArtUrl = nextArtUrl,
                            previousEnabled = args.previousEnabled,
                            nextEnabled = args.nextEnabled,
                            controlsLocked = args.controlsLocked,
                            isPlaying = args.isPlaying,
                            reduceAnimation = args.reduceAnimation,
                            baseColor = palette.base,
                            fadeFromRight = true,
                            liveCoverAlpha = liveCoverAlpha,
                            onPrevious = args.onSwipePrevious,
                            onNext = args.onNext,
                            onBlockedControl = args.onBlockedControl,
                            onReportArtwork = onReportArtwork,
                            artworkAnimator = artworkAnimator,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Box(
                    Modifier
                        .windowInsetsPadding(safeInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Start))
                        .padding(start = (gutter - 12.dp).coerceAtLeast(0.dp), top = 4.dp),
                ) {
                    StageIconTap(
                        icon = Icons.Rounded.KeyboardArrowDown,
                        description = stringResource(Res.string.close),
                        size = if (compact) 40.dp else 48.dp,
                        onClick = onDismiss,
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(0.55f)
                    .fillMaxHeight()
                    .windowInsetsPadding(
                        safeInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.End),
                    )
                    .padding(end = gutter, start = 12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (compact) 40.dp else 48.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedVisibility(
                        visible = inlineLyricsOpen,
                        enter = if (args.reduceAnimation) fadeIn(snap()) else fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.fastSpatialSpec(), initialScale = 0.8f),
                        exit = if (args.reduceAnimation) fadeOut(snap()) else fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastSpatialSpec(), targetScale = 0.8f),
                    ) {
                        StageIconTap(
                            icon = Icons.Rounded.OpenInFull,
                            description = stringResource(Res.string.open_lyrics),
                            size = if (compact) 40.dp else 48.dp,
                            haptic = Haptic.Expand,
                            onClick = data.onOpenFullLyrics,
                        )
                    }
                    StageIconTap(
                        icon = ShiftIcons.Queue,
                        description = stringResource(Res.string.queue),
                        size = if (compact) 40.dp else 48.dp,
                        onClick = onOpenQueue,
                    )
                    StageIconTap(
                        icon = Icons.Rounded.MoreVert,
                        description = stringResource(Res.string.more),
                        size = if (compact) 40.dp else 48.dp,
                        onClick = args.onMenu,
                        modifier = Modifier.menuAnchor(),
                    )
                }
                // Centred under the header while it fits; scrolls once it does not
                // (a short landscape window, or a larger Display size), so the
                // last rows are never measured into whatever height is left.
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    StageControlDeck(
                        args = args,
                        data = data,
                        palette = palette,
                        compact = compact,
                        inlineLyricsOpen = inlineLyricsOpen,
                        onToggleInlineLyrics = onToggleInlineLyrics,
                        qualityLabel = qualityLabel,
                        showTotalDuration = showTotalDuration,
                        playPauseMotion = playPauseMotion,
                        artworkAnimator = artworkAnimator,
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = if (compact) 10.dp else 18.dp),
                    )
                }
            }
        }
    }
}

/**
 * Full-bleed artwork stage with horizontal swipe-to-skip track animation, top
 * scrim, edge fade, and dock artwork reporting. Keeps the cover edge-to-edge
 * while paused so no dark gutters appear along the top or sides.
 */
@Composable
private fun StageSwipeableArtwork(
    song: Song,
    artwork: Any?,
    prevArtUrl: String?,
    nextArtUrl: String?,
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    controlsLocked: Boolean,
    isPlaying: Boolean,
    reduceAnimation: Boolean,
    baseColor: Color,
    fadeFromRight: Boolean,
    liveCoverAlpha: () -> Float,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onBlockedControl: () -> Unit,
    onReportArtwork: (LayoutCoordinates) -> Unit,
    artworkAnimator: StageArtworkAnimator,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val motion = MaterialTheme.motionScheme
    val dragX = remember { Animatable(0f) }
    var stageWidthPx by remember { mutableFloatStateOf(1f) }
    var skipJob by remember { mutableStateOf<Job?>(null) }
    var pendingCommit by remember { mutableStateOf<(() -> Unit)?>(null) }

    val currentPrevEnabled by rememberUpdatedState(previousEnabled)
    val currentNextEnabled by rememberUpdatedState(nextEnabled)
    val currentLocked by rememberUpdatedState(controlsLocked)
    val currentOnPrev by rememberUpdatedState(onPrevious)
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnBlocked by rememberUpdatedState(onBlockedControl)

    fun slideAndCommit(direction: Int) {
        if (currentLocked) {
            currentOnBlocked()
            return
        }
        val enabled = if (direction < 0) currentNextEnabled else currentPrevEnabled
        if (!enabled) return
        val commit = if (direction < 0) currentOnNext else currentOnPrev
        if (reduceAnimation) {
            commit()
            return
        }
        // Rapid double-tap while already sliding: commit the in-flight skip and the new one immediately.
        if (skipJob?.isActive == true) {
            val inFlight = pendingCommit
            pendingCommit = null
            skipJob?.cancel()
            skipJob = null
            inFlight?.invoke()
            commit()
            scope.launch { dragX.snapTo(0f) }
            return
        }
        pendingCommit = commit
        skipJob = scope.launch {
            try {
                dragX.animateTo(
                    targetValue = direction * stageWidthPx,
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                )
                val ready = pendingCommit
                pendingCommit = null
                ready?.invoke()
                dragX.snapTo(0f)
            } finally {
                skipJob = null
                pendingCommit = null
            }
        }
    }

    DisposableEffect(artworkAnimator, reduceAnimation) {
        if (reduceAnimation) {
            artworkAnimator.unbind()
        } else {
            artworkAnimator.bind(
                onNext = { slideAndCommit(-1) },
                onPrevious = { slideAndCommit(1) },
            )
        }
        onDispose { artworkAnimator.unbind() }
    }

    LaunchedEffect(song.videoId) {
        skipJob?.cancel()
        skipJob = null
        pendingCommit = null
        dragX.snapTo(0f)
    }

    val edgeMask = remember(fadeFromRight) {
        if (fadeFromRight) {
            Brush.horizontalGradient(
                0.0f to Color.Black,
                0.50f to Color.Black,
                0.68f to Color.Black.copy(alpha = 0.76f),
                0.82f to Color.Black.copy(alpha = 0.36f),
                0.92f to Color.Black.copy(alpha = 0.10f),
                0.97f to Color.Transparent,
                1.0f to Color.Transparent,
            )
        } else {
            Brush.verticalGradient(
                0.0f to Color.Black,
                0.44f to Color.Black,
                0.62f to Color.Black.copy(alpha = 0.78f),
                0.78f to Color.Black.copy(alpha = 0.40f),
                0.90f to Color.Black.copy(alpha = 0.12f),
                0.97f to Color.Transparent,
                1.0f to Color.Transparent,
            )
        }
    }

    Box(
        modifier = modifier
            .clipToBounds()
            // Mask the artwork's own alpha to transparent instead of painting opaque
            // baseColor on top so the cover melts seamlessly into the diffuse backdrop
            // (and AMOLED black) without a hard boundary line at 60% / 45%.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(brush = edgeMask, blendMode = BlendMode.DstIn)
            }
            .onSizeChanged { stageWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(song.videoId, reduceAnimation) {
                detectHorizontalDragGestures(
                    onDragCancel = {
                        scope.launch {
                            if (reduceAnimation) dragX.snapTo(0f)
                            else dragX.animateTo(0f, motion.defaultSpatialSpec())
                        }
                    },
                    onDragEnd = {
                        val threshold = stageWidthPx * SWIPE_COMMIT_FRACTION
                        val dx = dragX.value
                        scope.launch {
                            when {
                                dx <= -threshold && (currentNextEnabled || currentLocked) -> {
                                    if (currentLocked) {
                                        currentOnBlocked()
                                        if (reduceAnimation) dragX.snapTo(0f)
                                        else dragX.animateTo(0f, motion.defaultSpatialSpec())
                                    } else {
                                        haptics.play(Haptic.SkipNext)
                                        if (!reduceAnimation) {
                                            dragX.animateTo(-stageWidthPx, motion.fastSpatialSpec())
                                        }
                                        currentOnNext()
                                        dragX.snapTo(0f)
                                    }
                                }
                                dx >= threshold && (currentPrevEnabled || currentLocked) -> {
                                    if (currentLocked) {
                                        currentOnBlocked()
                                        if (reduceAnimation) dragX.snapTo(0f)
                                        else dragX.animateTo(0f, motion.defaultSpatialSpec())
                                    } else {
                                        haptics.play(Haptic.SkipPrevious)
                                        if (!reduceAnimation) {
                                            dragX.animateTo(stageWidthPx, motion.fastSpatialSpec())
                                        }
                                        currentOnPrev()
                                        dragX.snapTo(0f)
                                    }
                                }
                                else -> {
                                    if (reduceAnimation) dragX.snapTo(0f)
                                    else dragX.animateTo(0f, motion.defaultSpatialSpec())
                                }
                            }
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        if (skipJob?.isActive == true) {
                            skipJob?.cancel()
                            skipJob = null
                            pendingCommit = null
                        }
                        val target = (dragX.value + dragAmount).let { raw ->
                            when {
                                raw > 0f && !currentPrevEnabled && !currentLocked -> raw * 0.25f
                                raw < 0f && !currentNextEnabled && !currentLocked -> raw * 0.25f
                                else -> raw
                            }
                        }
                        scope.launch { dragX.snapTo(target) }
                    },
                )
            },
    ) {
        // Incoming previous artwork peeking from left during right swipe.
        if (prevArtUrl != null) {
            AsyncImage(
                model = prevArtUrl,
                contentDescription = null,
                alignment = Alignment.TopCenter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = -stageWidthPx + dragX.value
                        alpha = if (dragX.value > 0f) 1f else 0f
                    },
            )
        }
        // Incoming next artwork peeking from right during left swipe.
        if (nextArtUrl != null) {
            AsyncImage(
                model = nextArtUrl,
                contentDescription = null,
                alignment = Alignment.TopCenter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = stageWidthPx + dragX.value
                        alpha = if (dragX.value < 0f) 1f else 0f
                    },
            )
        }
        // Current active cover + motion art.
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned(onReportArtwork)
                .graphicsLayer {
                    translationX = dragX.value
                    alpha = liveCoverAlpha()
                },
        ) {
            if (artwork != null) {
                AsyncImage(
                    model = artwork,
                    contentDescription = null,
                    alignment = Alignment.TopCenter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                PlayerPlatform.host.CoverMotion(
                    song = song,
                    tall = true,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(Modifier.fillMaxSize().background(lerp(baseColor, Color.White, 0.08f)))
            }
        }
        // Stronger top scrim so header icons stay crisp even on bright white/cream covers.
        Box(
            Modifier
                .fillMaxWidth()
                .height(136.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.60f),
                        0.48f to Color.Black.copy(alpha = 0.42f),
                        0.80f to Color.Black.copy(alpha = 0.14f),
                        1f to Color.Transparent,
                    ),
                ),
        )
    }
}

@Composable
private fun StageTopHeader(
    gutter: Dp,
    compact: Boolean,
    showExpandLyrics: Boolean,
    reduceAnimation: Boolean,
    onExpandLyrics: () -> Unit,
    onDismiss: () -> Unit,
    onOpenQueue: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val touchSize = if (compact) 44.dp else 48.dp
    val edgePad = (gutter - 12.dp).coerceAtLeast(0.dp)
    Row(
        modifier = modifier
            .height(if (compact) 48.dp else 56.dp)
            .padding(horizontal = edgePad),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StageIconTap(
            icon = Icons.Rounded.KeyboardArrowDown,
            description = stringResource(Res.string.close),
            size = touchSize,
            onClick = onDismiss,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(
                visible = showExpandLyrics,
                enter = if (reduceAnimation) fadeIn(snap()) else fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.fastSpatialSpec(), initialScale = 0.8f),
                exit = if (reduceAnimation) fadeOut(snap()) else fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastSpatialSpec(), targetScale = 0.8f),
            ) {
                StageIconTap(
                    icon = Icons.Rounded.OpenInFull,
                    description = stringResource(Res.string.open_lyrics),
                    size = touchSize,
                    haptic = Haptic.Expand,
                    onClick = onExpandLyrics,
                )
            }
            StageIconTap(
                icon = ShiftIcons.Queue,
                description = stringResource(Res.string.queue),
                size = touchSize,
                onClick = onOpenQueue,
            )
            StageIconTap(
                icon = Icons.Rounded.MoreVert,
                description = stringResource(Res.string.more),
                size = touchSize,
                onClick = onMenu,
                modifier = Modifier.menuAnchor(),
            )
        }
    }
}

@Composable
private fun StageIconTap(
    icon: ImageVector,
    description: String,
    size: Dp,
    onClick: () -> Unit,
    haptic: Haptic = Haptic.Tap,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(role = Role.Button) {
                haptics.play(haptic)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = Color.White.copy(alpha = 0.94f),
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun StageInlineLyrics(
    args: AlternateNowPlayingArgs,
    gutter: Dp,
    modifier: Modifier = Modifier,
) {
    // Reuses Vinyl's Apple Music-style synced lyrics panel (word-by-word motion,
    // romanization, translation, provider switcher, and lyric-share picker) aligned
    // strictly to Stage's shared gutter with zero floating buttons over the words.
    Box(
        modifier = modifier
            .clipToBounds()
            .padding(horizontal = gutter)
            .padding(bottom = 8.dp),
    ) {
        args.lyricsPane(true)
    }
}

@Composable
private fun StageControlDeck(
    args: AlternateNowPlayingArgs,
    data: StageNowPlayingData,
    palette: StagePalette,
    compact: Boolean,
    inlineLyricsOpen: Boolean,
    onToggleInlineLyrics: () -> Unit,
    qualityLabel: String,
    showTotalDuration: Boolean,
    playPauseMotion: PlayerPlayPauseMotion,
    artworkAnimator: StageArtworkAnimator,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp),
    ) {
        // Title (with Shift explicit badge) & artist aligned strictly to the gutter.
        Column(modifier = Modifier.fillMaxWidth()) {
            ExplicitSongTitle(
                song = args.song,
                style = (if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall)
                    .copy(fontWeight = FontWeight.Bold),
                color = Color.White.copy(alpha = 0.96f),
                badgeColor = palette.dimText,
                fadeOverflow = true,
                modifier = Modifier.clickable(enabled = !args.song.albumId.isNullOrBlank()) {
                    args.song.albumId?.let(args.onOpenAlbum)
                },
            )
            if (args.song.artist.isNotBlank()) {
                Text(
                    text = args.song.artist,
                    style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                    color = palette.dimText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .clickable { args.onOpenArtist(null, args.song.artist) },
                )
            }
        }

        StageScrubberBlock(
            shown = args.shown,
            durationMs = args.durationMs,
            canSeek = args.canSeek,
            isPlaying = args.isPlaying,
            reduceAnimation = args.reduceAnimation,
            onScrub = args.onScrub,
            onScrubFinished = args.onScrubFinished,
            onScrubCanceled = args.onScrubCanceled,
            qualityLabel = qualityLabel,
            showTotalDuration = showTotalDuration,
            palette = palette,
            controlsLocked = args.controlsLocked,
            onBlockedControl = args.onBlockedControl,
        )

        StageTransportRow(
            isPlaying = args.isPlaying,
            isLoading = args.isLoading,
            previousEnabled = args.previousEnabled,
            nextEnabled = args.nextEnabled,
            controlsLocked = args.controlsLocked,
            onBlockedControl = args.onBlockedControl,
            onPrevious = {
                val elapsedMs = if (args.durationMs > 0L) (args.shown().coerceIn(0f, 1f) * args.durationMs).toLong() else 0L
                if (!inlineLyricsOpen && args.previousSong != null && elapsedMs <= BACK_RESTARTS_AFTER_MS) {
                    artworkAnimator.triggerPrevious(args.onSwipePrevious)
                } else {
                    args.onPrevious()
                }
            },
            onPlayPause = {
                playPauseMotion.onTap()
                args.onPlayPause()
            },
            onNext = {
                if (!inlineLyricsOpen && args.nextSong != null) {
                    artworkAnimator.triggerNext(args.onNext)
                } else {
                    args.onNext()
                }
            },
            compact = compact,
            reduceAnimation = args.reduceAnimation,
            palette = palette,
            playPauseMotion = playPauseMotion,
        )

        if (data.showVolumeBar) {
            StageVolumeRow(
                volumeLevel = data.volumeLevel,
                reduceAnimation = args.reduceAnimation,
                onVolumeChange = data.onVolumeChange,
                onVolumeChangeFinished = data.onVolumeChangeFinished,
                palette = palette,
            )
        }

        StageBottomBar(
            compact = compact,
            inlineLyricsOpen = inlineLyricsOpen,
            shuffleEnabled = data.shuffleEnabled,
            repeatMode = data.repeatMode,
            controlsLocked = args.controlsLocked,
            reduceAnimation = args.reduceAnimation,
            palette = palette,
            onToggleLyrics = onToggleInlineLyrics,
            onToggleShuffle = {
                if (args.controlsLocked) args.onBlockedControl() else data.onToggleShuffle()
            },
            onCycleRepeat = {
                if (args.controlsLocked) args.onBlockedControl() else data.onCycleRepeat()
            },
            onOpenOutput = data.onOpenOutput,
        )
    }
}

@Composable
private fun StageScrubberBlock(
    shown: () -> Float,
    durationMs: Long,
    canSeek: Boolean,
    isPlaying: Boolean,
    reduceAnimation: Boolean,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    onScrubCanceled: () -> Unit,
    qualityLabel: String,
    showTotalDuration: Boolean,
    palette: StagePalette,
    controlsLocked: Boolean,
    onBlockedControl: () -> Unit,
) {
    val fraction = shown().coerceIn(0f, 1f)
    val elapsedMs = if (durationMs > 0L) (fraction * durationMs).toLong() else 0L
    val rightMs = if (showTotalDuration || durationMs <= 0L) durationMs else (durationMs - elapsedMs).coerceAtLeast(0L)
    val rightLabel = if (showTotalDuration || durationMs <= 0L) {
        formatTime(rightMs)
    } else {
        "-${formatTime(rightMs)}"
    }
    Column(Modifier.fillMaxWidth()) {
        StagePillSlider(
            value = fraction,
            enabled = canSeek,
            wavy = isPlaying && !reduceAnimation,
            reduceAnimation = reduceAnimation,
            onValueChange = { if (controlsLocked) onBlockedControl() else onScrub(it) },
            onValueChangeFinished = onScrubFinished,
            onValueChangeCanceled = onScrubCanceled,
            activeColor = palette.activeTrack,
            inactiveColor = palette.inactiveTrack,
            thumbColor = palette.accentPill,
            cutoutColor = palette.base,
            modifier = Modifier.fillMaxWidth(),
        )
        Box(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        ) {
            Text(
                text = formatTime(elapsedMs),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = palette.dimText,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.align(Alignment.CenterStart),
            )
            if (qualityLabel.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 52.dp)
                        .clip(CircleShape)
                        .background(palette.subtlePill)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = palette.subtleText,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = qualityLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = palette.subtleText,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = rightLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = palette.dimText,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

/**
 * Interactive seek/volume slider with a Material 3 Expressive squiggly active
 * track (animating smoothly to flat when paused, dragging, or reduced motion)
 * and a clamped vertical pill thumb aligned edge-to-edge with the shared gutter.
 */
@Composable
private fun StagePillSlider(
    value: Float,
    enabled: Boolean,
    wavy: Boolean,
    reduceAnimation: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    activeColor: Color,
    inactiveColor: Color,
    thumbColor: Color,
    cutoutColor: Color,
    modifier: Modifier = Modifier,
    onValueChangeCanceled: () -> Unit = {},
) {
    val motion = MaterialTheme.motionScheme
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinish by rememberUpdatedState(onValueChangeFinished)
    val currentOnCancel by rememberUpdatedState(onValueChangeCanceled)
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(value) }
    val shownValue = if (dragging) dragFraction else value.coerceIn(0f, 1f)

    // Smooth wave amplitude driven by Shift's live motion scheme.
    val waveAmplitude by animateFloatAsState(
        targetValue = if (wavy && !dragging) 1f else 0f,
        animationSpec = if (reduceAnimation) snap() else motion.fastEffectsSpec(),
        label = "stageWaveAmp",
    )
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(wavy && !dragging && !reduceAnimation, waveAmplitude > 0.005f) {
        if (!wavy || dragging || reduceAnimation) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withInfiniteAnimationFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = (frameNanos - lastNanos) / 1_000_000_000f
                    phase = (phase + dt * WAVE_CYCLES_PER_SEC * 2f * PI.toFloat()) % (2f * PI.toFloat())
                }
                lastNanos = frameNanos
            }
        }
    }

    val thumbScale by animateFloatAsState(
        targetValue = if (dragging) 1.2f else 1f,
        animationSpec = if (reduceAnimation) snap() else motion.fastSpatialSpec(),
        label = "stageThumbScale",
    )

    val density = LocalDensity.current
    val thumbWidthPx = with(density) { 4.dp.toPx() }
    val thumbGapPx = with(density) { 3.5.dp.toPx() }
    val baseThumbHeightPx = with(density) { 22.dp.toPx() }
    val trackHeightPx = with(density) { 4.dp.toPx() }
    val wavelengthPx = with(density) { 34.dp.toPx() }
    val peakAmpPx = with(density) { 3.2.dp.toPx() }
    val wavePath = remember { Path() }

    Canvas(
        modifier = modifier
            .height(44.dp)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(shownValue, 0f..1f)
                if (enabled) {
                    setProgress { target ->
                        currentOnChange(target.coerceIn(0f, 1f))
                        currentOnFinish()
                        true
                    }
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val half = thumbWidthPx / 2f
                    fun fractionAt(x: Float): Float {
                        val span = (size.width - thumbWidthPx).coerceAtLeast(1f)
                        return ((x - half) / span).coerceIn(0f, 1f)
                    }
                    dragging = true
                    dragFraction = fractionAt(down.position.x)
                    currentOnChange(dragFraction)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            change.consume()
                            dragFraction = fractionAt(change.position.x)
                            currentOnChange(dragFraction)
                        }
                        currentOnFinish()
                    } catch (e: CancellationException) {
                        currentOnCancel()
                        throw e
                    } finally {
                        dragging = false
                    }
                }
            },
    ) {
        val w = size.width
        val cy = size.height / 2f
        val halfW = thumbWidthPx / 2f
        val usable = (w - thumbWidthPx).coerceAtLeast(1f)
        val thumbCenter = (halfW + shownValue * usable).coerceIn(halfW, w - halfW)
        val trackTop = cy - trackHeightPx / 2f
        val trackRadius = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f)
        val thumbHeightPx = baseThumbHeightPx * thumbScale

        // Inactive right track + trailing end dot.
        val rightStart = (thumbCenter + halfW + thumbGapPx).coerceAtMost(w)
        if (w - rightStart > 1f) {
            drawRoundRect(
                color = inactiveColor,
                topLeft = Offset(rightStart, trackTop),
                size = Size(w - rightStart, trackHeightPx),
                cornerRadius = trackRadius,
            )
            drawCircle(
                color = activeColor.copy(alpha = 0.7f),
                radius = trackHeightPx / 2f,
                center = Offset(w - trackHeightPx / 2f, cy),
            )
        }

        // Active left track: Material 3 Expressive wavy path while playing, flat pill otherwise.
        val leftEnd = (thumbCenter - halfW - thumbGapPx).coerceAtLeast(0f)
        if (leftEnd > 1f) {
            val amp = peakAmpPx * waveAmplitude
            if (amp > 0.15f && leftEnd > trackHeightPx * 2f) {
                wavePath.reset()
                val step = 3f
                val k = (2f * PI.toFloat()) / wavelengthPx
                var x = halfW
                wavePath.moveTo(x, cy + sin(x * k - phase) * amp)
                while (x < leftEnd - halfW) {
                    x = (x + step).coerceAtMost(leftEnd - halfW)
                    wavePath.lineTo(x, cy + sin(x * k - phase) * amp)
                }
                drawPath(
                    path = wavePath,
                    color = activeColor,
                    style = Stroke(width = trackHeightPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            } else {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(0f, trackTop),
                    size = Size(leftEnd, trackHeightPx),
                    cornerRadius = trackRadius,
                )
            }
        }

        // Vertical pill thumb with crisp cutout ring.
        drawRoundRect(
            color = cutoutColor,
            topLeft = Offset(thumbCenter - halfW - 1.5f, cy - thumbHeightPx / 2f - 1.5f),
            size = Size(thumbWidthPx + 3f, thumbHeightPx + 3f),
            cornerRadius = CornerRadius((thumbWidthPx + 3f) / 2f, (thumbWidthPx + 3f) / 2f),
        )
        drawRoundRect(
            color = thumbColor,
            topLeft = Offset(thumbCenter - halfW, cy - thumbHeightPx / 2f),
            size = Size(thumbWidthPx, thumbHeightPx),
            cornerRadius = CornerRadius(halfW, halfW),
        )
    }
}

@Composable
private fun StageTransportRow(
    isPlaying: Boolean,
    isLoading: Boolean,
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    controlsLocked: Boolean,
    onBlockedControl: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    compact: Boolean,
    reduceAnimation: Boolean,
    palette: StagePalette,
    playPauseMotion: PlayerPlayPauseMotion,
) {
    val haptics = rememberHaptics()
    val height = if (compact) 54.dp else 72.dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StagePillTransportButton(
            containerColor = palette.tonalButton,
            contentColor = palette.onTonalButton,
            height = height,
            enabled = previousEnabled || controlsLocked,
            reduceAnimation = reduceAnimation,
            onClick = {
                if (controlsLocked) onBlockedControl() else {
                    haptics.play(Haptic.SkipPrevious)
                    onPrevious()
                }
            },
            modifier = Modifier.weight(1f),
        ) { tint ->
            Icon(
                imageVector = Icons.Rounded.SkipPrevious,
                contentDescription = "Previous",
                tint = tint,
                modifier = Modifier.size(26.dp),
            )
        }
        StagePillTransportButton(
            containerColor = palette.accentPill,
            contentColor = palette.onAccentPill,
            height = height,
            loading = isLoading,
            enabled = true,
            reduceAnimation = reduceAnimation,
            onClick = {
                if (controlsLocked) onBlockedControl() else {
                    haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                    onPlayPause()
                }
            },
            modifier = Modifier.weight(1.48f),
        ) { tint ->
            PlayerPlayPauseGlyph(
                motion = playPauseMotion,
                play = Icons.Rounded.PlayArrow,
                pause = Icons.Rounded.Pause,
                playPainter = rememberVectorPainter(Icons.Rounded.PlayArrow),
                pausePainter = rememberVectorPainter(Icons.Rounded.Pause),
                contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                tint = tint,
                modifier = Modifier.size(if (compact) 28.dp else 34.dp),
            )
        }
        StagePillTransportButton(
            containerColor = palette.tonalButton,
            contentColor = palette.onTonalButton,
            height = height,
            enabled = nextEnabled || controlsLocked,
            reduceAnimation = reduceAnimation,
            onClick = {
                if (controlsLocked) onBlockedControl() else {
                    haptics.play(Haptic.SkipNext)
                    onNext()
                }
            },
            modifier = Modifier.weight(1f),
        ) { tint ->
            Icon(
                imageVector = Icons.Rounded.SkipNext,
                contentDescription = "Next",
                tint = tint,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
private fun StagePillTransportButton(
    containerColor: Color,
    contentColor: Color,
    height: Dp,
    enabled: Boolean,
    reduceAnimation: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    glyph: @Composable (Color) -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed) 16.dp else height / 2f,
        animationSpec = if (reduceAnimation) snap() else motion.fastSpatialSpec(),
        label = "stageTransportCorner",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceAnimation) 0.96f else 1f,
        animationSpec = if (reduceAnimation) snap() else motion.fastSpatialSpec(),
        label = "stageTransportScale",
    )
    Box(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(corner))
            .background(containerColor.copy(alpha = if (enabled) containerColor.alpha else containerColor.alpha * 0.45f))
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled && !loading,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = contentColor,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(22.dp),
            )
        } else {
            glyph(contentColor.copy(alpha = if (enabled) 1f else 0.45f))
        }
    }
}

@Composable
private fun StageVolumeRow(
    volumeLevel: () -> Float,
    reduceAnimation: Boolean,
    onVolumeChange: (Float) -> Unit,
    onVolumeChangeFinished: () -> Unit,
    palette: StagePalette,
) {
    val level = volumeLevel().coerceIn(0f, 1f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (level <= 0.01f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeDown,
            contentDescription = null,
            tint = palette.dimText,
            modifier = Modifier.size(18.dp),
        )
        StagePillSlider(
            value = level,
            enabled = true,
            wavy = false,
            reduceAnimation = reduceAnimation,
            onValueChange = onVolumeChange,
            onValueChangeFinished = onVolumeChangeFinished,
            activeColor = palette.activeTrack,
            inactiveColor = palette.inactiveTrack,
            thumbColor = palette.accentPill,
            cutoutColor = palette.base,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
            contentDescription = null,
            tint = palette.dimText,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun StageBottomBar(
    compact: Boolean,
    inlineLyricsOpen: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    controlsLocked: Boolean,
    reduceAnimation: Boolean,
    palette: StagePalette,
    onToggleLyrics: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenOutput: () -> Unit,
) {
    val haptics = rememberHaptics()
    val motion = MaterialTheme.motionScheme
    val height = if (compact) 40.dp else 46.dp
    val sideWidth = if (compact) 46.dp else 52.dp
    val midWidth = if (compact) 46.dp else 54.dp

    val lyricsCorner by animateDpAsState(
        targetValue = if (inlineLyricsOpen) 14.dp else height / 2f,
        animationSpec = if (reduceAnimation) snap() else motion.fastSpatialSpec(),
        label = "stageLyricsCorner",
    )
    val lyricsBg by animateColorAsState(
        targetValue = if (inlineLyricsOpen) palette.tonalButton else palette.subtlePill,
        animationSpec = if (reduceAnimation) snap() else motion.defaultEffectsSpec(),
        label = "stageLyricsBg",
    )
    val shuffleBg by animateColorAsState(
        targetValue = if (shuffleEnabled) palette.tonalButton else palette.subtlePill,
        animationSpec = if (reduceAnimation) snap() else motion.defaultEffectsSpec(),
        label = "stageShuffleBg",
    )
    val repeatActive = repeatMode != REPEAT_MODE_OFF
    val repeatBg by animateColorAsState(
        targetValue = if (repeatActive) palette.tonalButton else palette.subtlePill,
        animationSpec = if (reduceAnimation) snap() else motion.defaultEffectsSpec(),
        label = "stageRepeatBg",
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = sideWidth, height = height)
                .clip(RoundedCornerShape(lyricsCorner))
                .background(lyricsBg)
                .clickable(role = Role.Button) {
                    haptics.play(Haptic.Tap)
                    onToggleLyrics()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ShiftIcons.LyricsQuote,
                contentDescription = stringResource(if (inlineLyricsOpen) Res.string.close_lyrics else Res.string.open_lyrics),
                tint = if (inlineLyricsOpen) palette.onTonalButton else palette.subtleText,
                modifier = Modifier.size(20.dp),
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val shuffleShape = RoundedCornerShape(topStart = height / 2f, bottomStart = height / 2f, topEnd = 6.dp, bottomEnd = 6.dp)
            Box(
                modifier = Modifier
                    .size(width = midWidth, height = height)
                    .clip(shuffleShape)
                    .background(shuffleBg)
                    .clickable(role = Role.Button) {
                        haptics.play(Haptic.Tap)
                        onToggleShuffle()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = stringResource(if (shuffleEnabled) Res.string.shuffle_on else Res.string.shuffle_off),
                    tint = (if (shuffleEnabled) palette.onTonalButton else palette.subtleText)
                        .copy(alpha = if (controlsLocked) 0.45f else 1f),
                    modifier = Modifier.size(20.dp),
                )
            }

            val repeatShape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = height / 2f, bottomEnd = height / 2f)
            Box(
                modifier = Modifier
                    .size(width = midWidth, height = height)
                    .clip(repeatShape)
                    .background(repeatBg)
                    .clickable(role = Role.Button) {
                        haptics.play(Haptic.Tap)
                        onCycleRepeat()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (repeatMode == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = stringResource(
                        when (repeatMode) {
                            1 -> Res.string.repeat_one
                            REPEAT_MODE_ALL -> Res.string.repeat_all
                            else -> Res.string.repeat_off
                        },
                    ),
                    tint = (if (repeatActive) palette.onTonalButton else palette.subtleText)
                        .copy(alpha = if (controlsLocked) 0.45f else 1f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Box(
            modifier = Modifier
                .size(width = sideWidth, height = height)
                .clip(RoundedCornerShape(height / 2f))
                .background(palette.subtlePill)
                .clickable(role = Role.Button) {
                    haptics.play(Haptic.Tap)
                    onOpenOutput()
                },
            contentAlignment = Alignment.Center,
        ) {
            val output = rememberOutputGlyph()
            Icon(
                imageVector = output.icon,
                contentDescription = stringResource(Res.string.audio_output),
                tint = palette.subtleText,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
