/*
 * WinDiffuse lyrics physics, held-word glow, edge-melt blur, album tinting,
 * duet response splitting, and waiting dots adapted from isaiahscape/windiffuse
 * (https://github.com/isaiahscape/windiffuse).
 * Licensed under the GNU General Public License v3.0 (see LICENSE and NOTICE).
 */
package app.shift.player.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.data.lyrics.LyricLine
import app.shift.player.data.settings.LyricsAlignment
import app.shift.player.data.settings.LyricsWeight
import app.shift.player.data.settings.WinDiffuseLyricsConfig
import app.shift.player.sharedui.resources.Res
import app.shift.player.sharedui.resources.lyrics_not_available
import app.shift.player.sharedui.resources.no_lyrics_for_track
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.jetbrains.compose.resources.stringResource

/**
 * Tracks whether any synced lyrics surface is actively observing the clock so
 * foreground position polling can tighten from 500 ms to 250 ms only when needed.
 */
object LyricsClockDemand {
    private val count = AtomicInteger(0)
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    fun acquire() {
        if (count.incrementAndGet() > 0) _active.value = true
    }

    fun release() {
        val left = count.decrementAndGet().coerceAtLeast(0)
        if (left == 0) count.set(0)
        _active.value = left > 0
    }
}

/** Physics constants matching windiffuse's WallpaperLyricsOverlay.cs. */
internal object WinDiffusePhysics {
    const val LOOKAHEAD_MS = 150L
    const val LEAD_OMEGA = 24f
    const val MOVE_OMEGA = 14f
    const val SCALE_OMEGA = 12f
    const val STAGGER_SECONDS = 0.05f
    const val INACTIVE_SCALE = 0.94f
    const val EDGE_BLUR_EM = 0.16f
    const val GLOW_BASE = 0.35f
    const val SUNG_DIM_ALPHA = 0.50f
    const val HELD_WORD_THRESHOLD_MS = 350L
    const val HELD_WORD_FADE_MS = 600f
}

/** Single critically-damped spring step (`omega` in rad/s), returning updated `(value, velocity)`. */
internal fun stepCriticallyDampedSpring(
    value: Float,
    velocity: Float,
    target: Float,
    omega: Float,
    dtSec: Float,
): Pair<Float, Float> {
    if (dtSec <= 0f || omega <= 0f) return value to velocity
    val x = value - target
    val e = exp(-omega * dtSec)
    val newX = (x + (velocity + omega * x) * dtSec) * e
    val newV = (velocity - (velocity + omega * x) * omega * dtSec) * e
    return (target + newX) to newV
}

/** Chained critically-damped spring state giving windiffuse's soft S-curve settle. */
internal class WinDiffuseLineSpring(initialY: Float = 0f) {
    var y: Float = initialY
    var velocityY: Float = 0f
    var leadY: Float = initialY
    var leadVelocity: Float = 0f
    var scale: Float = WinDiffusePhysics.INACTIVE_SCALE
    var velocityScale: Float = 0f

    fun step(targetY: Float, targetScale: Float, dtSec: Float) {
        val (nl, nlv) = stepCriticallyDampedSpring(leadY, leadVelocity, targetY, WinDiffusePhysics.LEAD_OMEGA, dtSec)
        leadY = nl
        leadVelocity = nlv
        val (ny, nyv) = stepCriticallyDampedSpring(y, velocityY, leadY, WinDiffusePhysics.MOVE_OMEGA, dtSec)
        y = ny
        velocityY = nyv
        val (ns, nsv) = stepCriticallyDampedSpring(scale, velocityScale, targetScale, WinDiffusePhysics.SCALE_OMEGA, dtSec)
        scale = ns
        velocityScale = nsv
    }
}

/** Distance alpha matching windiffuse's active / overlapping / distant lyric ramp. */
internal fun winDiffuseLineAlpha(distance: Int, overlapping: Boolean = false): Float = when {
    distance == 0 -> 1.0f
    overlapping -> 0.42f
    else -> max(0.12f, 0.34f - 0.07f * (abs(distance) - 1))
}

/** Map [LyricsWeight] to Compose [FontWeight]. */
internal fun LyricsWeight.toComposeWeight(): FontWeight = when (this) {
    LyricsWeight.LIGHT -> FontWeight.Light
    LyricsWeight.REGULAR -> FontWeight.Normal
    LyricsWeight.SEMIBOLD -> FontWeight.SemiBold
    LyricsWeight.BOLD -> FontWeight.Bold
    LyricsWeight.BLACK -> FontWeight.Black
}

/** Map [LyricsAlignment] to Compose [TextAlign] and horizontal [Alignment.Horizontal]. */
internal fun LyricsAlignment.toTextAlign(): TextAlign = when (this) {
    LyricsAlignment.LEFT -> TextAlign.Start
    LyricsAlignment.CENTER -> TextAlign.Center
    LyricsAlignment.RIGHT -> TextAlign.End
}

internal fun LyricsAlignment.toHorizontalAlignment(): Alignment.Horizontal = when (this) {
    LyricsAlignment.LEFT -> Alignment.Start
    LyricsAlignment.CENTER -> Alignment.CenterHorizontally
    LyricsAlignment.RIGHT -> Alignment.End
}

/**
 * Port of windiffuse's `LyricsPalette.LightPaletteColor`: derives a soft, readable
 * light tint from an artwork color using HSV weighted hue with saturation clamped
 * to `[0.12, 0.42]` at `V = 1.0`.
 */
internal fun winDiffuseLightTint(source: Color): Color {
    if (source == Color.Unspecified || source == Color.Transparent) return Color.White
    val r = source.red
    val g = source.green
    val b = source.blue
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val d = maxC - minC
    val v = maxC
    if (v < 0.2f || d <= 0.0001f) return Color.White
    val s = d / maxC
    val h = when (maxC) {
        r -> 60f * (((g - b) / d) % 6f)
        g -> 60f * ((b - r) / d + 2f)
        else -> 60f * ((r - g) / d + 4f)
    }.let { if (it < 0f) it + 360f else it }
    val clampedSat = (s * 0.5f).coerceIn(0.12f, 0.42f)
    return hsvToColor(h, clampedSat, 1f)
}

/** Averages a grid of colors using windiffuse's `(s * v)^2` circular hue weighting. */
internal fun winDiffuseLightTintFromSamples(colors: List<Color>): Color {
    var sumX = 0.0
    var sumY = 0.0
    var sumSat = 0.0
    var totalWeight = 0.0
    for (c in colors) {
        val maxC = max(c.red, max(c.green, c.blue))
        val minC = min(c.red, min(c.green, c.blue))
        val d = maxC - minC
        val v = maxC.toDouble()
        if (v < 0.2) continue
        val s = if (maxC <= 0f) 0.0 else (d / maxC).toDouble()
        val w = (s * v) * (s * v)
        if (w <= 0.0) continue
        val h = if (d <= 0.0001f) {
            0.0
        } else {
            when (maxC) {
                c.red -> 60.0 * (((c.green - c.blue) / d) % 6.0)
                c.green -> 60.0 * ((c.blue - c.red) / d + 2.0)
                else -> 60.0 * ((c.red - c.green) / d + 4.0)
            }.let { if (it < 0.0) it + 360.0 else it }
        }
        val rad = h * PI / 180.0
        sumX += cos(rad) * w
        sumY += sin(rad) * w
        sumSat += s * w
        totalWeight += w
    }
    if (totalWeight < 0.5) return Color.White
    val hue = ((atan2(sumY, sumX) * 180.0 / PI) + 360.0) % 360.0
    val sat = (sumSat / totalWeight).coerceIn(0.12, 0.42).toFloat()
    return hsvToColor(hue.toFloat(), sat, 1f)
}

private fun hsvToColor(h: Float, s: Float, v: Float): Color {
    val c = v * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = v - c
    val (r, g, b) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(r + m, g + m, b + m, 1f)
}

/**
 * Splits trailing parenthetical call-and-response phrases (e.g. "Line text (echo here)")
 * from pure vocalizations ("(oh)", "(yeah)") matching windiffuse's duet splitting rules.
 */
data class SplitLyricLine(val lead: String, val response: String?)

private val VOCALIZATION_TOKENS = setOf(
    "oh", "ooh", "oooh", "ah", "aah", "eh", "uh", "yeah", "yea", "yep",
    "la", "na", "da", "mm", "mmm", "hm", "hmm", "hey", "whoa", "woah", "ay", "ayy",
)

private val RESPONSE_REGEX = Regex("""^(.*?)\s*\(([^()]{2,})\)\s*$""")

internal fun splitResponseParts(text: String): SplitLyricLine {
    val match = RESPONSE_REGEX.matchEntire(text.trim()) ?: return SplitLyricLine(text, null)
    val lead = match.groupValues[1].trim()
    val inside = match.groupValues[2].trim()
    if (lead.isEmpty() || inside.isEmpty()) return SplitLyricLine(text, null)
    val words = inside.lowercase().split(Regex("""[\s,!?.]+""")).filter { it.isNotBlank() }
    val onlyVocalization = words.isNotEmpty() && words.all { it in VOCALIZATION_TOKENS }
    return if (onlyVocalization) SplitLyricLine(text, null) else SplitLyricLine(lead, inside)
}

/** Computes held-word glow swell intensity (0..1) matching windiffuse's Cider/Apple glow curve. */
internal fun heldWordGlow(line: LyricLine, nowMs: Long, glowStrength: Float): Float {
    if (glowStrength <= 0f) return 0f
    val word = line.words.firstOrNull { nowMs in it.startMs..it.endMs }
        ?: line.words.lastOrNull { nowMs >= it.endMs && nowMs - it.endMs <= WinDiffusePhysics.HELD_WORD_FADE_MS }
        ?: return if (line.timeMs <= nowMs) WinDiffusePhysics.GLOW_BASE * glowStrength else 0f
    val duration = (word.endMs - word.startMs).coerceAtLeast(1L)
    return if (nowMs <= word.endMs) {
        val heldFactor = if (duration > WinDiffusePhysics.HELD_WORD_THRESHOLD_MS) {
            ((nowMs - word.startMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        (WinDiffusePhysics.GLOW_BASE + (1f - WinDiffusePhysics.GLOW_BASE) * heldFactor) * glowStrength
    } else {
        val fade = 1f - ((nowMs - word.endMs) / WinDiffusePhysics.HELD_WORD_FADE_MS).coerceIn(0f, 1f)
        WinDiffusePhysics.GLOW_BASE * fade * glowStrength
    }
}

/** Windiffuse-style 3-dot intro/gap breathing indicator. */
@Composable
internal fun WinDiffuseWaitingDots(
    color: Color,
    isPlaying: Boolean,
    reduceAnimation: Boolean,
    modifier: Modifier = Modifier,
) {
    var clockSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying, reduceAnimation) {
        if (!isPlaying || reduceAnimation) return@LaunchedEffect
        var startNanos = 0L
        while (true) {
            withInfiniteAnimationFrameNanos { nanos ->
                if (startNanos == 0L) startNanos = nanos
                clockSec = (nanos - startNanos) / 1_000_000_000f
            }
        }
    }
    Canvas(modifier.height(18.dp).padding(vertical = 4.dp)) {
        val radius = 4.dp.toPx()
        val gap = 14.dp.toPx()
        val cy = size.height / 2f
        val startX = radius + 2.dp.toPx()
        for (i in 0 until 3) {
            val wave = if (reduceAnimation || !isPlaying) {
                0.7f
            } else {
                0.45f + 0.55f * ((sin((clockSec * 2.6f) - i * 0.65f) + 1f) * 0.5f)
            }
            drawCircle(
                color = color.copy(alpha = (0.35f + 0.65f * wave).coerceIn(0f, 1f)),
                radius = radius * (0.85f + 0.25f * wave),
                center = Offset(startX + i * gap, cy),
            )
        }
    }
}

/**
 * Synced inline lyrics panel combining Shift's frame-interpolated [rememberLyricClock]
 * (fixing the 620 ms poll lag), offset-aware seeking, drag-only auto-scroll pause,
 * and windiffuse's visual language (context window / edge-melt blur / album tint /
 * weight / opacity / glow / shadow / alignment / waiting dots / hide when paused).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WinDiffuseLyricsView(
    lines: List<LyricLine>,
    subLines: List<LyricLine>?,
    trackKey: String,
    playhead: LyricPlayhead?,
    isPlaying: Boolean,
    lyricsUnavailable: Boolean,
    lyricsLoadingText: String,
    artworkColor: Color,
    gutter: Dp,
    compact: Boolean,
    reduceAnimation: Boolean,
    reduceDynamicBlur: Boolean,
    onSeekMs: (Long) -> Unit,
    onLongPressLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val config by PlayerSettings.winDiffuseLyrics.collectAsStateWithLifecycle()
    val effectiveTint = remember(artworkColor, config.matchAlbumColors) {
        if (config.matchAlbumColors) winDiffuseLightTint(artworkColor) else Color.White
    }
    val visibilityAlpha by animateFloatAsState(
        targetValue = if (config.hideWhenPaused && !isPlaying) 0f else config.opacity.coerceIn(0.2f, 1f),
        animationSpec = if (reduceAnimation) snap() else tween(260),
        label = "winDiffuseVisibility",
    )

    if (lines.isEmpty()) {
        Box(
            modifier.graphicsLayer { alpha = visibilityAlpha }.padding(horizontal = gutter),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = if (lyricsUnavailable) {
                    stringResource(Res.string.no_lyrics_for_track)
                } else {
                    lyricsLoadingText.ifBlank { stringResource(Res.string.lyrics_not_available) }
                },
                style = MaterialTheme.typography.titleMedium,
                color = effectiveTint.copy(alpha = 0.65f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        return
    }

    // Track user drag explicitly so programmatic auto-scroll animations are never dropped.
    val listState = rememberLazyListState()
    var browsingByDrag by remember { mutableStateOf(false) }
    LaunchedEffect(listState.interactionSource) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> browsingByDrag = true
                is DragInteraction.Stop, is DragInteraction.Cancel -> browsingByDrag = false
            }
        }
    }

    val clock = if (playhead != null) {
        rememberLyricClock(trackKey = trackKey, playhead = playhead, isPlaying = isPlaying, active = true)
    } else {
        null
    }
    val activeIndex by remember(lines, clock, playhead) {
        derivedStateOf {
            val nowMs = (clock?.longValue ?: playhead?.positionMs ?: 0L) + WinDiffusePhysics.LOOKAHEAD_MS
            lines.indexOfLast { it.timeMs <= nowMs }
        }
    }

    // Smooth auto-scroll on line change; snap on initial open.
    LaunchedEffect(activeIndex, browsingByDrag) {
        if (browsingByDrag || activeIndex < 0) return@LaunchedEffect
        val target = (activeIndex - config.contextLines.coerceIn(0, 2)).coerceAtLeast(0)
        if (reduceAnimation) listState.scrollToItem(target) else listState.animateScrollToItem(target)
    }

    val weight = config.fontWeight.toComposeWeight()
    val textAlign = config.alignment.toTextAlign()
    val horizontalAlign = config.alignment.toHorizontalAlignment()
    val baseSize = (if (compact) config.textSizeSp * 0.82f else config.textSizeSp).coerceIn(14f, 40f)
    val lineHeight = (baseSize * 1.28f).sp
    val firstSung = remember(lines) { lines.indexOfFirst { !it.isGap } }
    val showWaitingDots = activeIndex < firstSung && firstSung >= 0

    Column(
        modifier = modifier.graphicsLayer { alpha = visibilityAlpha },
        horizontalAlignment = horizontalAlign,
    ) {
        if (showWaitingDots) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = gutter, vertical = 6.dp),
                contentAlignment = when (config.alignment) {
                    LyricsAlignment.LEFT -> Alignment.CenterStart
                    LyricsAlignment.CENTER -> Alignment.Center
                    LyricsAlignment.RIGHT -> Alignment.CenterEnd
                },
            ) {
                WinDiffuseWaitingDots(
                    color = effectiveTint,
                    isPlaying = isPlaying,
                    reduceAnimation = reduceAnimation,
                )
            }
        }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = gutter, end = gutter, top = 28.dp, bottom = 52.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.14f to Color.Black,
                            0.84f to Color.Black,
                            1.0f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
        ) {
            itemsIndexed(
                items = lines,
                key = { i, line -> "${line.timeMs}_$i" },
            ) { index, line ->
                val dist = if (activeIndex < 0) index + 1 else index - activeIndex
                val isCurrent = dist == 0
                val absDist = abs(dist)
                val targetAlpha = winDiffuseLineAlpha(dist)
                val alpha by animateFloatAsState(
                    targetValue = targetAlpha,
                    animationSpec = if (reduceAnimation) snap() else tween(220),
                    label = "wdAlpha",
                )
                val scale by animateFloatAsState(
                    targetValue = if (isCurrent) 1f else WinDiffusePhysics.INACTIVE_SCALE,
                    animationSpec = if (reduceAnimation) snap() else MaterialTheme.motionScheme.defaultSpatialSpec(),
                    label = "wdScale",
                )
                val blurRadius = if (reduceDynamicBlur || isCurrent) {
                    0.dp
                } else {
                    (min(absDist, config.contextLines.coerceAtLeast(1) + 1) * baseSize * WinDiffusePhysics.EDGE_BLUR_EM * 0.25f).dp
                }
                val glow = if (isCurrent && config.wordSweep && config.glowStrength > 0f) {
                    heldWordGlow(line, clock?.longValue ?: playhead?.positionMs ?: 0L, config.glowStrength)
                } else {
                    0f
                }
                val shadow = when {
                    glow > 0.05f -> Shadow(
                        color = effectiveTint.copy(alpha = (0.55f * glow).coerceIn(0f, 0.85f)),
                        offset = Offset.Zero,
                        blurRadius = 18f * glow + 4f,
                    )
                    config.textShadow -> Shadow(
                        color = Color.Black.copy(alpha = 0.45f),
                        offset = Offset(0f, 2f),
                        blurRadius = 8f,
                    )
                    else -> null
                }
                val split = remember(line.text) { splitResponseParts(line.text) }
                val sub = subLines?.getOrNull(index)?.text?.takeIf { it.isNotBlank() }

                Column(
                    horizontalAlignment = horizontalAlign,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationY = if (isCurrent && config.wordSweep && glow > 0.2f) -1.5f * glow else 0f
                        }
                        .then(if (blurRadius > 0.dp) Modifier.blur(blurRadius) else Modifier)
                        .combinedClickable(
                            onClick = {
                                val offsetMs = playhead?.offsetMsValue ?: 0
                                onSeekMs(adjustedLyricsSeekTarget(line.timeMs, offsetMs))
                            },
                            onLongClick = onLongPressLyrics,
                        ),
                ) {
                    Text(
                        text = split.lead,
                        fontSize = baseSize.sp,
                        lineHeight = lineHeight,
                        fontWeight = if (isCurrent) weight else FontWeight.SemiBold,
                        textAlign = textAlign,
                        color = effectiveTint,
                        style = MaterialTheme.typography.titleLarge.copy(shadow = shadow),
                        modifier = Modifier.fillMaxWidth().graphicsLayer { this.alpha = alpha },
                    )
                    if (split.response != null) {
                        Text(
                            text = split.response,
                            fontSize = (baseSize * 0.78f).sp,
                            lineHeight = (baseSize * 1.02f).sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.End,
                            color = effectiveTint,
                            style = MaterialTheme.typography.bodyLarge.copy(shadow = shadow),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp)
                                .graphicsLayer { this.alpha = (alpha * 0.76f).coerceAtLeast(0.18f) },
                        )
                    }
                    if (sub != null) {
                        Text(
                            text = sub,
                            fontSize = (if (compact) 13f else 14f).sp,
                            lineHeight = (if (compact) 18f else 20f).sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = textAlign,
                            color = effectiveTint,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp)
                                .graphicsLayer { this.alpha = (alpha * 0.78f).coerceAtLeast(0.24f) },
                        )
                    }
                }
            }
        }
    }
}
