package app.shift.player.playback.audio.bitperfect

import app.shift.player.playback.audio.bitperfect.SystemVolumeFollower.Companion.SETTLE_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone's volume on Direct USB: followed, but never a loud surprise. Ten volume steps. */
class SystemVolumeFollowerTest {
    private val press = 0.1f
    private val later = SETTLE_MS + 1

    private fun SystemVolumeFollower.at(phone: Float, ms: Long) = follow(phone, press, ms)

    /** A phone that was at [phone] and took the first request to come down to 0.4. */
    private fun started(phone: Float = 1f) = SystemVolumeFollower(0.4f, 0L).apply {
        val first = at(phone, 0)
        if (first.lowerPhone) {
            expect(first.level)
            at(first.level, 0)
        }
    }

    @Test
    fun aLoudPhoneIsTurnedDownBeforeItIsHeard() {
        val follower = SystemVolumeFollower(0.4f, 0L)
        val first = follower.at(1f, 0)
        assertEquals(0.4f, first.level)
        assertTrue(first.lowerPhone)
        follower.expect(0.4f)
        val next = follower.at(0.4f, 0)
        assertEquals(0.4f, next.level)
        assertFalse(next.lowerPhone)
        assertFalse("Shift's own change", next.byListener)
    }

    @Test
    fun aQuieterPhoneIsLeftAsItIs() {
        val step = SystemVolumeFollower(0.4f, 0L).at(0.2f, 0)
        assertEquals(SystemVolumeFollower.Step(0.2f), step)
    }

    @Test
    fun aJumpWhileAndroidSettlesIsTurnedDownButAKeyPressIsNot() {
        val follower = started()
        val press = follower.at(0.5f, 500)
        assertEquals(0.5f, press.level)
        assertTrue(press.byListener)
        val jump = follower.at(1f, 1_000)
        assertEquals(0.5f, jump.level)
        assertTrue(jump.lowerPhone)
    }

    @Test
    fun onceSettledTheListenerIsFollowedAnywhere() {
        val follower = started()
        val step = follower.at(1f, later)
        assertEquals(1f, step.level)
        assertTrue(step.byListener)
        assertFalse(step.lowerPhone)
        assertFalse("the same volume is no change", follower.at(1f, later + 1).byListener)
    }

    @Test
    fun aPhoneThatRefusesIsPlayedAtTheStartLevelUntilItHasComeDown() {
        val follower = SystemVolumeFollower(0.4f, 0L)
        val asked = (0L..9L).count { follower.at(1f, later + it).lowerPhone }
        assertEquals("asked a few times, not for ever", 3, asked)
        assertEquals(0.4f, follower.at(1f, later + 20).level)
        follower.at(0.3f, later + 30)
        assertEquals(0.9f, follower.at(0.9f, later + 40).level)
    }

    @Test
    fun aJumpAndroidWouldNotTakeBackIsNeverLetThroughLater() {
        val follower = started()
        assertTrue(follower.at(1f, 1_000).lowerPhone)
        // The request came to nothing, and the time for settling has passed.
        val still = follower.at(1f, later)
        assertEquals(0.4f, still.level)
        assertFalse(still.byListener)
        follower.at(0.4f, later + 100)
        assertEquals("the listener again", 0.8f, follower.at(0.8f, later + 200).level)
    }

    @Test
    fun aPhoneThatObeysIsAskedAgainEachTime() {
        val follower = started()
        repeat(5) { round ->
            follower.resettle(round * 10L)
            assertTrue(follower.at(1f, round * 10L + 1).lowerPhone)
            follower.expect(0.4f)
            follower.at(0.4f, round * 10L + 2)
        }
        var ms = 100L
        repeat(5) {
            assertTrue(follower.at(1f, ms++).lowerPhone)
            follower.at(0.4f, ms++)
        }
    }

    @Test
    fun muteIsSilenceAndProvesNothingAboutHowLoudItComesBack() {
        val follower = SystemVolumeFollower(0.4f, 0L)
        assertEquals(0f, follower.at(0f, 0).level)
        val back = follower.at(1f, later)
        assertEquals(0.4f, back.level)
        assertTrue(back.lowerPhone)
    }

    @Test
    fun anotherOutputsVolumeIsNotTheListeners() {
        val follower = started()
        follower.at(0.6f, later)
        follower.resettle(later + 100)
        val jump = follower.at(1f, later + 200)
        assertEquals(0.6f, jump.level)
        assertTrue(jump.lowerPhone)
        assertFalse(jump.byListener)
    }

    @Test
    fun aStartLevelIsAStepThePhoneCanShowAndNeverSilent() {
        assertEquals(6f / 15, SystemVolumeFollower.onPhone(0.4f, 15))
        assertEquals(1f / 15, SystemVolumeFollower.onPhone(0.05f, 15))
        assertEquals(0.4f, SystemVolumeFollower.onPhone(0.4f, 150))
    }
}
