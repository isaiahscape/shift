package app.shift.player.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.settings.AppSettings
import app.shift.player.ui.components.LocalThinEdges

/**
 * Material 3 Expressive: everything outside Now Playing. Colours come from the
 * Background and Accent colour settings (see [expressiveColors]) and change in
 * place; "Reduce animation" turns every spring into a cut.
 *
 * The player has [PlayerTheme] instead, and nothing here reaches it.
 */
val LocalAppMotionScheme = staticCompositionLocalOf<MotionScheme?> { null }

@Composable
fun ExpressiveTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    val background by AppSettings.appBackground.collectAsStateWithLifecycle()
    val accent by AppSettings.appAccent.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val wallpaper = wallpaperColors(darkTheme)
    val colors = remember(darkTheme, background, accent, wallpaper) {
        expressiveColors(darkTheme, background, accent, wallpaper)
    }
    val motion = remember(reduceAnimation) {
        if (reduceAnimation) StillMotionScheme else MotionScheme.expressive()
    }
    MaterialTheme(
        colorScheme = colors,
        motionScheme = motion,
        shapes = ExpressiveShapes,
        typography = ExpressiveTypography,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides colors.onBackground,
            LocalThinEdges provides false,
            LocalAppMotionScheme provides motion,
            content = content,
        )
    }
}

/** Android 12's colours off the wallpaper, or null before it. A new wallpaper restarts the activity. */
@Composable
private fun wallpaperColors(dark: Boolean): ColorScheme? {
    if (!AppSettings.hasWallpaperColours) return null
    val context = LocalContext.current
    return remember(context, dark) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
}

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/** "Reduce animation": everything arrives at once. */
private object StillMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}

/**
 * One weight of a variable font file: [weight] is the step the type scale
 * asks for, [drawn] the weight the file is set to draw at it.
 */
@OptIn(ExperimentalTextApi::class)
internal fun cut(font: Int, weight: FontWeight, drawn: FontWeight = weight) = Font(
    resId = font,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(drawn.weight)),
)

/**
 * Google Sans Flex: every word in the app, titles and running text alike. One
 * file holds every weight; scripts it lacks fall back to the phone's own font.
 */
val GoogleSansFlex = FontFamily(
    cut(R.font.google_sans_flex, FontWeight.W400),
    cut(R.font.google_sans_flex, FontWeight.W500),
    cut(R.font.google_sans_flex, FontWeight.W600),
    cut(R.font.google_sans_flex, FontWeight.W700),
    cut(R.font.google_sans_flex, FontWeight.W800),
)

private fun title(size: Int, line: Int, weight: FontWeight, spacing: Float = 0f) =
    styled(GoogleSansFlex, size, line, weight, spacing)

private fun text(size: Int, line: Int, weight: FontWeight, spacing: Float = 0f) =
    styled(GoogleSansFlex, size, line, weight, spacing)

private fun styled(family: FontFamily, size: Int, line: Int, weight: FontWeight, spacing: Float) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = spacing.sp,
)

/**
 * The sizes the screens were laid out for. The emphasized styles carry page
 * titles, names and the main button.
 */
private val ExpressiveTypography = Typography(
    displayLarge = title(36, 42, FontWeight.W700),
    displayMedium = title(34, 40, FontWeight.W700),
    displaySmall = title(32, 38, FontWeight.W700),
    headlineLarge = title(30, 36, FontWeight.W700),
    headlineMedium = title(24, 30, FontWeight.W700),
    headlineSmall = title(22, 28, FontWeight.W600),
    titleLarge = title(20, 26, FontWeight.W600),
    titleMedium = title(16, 22, FontWeight.W600),
    titleSmall = title(14, 20, FontWeight.W600),
    bodyLarge = text(16, 22, FontWeight.W400),
    bodyMedium = text(14, 20, FontWeight.W400),
    bodySmall = text(12, 16, FontWeight.W400, 0.1f),
    labelLarge = title(14, 20, FontWeight.W600, 0.1f),
    labelMedium = title(12, 16, FontWeight.W600, 0.2f),
    labelSmall = title(11, 14, FontWeight.W600, 0.2f),
    displayLargeEmphasized = title(36, 42, FontWeight.W800),
    displayMediumEmphasized = title(34, 40, FontWeight.W800),
    displaySmallEmphasized = title(32, 38, FontWeight.W800),
    headlineLargeEmphasized = title(30, 36, FontWeight.W800),
    headlineMediumEmphasized = title(24, 30, FontWeight.W800),
    headlineSmallEmphasized = title(22, 28, FontWeight.W700),
    titleLargeEmphasized = title(20, 26, FontWeight.W700),
    titleMediumEmphasized = title(16, 22, FontWeight.W700),
    titleSmallEmphasized = title(14, 20, FontWeight.W700),
    bodyLargeEmphasized = text(16, 22, FontWeight.W600),
    bodyMediumEmphasized = text(14, 20, FontWeight.W600),
    bodySmallEmphasized = text(12, 16, FontWeight.W600, 0.1f),
    labelLargeEmphasized = title(14, 20, FontWeight.W700, 0.1f),
    labelMediumEmphasized = title(12, 16, FontWeight.W700, 0.2f),
    labelSmallEmphasized = title(11, 14, FontWeight.W700, 0.2f),
)
