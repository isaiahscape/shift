package app.shift.player.ui.replay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import coil3.compose.AsyncImage
import app.shift.player.data.model.artworkAt
import app.shift.player.ui.player.MeshPalette

/**
 * A story fills the window.
 *
 * Its [backdrop] runs to every edge, under the system bars, so there is no
 * band of black around the card on a phone taller than the card was drawn for.
 * The card itself, [content], keeps clear of the bars and the cutout. Upright
 * on a phone it has all of that room: its rows are fixed sizes with weighted
 * gaps between them, and the extra height goes to the gaps. On a window wider
 * than 9:16, a tablet or a phone on its side, it keeps to a 9:16 column in the
 * middle, where filling the width would flatten the type into a strip.
 *
 * [modifier] carries the story's gestures, which are the whole window's: a tap
 * on the right of the screen moves on, wherever the card's own edge falls.
 */
@Composable
internal fun StoryFrame(
    modifier: Modifier = Modifier,
    backdrop: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.fillMaxSize().background(Color(0xFF17171A))) {
        backdrop()
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .windowInsetsPadding(app.shift.player.ui.components.horizontalSafeInsets),
            contentAlignment = Alignment.Center,
        ) {
            val wide = maxWidth / maxHeight > STORY_ASPECT
            Box(
                modifier = if (wide) Modifier.fillMaxHeight().aspectRatio(STORY_ASPECT) else Modifier.fillMaxSize(),
                content = content,
            )
        }
    }
}

@Composable
internal fun Segment(fraction: Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(2.5.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Color.White.copy(alpha = 0.28f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(2.5.dp)
                .background(Color.White),
        )
    }
}

@Composable
internal fun Cover(
    url: String?,
    fallbackText: String,
    size: Dp,
    shape: Shape,
    px: Int,
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
) {
    val base = modifier
        .size(size)
        .let { if (elevated) it.shadow(18.dp, shape, clip = false) else it }
        .clip(shape)
    when {
        url != null -> AsyncImage(
            model = url.artworkAt(px),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = base,
        )
        fallbackText.isNotBlank() -> Box(base) { InitialTile(fallbackText, size, shape) }
        else -> Box(base.background(Color.White.copy(alpha = 0.10f)))
    }
}

/** [this] with every colour turned [degrees] around the wheel, tone untouched. */
internal fun MeshPalette.rotated(degrees: Float): MeshPalette {
    if (degrees == 0f) return this
    return MeshPalette(
        colors.map { color ->
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(color.toArgb(), hsl)
            hsl[0] = (hsl[0] + degrees) % 360f
            Color(ColorUtils.HSLToColor(hsl))
        },
    )
}

/**
 * How much room a story's chrome takes above a card's content: the cross, the
 * segments and the two words, measured rather than guessed at because the
 * chrome is drawn over the pager and cannot push anything down.
 */
internal val CHROME_HEIGHT = 96.dp

/**
 * The widest a story card is let get for its height: past it, on a tablet or a
 * phone on its side, the card is a column of this shape. See [StoryFrame].
 */
private const val STORY_ASPECT = 9f / 16f

/** The share of the width that means "back" — the left edge, as everywhere else. */
internal const val BACK_ZONE = 0.32f
