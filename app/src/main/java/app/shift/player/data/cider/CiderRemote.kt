package app.shift.player.data.cider

import android.os.SystemClock
import app.shift.player.data.Http
import app.shift.player.data.lyrics.LyricLine
import app.shift.player.data.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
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

    /** One line for all: a dragged row is many moves, which only mean anything in their order. */
    private val commands = Channel<CiderCommand>(Channel.UNLIMITED)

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

    private val _queue = MutableStateFlow<CiderQueue?>(null)

    /** Cider's queue around the song playing, kept up only while [keepQueue] runs. */
    val queue: StateFlow<CiderQueue?> = _queue.asStateFlow()

    @Volatile
    private var queueEditedAt = 0L

    private var starting: Job? = null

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
        scope.launch {
            for (command in commands) {
                sendNow(command)
                launch {
                    // Cider answers before its player has caught up.
                    delay(150)
                    refresh.trySend(Unit)
                    if (command is CiderCommand.SetShuffle && _queue.value != null) loadQueue()
                }
            }
        }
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
        // Shown at once: a row put down must not jump back while Cider is told.
        when (command) {
            is CiderCommand.Move -> editQueue { it.moved(command.from, command.to) }
            is CiderCommand.Remove -> editQueue { it.without(command.place) }
            else -> Unit
        }
        commands.trySend(command)
    }

    private fun editQueue(edit: (CiderQueue) -> CiderQueue) {
        queueEditedAt = SystemClock.elapsedRealtime()
        _queue.update { it?.let(edit) }
    }

    /** Keeps [queue] current for as long as it runs: read anew with every song, and now and then in between. */
    suspend fun keepQueue() {
        latest.map { it?.takeIf(CiderPlayback::canControl)?.let { song -> song.title to song.artist } }
            .distinctUntilChanged()
            .collectLatest { song ->
                while (song != null) {
                    loadQueue()
                    delay(QUEUE_POLL_MS)
                }
                _queue.value = null
            }
    }

    private suspend fun loadQueue() {
        val client = pcClient(AppSettings.ciderPc.value ?: return)
        val at = (client.queue(0, 1) as? CiderAnswer.Ok)?.value?.current
        // One before the song playing, for the swipe back to it.
        val read = at?.let { client.queue((it - 1).coerceAtLeast(0), CIDER_PAGE) as? CiderAnswer.Ok }?.value
        // One that did not come is no reason to empty the list: a computer out of reach ends [keepQueue]'s song.
        if (read == null) return
        // An answer from before an edit must not undo it.
        if (SystemClock.elapsedRealtime() - queueEditedAt > EDIT_HOLD_MS) _queue.value = read
    }

    private fun isPlaying(title: String, artist: String): Boolean =
        _latest.value?.let { it.title == title && it.artist == artist } == true

    /** The lyrics Cider has for [title], as long as that is what it is playing. */
    internal suspend fun lyrics(title: String, artist: String): CiderAnswer<List<LyricLine>> =
        aboutSong(title, artist) { it.lyrics() }

    internal suspend fun songStatus(title: String, artist: String): CiderAnswer<CiderSongStatus> =
        aboutSong(title, artist) { it.songStatus() }

    /** Cider only speaks of "the song playing", so an answer that came after it changed is of another one. */
    private suspend fun <T> aboutSong(
        title: String,
        artist: String,
        ask: suspend (CiderPcClient) -> CiderAnswer<T>,
    ): CiderAnswer<T> {
        val pc = AppSettings.ciderPc.value ?: return CiderAnswer.Failed(CiderProblem.NotPaired)
        if (!isPlaying(title, artist)) return CiderAnswer.Failed(CiderProblem.Unreachable)
        val answer = ask(pcClient(pc))
        return if (isPlaying(title, artist)) answer else CiderAnswer.Failed(CiderProblem.Unreachable)
    }

    /** Makes [change] to [title] in the listener's Apple Music, unless Cider has moved on to another song. */
    internal suspend fun change(change: CiderSongChange, title: String, artist: String): Boolean {
        val pc = AppSettings.ciderPc.value ?: return false
        return isPlaying(title, artist) && pcClient(pc).change(change)
    }

    /** Suggests less of [title]: Cider goes on to the next song by itself. */
    fun dislike(title: String, artist: String, onFailed: () -> Unit) {
        scope.launch {
            if (!change(CiderSongChange.Dislike, title, artist)) onFailed()
            refresh.trySend(Unit)
        }
    }

    fun playlists(): Flow<CiderList<CiderPlaylist>> = fromPc { client -> ciderPages(client::playlists) }

    fun songs(playlistId: String): Flow<CiderList<CiderTrack>> =
        fromPc { client -> ciderPages { skip -> client.songs(playlistId, skip) } }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> fromPc(list: (CiderPcClient) -> Flow<CiderList<T>>): Flow<CiderList<T>> =
        AppSettings.ciderPc.flatMapLatest { pc ->
            if (pc == null) flowOf(CiderList(problem = CiderProblem.NotPaired)) else list(pcClient(pc))
        }

    /**
     * Plays a playlist on the computer, from its start or from [track], the
     * song at [place] in it. Cider only starts one from the top, so for a song
     * further down it is waited for and then jumped to.
     */
    fun play(playlistId: String, shuffle: Boolean, place: Int = 0, track: CiderTrack? = null, onFailed: () -> Unit) {
        val client = pcClient(AppSettings.ciderPc.value ?: return)
        starting?.cancel()
        starting = scope.launch {
            suspend fun around() = (client.queue(place / QUEUE_PAGE * QUEUE_PAGE, QUEUE_PAGE) as? CiderAnswer.Ok)?.value
            val further = track != null && place > 0
            val before = if (further) around() else null
            // Out of line with the commands: it can take a while, and pause must not wait for it.
            if (!client.play(playlistId, shuffle)) {
                onFailed()
                return@launch
            }
            if (track != null && further) {
                placeOnceLoaded(track, place, before, SystemClock::elapsedRealtime, { delay(it) }) { around() }
                    ?.let { sendNow(CiderCommand.Jump(it)) }
            }
            delay(150)
            refresh.trySend(Unit)
        }
    }

    private suspend fun sendNow(command: CiderCommand) {
        val pc = AppSettings.ciderPc.value ?: return
        sending.withLock { pcClient(pc).send(command) }
    }

    suspend fun pair(url: HttpUrl): CiderPairing = pairWithCider(url, Http.transportClient)

    suspend fun pairFromCode(text: String, onAsking: () -> Unit): CiderPairing =
        pairFromCode(text, Http.transportClient, onAsking, SystemClock::elapsedRealtime)

    private fun pcClient(pc: CiderPc) =
        CiderPcClient(pc, Http.transportClient, SystemClock::elapsedRealtime)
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
                    reading.problem == CiderProblem.NotPaired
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
private const val QUEUE_POLL_MS = 10_000L
private const val EDIT_HOLD_MS = 2_000L

/** As many as Cider gives of its queue at once. */
private const val QUEUE_PAGE = 200
