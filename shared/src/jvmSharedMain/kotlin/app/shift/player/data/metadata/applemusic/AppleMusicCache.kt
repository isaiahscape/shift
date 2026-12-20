package app.shift.player.data.metadata.applemusic

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.File
import java.security.MessageDigest

/**
 * Memory + disk cache for Apple Music lookups.
 *
 * - A found value lives for its `ttl`, "Apple has nothing" for [NEGATIVE_TTL_MS];
 *   both in memory and on disk, so pages still show their info offline.
 * - A transient failure (offline, timeout, rate limit) is never written to
 *   disk and is remembered in memory for [TRANSIENT_TTL_MS] only. When an
 *   expired value exists, it is returned and kept instead ("stale while
 *   error"), so a flaky network never wipes known info.
 * - Concurrent requests for one key share a single load.
 * - Memory holds at most [MEMORY_ENTRIES] entries; disk at most [DISK_FILES]
 *   files, oldest removed first. A file of another schema, or one that does
 *   not parse, is a miss and is deleted.
 */
class AppleMusicCache(
    private val dir: File?,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private class MemEntry(val value: Any?, val expiresAtMs: Long, val transient: Boolean)

    @Serializable
    private class DiskEntry(val schema: Int, val expiresAtMs: Long, val value: JsonElement? = null)

    private val memory = object : LinkedHashMap<String, MemEntry>(MEMORY_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MemEntry>) = size > MEMORY_ENTRIES
    }
    private val inFlight = HashMap<String, CompletableDeferred<Any?>>()

    /** Tells a caller waiting on someone else's load that it was cancelled, so it loads itself. */
    private class Retry : Exception()

    /** The value for [key] in memory (fresh or stale), without loading; null when absent. */
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> peek(key: String): T? = synchronized(memory) { memory[key]?.value as T? }

    /**
     * The value for [key]: from memory, then disk, then [loader]. A `null` from
     * [loader] means "nothing there" and is cached for [NEGATIVE_TTL_MS]. An
     * [AmTransientException] from [loader] returns the stale value if any, else
     * null. Must be called off the main thread (disk I/O).
     */
    @Suppress("UNCHECKED_CAST")
    suspend fun <T : Any> fetch(
        key: String,
        serializer: KSerializer<T>,
        ttlMs: Long,
        loader: suspend () -> T?,
    ): T? {
        val now = clock()
        var stale: T? = null
        synchronized(memory) { memory[key] }?.let { entry ->
            if (entry.expiresAtMs > now) return entry.value as T?
            if (!entry.transient) stale = entry.value as T?
        }
        if (stale == null) {
            readDisk(key, serializer)?.let { (value, expiresAt) ->
                if (expiresAt > now) {
                    remember(key, MemEntry(value, expiresAt, transient = false))
                    return value
                }
                stale = value
            }
        }

        val (deferred, owner) = synchronized(inFlight) {
            inFlight[key]?.let { it to false } ?: CompletableDeferred<Any?>().also { inFlight[key] = it }.let { it to true }
        }
        if (!owner) {
            return try {
                deferred.await() as T?
            } catch (retry: Retry) {
                fetch(key, serializer, ttlMs, loader)
            }
        }

        try {
            val loaded = try {
                loader()
            } catch (e: AmTransientException) {
                val fallback = stale
                remember(key, MemEntry(fallback, clock() + TRANSIENT_TTL_MS, transient = fallback == null))
                deferred.complete(fallback)
                return fallback
            }
            val expiresAt = clock() + if (loaded != null) ttlMs else NEGATIVE_TTL_MS
            remember(key, MemEntry(loaded, expiresAt, transient = false))
            writeDisk(key, serializer, loaded, expiresAt)
            deferred.complete(loaded)
            return loaded
        } catch (e: CancellationException) {
            deferred.completeExceptionally(Retry())
            throw e
        } catch (e: Exception) {
            // A parser or disk bug must never take the page down: treat it as transient.
            remember(key, MemEntry(stale, clock() + TRANSIENT_TTL_MS, transient = stale == null))
            deferred.complete(stale)
            return stale
        } finally {
            // An Error (out of memory, say) skips every catch above: never leave
            // the callers waiting on this load hanging.
            if (!deferred.isCompleted) deferred.completeExceptionally(Retry())
            synchronized(inFlight) { if (inFlight[key] === deferred) inFlight.remove(key) }
        }
    }

    private fun remember(key: String, entry: MemEntry) {
        synchronized(memory) { memory[key] = entry }
    }

    /** Drops the memory layer only (low memory); disk stays for offline use. */
    fun trimMemory() {
        synchronized(memory) { memory.clear() }
    }

    /** Drops everything, memory and disk. */
    fun clear() {
        trimMemory()
        dir?.listFiles()?.forEach { it.delete() }
    }

    // ── Disk ─────────────────────────────────────────────────────────────────

    private fun fileFor(key: String): File? {
        val base = dir ?: return null
        val digest = MessageDigest.getInstance("SHA-1").digest(key.toByteArray(Charsets.UTF_8))
        return File(base, digest.joinToString("") { "%02x".format(it) } + ".json")
    }

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    private fun <T : Any> readDisk(key: String, serializer: KSerializer<T>): Pair<T?, Long>? {
        val file = fileFor(key)?.takeIf { it.isFile } ?: return null
        return try {
            val entry = file.inputStream().buffered().use { json.decodeFromStream(DiskEntry.serializer(), it) }
            if (entry.schema != SCHEMA) {
                file.delete()
                return null
            }
            val value = entry.value?.let { json.decodeFromJsonElement(serializer, it) }
            value to entry.expiresAtMs
        } catch (e: Exception) {
            file.delete()
            null
        }
    }

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    private fun <T : Any> writeDisk(key: String, serializer: KSerializer<T>, value: T?, expiresAtMs: Long) {
        val file = fileFor(key) ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val entry = DiskEntry(SCHEMA, expiresAtMs, value?.let { json.encodeToJsonElement(serializer, it) })
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.outputStream().buffered().use { json.encodeToStream(DiskEntry.serializer(), entry, it) }
            if (!temp.renameTo(file)) {
                file.delete()
                if (!temp.renameTo(file)) temp.delete()
            }
            prune()
        }
    }

    private fun prune() {
        val files = dir?.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return
        if (files.size <= DISK_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - DISK_PRUNE_TO).forEach { it.delete() }
    }

    companion object {
        /** Bump when a cached model changes shape incompatibly. */
        const val SCHEMA = 1
        const val NEGATIVE_TTL_MS = 2 * 60 * 60 * 1000L
        const val TRANSIENT_TTL_MS = 30 * 1000L
        const val MEMORY_ENTRIES = 96
        const val DISK_FILES = 400
        private const val DISK_PRUNE_TO = 360
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; explicitNulls = false }
    }
}
