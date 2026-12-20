package app.shift.player.data.metadata.applemusic

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppleMusicCacheTest {

    private val dir: File = Files.createTempDirectory("am-cache").toFile()
    private var now = 1_000_000L
    private val ser = AmArtist.serializer()
    private val band = AmArtist("1", "Band")

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun cache() = AppleMusicCache(dir, clock = { now })

    @Test
    fun `a found value is served until it expires`() = runBlocking {
        val cache = cache()
        var loads = 0
        repeat(2) { assertEquals(band, cache.fetch("k", ser, 1_000) { loads++; band }) }
        assertEquals(1, loads)
        now += 1_001
        assertEquals(band, cache.fetch("k", ser, 1_000) { loads++; band })
        assertEquals(2, loads)
    }

    @Test
    fun `values survive a restart through the disk copy`() = runBlocking {
        cache().fetch("k", ser, 10_000) { band }
        var loads = 0
        assertEquals(band, cache().fetch("k", ser, 10_000) { loads++; null })
        assertEquals(0, loads)
    }

    @Test
    fun `nothing found is remembered for two hours`() = runBlocking {
        val cache = cache()
        var loads = 0
        assertNull(cache.fetch("k", ser, 10_000) { loads++; null })
        now += AppleMusicCache.NEGATIVE_TTL_MS - 1
        assertNull(cache.fetch("k", ser, 10_000) { loads++; band })
        assertEquals(1, loads)
        now += 2
        assertEquals(band, cache.fetch("k", ser, 10_000) { loads++; band })
    }

    @Test
    fun `transient failures are never written to disk and retry soon`() = runBlocking {
        val cache = cache()
        assertNull(cache.fetch("k", ser, 10_000) { throw AmTransientException("offline") })
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".json") })
        var loads = 0
        assertNull(cache.fetch("k", ser, 10_000) { loads++; band })
        assertEquals(0, loads)
        now += AppleMusicCache.TRANSIENT_TTL_MS + 1
        assertEquals(band, cache.fetch("k", ser, 10_000) { loads++; band })
    }

    @Test
    fun `an expired value is kept when its refresh fails`() = runBlocking {
        val cache = cache()
        cache.fetch("k", ser, 1_000) { band }
        now += 5_000
        assertEquals(band, cache.fetch("k", ser, 1_000) { throw AmTransientException("offline") })
        assertEquals(band, cache().fetch("k", ser, 1_000) { throw AmTransientException("offline") })
    }

    @Test
    fun `a corrupt or foreign file is a miss and is deleted`() = runBlocking {
        cache().fetch("k", ser, 10_000) { band }
        val file = dir.listFiles()!!.single { it.name.endsWith(".json") }
        file.writeText("{not json")
        assertEquals(AmArtist("2", "New"), cache().fetch("k", ser, 10_000) { AmArtist("2", "New") })
        file.writeText("""{"schema":999,"expiresAtMs":99999999999999,"value":{"id":"9","name":"Old"}}""")
        assertEquals(AmArtist("3", "Newer"), cache().fetch("k", ser, 10_000) { AmArtist("3", "Newer") })
    }

    @Test
    fun `disk holds a bounded number of files`() = runBlocking {
        val cache = cache()
        repeat(AppleMusicCache.DISK_FILES + 5) { i -> cache.fetch("k$i", ser, 10_000) { band } }
        assertTrue(dir.listFiles()!!.count { it.name.endsWith(".json") } <= AppleMusicCache.DISK_FILES)
    }

    @Test
    fun `trim keeps disk and clear removes everything`() = runBlocking {
        val cache = cache()
        cache.fetch("k", ser, 10_000) { band }
        cache.trimMemory()
        assertNull(cache.peek<AmArtist>("k"))
        assertEquals(band, cache.fetch("k", ser, 10_000) { null })
        cache.clear()
        assertNull(cache.fetch("k", ser, 10_000) { null })
    }

    @Test
    fun `concurrent requests share one load`() = runBlocking {
        val cache = cache()
        val gate = CompletableDeferred<Unit>()
        var loads = 0
        val first = async { cache.fetch("k", ser, 10_000) { loads++; gate.await(); band } }
        val second = async { cache.fetch("k", ser, 10_000) { loads++; band } }
        yield() // both now wait: the first on the gate, the second on the first's load
        gate.complete(Unit)
        assertEquals(band, first.await())
        assertEquals(band, second.await())
        assertEquals(1, loads)
    }
}
