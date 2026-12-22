package app.shift.player.playback.output

import app.shift.player.playback.output.UsbPlugSettle.Companion.LIMIT_MS
import app.shift.player.playback.output.UsbPlugSettle.Companion.SETTLE_MS
import app.shift.player.playback.output.UsbPlugSettle.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbPlugSettleTest {
    private val start = 50_000L

    private fun view(
        exclusivePlaying: Boolean = false,
        exclusiveWanted: Boolean = true,
        direct: Boolean = true,
        permitted: Boolean = false,
        awaitingAnswer: Boolean = false,
        androidListed: Boolean = false,
        androidOffersExclusive: Boolean = false,
    ) = UsbPlugSettle.View(
        exclusivePlaying, exclusiveWanted, direct, permitted, awaitingAnswer, androidListed, androidOffersExclusive,
    )

    private fun plugged(id: Int = 1, at: Long = start) = UsbPlugSettle().apply { onAttached(id, at) }

    @Test
    fun withoutAPlugThereIsNothingToDecide() {
        assertEquals(Step.IDLE, UsbPlugSettle().step(start, view(permitted = true)))
    }

    @Test
    fun nothingChangesWhileTheDacMayStillDropOff() {
        val plug = plugged()
        val ready = view(permitted = true, androidListed = true, androidOffersExclusive = true)
        assertEquals(Step.WAIT, plug.step(start, ready))
        assertEquals(Step.WAIT, plug.step(start + SETTLE_MS - 1, ready))
        assertTrue(plug.pending)
    }

    @Test
    fun anAllowedDacIsTakenUpOnce() {
        val plug = plugged()
        assertEquals(Step.REBUILD, plug.step(start + SETTLE_MS, view(permitted = true)))
        assertFalse(plug.pending)
        assertEquals(Step.IDLE, plug.step(start + SETTLE_MS + 250, view(permitted = true)))
    }

    @Test
    fun theSongPlaysOnForAsLongAsTheDialogIsUp() {
        val plug = plugged()
        val asking = view(awaitingAnswer = true, androidListed = true, androidOffersExclusive = true)
        for (after in listOf(SETTLE_MS, LIMIT_MS, 600_000L)) {
            assertEquals(Step.WAIT, plug.step(start + after, asking))
        }
        assertEquals(Step.REBUILD, plug.step(start + 600_250L, view(permitted = true, androidListed = true)))
    }

    @Test
    fun aRefusalGoesOnWithWhatAndroidOffers() {
        val offered = plugged()
        assertEquals(Step.WAIT, offered.step(start + LIMIT_MS, view(awaitingAnswer = true)))
        assertEquals(
            Step.REBUILD,
            offered.step(start + 9_000, view(androidListed = true, androidOffersExclusive = true)),
        )
        val nothing = plugged()
        assertEquals(Step.ROUTE, nothing.step(start + 9_000, view(androidListed = true)))
    }

    @Test
    fun theAndroidEngineWaitsForItsOutputsAndNeverRebuildsWithoutOne() {
        val late = plugged()
        val listed = view(direct = false, androidListed = true)
        assertEquals(Step.WAIT, late.step(start + SETTLE_MS, listed))
        assertEquals(Step.REBUILD, late.step(start + 1_900, listed.copy(androidOffersExclusive = true)))

        val none = plugged()
        assertEquals(Step.WAIT, none.step(start + LIMIT_MS - 1, listed))
        assertEquals(Step.ROUTE, none.step(start + LIMIT_MS, listed))
        assertFalse(none.pending)
    }

    @Test
    fun withBitPerfectOffOnlyTheRouteIsApplied() {
        val plug = plugged()
        val off = view(exclusiveWanted = false, direct = false, permitted = true, androidOffersExclusive = true)
        assertEquals(Step.WAIT, plug.step(start + SETTLE_MS, off))
        assertEquals(Step.ROUTE, plug.step(start + SETTLE_MS + 250, off.copy(androidListed = true)))
    }

    @Test
    fun aDacThatDropsOffAndComesBackMakesOneChange() {
        val plug = plugged(id = 1)
        plug.step(start + 250, view(androidListed = true))
        assertTrue(plug.onDetached(start + 700))
        assertTrue(plug.isUnsettled(start + 800))
        assertEquals(Step.IDLE, plug.step(start + 800, view(permitted = true)))

        plug.onAttached(id = 2, nowMs = start + 1_400)
        // Its time starts over with the second attach.
        assertEquals(Step.WAIT, plug.step(start + SETTLE_MS + 300, view(permitted = true)))
        val change = start + 1_400 + SETTLE_MS
        assertEquals(Step.REBUILD, plug.step(change, view(permitted = true)))
        assertEquals(
            "plug: attaches=2 listed=no allowed=+1500ms change=+2600ms by=rebuild",
            plug.summary(change, Step.REBUILD),
        )
    }

    @Test
    fun theSameDacReportedTwiceDoesNotStartOver() {
        val plug = plugged(id = 7)
        plug.onAttached(id = 7, nowMs = start + 900)
        assertEquals(Step.REBUILD, plug.step(start + SETTLE_MS, view(permitted = true)))
        assertTrue(plug.summary(start + SETTLE_MS, Step.REBUILD).startsWith("plug: attaches=1 "))
    }

    @Test
    fun aSongThatTookTheDacItselfNeedsNoChange() {
        val plug = plugged()
        assertEquals(Step.IDLE, plug.step(start + SETTLE_MS, view(exclusivePlaying = true, permitted = true)))
        assertFalse(plug.pending)
    }

    @Test
    fun playersReplacedMeanwhileGetTimeToTakeTheDacUp() {
        val plug = plugged()
        plug.onPlayersReplaced(start + 1_000)
        assertEquals(Step.WAIT, plug.step(start + SETTLE_MS, view(permitted = true)))
        assertEquals(Step.REBUILD, plug.step(start + 1_000 + SETTLE_MS, view(permitted = true)))
    }

    @Test
    fun anUnplugAfterwardsIsNotPartOfThePlug() {
        val plug = plugged()
        plug.step(start + SETTLE_MS, view(permitted = true))
        assertFalse(plug.onDetached(start + 60_000))
        assertFalse(plug.isUnsettled(start + 60_000))
    }
}
