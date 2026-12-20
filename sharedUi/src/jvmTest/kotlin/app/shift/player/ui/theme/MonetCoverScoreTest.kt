package app.shift.player.ui.theme

import androidx.compose.ui.graphics.Color
import app.shift.player.ui.graphics.Swatch
import app.shift.player.ui.player.stagePaletteFrom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonetCoverScoreTest {

    @Test
    fun blackAndWhiteCoverWithGreenJpegNoiseStaysNeutralGray() {
        val swatches = listOf(
            Swatch(rgb = 0xFF0B0B0B.toInt(), population = 5000),
            Swatch(rgb = 0xFFEDEDED.toInt(), population = 4200),
            // Dark green compression speck: high HSL saturation, negligible perceptual chroma.
            Swatch(rgb = 0xFF080C09.toInt(), population = 800),
        )
        val result = scoreMonetSeed(swatches)
        assertTrue(result.isNeutral)
        assertTrue(isPerceptuallyNeutral(result.seedColor))
    }

    @Test
    fun blackBackgroundWithSmallRedLogoStaysNeutralGray() {
        val swatches = listOf(
            Swatch(rgb = 0xFF050505.toInt(), population = 9500),
            Swatch(rgb = 0xFFD32F2F.toInt(), population = 500), // 5% red logo
        )
        val result = scoreMonetSeed(swatches)
        assertTrue(result.isNeutral)
        assertTrue(isPerceptuallyNeutral(result.seedColor))
    }

    @Test
    fun colorfulCoverPicksDominantPerceptualHue() {
        val blue = 0xFF0E68B5.toInt()
        val yellow = 0xFFE5C12B.toInt()
        val swatches = listOf(
            Swatch(rgb = blue, population = 7000),
            Swatch(rgb = yellow, population = 2000),
            Swatch(rgb = 0xFF121212.toInt(), population = 1000),
        )
        val result = scoreMonetSeed(swatches)
        assertFalse(result.isNeutral)
        assertEquals(Color(blue), result.seedColor)
    }

    @Test
    fun neutralGrayForProducesExactAchromaticGray() {
        val gray = neutralGrayFor(0xFF080C09.toInt())
        assertEquals(gray.red, gray.green, 0.0001f)
        assertEquals(gray.green, gray.blue, 0.0001f)
    }

    @Test
    fun stagePaletteStaysNeutralWithoutPinkOrBrownDrift() {
        val palette = stagePaletteFrom(Color(0xFFC8C8CC), solidPills = false)
        assertTrue(isPerceptuallyNeutral(palette.base))
        assertTrue(isPerceptuallyNeutral(palette.accentPill))
        assertTrue(isPerceptuallyNeutral(palette.onAccentPill))
    }
}
