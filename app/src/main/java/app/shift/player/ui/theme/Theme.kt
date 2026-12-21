package app.shift.player.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.shift.player.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.data.settings.AppBackground
import app.shift.player.data.settings.AppFont
import app.shift.player.data.settings.AppSettings
import app.shift.player.ui.components.LocalThinEdges

// Apple Music's signature red. No longer the primary accent, but kept for the
// spots (Replay's rank badge) that want that specific red regardless of theme.
val AccentRed = Color(0xFFFA2D48)

private val DarkColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF2C2C2E),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFD1D1D6),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF242426),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFFAEAEB2),
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF1C1C1E),
    onTertiaryContainer = Color.White,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF0D0D0F),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1C1C1E),
    onSurfaceVariant = Color(0xFF8E8E93),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0D0D0F),
    surfaceContainer = Color(0xFF141416),
    surfaceContainerHigh = Color(0xFF1C1C1E),
    surfaceContainerHighest = Color(0xFF242426),
    outline = Color(0xFF2C2C2E),
)

// Pure black on OLED panels while preserving readable outlines and on-surface text.
private val AmoledColors = DarkColors.copy(
    surface = Color.Black,
    surfaceVariant = Color.Black,
    surfaceContainer = Color.Black,
    surfaceContainerLow = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerHigh = Color.Black,
    surfaceContainerHighest = Color.Black,
    surfaceDim = Color.Black,
    surfaceBright = Color.Black,
)

private val LightColors = lightColorScheme(
    primary = Color.Black,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5E5EA),
    onPrimaryContainer = Color.Black,
    secondary = Color(0xFF3A3A3C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFECECF0),
    onSecondaryContainer = Color.Black,
    tertiary = Color(0xFF636366),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF2F2F7),
    onTertiaryContainer = Color.Black,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color(0xFFF7F7F9),
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFF2F2F7),
    onSurfaceVariant = Color(0xFF6E6E73),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F7F9),
    surfaceContainer = Color(0xFFF2F2F7),
    surfaceContainerHigh = Color(0xFFECECF0),
    surfaceContainerHighest = Color(0xFFE5E5EA),
    outline = Color(0xFFE5E5EA),
)

/**
 * Google Sans Flex, drawn one weight lighter than it is asked for.
 *
 * The type scale was set against Apple Music's screens, where every weight
 * came out a step heavier than the same text there. The shift is made once,
 * in the family, so it reaches the type scale and every weight set in place
 * alike and keeps the steps between them: Heavy draws Bold, Bold draws
 * Semibold, Semibold draws Medium, Medium draws Regular. Regular stays
 * Regular. A FontWeight in this app therefore names the step it sits at in
 * the scale, not the weight it draws. One variable file draws them all.
 */
val ShiftSans = FontFamily(
    cut(R.font.google_sans_flex, FontWeight.W400),
    cut(R.font.google_sans_flex, FontWeight.W500, drawn = FontWeight.W400),
    cut(R.font.google_sans_flex, FontWeight.W600, drawn = FontWeight.W500),
    cut(R.font.google_sans_flex, FontWeight.W700, drawn = FontWeight.W600),
    cut(R.font.google_sans_flex, FontWeight.W800, drawn = FontWeight.W700),
)

/*
 * Letter spacing measured off Apple Music's own screens: the spacing the
 * font needs, at the weight it draws, to set a line to the
 * width Apple sets it. Apple sets text under 20pt in SF Pro Text, which is
 * spaced looser than Display, so the small sizes open up — about +0.25 to
 * +0.4 at 12 to 14 — and the spacing closes as the size grows, to just under
 * nothing for semibold titles at 18 to 24. The large titles had nothing to
 * measure against and follow the same trend.
 */
private val ShiftTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = 0.05.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp, letterSpacing = 0.3.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp, letterSpacing = 0.25.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp, letterSpacing = 0.3.sp),
).withFamily(ShiftSans)

/**
 * Google Sans Flex with each weight drawn as asked, Heavy included: the
 * heavier look the app first shipped with. Kept for [AppFont.LEGACY].
 */
val ShiftSansLegacy = FontFamily(
    cut(R.font.google_sans_flex, FontWeight.W400),
    cut(R.font.google_sans_flex, FontWeight.W500),
    cut(R.font.google_sans_flex, FontWeight.W600),
    cut(R.font.google_sans_flex, FontWeight.W700),
    cut(R.font.google_sans_flex, FontWeight.W800),
)

// Heavy, tight typography — the original scale [AppFont.LEGACY] restores.
private val LegacyTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = (-0.2).sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp),
).withFamily(ShiftSansLegacy)

/** Applies [family] to every style in the scale, so nothing is left on Roboto. */
private fun Typography.withFamily(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

/**
 * The app's root theme: [ExpressiveTheme], with what [PlayerTheme] needs laid by
 * for Now Playing to pick up.
 */
@Composable
fun ShiftTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    font: AppFont = AppFont.DEFAULT,
    content: @Composable () -> Unit,
) {
    val background by AppSettings.appBackground.collectAsStateWithLifecycle()
    // What the AMOLED theme was: Dark on black.
    val amoled = darkTheme && background == AppBackground.BLACK_AND_WHITE
    CompositionLocalProvider(LocalPlayerLook provides PlayerLook(darkTheme, amoled, font)) {
        ExpressiveTheme(darkTheme, content)
    }
}

/** What [PlayerTheme] needs from the settings, read once at the root. */
@Immutable
private data class PlayerLook(val darkTheme: Boolean, val amoled: Boolean, val font: AppFont)

private val LocalPlayerLook = staticCompositionLocalOf { PlayerLook(true, false, AppFont.DEFAULT) }

/**
 * The look Now Playing has, whatever the app around it is drawn in: this colour
 * scheme, this type scale, Material's baseline shapes and 1.3's timings. Goes
 * around the player and everything opened from it; nested inside itself it
 * changes nothing. [PlayerComposeBehaviour] holds what a theme cannot.
 */
@Composable
fun PlayerTheme(content: @Composable () -> Unit) {
    val look = LocalPlayerLook.current
    val scheme = if (look.amoled) AmoledColors else if (look.darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = scheme,
        motionScheme = PlayerMotionScheme,
        shapes = PlayerShapes,
        typography = when (look.font) {
            AppFont.DEFAULT -> ShiftTypography
            AppFont.LEGACY -> LegacyTypography
        },
    ) {
        CompositionLocalProvider(
            LocalContentColor provides scheme.onBackground,
            LocalThinEdges provides true,
            content = content,
        )
    }
}

private val PlayerShapes = Shapes()

/**
 * Material 1.3's fixed timings in place of the springs later versions settle
 * on: 300 ms for what moves, 100 ms for what only fades or ticks. A sheet
 * leaves on the fast effects one, so that is a move here.
 */
private object PlayerMotionScheme : MotionScheme {
    private val move = tween<Any>(durationMillis = 300, easing = FastOutSlowInEasing)
    private val tick = tween<Any>(durationMillis = 100)

    @Suppress("UNCHECKED_CAST")
    override fun <T> defaultSpatialSpec() = move as FiniteAnimationSpec<T>

    @Suppress("UNCHECKED_CAST")
    override fun <T> fastSpatialSpec() = tick as FiniteAnimationSpec<T>

    @Suppress("UNCHECKED_CAST")
    override fun <T> slowSpatialSpec() = move as FiniteAnimationSpec<T>

    @Suppress("UNCHECKED_CAST")
    override fun <T> defaultEffectsSpec() = tick as FiniteAnimationSpec<T>

    @Suppress("UNCHECKED_CAST")
    override fun <T> fastEffectsSpec() = move as FiniteAnimationSpec<T>

    @Suppress("UNCHECKED_CAST")
    override fun <T> slowEffectsSpec() = tick as FiniteAnimationSpec<T>
}

/**
 * Draws the status and navigation bar glyphs dark or light.
 *
 * `enableEdgeToEdge()` decides this from the *system* dark-mode setting, which
 * is the wrong input the moment the in-app theme disagrees with it: Light theme
 * on a phone in dark mode left white icons on a white bar, invisible. The bars
 * have to follow the content the app is actually painting. The player supplies
 * its own stable light-icon value and paints contrast behind it; every other
 * surface follows the theme. Hence a parameter rather than reading it here.
 */
@Composable
fun SystemBarIcons(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = findWindow(view) ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
    }
}

