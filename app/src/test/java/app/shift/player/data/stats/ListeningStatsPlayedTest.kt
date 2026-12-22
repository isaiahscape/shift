package app.shift.player.data.stats

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class ListeningStatsPlayedTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun track(id: String, vararg days: Pair<String, Int>) = TrackEntry(
        id = id,
        title = id,
        artist = "Artist",
        ms = days.sumOf { it.second } * 60_000L,
        plays = days.sumOf { it.second },
        days = days.associateTo(mutableMapOf()) { (day, plays) -> day to DayStats(plays * 60_000L, plays) },
    )

    private fun write(dir: File, month: String, vararg tracks: TrackEntry) =
        File(dir, "$month.json").writeText(
            Json.encodeToString(StoredBucket.serializer(), StoredBucket(month = month, tracks = tracks.toList())),
        )

    @Test
    fun `days are added up across months and the ones outside left out`() = runBlocking {
        val dir = tempFolder.newFolder("listening_played")
        write(dir, "2026-10", track("src:s::old", "2026-10-31" to 9))
        write(dir, "2026-11", track("src:s::a", "2026-11-03" to 50, "2026-11-30" to 2), track("src:s::b", "2026-11-28" to 1))
        write(dir, "2026-12", track("src:s::a", "2026-12-01" to 3), track("src:s::b", "2026-12-02" to 1, "2026-12-20" to 40))
        ListeningStats.initForTesting(dir)

        val lifetime = ListeningStats.summary(ReplayPeriod.ALL_TIME)
        val played = ListeningStats.played(LocalDate.of(2026, 11, 28), LocalDate.of(2026, 12, 2))

        assertEquals(listOf("src:s::a" to 5, "src:s::b" to 2), played.map { it.song.videoId to it.plays })
        assertEquals(5 * 60_000L, played.first().ms)
        assertTrue(ListeningStats.played(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 2, 1)).isEmpty())
        assertEquals("the Replay is not disturbed", lifetime, ListeningStats.summary(ReplayPeriod.ALL_TIME))
    }
}
