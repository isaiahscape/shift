package app.shift.player.data.listentogether

import android.content.Context
import app.shift.player.auth.EncryptedPrefs
import app.shift.player.data.DebugLog as Log
import computer.iroh.Connection
import computer.iroh.Endpoint
import computer.iroh.EndpointAddr
import computer.iroh.EndpointId
import computer.iroh.EndpointOptions
import computer.iroh.RecvStream
import computer.iroh.SecretKey
import computer.iroh.SendStream
import computer.iroh.presetN0
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Manages the iroh QUIC peer-to-peer endpoint for Listen Together.
 *
 * Uses `presetN0()` so direct P2P hole-punching and public `n0` relay fallback
 * work with zero setup and no hardcoded relay URLs or API secrets. The device's
 * Ed25519 private key stays in Keystore-backed [EncryptedPrefs] and is never
 * exported by `AppSettings.exportPrefs()`.
 */
internal class IrohPartyTransport(
    private val context: Context,
    private val onFrame: (String) -> Unit,
    private val onConnectionState: (ListenTogether.Connection, String?) -> Unit,
    private val onClockReset: () -> Unit,
    private val getPartyPositionMs: () -> Long?,
    private val getIsPlaying: () -> Boolean,
    private val getClockNowMs: () -> Long,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = IrohPartyProtocol.json

    @Volatile private var endpoint: Endpoint? = null
    @Volatile private var hostState: IrohPartyHostState? = null
    @Volatile private var hostMemberId: String? = null
    @Volatile private var sessionJob: Job? = null
    @Volatile private var heartbeatJob: Job? = null
    @Volatile private var guestSend: SendStream? = null
    @Volatile private var guestConnection: Connection? = null
    @Volatile private var guestToken: String? = null
    private val guestWriteMutex = Mutex()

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
    ): Pair<PartyMembership, String> {
        stop()
        IrohPack.ensureLoaded()
        val secretKeyBytes = loadOrCreateSecretKeyBytes()
            ?: throw ListenTogether.PartyException(
                "no_secure_storage",
                "This phone’s secure storage isn’t available, so it can’t host a P2P party.",
            )
        val ep = bindEndpoint(secretKeyBytes)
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
        val membership = state.registerHost(hostRequest)
        hostState = state
        hostMemberId = membership.you.memberId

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
        return membership to inviteLink
    }

    /** Joins a remote host's P2P party from a parsed `shift://party/iroh?...` invite. */
    suspend fun startGuest(
        invite: ParsedJamInvite,
        request: JoinRequest,
        onJoined: (PartyMembership) -> Unit,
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
        val ep = bindEndpoint(secretKeyBytes)
        endpoint = ep
        guestToken = null
        onConnectionState(ListenTogether.Connection.CONNECTING, null)

        val remoteId = runCatching { EndpointId.fromString(nodeIdStr) }.getOrElse {
            stop()
            throw ListenTogether.PartyException("bad_invite", "Invalid P2P host address.")
        }
        val remoteAddr = EndpointAddr(remoteId, invite.relayUrl, emptyList())
        val firstJoin = connectAndJoinGuest(ep, remoteAddr, secret, request, rejoinToken = null)
        guestToken = firstJoin.membership.token
        onJoined(firstJoin.membership)
        onConnectionState(ListenTogether.Connection.LIVE, null)

        sessionJob = scope.launch {
            runGuestLoop(ep, remoteAddr, secret, request, firstJoin.connection, firstJoin.send, firstJoin.recv)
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

    /** Cleanly shuts down the active host or guest session and releases the iroh endpoint. */
    suspend fun stop() {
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

        heartbeatJob?.cancel()
        heartbeatJob = null
        sessionJob?.cancel()
        sessionJob = null
        guestSend = null
        guestToken = null
        runCatching { guestConnection?.close(0L, ByteArray(0)) }
        guestConnection = null

        val ep = endpoint
        endpoint = null
        if (ep != null) {
            runCatching { ep.shutdown() }
        }
    }

    private suspend fun bindEndpoint(secretKeyBytes: ByteArray): Endpoint {
        val options = EndpointOptions(
            preset = presetN0(),
            secretKey = secretKeyBytes,
            alpns = listOf(IrohPartyProtocol.ALPN.toByteArray(Charsets.UTF_8)),
        )
        return Endpoint.bind(options)
    }

    private suspend fun runHostAcceptLoop(ep: Endpoint, state: IrohPartyHostState) {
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
                if (!conn.alpn().contentEquals(IrohPartyProtocol.ALPN.toByteArray(Charsets.UTF_8))) {
                    runCatching { conn.close(1L, ByteArray(0)) }
                    return@launch
                }
                handleHostConnection(conn, state)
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
            val req = joinObj["request"]?.let {
                runCatching { json.decodeFromJsonElement(JoinRequest.serializer(), it) }.getOrNull()
            } ?: return

            val joinRes = state.join(presentedSecret, req, rejoinToken)
            joinRes.directReply?.let { writeFramed(send, writer.writeMutex, it) }
            val joined = joinRes.welcomeMember ?: run {
                conn.close(1L, ByteArray(0))
                return
            }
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
    ): GuestSession {
        val conn = ep.connect(remoteAddr, IrohPartyProtocol.ALPN.toByteArray(Charsets.UTF_8))
        val bi = conn.openBi()
        val send = bi.send()
        val recv = bi.recv()
        val joinFrame = buildJsonObject {
            put("type", "join")
            put("secret", secret)
            if (!rejoinToken.isNullOrBlank()) put("rejoinToken", rejoinToken)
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
        remoteAddr: EndpointAddr,
        secret: String,
        request: JoinRequest,
        initialConn: Connection,
        initialSend: SendStream,
        initialRecv: RecvStream,
    ) {
        var conn: Connection? = initialConn
        var send: SendStream? = initialSend
        var recv: RecvStream? = initialRecv
        var backoffMs = 1_000L
        var disconnectedAtMs: Long? = null

        while (kotlin.coroutines.coroutineContext.isActive && endpoint === ep) {
            try {
                if (conn == null || send == null || recv == null) {
                    onConnectionState(ListenTogether.Connection.CONNECTING, null)
                    val rejoined = connectAndJoinGuest(ep, remoteAddr, secret, request, guestToken)
                    conn = rejoined.connection
                    send = rejoined.send
                    recv = rejoined.recv
                    guestToken = rejoined.membership.token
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
                val activeSend = send
                val pingJob = scope.launch { guestPingLoop(activeSend) }
                val reportJob = scope.launch { guestReportLoop(activeSend) }
                try {
                    while (kotlin.coroutines.coroutineContext.isActive && endpoint === ep) {
                        val raw = readFramed(recv)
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
                guestSend = null
                runCatching { conn?.close(0L, ByteArray(0)) }
                guestConnection = null
                conn = null
                send = null
                recv = null
            }

            if (!kotlin.coroutines.coroutineContext.isActive || endpoint !== ep) return
            val now = getClockNowMs()
            val since = disconnectedAtMs ?: now.also { disconnectedAtMs = it }
            if (now - since >= IrohPartyProtocol.HOST_GRACE_MS) {
                val bye = buildJsonObject {
                    put("type", "bye")
                    put("reason", "host_timeout")
                }.toString()
                onFrame(bye)
                return
            }
            onClockReset()
            onConnectionState(ListenTogether.Connection.CONNECTING, null)
            delay(backoffMs / 2 + Random.nextLong(backoffMs + 1))
            backoffMs = (backoffMs * 2).coerceAtMost(15_000L)
        }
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
