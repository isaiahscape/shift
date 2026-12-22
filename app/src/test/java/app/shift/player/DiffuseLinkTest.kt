package app.shift.player

import app.shift.player.ui.player.DiffuseLink
import app.shift.player.ui.player.DiffuseLink.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiffuseLinkTest {
    @Test
    fun onlyTheInstallThatRefusedIsPassedOver() {
        assertEquals(State.MISSING, DiffuseLink.stateOf(install = null, refused = null))
        assertEquals(State.MISSING, DiffuseLink.stateOf(install = null, refused = 5L))
        assertEquals(State.READY, DiffuseLink.stateOf(install = 5L, refused = null))
        assertEquals(State.REFUSED, DiffuseLink.stateOf(install = 5L, refused = 5L))
        // Updated since.
        assertEquals(State.READY, DiffuseLink.stateOf(install = 6L, refused = 5L))
    }

    @Test
    fun silenceFromAnInstallThatNeverAnsweredIsARefusal() {
        assertTrue(DiffuseLink.refuses(started = null, install = 5L, answered = null))
        assertTrue(DiffuseLink.refuses(started = null, install = 6L, answered = 5L))
    }

    @Test
    fun oneMissedStartOfAnInstallThatHasAnsweredIsNot() {
        assertFalse(DiffuseLink.refuses(started = null, install = 5L, answered = 5L))
    }

    @Test
    fun anErrorOrAPictureIsNeverARefusal() {
        assertFalse(DiffuseLink.refuses(started = false, install = 5L, answered = null))
        assertFalse(DiffuseLink.refuses(started = true, install = 5L, answered = null))
    }
}
