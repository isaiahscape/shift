package app.shift.player.ui.player

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class OpenSleeveTest {
    private val gap = 20.dp
    private val credits = 60.dp

    private fun assertDp(expected: Float, actual: Dp) = assertEquals(expected, actual.value, 0.01f)

    @Test
    fun aTallScreenKeepsTheCreditsOnTheControlsAndCentresTheSleeveAbove() {
        val sleeve = openSleeve(boxWidth = 363.dp, boxHeight = 503.dp, gap, credits)
        assertDp(363f, sleeve.artSize)
        assertDp(443f, sleeve.titleTop)
        assertDp(30f, sleeve.artTop)
        // As much room above the sleeve as is over between it and the credits.
        assertDp(sleeve.artTop.value + gap.value, sleeve.titleTop - sleeve.artTop - sleeve.artSize)
    }

    @Test
    fun withNoHeightToSpareTheBlockFillsTheBox() {
        val sleeve = openSleeve(boxWidth = 363.dp, boxHeight = 443.dp, gap, credits)
        assertDp(363f, sleeve.artSize)
        assertDp(0f, sleeve.artTop)
        assertDp(383f, sleeve.titleTop)
    }

    @Test
    fun aShortBoxShrinksTheSleeveInsteadOfCoveringTheControls() {
        val sleeve = openSleeve(boxWidth = 560.dp, boxHeight = 400.dp, gap, credits)
        assertDp(320f, sleeve.artSize)
        assertDp(0f, sleeve.artTop)
        assertDp(340f, sleeve.titleTop)
    }

    @Test
    fun aBoxTooSmallForAnyArtworkNeverGoesNegative() {
        val sleeve = openSleeve(boxWidth = 300.dp, boxHeight = 50.dp, gap, credits)
        assertDp(0f, sleeve.artSize)
        assertDp(0f, sleeve.artTop)
        assertDp(20f, sleeve.titleTop)
    }
}
