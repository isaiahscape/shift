package app.shift.player.data.listentogether

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Controls when P2P Listen Together guests stream audio bytes from the host. */
enum class P2pStreamMode(val wire: String) {
    FALLBACK_ONLY("fallback"),
    ALWAYS_FROM_HOST("host");

    companion object {
        fun fromWire(value: String?): P2pStreamMode =
            entries.firstOrNull { it.wire.equals(value, ignoreCase = true) } ?: FALLBACK_ONLY
    }
}

/** Bandwidth preference for host-to-guest P2P audio streams. */
enum class P2pStreamQuality(val wire: String, val serverCapKbps: Int?) {
    ORIGINAL("original", null),
    DATA_SAVER("data_saver", 160);

    companion object {
        fun fromWire(value: String?): P2pStreamQuality =
            entries.firstOrNull { it.wire.equals(value, ignoreCase = true) } ?: ORIGINAL
    }
}

@Serializable
internal data class P2pAudioRequest(
    val videoId: String,
    val token: String,
    val quality: String = P2pStreamQuality.ORIGINAL.wire,
    val offsetBytes: Long = 0L,
)

@Serializable
internal data class P2pAudioResponse(
    val ok: Boolean,
    val mimeType: String = "audio/mpeg",
    val totalBytes: Long = -1L,
    val offsetBytes: Long = 0L,
    val seekable: Boolean = false,
    val error: String? = null,
)

internal object P2pAudioProtocol {
    const val ALPN = "shift-audio/1"
    const val CHUNK_BYTES = 64 * 1024
    const val MAX_HEADER_BYTES = 64 * 1024

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    /** Parses an HTTP `Range: bytes=<start>-` header into a non-negative byte offset. */
    fun parseRangeStart(rangeHeader: String?): Long {
        if (rangeHeader.isNullOrBlank()) return 0L
        val trimmed = rangeHeader.trim()
        if (!trimmed.startsWith("bytes=", ignoreCase = true)) return 0L
        val spec = trimmed.substringAfter('=').substringBefore(',').trim()
        val startStr = spec.substringBefore('-').trim()
        return startStr.toLongOrNull()?.takeIf { it >= 0L } ?: 0L
    }

    /** Formats HTTP Content-Range when [totalBytes] is known. */
    fun formatContentRange(startOffset: Long, totalBytes: Long): String {
        val last = (totalBytes - 1L).coerceAtLeast(startOffset)
        return "bytes $startOffset-$last/$totalBytes"
    }

    /** Maps common file extensions or content hints to a safe audio MIME type. */
    fun guessMimeType(urlOrPath: String, fallback: String = "audio/mpeg"): String {
        val lower = urlOrPath.substringBefore('?').lowercase()
        return when {
            lower.endsWith(".flac") -> "audio/flac"
            lower.endsWith(".m4a") || lower.endsWith(".mp4") -> "audio/mp4"
            lower.endsWith(".aac") -> "audio/aac"
            lower.endsWith(".ogg") || lower.endsWith(".oga") -> "audio/ogg"
            lower.endsWith(".opus") -> "audio/opus"
            lower.endsWith(".wav") -> "audio/wav"
            lower.endsWith(".wv") -> "audio/wavpack"
            lower.endsWith(".mp3") -> "audio/mpeg"
            else -> fallback
        }
    }
}
