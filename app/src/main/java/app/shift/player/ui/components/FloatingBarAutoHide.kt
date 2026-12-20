package app.shift.player.ui.components

import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs

/**
 * Whether the navigation bar is up. It goes as soon as the page is scrolled
 * down, and a little after it came up if the page is left alone, wherever on
 * the page that is, the top included. It is back the moment the page is
 * scrolled or pulled toward its top.
 *
 * The mini player is not its business and stays where it is.
 *
 * [now] is the clock the wait is counted on, in milliseconds.
 */
@Stable
internal class BarAutoHide(internal val now: () -> Long) {
    /** Whether the bar is up. */
    var visible by mutableStateOf(true)
        private set

    /** Whether the bar is to go once [HIDE_AFTER_MS] have passed since [lastMovedAt]. */
    var pending by mutableStateOf(false)
        private set

    /** When the bar came up or the page last moved. Read by the wait, never in composition. */
    var lastMovedAt = 0L
        private set

    /** How far down the page has gone since the bar came up or the page last went the other way. */
    private var travelled = 0f

    /** Watches the page's scrolling and takes none of it. */
    val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            onScrolled(consumed.y, available.y)
            return Offset.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            // A fling the list could not spend upward ran into its top.
            if (available.y > 0f) show()
            return Velocity.Zero
        }
    }

    /**
     * The page moved by [consumedY], with [leftoverY] it had no room for; both
     * are negative going down the page. Sideways movement is neither.
     */
    fun onScrolled(consumedY: Float, leftoverY: Float) {
        when {
            // Toward the top, or asked for more than the page had above it.
            consumedY > SLOP || leftoverY > SLOP -> show()
            // Down the page: gone once that is a scroll and not a nudge.
            consumedY < -SLOP -> {
                travelled -= consumedY
                if (travelled > HIDE_TRAVEL) {
                    visible = false
                    pending = false
                } else if (visible) {
                    owe()
                }
            }
        }
    }

    /** Up, to go again after the wait. */
    fun show() {
        visible = true
        travelled = 0f
        owe()
    }

    /** Takes the bar away if that is still owed. */
    fun hide() {
        if (!pending) return
        visible = false
        pending = false
    }

    private fun owe() {
        lastMovedAt = now()
        pending = true
    }

    companion object {
        /** How long the bar stays once it is up and the page is still. */
        const val HIDE_AFTER_MS = 3_000L

        /** Less than this is a finger resting, not a scroll. */
        private const val SLOP = 0.5f

        /** How far down the page, in pixels, takes the bar away at once. */
        private const val HIDE_TRAVEL = 48f
    }
}

/** The one the app's pages and its bars share. */
internal val FloatingBarAutoHide = BarAutoHide(SystemClock::uptimeMillis)

/**
 * Has this page's scrolling take the navigation bar away and bring it back.
 *
 * A finger drawn down the page brings the bar back too, whether or not anything
 * under it scrolls: a page with nothing to scroll says nothing through its
 * scrolling, and the bar must never be out of reach. Watched on the way down to
 * the page and left for it, so no gesture of the page's is taken.
 */
internal fun Modifier.drivesFloatingBar(bar: BarAutoHide = FloatingBarAutoHide): Modifier =
    nestedScroll(bar.connection).pointerInput(bar) {
        val far = viewConfiguration.touchSlop * PULL_SLOPS
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var across = 0f
            var downward = 0f
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                if (change == null || !change.pressed) break
                across += change.position.x - change.previousPosition.x
                downward += change.position.y - change.previousPosition.y
                if (downward > far && downward > abs(across)) {
                    bar.show()
                    across = 0f
                    downward = 0f
                }
            }
        }
    }

/** How many touch slops a finger travels down before it counts as a pull, not a tap that slid. */
private const val PULL_SLOPS = 2f
