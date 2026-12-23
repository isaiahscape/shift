package app.shift.player.data.cider

import android.os.SystemClock
import app.shift.player.data.Http
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.sources.cleartextPermitted
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl

sealed interface CiderState {
    /** Why the paired computer can't be controlled right now, where that is known. */
    val pcProblem: CiderProblem? get() = null

    data object Loading : CiderState
    data class NothingPlaying(override val pcProblem: CiderProblem? = null) : CiderState
    data class Showing(val playback: CiderPlayback, override val pcProblem: CiderProblem? = null) : CiderState
    data class Failed(val problem: CiderProblem) : CiderState
}

/**
 * The user's Cider: what it is playing, and its controls. It is asked only
 * while a screen is collecting [state], so it costs no battery or data
 * anywhere else.
 */
object CiderRemote {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val refresh = Channel<Unit>(Channel.CONFLATED)
    private val sending = Mutex()
    private val volumes = Channel<Float>(Channel.CONFLATED)

    @Volatile
    private var volumeSetAt = 0L

    private val _latest = MutableStateFlow<CiderPlayback?>(null)

    /** The last answer, for whoever only needs to look at it: unlike [state], collecting it asks for nothing. */
    val latest: StateFlow<CiderPlayback?> = _latest.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<CiderState> = combine(AppSettings.ciderLink, AppSettings.ciderPc, ::Pair)
        .flatMapLatest { (link, pc) ->
            val linkClient = ciderLinkUrl(link)?.let { url ->
                CiderLinkClient(url, Http.transportClient, SystemClock::elapsedRealtime)
            }
            val source = when {
                pc != null -> CiderSource(pcClient(pc)::read, linkClient?.let { it::read }, SystemClock::elapsedRealtime)::read
                linkClient != null -> linkClient::read
                else -> return@flatMapLatest flowOf(CiderState.Loading)
            }
            ciderStates(source, SystemClock::elapsedRealtime) { ms -> withTimeoutOrNull(ms) { refresh.receive() } }
        }
        .onEach { answer ->
            if (answer == CiderState.Loading) return@onEach
            val playback = (answer as? CiderState.Showing)?.playback
            // An answer from before the volume was moved must not move it back.
            val moving = SystemClock.elapsedRealtime() - volumeSetAt < VOLUME_HOLD_MS
            _latest.update { old -> if (moving) playback?.copy(volume = old?.volume) else playback }
        }
        // Outlasts a rotation, and then forgets: coming back must not flash an old song.
        .stateIn(scope, SharingStarted.WhileSubscribed(2_000, replayExpirationMillis = 0), CiderState.Loading)

    private val picked = MutableStateFlow(false)

    /** Whether Now Playing and the mini player are Cider's: it was picked as the output, and is still connected. */
    val inPlayer: StateFlow<Boolean> =
        combine(picked, AppSettings.ciderLink, AppSettings.ciderPc) { on, link, pc -> on && isConnected(link, pc) }
            .stateIn(scope, SharingStarted.Eagerly, false)

    fun enterPlayer() {
        picked.value = true
    }

    fun leavePlayer() {
        picked.value = false
    }

    fun isConnected(link: String, pc: CiderPc?): Boolean = link.isNotEmpty() || pc != null

    init {
        // Dragging asks for far more levels than are worth sending: only the newest waits.
        scope.launch { for (level in volumes) sendNow(CiderCommand.SetVolume(level)) }
        // Disconnected is let go of, rather than taken up again by the next connection.
        scope.launch {
            combine(AppSettings.ciderLink, AppSettings.ciderPc, ::isConnected).collect { if (!it) leavePlayer() }
        }
    }

    fun setVolume(level: Float) {
        if (_latest.value?.volume == null) return
        volumeSetAt = SystemClock.elapsedRealtime()
        _latest.update { it?.copy(volume = level) }
        volumes.trySend(level)
    }

    /** Sends [command] to the paired computer, after any sent before it, and then looks what came of it. */
    fun send(command: CiderCommand) {
        scope.launch {
            sendNow(command)
            // Cider answers before its player has caught up.
            delay(150)
            refresh.trySend(Unit)
        }
    }

    private suspend fun sendNow(command: CiderCommand) {
        val pc = AppSettings.ciderPc.value ?: return
        sending.withLock { pcClient(pc).send(command) }
    }

    suspend fun pair(url: HttpUrl): CiderPairing = pairWithCider(url, Http.transportClient, ::cleartextPermitted)

    private fun pcClient(pc: CiderPc) =
        CiderPcClient(pc, Http.transportClient, SystemClock::elapsedRealtime, ::cleartextPermitted)
}

/**
 * The computer first, as it has the controls; the link where the computer is
 * out of reach, such as away from home. The computer is then tried again now
 * and then, and never once it has turned Shift away: only pairing again helps.
 */
internal class CiderSource(
    private val readPc: suspend () -> CiderReading,
    private val readLink: (suspend () -> CiderReading)?,
    private val nowMs: () -> Long,
) {
    private var pcAnswered = false
    private var pcProblem: CiderProblem? = null
    private var pcAgainAt = 0L

    suspend fun read(): CiderReading {
        val link = readLink ?: return readPc().let {
            if (it is CiderReading.Failed && it.problem == CiderProblem.Unreachable) it.copy(retryMs = PC_RETRY_MS) else it
        }
        if (pcProblem == null || nowMs() >= pcAgainAt) {
            when (val reading = readPc()) {
                is CiderReading.Read -> {
                    pcAnswered = true
                    pcProblem = null
                    return reading
                }
                is CiderReading.Failed -> {
                    // One lost answer is not yet a computer out of reach.
                    if (pcAnswered && reading.problem == CiderProblem.Unreachable) {
                        pcAnswered = false
                        return reading.copy(retryMs = PC_POLL_MS)
                    }
                    pcAnswered = false
                    pcProblem = reading.problem
                    pcAgainAt = if (reading.problem == CiderProblem.Unreachable) nowMs() + PC_AGAIN_MS else Long.MAX_VALUE
                }
            }
        }
        return when (val reading = link()) {
            is CiderReading.Read -> reading.copy(pcProblem = pcProblem)
            // A link that is no good leaves the computer to wait for, so its problem is the one to show.
            is CiderReading.Failed ->
                if (reading.problem == CiderProblem.Unreachable) reading
                else CiderReading.Failed(pcProblem ?: reading.problem)
        }
    }
}

/**
 * Asks [read] again and again, with [pause] in between. A short loss of signal
 * keeps the last song up, as it is most likely still playing; past [GRACE_MS]
 * it is no longer known to be.
 */
internal fun ciderStates(
    read: suspend () -> CiderReading,
    nowMs: () -> Long,
    pause: suspend (Long) -> Unit = { delay(it) },
): Flow<CiderState> = flow {
    emit(CiderState.Loading)
    var goodAt: Long? = null
    var failures = 0
    while (true) {
        when (val reading = read()) {
            is CiderReading.Read -> {
                goodAt = nowMs()
                failures = 0
                emit(
                    reading.playback?.let { CiderState.Showing(it, reading.pcProblem) }
                        ?: CiderState.NothingPlaying(reading.pcProblem),
                )
                pause(reading.nextMs)
            }
            is CiderReading.Failed -> {
                val stuck = reading.problem == CiderProblem.LinkNotFound ||
                    reading.problem == CiderProblem.NotPaired ||
                    reading.problem == CiderProblem.HttpBlocked
                val fresh = goodAt?.let { nowMs() - it < GRACE_MS } == true
                if (stuck || !fresh) emit(CiderState.Failed(reading.problem))
                // Only a new link or pairing helps, or opening the page again.
                if (stuck) return@flow
                pause(reading.retryMs ?: (POLL_MS shl failures).coerceAtMost(MAX_RETRY_MS))
                failures = (failures + 1).coerceAtMost(3)
            }
        }
    }
}

/** Cider asks for its public link to be read every 10 to 15 seconds. */
internal const val POLL_MS = 10_000L
internal const val PC_POLL_MS = 1_000L
internal const val PC_AGAIN_MS = 15_000L
private const val PC_RETRY_MS = 5_000L
internal const val GRACE_MS = 15_000L
private const val MAX_RETRY_MS = 30_000L
private const val VOLUME_HOLD_MS = 1_500L
