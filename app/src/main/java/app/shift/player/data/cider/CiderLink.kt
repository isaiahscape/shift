package app.shift.player.data.cider

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

enum class CiderStatus { Playing, Paused, LastPlayed }

enum class CiderRepeat { Off, One, All }

/**
 * The song in Cider, the desktop player, as its public link
 * ([parseCiderPlayback]) or the computer itself ([parseCiderPc]) tells it. It
 * never becomes a `Song`, so Shift does not play, queue or scrobble it, or add
 * it to the listening history.
 *
 * [positionMs] was true at [anchorMs] on the phone's own monotonic clock.
 */
data class CiderPlayback(
    val status: CiderStatus,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUrl: String?,
    val durationMs: Long,
    val positionMs: Long,
    val anchorMs: Long,
    val rate: Double = 1.0,
    val shuffle: Boolean = false,
    val repeat: CiderRepeat = CiderRepeat.Off,
    /** 0 to 1, or null where it can't be set from here. */
    val volume: Float? = null,
    /** Whether it came from the computer, which also takes a [CiderCommand]. */
    val canControl: Boolean = false,
) {
    /** Where the song is at [nowMs], counted on from the last answer. */
    fun positionAt(nowMs: Long): Long {
        val moved = if (status == CiderStatus.Playing) ((nowMs - anchorMs).coerceAtLeast(0) * rate).toLong() else 0L
        return (positionMs + moved).coerceIn(0L, if (durationMs > 0) durationMs else Long.MAX_VALUE)
    }
}

private val LINK_ID = Regex("[A-Za-z0-9_-]{16,64}")
private val LINK_PATH = listOf("api", "v2", "link", "public")

/**
 * The address behind a pasted Cider public link, or null when it is not one.
 * Only `https`: the id in the link is all it takes to see what someone plays.
 */
fun ciderLinkUrl(raw: String): HttpUrl? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    val url = (if ("://" in text) text else "https://$text").toHttpUrlOrNull() ?: return null
    if (!url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty()) return null
    val path = url.pathSegments.dropLastWhile { it.isEmpty() }
    if (path.dropLast(1) != LINK_PATH || !LINK_ID.matches(path.last())) return null
    return url.newBuilder().encodedPath("/" + path.joinToString("/")).query(null).fragment(null).build()
}

/**
 * Reads one answer of the link. Null when nothing is playing and nothing was.
 *
 * [serverNowMs] is the server's clock when it answered: the position's age is
 * measured on that clock alone, so a phone set to the wrong time still shows
 * the right second. [receivedAtMs] is the phone's monotonic clock.
 *
 * Throws [IllegalArgumentException] for anything that is not such an answer.
 */
internal fun parseCiderPlayback(json: String, serverNowMs: Long?, receivedAtMs: Long): CiderPlayback? {
    val wire = ciderJson.decodeFromString<WireAnswer>(json)
    requireNotNull(wire.version) { "not a Cider link answer" }
    val current = wire.track?.takeIf { wire.status != "idle" }
    val track = current ?: wire.track ?: wire.lastPlayed?.track ?: return null
    val title = track.title?.takeIf { it.isNotBlank() } ?: return null
    val playback = wire.playback.takeIf { current != null }
    val status = when {
        current == null -> CiderStatus.LastPlayed
        wire.status == "playing" && playback != null -> CiderStatus.Playing
        else -> CiderStatus.Paused
    }
    val rate = playback?.rate?.takeIf { it.isFinite() && it > 0 } ?: 1.0
    val ageMs = if (status == CiderStatus.Playing && serverNowMs != null && playback?.at != null) {
        (serverNowMs - playback.at.toLong()).coerceAtLeast(0)
    } else {
        0L
    }
    return CiderPlayback(
        status = status,
        title = title,
        artist = track.artist.orEmpty(),
        album = track.album?.title.orEmpty(),
        artworkUrl = track.artwork?.url?.takeIf { it.startsWith("https://") },
        durationMs = (playback?.durationMs ?: track.durationMs ?: 0.0).toLong().coerceAtLeast(0),
        positionMs = ((playback?.positionMs ?: 0.0) + ageMs * rate).toLong().coerceAtLeast(0),
        anchorMs = receivedAtMs,
        rate = rate,
        shuffle = playback?.shuffle == true,
        repeat = when (playback?.repeat) {
            null, "off" -> CiderRepeat.Off
            "one" -> CiderRepeat.One
            else -> CiderRepeat.All
        },
    )
}

internal val ciderJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

// Every field is optional: the link's format may still change.

@Serializable
private data class WireAnswer(
    val version: Int? = null,
    val status: String? = null,
    val playback: WirePlayback? = null,
    val track: WireTrack? = null,
    val lastPlayed: WireLastPlayed? = null,
)

@Serializable
private data class WirePlayback(
    val positionMs: Double? = null,
    val durationMs: Double? = null,
    val rate: Double? = null,
    val at: Double? = null,
    val shuffle: Boolean? = null,
    val repeat: String? = null,
)

@Serializable
private data class WireTrack(
    val title: String? = null,
    val artist: String? = null,
    val album: WireAlbum? = null,
    val artwork: WireArtwork? = null,
    val durationMs: Double? = null,
)

@Serializable
private data class WireAlbum(val title: String? = null)

@Serializable
private data class WireArtwork(val url: String? = null)

@Serializable
private data class WireLastPlayed(val track: WireTrack? = null)
