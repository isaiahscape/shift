package app.shift.player.data.cider

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class CiderSourceTest {
    private val fromPc = CiderReading.Read(null, nextMs = PC_POLL_MS)
    private val fromLink = CiderReading.Read(parseCiderPlayback(CIDER_PLAYING, null, 0))
    private val away = CiderReading.Failed(CiderProblem.Unreachable)
    private var pc: CiderReading = fromPc
    private var link: CiderReading = fromLink
    private var pcReads = 0
    private var now = 0L
    private val source = CiderSource({ pcReads++; pc }, { link }) { now }

    private fun read() = runBlocking { source.read() }

    @Test
    fun `the link steps in when the computer is out of reach, until it is back`() {
        assertEquals(fromPc, read())
        pc = away
        // The first lost answer is let go.
        assertEquals(away.copy(retryMs = PC_POLL_MS), read())
        assertEquals(fromLink.copy(pcProblem = CiderProblem.Unreachable), read())
        assertEquals(3, pcReads)

        pc = fromPc
        assertEquals(fromLink.copy(pcProblem = CiderProblem.Unreachable), read())
        assertEquals(3, pcReads)
        now += PC_AGAIN_MS
        assertEquals(fromPc, read())
    }

    @Test
    fun `a computer that turned Shift away is not asked again`() {
        pc = CiderReading.Failed(CiderProblem.NotPaired)
        repeat(3) {
            assertEquals(fromLink.copy(pcProblem = CiderProblem.NotPaired), read())
            now += 1_000_000
        }
        assertEquals(1, pcReads)
    }

    @Test
    fun `a dead link does not stop the wait for the computer`() {
        pc = away
        link = CiderReading.Failed(CiderProblem.LinkNotFound)
        assertEquals(away, read())
    }

    @Test
    fun `without a link the computer speaks for itself`() {
        pc = CiderReading.Failed(CiderProblem.NotPaired)
        assertEquals(pc, runBlocking { CiderSource({ pc }, null) { 0 }.read() })
    }
}
