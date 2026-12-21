package app.shift.player.playback.smart

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Mix it's shape: its curves, its clean-up of bad values, its stored form and its presets. */
class MixItTest {

    private val shape = MixItShape().sanitized()

    @Test
    fun songOneIsFullBeforeItsFadeAndSilentAfter() {
        assertEquals(1f, MixItCurves.outGain(shape, 0f), 1e-6f)
        assertEquals(1f, MixItCurves.outGain(shape, shape.outFadeStart), 1e-6f)
        assertEquals(0f, MixItCurves.outGain(shape, shape.outFadeEnd), 1e-6f)
        assertEquals(0f, MixItCurves.outGain(shape, 1f), 1e-6f)
    }

    @Test
    fun songTwoIsSilentBeforeItsFadeAndFullAfter() {
        assertEquals(0f, MixItCurves.inGain(shape, 0f), 1e-6f)
        assertEquals(0f, MixItCurves.inGain(shape, shape.inFadeStart - 0.01f), 1e-6f)
        assertEquals(1f, MixItCurves.inGain(shape, shape.inFadeEnd), 1e-6f)
        assertEquals(1f, MixItCurves.inGain(shape, 1f), 1e-6f)
    }

    @Test
    fun curvesNeverTurnBack() {
        var lastOut = 2f
        var lastIn = -1f
        for (i in 0..200) {
            val p = i / 200f
            val out = MixItCurves.outGain(shape, p)
            val into = MixItCurves.inGain(shape, p)
            assertTrue(out <= lastOut + 1e-6f, "Song 1 rose at $p")
            assertTrue(into >= lastIn - 1e-6f, "Song 2 fell at $p")
            lastOut = out
            lastIn = into
        }
    }

    @Test
    fun matchingFadesKeepEqualPower() {
        val same = MixItShape(outFadeStart = 0.2f, outFadeEnd = 0.8f, inFadeStart = 0.2f, inFadeEnd = 0.8f).sanitized()
        for (i in 0..50) {
            val p = 0.2f + 0.6f * i / 50f
            val power = MixItCurves.outGain(same, p).let { it * it } + MixItCurves.inGain(same, p).let { it * it }
            assertTrue(abs(power - 1f) < 1e-3f, "power $power at $p")
        }
    }

    @Test
    fun badProgressReadsAsTheStart() {
        assertEquals(1f, MixItCurves.outGain(shape, Float.NaN), 1e-6f)
        assertEquals(0f, MixItCurves.inGain(shape, Float.NaN), 1e-6f)
    }

    @Test
    fun sanitizedFixesBrokenValues() {
        val broken = MixItShape(
            outFadeStart = Float.NaN,
            outFadeEnd = -3f,
            inFadeStart = 0.99f,
            inFadeEnd = 0.2f,
            swapAt = Float.POSITIVE_INFINITY,
        ).sanitized()
        assertTrue(broken.outFadeStart in 0f..1f)
        assertTrue(broken.outFadeEnd - broken.outFadeStart >= MixItShape.MIN_GAP - 1e-6f)
        assertTrue(broken.inFadeStart <= 1f - MixItShape.MIN_GAP + 1e-6f)
        assertTrue(broken.inFadeEnd - broken.inFadeStart >= MixItShape.MIN_GAP - 1e-6f)
        assertTrue(broken.inFadeEnd <= 1f)
        assertTrue(broken.swapAt!! in MixItShape.SWAP_MIN..MixItShape.SWAP_MAX)
    }

    @Test
    fun automaticSwapFollowsTheFadesAndStaysInRange() {
        assertEquals(0.5f, autoSwapAt(0.2f, 0.8f, 0.2f, 0.8f), 1e-6f)
        assertEquals(MixItShape.SWAP_MIN, autoSwapAt(0f, 0.06f, 0f, 0.06f), 1e-6f)
        assertEquals(MixItShape.SWAP_MAX, autoSwapAt(0.94f, 1f, 0.94f, 1f), 1e-6f)
        assertEquals(0.5f, autoSwapAt(Float.NaN, 1f, 0f, 1f), 1e-6f)
        val manual = MixItShape(swapAt = 0.3f)
        assertEquals(0.3f, manual.effectiveSwapAt, 1e-6f)
    }

    @Test
    fun storedFormRoundTrips() {
        val edited = MixItShape(
            length = MixItLength.BARS_16,
            outFadeStart = 0.3f,
            outFadeEnd = 0.7f,
            inFadeStart = 0.1f,
            inFadeEnd = 0.5f,
            outEffect = MixItOutEffect.ECHO,
            inEffect = MixItInEffect.HIGH_PASS,
            bassSwap = false,
            swapAt = 0.4f,
        )
        assertEquals(edited.sanitized(), MixItCodec.decode(MixItCodec.encode(edited)))
        val preset = MixItPreset.FILTER_RIDE.shape(MixItLength.BARS_8)
        assertEquals(preset, MixItCodec.decode(MixItCodec.encode(preset)))
    }

    @Test
    fun damagedStoredFormGivesTheDefault() {
        val default = MixItShape().sanitized()
        assertEquals(default, MixItCodec.decode(null))
        assertEquals(default, MixItCodec.decode(""))
        assertEquals(default, MixItCodec.decode("not json"))
        assertEquals(default, MixItCodec.decode("[1,2]"))
    }

    @Test
    fun unknownFieldsAndValuesAreIgnored() {
        val read = MixItCodec.decode("""{"length":"BARS_99","outEffect":"BACKSPIN","future":true,"outFadeStart":0.4}""")
        assertEquals(MixItLength.AUTO, read.length)
        assertEquals(MixItOutEffect.FADE, read.outEffect)
        assertEquals(0.4f, read.outFadeStart, 1e-6f)
    }

    @Test
    fun everyPresetIsAValidShapeThatKeepsTheLength() {
        for (preset in MixItPreset.entries) {
            val s = preset.shape(MixItLength.BARS_16)
            assertEquals(s, s.sanitized(), "$preset")
            assertEquals(MixItLength.BARS_16, s.length)
            assertEquals(preset, s.preset)
        }
        assertNull(MixItShape().preset)
    }
}
