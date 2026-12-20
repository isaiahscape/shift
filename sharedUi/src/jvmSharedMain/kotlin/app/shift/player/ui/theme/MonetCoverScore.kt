package app.shift.player.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.shift.player.ui.graphics.Swatch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Perceptual Monet-style cover seed selection using CIE L*a*b* chroma and
 * whole-image hue-bucket proportion instead of filtered HSL saturation.
 *
 * Mirrors Google's material-color-utilities `Score` rules (CUTOFF_CHROMA = 5,
 * CUTOFF_EXCITED_PROPORTION = 0.01, ±15° hue window, TARGET_CHROMA = 48,
 * 0.7 proportion / 0.3–0.1 chroma weighting) with an added whole-image
 * neutrality guard so black-and-white art with JPEG noise or a black cover
 * carrying a small colored logo stays crisp neutral gray.
 */
internal data class MonetSeedResult(
    val seedColor: Color,
    val isNeutral: Boolean,
    val chromaticProportion: Double,
)

private const val TARGET_CHROMA = 48.0
private const val WEIGHT_PROPORTION = 0.7
private const val WEIGHT_CHROMA_ABOVE = 0.3
private const val WEIGHT_CHROMA_BELOW = 0.1
private const val CUTOFF_CHROMA = 5.0
private const val CUTOFF_EXCITED_PROPORTION = 0.01
private const val HUE_WINDOW = 15
internal const val DEFAULT_NEUTRAL_CHROMATIC_CUTOFF = 0.08
internal const val NEUTRAL_COLOR_MAX_CHROMA = 6.0

private const val WHITE_X = 0.95047
private const val WHITE_Z = 1.08883
private const val EPSILON = 216.0 / 24389.0
private const val KAPPA = 24389.0 / 27.0

private val NEUTRAL_ACCENT = Color(0xFFC8C8CC)

internal fun scoreMonetSeed(
    swatches: List<Swatch>,
    neutralChromaticCutoff: Double = DEFAULT_NEUTRAL_CHROMATIC_CUTOFF,
): MonetSeedResult {
    val totalPopulation = swatches.sumOf { it.population.coerceAtLeast(0).toLong() }
    if (totalPopulation <= 0L) {
        return MonetSeedResult(seedColor = NEUTRAL_ACCENT, isNeutral = true, chromaticProportion = 0.0)
    }

    val hueProportions = DoubleArray(360)
    val candidates = ArrayList<ScoredSwatch>(swatches.size)
    var chromaticPopulation = 0L

    for (swatch in swatches) {
        if (swatch.population <= 0) continue
        val lch = rgbToLch(swatch.rgb)
        if (lch.chroma < CUTOFF_CHROMA) continue
        chromaticPopulation += swatch.population.toLong()
        val proportion = swatch.population.toDouble() / totalPopulation.toDouble()
        val hueBucket = ((lch.hueDeg.roundToInt() % 360) + 360) % 360
        hueProportions[hueBucket] += proportion
        candidates.add(ScoredSwatch(swatch.rgb, lch.chroma, hueBucket))
    }

    val chromaticProportion = chromaticPopulation.toDouble() / totalPopulation.toDouble()
    if (candidates.isEmpty() || chromaticProportion < neutralChromaticCutoff) {
        return MonetSeedResult(
            seedColor = NEUTRAL_ACCENT,
            isNeutral = true,
            chromaticProportion = chromaticProportion,
        )
    }

    var bestRgb = 0
    var bestScore = Double.NEGATIVE_INFINITY
    for (candidate in candidates) {
        var excitedProportion = 0.0
        for (delta in -HUE_WINDOW..HUE_WINDOW) {
            excitedProportion += hueProportions[(candidate.hueBucket + delta + 360) % 360]
        }
        if (excitedProportion < CUTOFF_EXCITED_PROPORTION) continue
        val proportionScore = excitedProportion * 100.0 * WEIGHT_PROPORTION
        val chromaWeight = if (candidate.chroma < TARGET_CHROMA) WEIGHT_CHROMA_BELOW else WEIGHT_CHROMA_ABOVE
        val chromaScore = (candidate.chroma - TARGET_CHROMA) * chromaWeight
        val score = proportionScore + chromaScore
        if (score > bestScore) {
            bestScore = score
            bestRgb = candidate.rgb
        }
    }

    return if (bestScore.isFinite()) {
        MonetSeedResult(
            seedColor = Color(bestRgb).copy(alpha = 1f),
            isNeutral = false,
            chromaticProportion = chromaticProportion,
        )
    } else {
        MonetSeedResult(
            seedColor = NEUTRAL_ACCENT,
            isNeutral = true,
            chromaticProportion = chromaticProportion,
        )
    }
}

/** True when [color]'s perceptual CIE L*a*b* chroma is low enough to read as gray/neutral. */
internal fun isPerceptuallyNeutral(color: Color, maxChroma: Double = NEUTRAL_COLOR_MAX_CHROMA): Boolean =
    rgbToLch(color.toArgb()).chroma < maxChroma

/** Returns a pure sRGB gray (`R == G == B`) matching the perceived brightness of [rgb]. */
internal fun neutralGrayFor(rgb: Int): Color {
    val r = linearChannel(((rgb ushr 16) and 0xFF) / 255.0)
    val g = linearChannel(((rgb ushr 8) and 0xFF) / 255.0)
    val b = linearChannel((rgb and 0xFF) / 255.0)
    val luminance = 0.2126729 * r + 0.7151522 * g + 0.0721750 * b
    val srgb = encodeChannel(luminance).toFloat().coerceIn(0f, 1f)
    return Color(srgb, srgb, srgb, 1f)
}

private data class ScoredSwatch(val rgb: Int, val chroma: Double, val hueBucket: Int)

private data class Lch(val lightness: Double, val chroma: Double, val hueDeg: Double)

private fun rgbToLch(rgb: Int): Lch {
    val r = linearChannel(((rgb ushr 16) and 0xFF) / 255.0)
    val g = linearChannel(((rgb ushr 8) and 0xFF) / 255.0)
    val b = linearChannel((rgb and 0xFF) / 255.0)
    val x = (0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / WHITE_X
    val y = 0.2126729 * r + 0.7151522 * g + 0.0721750 * b
    val z = (0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / WHITE_Z
    val fx = labF(x)
    val fy = labF(y)
    val fz = labF(z)
    val l = 116.0 * fy - 16.0
    val a = 500.0 * (fx - fy)
    val labB = 200.0 * (fy - fz)
    val chroma = hypot(a, labB)
    val hue = ((atan2(labB, a) * 180.0 / PI) + 360.0) % 360.0
    return Lch(lightness = l, chroma = chroma, hueDeg = hue)
}

private fun linearChannel(value: Double): Double =
    if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)

private fun encodeChannel(linear: Double): Double =
    if (linear <= 0.0031308) linear * 12.92 else 1.055 * linear.pow(1.0 / 2.4) - 0.055

private fun labF(value: Double): Double =
    if (value > EPSILON) value.pow(1.0 / 3.0) else (KAPPA * value + 16.0) / 116.0
