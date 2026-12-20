package app.shift.player.data.listentogether

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import app.shift.player.auth.EncryptedPrefs
import app.shift.player.data.DebugLog as Log
import computer.iroh.Connection
import computer.iroh.Endpoint
import computer.iroh.EndpointAddr
import computer.iroh.EndpointId
import computer.iroh.EndpointOptions
import computer.iroh.PathChangeCallback
import computer.iroh.PathSnapshot
import computer.iroh.RecvStream
import computer.iroh.RelayMode
import computer.iroh.SecretKey
import computer.iroh.SendStream
import computer.iroh.WatchHandle
import computer.iroh.presetN0
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

enum class P2pPathKind { UNKNOWN, DIRECT, RELAY }

/**
 * Manages the iroh QUIC peer-to-peer endpoint for Listen Together.
 *
 * Uses `presetN0()` so direct P2P hole-punching and public `n0` relay fallback
 * work with zero setup and no hardcoded relay URLs or API secrets. An optional
 * user-provided relay URL overrides the preset relay list. The device's Ed25519
 * private key stays in Keystore-backed [EncryptedPrefs] and is never exported
 * by `AppSettings.exportPrefs()`.
 */
internal class IrohPartyTransport(
    private val context: Context,
    private val onFrame: (String) -> Unit,
    private val onConnectionState: (ListenTogether.Connection, String?) -> Unit,
    private val onClockReset: () -> Unit,
    private val getPartyPositionMs: () -> Long?,
    private val getIsPlaying: () -> Boolean,
    private val getClockNowMs: () -> Long,
    private val onInviteLinkChanged: (String) -> Unit = {},
    private val isAudioSharingEnabled: () -> Boolean = { true },
    private val resolveHostTrackUri: (String) -> String? = { null },
    private val getStreamQuality: () -> P2pStreamQuality = { P2pStreamQuality.ORIGINAL },
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = IrohPartyProtocol.json

    private val _pathKind = MutableStateFlow(P2pPathKind.UNKNOWN)
    val pathKind: StateFlow<P2pPathKind> = _pathKind.asStateFlow()

    private val _activeRttMs = MutableStateFlow(0L)
    val activeRttMs: StateFlow<Long> = _activeRttMs.asStateFlow()

    @Volatile private var endpoint: Endpoint? = null
    @Volatile private var hostState: IrohPartyHostState? = null
    @Volatile private var hostMemberId: String? = null
    @Volatile private var sessionJob: Job? = null
    @Volatile private var heartbeatJob: Job? = null
    @Volatile private var sweepJob: Job? = null
    @Volatile private var guestSend: SendStream? = null
    @Volatile private var guestConnection: Connection? = null
    @Volatile private var guestToken: String? = null
    @Volatile private var pathWatchHandle: WatchHandle? = null
    @Volatile private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var latestSnapshot: PartySnapshot? = null
    @Volatile private var myMemberId: String? = null
    @Volatile private var currentRemoteAddr: EndpointAddr? = null
    @Volatile private var audioStreamer: P2pAudioStreamer? = null
    @Volatile private var audioProxy: P2pAudioProxy? = null
    private val snapshotLock = Any()
    private val guestWriteMutex = Mutex()
    private val reconnectWakeup = Channel<Unit>(Channel.CONFLATED)

    private data class MigrationTarget(
        val newHostEndpointId: String,
        val newJoinSecret: String,
    )

    private class PeerWriter(
        val connection: Connection,
        val send: SendStream,
        val writeMutex: Mutex = Mutex(),
    )

    private val hostPeers = ConcurrentHashMap<String, PeerWriter>()

    val isHosting: Boolean get() = hostState != null
    val isActive: Boolean get() = endpoint != null

    /** Starts hosting a new P2P party and returns its membership + shareable invite link. */
    suspend fun startHost(
        hostRequest: JoinRequest,
        maxMembers: Int,
        autoplayEnabled: Boolean,
        customRelayUrl: String? = null,
    ): Pair<PartyMembership, String> {
        stop()
        IrohPack.ensureLoaded()
        val secretKeyBytes = loadOrCreateSecretKeyBytes()
            ?: throw ListenTogether.PartyException(
                "no_secure_storage",
                "This phone’s secure storage isn’t available, so it can’t host a P2P party.",
            )
        val ep = bindEndpoint(secretKeyBytes, customRelayUrl)
        endpoint = ep
        // Wait briefly for relay registration so the invite link carries a relay hint when available.
        withTimeoutOrNull(4_000L) { ep.online() }

        val code = IrohPartyProtocol.generatePartyCode()
        val joinSecret = IrohPartyProtocol.generateSecret(16)
        val state = IrohPartyHostState(
            code = code,
            joinSecret = joinSecret,
            maxMembers = maxMembers,
            autoplayEnabled = autoplayEnabled,
        )
        val membership = state.registerHost(hostRequest, hostEndpointId = ep.id().toString())
        hostState = state
        hostMemberId = membership.you.memberId
        myMemberId = membership.you.memberId
        synchronized(snapshotLock) { latestSnapshot = membership.party }

        val addr = ep.addr()
        val inviteLink = JamInviteLink.irohUrl(
            nodeId = ep.id().toString(),
            relayUrl = addr.relayUrl(),
            token = joinSecret,
            code = code,
        )

        onConnectionState(ListenTogether.Connection.LIVE, null)
        sessionJob = scope.launch { runHostAcceptLoop(ep, state) }
        heartbeatJob = scope.launch { runHostHeartbeatLoop(state) }
        sweepJob = scope.launch { runHostSweepLoop(state) }
        return membership to inviteLink
    }

    /** Joins a remote host's P2P party from a parsed `shift://party/iroh?...` invite. */
    suspend fun startGuest(
        invite: ParsedJamInvite,
        request: JoinRequest,
        onJoined: (PartyMembership) -> Unit,
        customRelayUrl: String? = null,
    ) {
        val nodeIdStr = invite.nodeId ?: throw ListenTogether.PartyException("bad_invite", "Invalid P2P invite link.")
        val secret = invite.joinToken ?: throw ListenTogether.PartyException("bad_invite", "Missing invite secret.")
        stop()
        IrohPack.ensureLoaded()
        val secretKeyBytes = loadOrCreateSecretKeyBytes()
            ?: throw ListenTogether.PartyException(
                "no_secure_storage",
                "This phone’s secure storage isn’t available, so it can’t join a P2P party.",
            )
        val ep = bindEndpoint(secretKeyBytes, customRelayUrl, invite.relayUrl)
        endpoint = ep
        guestToken = null
        onConnectionState(ListenTogether.Connection.CONNECTING, null)

        val remoteId = runCatching { EndpointId.fromString(nodeIdStr) }.getOrElse {
            stop()
            throw ListenTogether.PartyException("bad_invite", "Invalid P2P host address.")
        }
        val relayHint = invite.relayUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: customRelayUrl?.trim()?.takeIf { it.isNotBlank() }
        val remoteAddr = EndpointAddr(remoteId, relayHint, emptyList())
        currentRemoteAddr = remoteAddr
        val firstJoin = connectAndJoinGuest(ep, remoteAddr, secret, request, rejoinToken = null)
        guestToken = firstJoin.membership.token
        myMemberId = firstJoin.membership.you.memberId
        synchronized(snapshotLock) { latestSnapshot = firstJoin.membership.party }
        onJoined(firstJoin.membership)
        onConnectionState(ListenTogether.Connection.LIVE, null)

        registerNetworkCallback()
        sessionJob = scope.launch {
            runGuestLoop(
                ep = ep,
                initialRemoteNodeId = nodeIdStr,
                initialRemoteAddr = remoteAddr,
                initialSecret = secret,
                fallbackRelayUrl = relayHint,
                request = request,
                initialConn = firstJoin.connection,
                initialSend = firstJoin.send,
                initialRecv = firstJoin.recv,
            )
        }
    }

    /** Sends a protocol frame (control, syncQueue, etc.) either in-process as host or over QUIC as guest. */
    fun sendFrame(frame: JsonObject) {
        val text = frame.toString()
        val host = hostState
        val myId = hostMemberId
        if (host != null && myId != null) {
            scope.launch {
                val res = host.handleClientFrame(myId, text)
                res.directReply?.let(onFrame)
                if (res.broadcasts.isNotEmpty()) {
                    res.broadcasts.forEach(onFrame)
                    broadcastToPeers(res.broadcasts)
                }
                res.kickedMemberId?.let { kickPeer(it) }
            }
            return
        }
        val send = guestSend ?: return
        scope.launch {
            runCatching { writeFramed(send, guestWriteMutex, text) }
                .onFailure { Log.w(TAG, "P2P frame not sent: ${it.message}") }
        }
    }

    /** Returns a localhost HTTP loopback URL streaming [videoId] from the active P2P host. */
    fun audioProxyUrl(videoId: String): String? {
        if (isHosting || endpoint == null || currentRemoteAddr == null) return null
        val proxy = audioProxy ?: synchronized(this) {
            audioProxy ?: P2pAudioProxy(
                openHostAudioConnection = {
                    val ep = endpoint ?: throw ListenTogether.PartyException("offline", "Not connected to P2P host.")
                    val addr = currentRemoteAddr ?: throw ListenTogether.PartyException("offline", "No P2P host address.")
                    ep.connect(addr, P2pAudioProtocol.ALPN.toByteArray(Charsets.UTF_8))
                },
                getMemberToken = { guestToken },
                getQuality = getStreamQuality,
            ).also { audioProxy = it }
        }
        return proxy.urlFor(videoId)
    }

    /** Cleanly shuts down the active host or guest session and releases the iroh endpoint. */
    suspend fun stop() {
        unregisterNetworkCallback()
        stopPathWatch()
        audioProxy?.stop()
        audioProxy = null
        audioStreamer = null
        currentRemoteAddr = null
        _pathKind.value = P2pPathKind.UNKNOWN
        _activeRttMs.value = 0L

        val host = hostState
        hostState = null
        hostMemberId = null
        if (host != null) {
            val bye = host.hostByeFrame()
            hostPeers.values.toList().forEach { peer ->
                runCatching { writeFramed(peer.send, peer.writeMutex, bye) }
                runCatching { peer.connection.close(0L, bye.toByteArray(Charsets.UTF_8)) }
            }
            hostPeers.clear()
        }

        sweepJob?.cancel()
        sweepJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        sessionJob?.cancel()
        sessionJob = null
        guestSend = null
        guestToken = null
        myMemberId = null
        synchronized(snapshotLock) { latestSnapshot = null }
        runCatching { guestConnection?.close(0L, ByteArray(0)) }
        guestConnection = null

        val ep = endpoint
        endpoint = null
        if (ep != null) {
            runCatching { ep.shutdown() }
        }
    }

    private fun buildRelayMode(customRelayUrl: String?, fallbackRelayUrl: String? = null): RelayMode? {
        val trimmed = customRelayUrl?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val urls = IrohPublicRelays.relayUrlsFor(trimmed, fallbackRelayUrl)
        if (urls.isEmpty()) {
            throw ListenTogether.PartyException("bad_relay", "Custom relay URL must start with http:// or https://.")
        }
        return runCatching { RelayMode.customFromUrls(urls) }.getOrElse {
            throw ListenTogether.PartyException("bad_relay", "Invalid custom relay URL.")
        }
    }

    private suspend fun bindEndpoint(
        secretKeyBytes: ByteArray,
        customRelayUrl: String? = null,
        fallbackRelayUrl: String? = null,
    ): Endpoint {
        val options = EndpointOptions(
            preset = presetN0(),
            secretKey = secretKeyBytes,
            alpns = listOf(
                IrohPartyProtocol.ALPN.toByteArray(Charsets.UTF_8),
                P2pAudioProtocol.ALPN.toByteArray(Charsets.UTF_8),
            ),
            relayMode = buildRelayMode(customRelayUrl, fallbackRelayUrl),
        )
        return Endpoint.bind(options)
    }

    private suspend fun startPathWatch(conn: Connection): WatchHandle? = runCatching {
        conn.watchPaths(
            object : PathChangeCallback {
                override suspend fun onChange(paths: List<PathSnapshot>) {
                    val selected = paths.firstOrNull { it.isSelected } ?: paths.firstOrNull()
                    if (selected == null) {
                        _pathKind.value = P2pPathKind.UNKNOWN
                        _activeRttMs.value = 0L
                        return
                    }
                    _pathKind.value = when {
                        selected.isIp -> P2pPathKind.DIRECT
                        selected.isRelay -> P2pPathKind.RELAY
                        else -> P2pPathKind.UNKNOWN
                    }
                    _activeRttMs.value = selected.rttMs.toLong()
                }
            },
        )
    }.getOrElse {
        Log.w(TAG, "P2P path watch unavailable: ${it.message}")
        null
    }

    private suspend fun stopPathWatch() {
        val handle = pathWatchHandle
        pathWatchHandle = null
        if (handle != null) {
            runCatching { handle.stop() }
        }
    }

    private fun registerNetworkCallback() {
        unregisterNetworkCallback()
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                reconnectWakeup.trySend(Unit)
            }
        }
        val ok = runCatching {
            manager.registerDefaultNetworkCallback(callback)
        }.isSuccess
        if (ok) {
            networkCallback = callback
        }
    }

    private fun unregisterNetworkCallback() {
        val callback = networkCallback ?: return
        networkCallback = null
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching { manager.unregisterNetworkCallback(callback) }
    }

    private suspend fun runHostAcceptLoop(ep: Endpoint, state: IrohPartyHostState) {
        val streamer = P2pAudioStreamer(
            context = context,
            authenticateToken = state::authenticateToken,
            isSharingEnabled = isAudioSharingEnabled,
            maxConcurrentStreams = { (state.snapshot().maxMembers - 1).coerceAtLeast(1) },
            resolveTrackUri = resolveHostTrackUri,
        ).also { audioStreamer = it }
        while (kotlin.coroutines.coroutineContext.isActive && hostState === state) {
            val incoming = try {
                ep.acceptNext() ?: break
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.w(TAG, "P2P accept error: ${e.message}")
                delay(250L)
                continue
            }
            scope.launch {
                val conn = runCatching { incoming.accept().connect() }.getOrElse {
                    Log.w(TAG, "P2P handshake failed: ${it.message}")
                    return@launch
                }
                val negotiated = conn.alpn()
                when {
                    negotiated.contentEquals(IrohPartyProtocol.ALPN.toByteArray(Charsets.UTF_8)) ->
                        handleHostConnection(conn, state)
                    negotiated.contentEquals(P2pAudioProtocol.ALPN.toByteArray(Charsets.UTF_8)) ->
                        streamer.handleConnection(conn)
                    else -> runCatching { conn.close(1L, ByteArray(0)) }
                }
            }
        }
    }

    private suspend fun handleHostConnection(conn: Connection, state: IrohPartyHostState) {
        var memberId: String? = null
        try {
            val bi = conn.acceptBi()
            val send = bi.send()
            val recv = bi.recv()
            val writer = PeerWriter(conn, send)

            val joinRaw = readFramed(recv)
            val joinObj = runCatching { json.parseToJsonElement(joinRaw).jsonObject }.getOrNull() ?: return
            if (joinObj["type"]?.jsonPrimitive?.contentOrNull != "join") return
            val presentedSecret = joinObj["secret"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val rejoinToken = joinObj["rejoinToken"]?.jsonPrimitive?.contentOrNull
            val guestEndpointId = joinObj["endpointId"]?.jsonPrimitive?.contentOrNull
            val rejoinMemberId = joinObj["rejoinMemberId"]?.jsonPrimitive?.contentOrNull
            val req = joinObj["request"]?.let {
                runCatching { json.decodeFromJsonElement(JoinRequest.serializer(), it) }.getOrNull()
            } ?: return

            val joinRes = state.join(presentedSecret, req, rejoinToken, guestEndpointId, rejoinMemberId)
            joinRes.directReply?.let { writeFramed(send, writer.writeMutex, it) }
            val joined = joinRes.welcomeMember ?: run {
                conn.close(1L, ByteArray(0))
                return
            }
            joinRes.postWelcomeFrames.forEach { writeFramed(send, writer.writeMutex, it) }
            memberId = joined.first.memberId
            hostPeers[memberId] = writer
            if (joinRes.broadcasts.isNotEmpty()) {
                joinRes.broadcasts.forEach(onFrame)
                broadcastToPeers(joinRes.broadcasts)
            }

            while (kotlin.coroutines.coroutineContext.isActive && hostState === state) {
                val frame = readFramed(recv)
                val res = state.handleClientFrame(memberId, frame)
                res.directReply?.let { writeFramed(send, writer.writeMutex, it) }
                if (res.broadcasts.isNotEmpty()) {
                    res.broadcasts.forEach(onFrame)
                    broadcastToPeers(res.broadcasts)
                }
                res.kickedMemberId?.let { kickPeer(it) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.w(TAG, "P2P peer connection closed: ${e.message}")
        } finally {
            if (memberId != null) {
                hostPeers.remove(memberId)
                if (hostState === state) {
                    val left = state.markDisconnected(memberId)
                    if (left.broadcasts.isNotEmpty()) {
                        left.broadcasts.forEach(onFrame)
                        broadcastToPeers(left.broadcasts)
                    }
                }
            }
            runCatching { conn.close(0L, ByteArray(0)) }
        }
    }

    private suspend fun runHostHeartbeatLoop(state: IrohPartyHostState) {
        while (kotlin.coroutines.coroutineContext.isActive && hostState === state) {
            delay(IrohPartyProtocol.HEARTBEAT_INTERVAL_MS)
            val beat = state.heartbeatFrame()
            onFrame(beat)
            broadcastToPeers(listOf(beat))
        }
    }

    private suspend fun runHostSweepLoop(state: IrohPartyHostState) {
        while (kotlin.coroutines.coroutineContext.isActive && hostState === state) {
            delay(IrohPartyProtocol.SWEEP_INTERVAL_MS)
            val res = state.sweepExpiredMembers()
            if (res.broadcasts.isNotEmpty()) {
                res.broadcasts.forEach(onFrame)
                broadcastToPeers(res.broadcasts)
            }
        }
    }

    private suspend fun broadcastToPeers(frames: List<String>) {
        if (frames.isEmpty() || hostPeers.isEmpty()) return
        hostPeers.entries.toList().forEach { (id, peer) ->
            val ok = runCatching {
                frames.forEach { writeFramed(peer.send, peer.writeMutex, it) }
            }.isSuccess
            if (!ok) hostPeers.remove(id)
        }
    }

    private suspend fun kickPeer(memberId: String) {
        val peer = hostPeers.remove(memberId) ?: return
        val bye = buildJsonObject {
            put("type", "bye")
            put("reason", "kicked")
        }.toString()
        runCatching { writeFramed(peer.send, peer.writeMutex, bye) }
        runCatching { peer.connection.close(0L, ByteArray(0)) }
    }

    private class GuestSession(
        val connection: Connection,
        val send: SendStream,
        val recv: RecvStream,
        val membership: PartyMembership,
    )

    private suspend fun connectAndJoinGuest(
        ep: Endpoint,
        remoteAddr: EndpointAddr,
        secret: String,
        request: JoinRequest,
        rejoinToken: String?,
        rejoinMemberId: String? = null,
    ): GuestSession {
        val conn = ep.connect(remoteAddr, IrohPartyProtocol.ALPN.toByteArray(Charsets.UTF_8))
        val bi = conn.openBi()
        val send = bi.send()
        val recv = bi.recv()
        val joinFrame = buildJsonObject {
            put("type", "join")
            put("secret", secret)
            put("endpointId", ep.id().toString())
            if (!rejoinToken.isNullOrBlank()) put("rejoinToken", rejoinToken)
            if (!rejoinMemberId.isNullOrBlank()) put("rejoinMemberId", rejoinMemberId)
            put("request", json.encodeToJsonElement(JoinRequest.serializer(), request))
        }.toString()
        val writeMutex = Mutex()
        writeFramed(send, writeMutex, joinFrame)
        val replyRaw = readFramed(recv)
        val replyObj = runCatching { json.parseToJsonElement(replyRaw).jsonObject }.getOrNull()
            ?: throw ListenTogether.PartyException("bad_reply", "Unexpected reply from host.")
        val type = replyObj["type"]?.jsonPrimitive?.contentOrNull
        if (type == "error") {
            val code = replyObj["error"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val msg = replyObj["message"]?.jsonPrimitive?.contentOrNull ?: "Host refused the connection."
            runCatching { conn.close(0L, ByteArray(0)) }
            throw ListenTogether.PartyException(code, msg)
        }
        if (type != "welcome") {
            runCatching { conn.close(0L, ByteArray(0)) }
            throw ListenTogether.PartyException("bad_reply", "Unexpected reply from host.")
        }
        val token = replyObj["token"]?.jsonPrimitive?.contentOrNull
            ?: throw ListenTogether.PartyException("bad_reply", "Missing session token from host.")
        val party = replyObj["party"]?.let {
            json.decodeFromJsonElement(PartySnapshot.serializer(), it)
        } ?: throw ListenTogether.PartyException("bad_reply", "Missing party state from host.")
        val you = replyObj["you"]?.let {
            json.decodeFromJsonElement(PartyMember.serializer(), it)
        } ?: throw ListenTogether.PartyException("bad_reply", "Missing member state from host.")
        return GuestSession(
            connection = conn,
            send = send,
            recv = recv,
            membership = PartyMembership(code = party.code, token = token, you = you, party = party, serverMs = party.serverMs),
        )
    }

    private suspend fun runGuestLoop(
        ep: Endpoint,
        initialRemoteNodeId: String,
        initialRemoteAddr: EndpointAddr,
        initialSecret: String,
        fallbackRelayUrl: String?,
        request: JoinRequest,
        initialConn: Connection,
        initialSend: SendStream,
        initialRecv: RecvStream,
    ) {
        var conn: Connection? = initialConn
        var send: SendStream? = initialSend
        var recv: RecvStream? = initialRecv
        var activeHostNodeId = initialRemoteNodeId
        var activeRemoteAddr = initialRemoteAddr
        var activeSecret = initialSecret
        var rejoinMemberIdForNextAttempt: String? = null
        val migratedHostIds = HashSet<String>().apply { add(initialRemoteNodeId) }
        var backoffMs = 1_000L
        var disconnectedAtMs: Long? = null

        try {
            while (kotlin.coroutines.coroutineContext.isActive && endpoint === ep) {
                var explicitByeReceived = false
                var pendingMigration: MigrationTarget? = null
                try {
                    if (conn == null || send == null || recv == null) {
                        onConnectionState(ListenTogether.Connection.CONNECTING, null)
                        val rejoined = connectAndJoinGuest(
                            ep = ep,
                            remoteAddr = activeRemoteAddr,
                            secret = activeSecret,
                            request = request,
                            rejoinToken = guestToken,
                            rejoinMemberId = rejoinMemberIdForNextAttempt,
                        )
                        conn = rejoined.connection
                        send = rejoined.send
                        recv = rejoined.recv
                        guestToken = rejoined.membership.token
                        myMemberId = rejoined.membership.you.memberId
                        synchronized(snapshotLock) { latestSnapshot = rejoined.membership.party }
                        rejoinMemberIdForNextAttempt = null
                        disconnectedAtMs = null
                        backoffMs = 1_000L
                        onConnectionState(ListenTogether.Connection.LIVE, null)
                        val welcomeReplay = buildJsonObject {
                            put("type", "welcome")
                            put("you", json.encodeToJsonElement(PartyMember.serializer(), rejoined.membership.you))
                            put("party", json.encodeToJsonElement(PartySnapshot.serializer(), rejoined.membership.party))
                        }.toString()
                        onFrame(welcomeReplay)
                    }

                    guestConnection = conn
                    guestSend = send
                    pathWatchHandle = startPathWatch(conn)
                    while (reconnectWakeup.tryReceive().isSuccess) {
                        // Drop stale network signals fired while the connection was healthy.
                    }
                    val activeSend = send
                    val pingJob = scope.launch { guestPingLoop(activeSend) }
                    val reportJob = scope.launch { guestReportLoop(activeSend) }
                    try {
                        while (kotlin.coroutines.coroutineContext.isActive && endpoint === ep) {
                            val raw = readFramed(recv)
                            val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                            val frameType = obj?.get("type")?.jsonPrimitive?.contentOrNull
                            if (obj != null) {
                                trackGuestFrame(obj, frameType)
                                when (frameType) {
                                    "hostMigration" -> {
                                        val nextEp = obj["newHostEndpointId"]?.jsonPrimitive?.contentOrNull?.trim()
                                        val nextSecret = obj["newJoinSecret"]?.jsonPrimitive?.contentOrNull?.trim()
                                        if (!nextEp.isNullOrBlank() && !nextSecret.isNullOrBlank()) {
                                            activeSecret = nextSecret
                                            if (nextEp != activeHostNodeId && nextEp != ep.id().toString()) {
                                                pendingMigration = MigrationTarget(nextEp, nextSecret)
                                                break
                                            }
                                        }
                                        continue
                                    }

                                    "bye" -> {
                                        val reason = obj["reason"]?.jsonPrimitive?.contentOrNull
                                        onFrame(raw)
                                        if (reason == "host_ended" || reason == "kicked") {
                                            explicitByeReceived = true
                                            break
                                        }
                                        continue
                                    }
                                }
                            }
                            onFrame(raw)
                        }
                    } finally {
                        pingJob.cancel()
                        reportJob.cancel()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: ListenTogether.PartyException) {
                    onConnectionState(ListenTogether.Connection.OFFLINE, e.message)
                    return
                } catch (e: Exception) {
                    Log.w(TAG, "P2P guest link dropped: ${e.message}")
                } finally {
                    stopPathWatch()
                    _pathKind.value = P2pPathKind.UNKNOWN
                    _activeRttMs.value = 0L
                    guestSend = null
                    runCatching { conn?.close(0L, ByteArray(0)) }
                    guestConnection = null
                    conn = null
                    send = null
                    recv = null
                }

                if (explicitByeReceived || !kotlin.coroutines.coroutineContext.isActive || endpoint !== ep) return

                val migration = pendingMigration
                if (migration != null) {
                    val nextId = runCatching { EndpointId.fromString(migration.newHostEndpointId) }.getOrNull()
                    if (nextId != null) {
                        migratedHostIds.add(migration.newHostEndpointId)
                        activeHostNodeId = migration.newHostEndpointId
                        activeRemoteAddr = EndpointAddr(nextId, fallbackRelayUrl, emptyList())
                    currentRemoteAddr = activeRemoteAddr
                        activeSecret = migration.newJoinSecret
                        guestToken = null
                        rejoinMemberIdForNextAttempt = myMemberId
                        disconnectedAtMs = null
                        backoffMs = 1_000L
                        onClockReset()
                        onConnectionState(ListenTogether.Connection.CONNECTING, null)
                        continue
                    }
                }

                val now = getClockNowMs()
                val since = disconnectedAtMs ?: now.also { disconnectedAtMs = it }
                if (now - since >= IrohPartyProtocol.HOST_GRACE_MS) {
                    val snap = synchronized(snapshotLock) { latestSnapshot }
                    val myId = myMemberId
                    val surviving = snap?.members
                        ?.filter { !it.isHost && it.irohEndpointId != activeHostNodeId }
                        .orEmpty()
                    val winner = IrohPartyProtocol.electNextHost(surviving)
                    if (winner != null && snap != null && myId != null) {
                        if (winner.memberId == myId) {
                            promoteSelfToHost(
                                ep = ep,
                                snapshot = snap,
                                newHostMemberId = myId,
                                oldSecret = activeSecret,
                                fallbackRelayUrl = fallbackRelayUrl,
                            )
                            return
                        }
                        val nextNodeId = winner.irohEndpointId
                        val nextRemoteId = nextNodeId?.let { runCatching { EndpointId.fromString(it) }.getOrNull() }
                        if (nextRemoteId != null && migratedHostIds.add(nextNodeId)) {
                            Log.i(TAG, "Migrating P2P guest to promoted host ${winner.displayName}")
                            activeHostNodeId = nextNodeId
                            activeRemoteAddr = EndpointAddr(nextRemoteId, fallbackRelayUrl, emptyList())
                    currentRemoteAddr = activeRemoteAddr
                            guestToken = null
                            rejoinMemberIdForNextAttempt = myId
                            disconnectedAtMs = null
                            backoffMs = 1_000L
                            onClockReset()
                            onConnectionState(ListenTogether.Connection.CONNECTING, null)
                            continue
                        }
                    }
                    val bye = buildJsonObject {
                        put("type", "bye")
                        put("reason", "host_timeout")
                    }.toString()
                    onFrame(bye)
                    return
                }
                onClockReset()
                onConnectionState(ListenTogether.Connection.CONNECTING, null)
                val waitMs = backoffMs / 2 + Random.nextLong(backoffMs + 1)
                val woken = withTimeoutOrNull(waitMs) { reconnectWakeup.receive() } != null
                backoffMs = if (woken) 1_000L else (backoffMs * 2).coerceAtMost(15_000L)
            }
        } finally {
            if (hostState == null) {
                unregisterNetworkCallback()
            }
        }
    }

    private fun trackGuestFrame(obj: JsonObject, type: String?) {
        synchronized(snapshotLock) {
            when (type) {
                "welcome" -> {
                    val party = obj["party"]?.let {
                        runCatching { json.decodeFromJsonElement(PartySnapshot.serializer(), it) }.getOrNull()
                    }
                    val you = obj["you"]?.let {
                        runCatching { json.decodeFromJsonElement(PartyMember.serializer(), it) }.getOrNull()
                    }
                    if (party != null) latestSnapshot = party
                    if (you != null) myMemberId = you.memberId
                }

                "state" -> {
                    val playback = obj["playback"]?.let {
                        runCatching { json.decodeFromJsonElement(PartyPlayback.serializer(), it) }.getOrNull()
                    } ?: return
                    val current = latestSnapshot ?: return
                    latestSnapshot = current.copy(playback = playback)
                }

                "queue" -> {
                    val queue = obj["queue"]?.let {
                        runCatching { json.decodeFromJsonElement(PartyQueue.serializer(), it) }.getOrNull()
                    } ?: return
                    val current = latestSnapshot ?: return
                    latestSnapshot = current.copy(queue = queue)
                }

                "members" -> {
                    val members = obj["members"]?.let {
                        runCatching {
                            json.decodeFromJsonElement(ListSerializer(PartyMember.serializer()), it)
                        }.getOrNull()
                    } ?: return
                    val current = latestSnapshot ?: return
                    val maxMembers = obj["maxMembers"]?.jsonPrimitive?.intOrNull ?: current.maxMembers
                    val hostOnly = obj["hostOnlyControl"]?.jsonPrimitive?.booleanOrNull ?: current.hostOnlyControl
                    latestSnapshot = current.copy(
                        members = members,
                        maxMembers = maxMembers,
                        hostOnlyControl = hostOnly,
                    )
                }
            }
        }
    }

    private suspend fun promoteSelfToHost(
        ep: Endpoint,
        snapshot: PartySnapshot,
        newHostMemberId: String,
        oldSecret: String,
        fallbackRelayUrl: String?,
    ) {
        unregisterNetworkCallback()
        stopPathWatch()
        val newJoinSecret = IrohPartyProtocol.generateSecret(16)
        val myNodeId = ep.id().toString()
        val migrated = IrohPartyHostState.migrateFromSnapshot(
            snapshot = snapshot,
            newJoinSecret = newJoinSecret,
            newHostMemberId = newHostMemberId,
            newHostEndpointId = myNodeId,
            graceSecret = oldSecret,
        )
        hostState = migrated
        hostMemberId = newHostMemberId
        _pathKind.value = P2pPathKind.UNKNOWN
        _activeRttMs.value = 0L

        val relayHint = runCatching { ep.addr().relayUrl() }.getOrNull() ?: fallbackRelayUrl
        val inviteLink = JamInviteLink.irohUrl(
            nodeId = myNodeId,
            relayUrl = relayHint,
            token = newJoinSecret,
            code = migrated.code,
        )
        onInviteLinkChanged(inviteLink)
        onConnectionState(ListenTogether.Connection.LIVE, null)

        val migratedSnap = migrated.snapshot()
        val me = migratedSnap.members.firstOrNull { it.memberId == newHostMemberId }
        if (me != null) {
            val welcomeReplay = buildJsonObject {
                put("type", "welcome")
                put("you", json.encodeToJsonElement(PartyMember.serializer(), me))
                put("party", json.encodeToJsonElement(PartySnapshot.serializer(), migratedSnap))
            }.toString()
            onFrame(welcomeReplay)
        }
        onFrame(migrated.membersFrame())

        heartbeatJob = scope.launch { runHostHeartbeatLoop(migrated) }
        sweepJob = scope.launch { runHostSweepLoop(migrated) }
        sessionJob = scope.launch { runHostAcceptLoop(ep, migrated) }
    }

    private suspend fun guestPingLoop(send: SendStream) {
        repeat(4) {
            sendGuestPing(send)
            delay(300L)
        }
        while (kotlin.coroutines.coroutineContext.isActive) {
            delay(15_000L)
            sendGuestPing(send)
        }
    }

    private suspend fun sendGuestPing(send: SendStream) {
        val frame = buildJsonObject {
            put("type", "ping")
            put("clientMs", getClockNowMs())
        }.toString()
        runCatching { writeFramed(send, guestWriteMutex, frame) }
    }

    private suspend fun guestReportLoop(send: SendStream) {
        while (kotlin.coroutines.coroutineContext.isActive) {
            delay(10_000L)
            val pos = getPartyPositionMs() ?: continue
            val frame = buildJsonObject {
                put("type", "report")
                put("positionMs", pos)
                put("isPlaying", getIsPlaying())
            }.toString()
            runCatching { writeFramed(send, guestWriteMutex, frame) }
        }
    }

    private suspend fun writeFramed(send: SendStream, mutex: Mutex, payload: String) {
        val bytes = IrohPartyProtocol.encodeFrame(payload)
        mutex.withLock { send.writeAll(bytes) }
    }

    private suspend fun readFramed(recv: RecvStream): String {
        val header = recv.readExact(4u)
        val length = IrohPartyProtocol.decodeFrameLength(header)
        val body = recv.readExact(length.toUInt())
        return String(body, Charsets.UTF_8)
    }

    private fun loadOrCreateSecretKeyBytes(): ByteArray? {
        val secure = EncryptedPrefs.openSecure(context, SECRET_PREFS) ?: return null
        val hex = PartySecretStore(
            readSecure = { secure.getString(KEY_IROH_SECRET, null) },
            writeSecureVerified = { value ->
                secure.edit().putString(KEY_IROH_SECRET, value).commit() &&
                    secure.getString(KEY_IROH_SECRET, null) == value
            },
            readLegacy = { null },
            removeLegacy = {},
            generate = {
                SecretKey.generate().use { key ->
                    key.toBytes().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
                }
            },
        ).secretOrNull() ?: return null
        return hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }

    private companion object {
        const val TAG = "IrohPartyTransport"
        const val SECRET_PREFS = "shift_party_secret"
        const val KEY_IROH_SECRET = "iroh_secret_key"
    }
}
