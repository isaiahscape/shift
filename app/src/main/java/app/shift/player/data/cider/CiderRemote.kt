package app.shift.player.data.cider

import android.os.SystemClock
import app.shift.player.data.Http
import app.shift.player.data.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

sealed interface CiderState {
    data object Loading : CiderState
    data object NothingPlaying : CiderState
    data class Showing(val playback: CiderPlayback) : CiderState
    data class Failed(val problem: CiderProblem) : CiderState
}

/**
 * What the user's Cider is playing. The link is asked only while a screen is
 * collecting [state], so it costs no battery or data anywhere else.
 */
object CiderRemote {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<CiderState> = AppSettings.ciderLink
        .flatMapLatest { link ->
            val url = ciderLinkUrl(link) ?: return@flatMapLatest flowOf(CiderState.Loading)
            val client = CiderLinkClient(url, Http.transportClient) { SystemClock.elapsedRealtime() }
            ciderStates(client::read) { SystemClock.elapsedRealtime() }
        }
        // Outlasts a rotation, and then forgets: coming back must not flash an old song.
        .stateIn(scope, SharingStarted.WhileSubscribed(2_000, replayExpirationMillis = 0), CiderState.Loading)
}

/**
 * Asks [read] again and again. A short loss of signal keeps the last song up,
 * as it is most likely still playing; past [GRACE_MS] it is no longer known to be.
 */
internal fun ciderStates(read: suspend () -> CiderReading, nowMs: () -> Long): Flow<CiderState> = flow {
    emit(CiderState.Loading)
    var goodAt: Long? = null
    var failures = 0
    while (true) {
        when (val reading = read()) {
            is CiderReading.Read -> {
                goodAt = nowMs()
                failures = 0
                emit(reading.playback?.let(CiderState::Showing) ?: CiderState.NothingPlaying)
                delay(POLL_MS)
            }
            is CiderReading.Failed -> {
                val gone = reading.problem == CiderProblem.LinkNotFound
                val fresh = goodAt?.let { nowMs() - it < GRACE_MS } == true
                if (gone || !fresh) emit(CiderState.Failed(reading.problem))
                // Only a new link helps, or opening the page again.
                if (gone) return@flow
                delay(reading.retryMs ?: (POLL_MS shl failures).coerceAtMost(MAX_RETRY_MS))
                failures = (failures + 1).coerceAtMost(3)
            }
        }
    }
}

/** The link's own answers are good for 5 seconds. */
internal const val POLL_MS = 5_000L
internal const val GRACE_MS = 15_000L
private const val MAX_RETRY_MS = 30_000L
