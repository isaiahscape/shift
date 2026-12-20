package app.shift.player.data

import app.shift.player.data.releases.ReleaseNotes
import app.shift.player.data.releases.ReleaseNotesParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request

/**
 * The last few releases' notes, for the profile sheet's What's new. Read from
 * GitHub on demand and kept in memory for the session once they have loaded;
 * a failure is never kept, so the next open tries again.
 */
object WhatsNew {

    data class Release(
        val tag: String,
        val version: String,
        /** The release's own title, or null. */
        val name: String?,
        /** "2026-12-01", or null. */
        val date: String?,
        val url: String,
        /** The raw Markdown, for a body [notes] could not read. */
        val body: String?,
        val notes: ReleaseNotes?,
    ) {
        val headline: String? get() = ReleaseNotesParser.headline(name, tag, notes?.summary)
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()

    @Volatile
    private var cached: List<Release>? = null

    /** Newest first, or null when they could not be read (offline, a timeout, a bad reply). */
    suspend fun load(): List<Release>? = lock.withLock {
        cached?.let { return@withLock it }
        val fresh = withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url(ProjectLinks.RELEASES_API).build()
                val body = Http.client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.string()
                } ?: return@runCatching null
                parseReleases(body)
            }.getOrNull()
        }
        if (!fresh.isNullOrEmpty()) cached = fresh
        fresh?.takeIf { it.isNotEmpty() }
    }

    /** The release list GitHub sends, drafts and pre-releases left out. */
    internal fun parseReleases(body: String): List<Release>? {
        val array = json.parseToJsonElement(body) as? JsonArray ?: return null
        return array.mapNotNull { element ->
            val release = element as? JsonObject ?: return@mapNotNull null
            if (release["draft"]?.jsonPrimitive?.booleanOrNull == true) return@mapNotNull null
            if (release["prerelease"]?.jsonPrimitive?.booleanOrNull == true) return@mapNotNull null
            val tag = release["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val url = release["html_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val text = release["body"]?.jsonPrimitive?.contentOrNull
            Release(
                tag = tag,
                version = tag.removePrefix("v"),
                name = release["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                date = release["published_at"]?.jsonPrimitive?.contentOrNull?.take(10),
                url = url,
                body = text,
                notes = ReleaseNotesParser.parse(text),
            )
        }
    }
}
