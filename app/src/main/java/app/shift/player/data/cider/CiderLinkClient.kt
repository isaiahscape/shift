package app.shift.player.data.cider

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

enum class CiderProblem {
    Unreachable,
    LinkNotFound,
    Unsupported,

    /** Cider no longer takes the token: it was removed there. */
    NotPaired,

    /** The token is good, but not for this: Shift was let in before it asked for as much. */
    NotAllowed,
}

internal sealed interface CiderReading {
    /**
     * [playback] is null when nothing is playing. [pcProblem] is why the
     * computer itself did not answer, when it is paired and the link did.
     */
    data class Read(
        val playback: CiderPlayback?,
        val pcProblem: CiderProblem? = null,
        val nextMs: Long = POLL_MS,
    ) : CiderReading

    /** [retryMs] is how long the server asked to be left alone. */
    data class Failed(val problem: CiderProblem, val retryMs: Long? = null) : CiderReading
}

/**
 * Reads one Cider public link. The link only answers what is playing: it has
 * no controls. Its address is a secret of the user's and is never logged.
 */
internal class CiderLinkClient(
    private val url: HttpUrl,
    baseClient: OkHttpClient,
    private val elapsedMs: () -> Long,
) {
    private val http = baseClient.newBuilder()
        // An answer kept by a cache would hide how old its position is.
        .cache(null)
        // Never on to plain http, where the link could be read on the way.
        .followSslRedirects(false)
        .callTimeout(TIMEOUT_SEC, TimeUnit.SECONDS)
        .build()

    private var etag: String? = null
    private var last: CiderPlayback? = null

    suspend fun read(): CiderReading {
        val request = Request.Builder().url(url)
            .apply { etag?.let { header("If-None-Match", it) } }
            .build()
        return try {
            http.fetch(request, ::answer)
        } catch (_: IOException) {
            CiderReading.Failed(CiderProblem.Unreachable)
        }
    }

    private fun answer(response: Response): CiderReading = when (response.code) {
        200 -> parse(response)
        // Nothing changed, so the position still counts on from where it was.
        304 -> CiderReading.Read(last)
        404, 410 -> CiderReading.Failed(CiderProblem.LinkNotFound)
        429 -> {
            val seconds = response.header("x-ratelimit-reset")?.trim()?.toLongOrNull() ?: DEFAULT_WAIT_SEC
            CiderReading.Failed(CiderProblem.Unreachable, seconds.coerceIn(5, 60) * 1_000)
        }
        else -> CiderReading.Failed(CiderProblem.Unreachable)
    }

    private fun parse(response: Response): CiderReading {
        val text = response.cappedText() ?: return CiderReading.Failed(CiderProblem.Unsupported)
        val playback = try {
            parseCiderPlayback(text, response.headers.getDate("Date")?.time, elapsedMs())
        } catch (_: IllegalArgumentException) {
            return CiderReading.Failed(CiderProblem.Unsupported)
        }
        last = playback
        etag = response.header("ETag")
        return CiderReading.Read(playback)
    }

    private companion object {
        const val TIMEOUT_SEC = 8L
        const val DEFAULT_WAIT_SEC = 30L
    }
}
