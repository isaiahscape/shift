package app.shift.player.ui.navigation

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import app.shift.player.ui.components.CoverTap
import app.shift.player.ui.components.CoverTaps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PageChangesTest {
    private val phone = IntSize(1080, 2400)
    private val home = AppDestination.Tab(0)
    private val album = AppDestination.Release("album")
    private val taps = CoverTaps().apply { window = phone }
    private var inSight = true
    private val changes = PageChanges(taps) { inSight }

    private fun tap(cover: String, at: Long = System.nanoTime()) =
        taps.record(CoverTap(cover, Rect(0f, 0f, 400f, 400f), 12f, phone, at))

    private fun open(): PageChange = changes.between(home, album, swiped = false).also { changes.rest() }

    @Test
    fun aTappedCoverBecomesItsPageAndTakesItBack() {
        tap("album")
        assertEquals("album", open().flier)
        val back = changes.between(album, home, swiped = true)
        assertEquals("album", back.flier)
        assertTrue(back.swiped)
    }

    @Test
    fun aPageOpenedAnyOtherWaySlides() {
        assertNull(open().flier)
        tap("another")
        assertNull(open().flier)
        tap("album", at = System.nanoTime() - 5_000_000_000L)
        assertNull(open().flier)
        assertNull(changes.between(album, home, swiped = false).flier)
    }

    @Test
    fun aPageOnlyGoesBackToTheCoverItCameFrom() {
        tap("album")
        open()
        assertNull(changes.between(album, AppDestination.Tab(2), swiped = false).flier)
    }

    @Test
    fun aPageScrolledPastItsPictureSlidesAway() {
        tap("album")
        open()
        inSight = false
        assertNull(changes.between(album, home, swiped = false).flier)
    }

    @Test
    fun aTurnedScreenForgetsWhereTheCoverWas() {
        tap("album")
        open()
        taps.window = IntSize(2400, 1080)
        assertNull(changes.between(album, home, swiped = false).flier)
    }

    @Test
    fun reduceAnimationKeepsEverythingInItsPlace() {
        tap("album")
        taps.still = true
        assertNull(open().flier)
    }

    @Test
    fun theAnswerHoldsForTheWholeChangeAndNoLonger() {
        tap("album")
        open()
        val first = changes.between(album, home, swiped = true)
        inSight = false
        assertSame(first, changes.between(album, home, swiped = false))
        changes.rest()
        assertFalse(changes.between(album, home, swiped = false).swiped)
        assertNull(changes.current?.flier)
    }

    @Test
    fun aPageLiesOverEveryPageItCanBeSwipedAwayTo() {
        val start = home.layer(startTab = 0)
        val library = AppDestination.Tab(1).layer(startTab = 0)
        assertTrue(library > start)
        assertTrue(album.layer(startTab = 0) > library)
        assertTrue(AppDestination.Release("artist", depth = 2).layer(startTab = 0) > album.layer(startTab = 0))
    }

    @Test
    fun theRestOfThePageComesInOnceThereIsRoomForIt() {
        assertEquals(0f, asideShown(0.5f), 0f)
        assertTrue(asideShown(0.7f) in 0.4f..0.6f)
        assertEquals(1f, asideShown(0.9f), 0f)
    }

    @Test
    fun aPictureCoversItsBoxWhateverTheirShapes() {
        assertEquals(0.5f, coverScale(Size(200f, 200f), Size(400f, 400f)), 0f)
        assertEquals(2f, coverScale(Size(200f, 100f), Size(100f, 100f)), 0f)
        assertEquals(1f, coverScale(Size(200f, 100f), Size.Zero), 0f)
    }
}
