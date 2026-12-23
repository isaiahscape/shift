package app.shift.player.data.cider

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resumeWithException

/** Runs [request] and hands the answer to [read] off the main thread. Cancelling hangs up at once. */
internal suspend fun <T> OkHttpClient.fetch(request: Request, read: (Response) -> T): T =
    suspendCancellableCoroutine { waiting ->
        val call = newCall(request)
        waiting.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) =
                waiting.resumeWith(runCatching { response.use(read) })
        })
    }

/** The body, or null when it is longer than any answer of Cider's. */
internal fun Response.cappedText(): String? {
    val source = body.source()
    return if (source.request(MAX_ANSWER_BYTES + 1)) null else source.readUtf8()
}

private const val MAX_ANSWER_BYTES = 256L * 1024
