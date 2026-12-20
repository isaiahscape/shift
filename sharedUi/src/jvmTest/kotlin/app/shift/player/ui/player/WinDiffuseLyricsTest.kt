package app.shift.player.ui.player

import androidx.compose.ui.graphics.Color
import app.shift.player.data.lyrics.LyricLine
import app.shift.player.data.lyrics.LyricWord
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WinDiffuseLyricsTest {

    @Test
    fun criticallyDampedSpringSettlesWithoutOvershoot() {
        val spring = WinDiffuseLineSpring(initialY = 0f)
        repeat(90) {
            spring.step(targetY = 100f, targetScale = 1f, dtSec = 1f / 60f)
            assertTrue(spring.y <= 100.5f, "Overshot target: ${spring.y}")
        }
        assertTrue(abs(100f - spring.y) < 0.5f)
        assertTrue(abs(1f - spring.scale) < 0.01f)
    }

    @Test
    fun lineAlphaFollowsWindiffuseDistanceRamp() {
        assertEquals(1.0f, winDiffuseLineAlpha(0))
        assertEquals(0.42f, winDiffuseLineAlpha(1, overlapping = true))
        assertEquals(0.34f, winDiffuseLineAlpha(1))
        assertEquals(0.27f, winDiffuseLineAlpha(2), 0.001f)
        assertEquals(0.12f, winDiffuseLineAlpha(10))
    }

    @Test
    fun splitResponsePartsSeparatesPhrasesFromVocalizations() {
        val phrase = splitResponseParts("Don't stop now (keep on moving)")
        assertEquals("Don't stop now", phrase.lead)
        assertEquals("keep on moving", phrase.response)

        val vocal = splitResponseParts("Hold me tight (yeah ooh)")
        assertEquals("Hold me tight (yeah ooh)", vocal.lead)
        assertNull(vocal.response)
    }

    @Test
    fun lightPaletteTintStaysReadableAndBright() {
        val redTint = winDiffuseLightTint(Color(0xFFC8102E))
        assertTrue(redTint.red >= 0.99f)
        assertTrue(redTint.green in 0.55f..0.90f)
        assertEquals(Color.White, winDiffuseLightTint(Color(0xFF101010)))
    }

    @Test
    fun heldWordGlowSwellsOnLongWords() {
        val line = LyricLine(
            timeMs = 1_000L,
            text = "Shine on",
            words = listOf(LyricWord(1_000L, 2_000L, "Shine")),
        )
        val startGlow = heldWordGlow(line, 1_000L, 1f)
        val midGlow = heldWordGlow(line, 1_800L, 1f)
        val tailGlow = heldWordGlow(line, 2_500L, 1f)
        assertTrue(midGlow > startGlow)
        assertTrue(tailGlow < startGlow)
        assertEquals(0f, heldWordGlow(line, 1_800L, 0f))
    }
}
