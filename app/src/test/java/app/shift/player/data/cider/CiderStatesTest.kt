package app.shift.player.data.cider

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CiderStatesTest {
    private val song = parseCiderPlayback(CIDER_PLAYING, null, 0)!!
    private val playing = CiderReading.Read(song)
    private val offline = CiderReading.Failed(CiderProblem.Unreachable)
    private var answer: CiderReading = playing
    private var reads = 0
    private val states = mutableListOf<CiderState>()

    private fun TestScope.watch() {
        backgroundScope.launch {
            ciderStates({ reads++; answer }, { currentTime }).collect { states += it }
        }
        runCurrent()
    }

    @Test
    fun `a short loss of signal keeps the song, a longer one does not`() = runTest {
        watch()
        assertEquals(listOf(CiderState.Loading, CiderState.Showing(song)), states)

        answer = offline
        advanceTimeBy(GRACE_MS - 1)
        assertEquals(CiderState.Showing(song), states.last())
        advanceTimeBy(10_000)
        assertEquals(CiderState.Failed(CiderProblem.Unreachable), states.last())

        answer = playing
        advanceTimeBy(31_000)
        assertEquals(CiderState.Showing(song), states.last())
    }

    @Test
    fun `failures are asked about less and less often`() = runTest {
        answer = offline
        watch()
        advanceTimeBy(36_000)
        // At 0, 5, 15 and 35 seconds.
        assertEquals(4, reads)
        advanceTimeBy(60_000)
        assertEquals(6, reads)
    }

    @Test
    fun `a link that is gone is not asked again`() = runTest {
        answer = CiderReading.Failed(CiderProblem.LinkNotFound)
        watch()
        advanceTimeBy(600_000)
        assertEquals(1, reads)
        assertEquals(CiderState.Failed(CiderProblem.LinkNotFound), states.last())
    }

    @Test
    fun `nothing playing is an answer, not a failure`() = runTest {
        answer = CiderReading.Read(null)
        watch()
        assertEquals(CiderState.NothingPlaying(), states.last())
    }
}
