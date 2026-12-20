package app.shift.player.data.listentogether

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.math.abs
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

internal object IrohPartyProtocol {
    const val ALPN = "shift-party/1"
    const val MAX_FRAME_BYTES = 1024 * 1024 // 1 MiB guard against oversized peer frames
    const val PLAY_LEAD_MS = 350L
    const val MAX_UPCOMING_QUEUE = 100
    const val HEARTBEAT_INTERVAL_MS = 5_000L
    const val HOST_GRACE_MS = 45_000L
    const val SWEEP_INTERVAL_MS = 15_000L
    const val CONTROL_BUDGET_BURST = 6.0
    const val CONTROL_BUDGET_REFILL_PER_SEC = 3.0
    const val FRAME_BUDGET_BURST = 40.0
    const val FRAME_BUDGET_REFILL_PER_SEC = 20.0

    // Excludes ambiguous O and I to match the server party-code alphabet.
    private const val CODE_ALPHABET = "0123456789ABCDEFGHJKLMNPQRSTUVWXYZ"
    private val rng = SecureRandom()

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun generatePartyCode(length: Int = ListenTogether.CODE_LENGTH): String {
        val out = CharArray(length) { CODE_ALPHABET[rng.nextInt(CODE_ALPHABET.length)] }
        return String(out)
    }

    fun generateSecret(byteCount: Int = 24): String {
        val bytes = ByteArray(byteCount)
        rng.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
    }

    fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    /** Encodes a UTF-8 JSON string as a 4-byte big-endian length-prefixed frame. */
    fun encodeFrame(payload: String): ByteArray {
        val body = payload.toByteArray(Charsets.UTF_8)
        require(body.size <= MAX_FRAME_BYTES) { "Frame exceeds $MAX_FRAME_BYTES bytes" }
        return ByteBuffer.allocate(4 + body.size)
            .putInt(body.size)
            .put(body)
            .array()
    }

    /** Decodes the 4-byte big-endian length header, throwing if invalid or oversized. */
    fun decodeFrameLength(header: ByteArray): Int {
        require(header.size == 4) { "Expected 4-byte frame header" }
        val len = ByteBuffer.wrap(header).int
        require(len in 1..MAX_FRAME_BYTES) { "Invalid frame length: $len" }
        return len
    }

    /**
     * Deterministically selects the next host from [members]:
     * picks the connected member with a non-blank [PartyMember.irohEndpointId]
     * having the lowest [PartyMember.joinedAtMs], tie-breaking lexicographically
     * by [PartyMember.memberId].
     */
    fun electNextHost(members: List<PartyMember>): PartyMember? =
        members
            .filter { it.connected && !it.irohEndpointId.isNullOrBlank() }
            .minWithOrNull(compareBy<PartyMember> { it.joinedAtMs }.thenBy { it.memberId })

    /** Builds a `hostMigration` frame announcing the promoted host endpoint and rotated secret. */
    fun hostMigrationFrame(newHostEndpointId: String, newJoinSecret: String, code: String): String =
        buildJsonObject {
            put("type", "hostMigration")
            put("newHostEndpointId", newHostEndpointId)
            put("newJoinSecret", newJoinSecret)
            put("code", code)
        }.toString()
}

/**
 * Result of applying a join, control, or protocol message to [IrohPartyHostState].
 *
 * [directReply] goes only to the acting member (null for in-process host calls).
 * [postWelcomeFrames] are sent directly to a newly admitted peer right after [directReply].
 * [broadcasts] are pushed to every connected member.
 * [kickedMemberId] receives a `bye{reason:"kicked"}` frame and is disconnected.
 */
internal data class HostDispatchResult(
    val directReply: String? = null,
    val postWelcomeFrames: List<String> = emptyList(),
    val broadcasts: List<String> = emptyList(),
    val kickedMemberId: String? = null,
    val welcomeMember: Pair<PartyMember, String>? = null, // member, issued token
)

/**
 * Authoritative in-process party state for iroh P2P hosting.
 *
 * Mirrors the Go party server's `Party` / `PlaybackState` wire contract using
 * the shared [PartyModels.kt] types so guests run the exact same `onFrame`
 * handler as WebSocket parties.
 */
internal class IrohPartyHostState(
    val code: String,
    joinSecret: String,
    maxMembers: Int = 5,
    autoplayEnabled: Boolean = false,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val json = IrohPartyProtocol.json

    @Volatile private var _joinSecret: String = joinSecret
    val joinSecret: String get() = _joinSecret

    private var graceSecret: String? = null
    private var graceSecretExpiresAtMs: Long = 0L

    private var createdAtMs: Long = clockMs()
    private var maxMembers: Int = maxMembers.coerceIn(2, 10)
    private var hostOnlyControl: Boolean = false

    private val members = LinkedHashMap<String, StoredMember>()
    private val tokens = HashMap<String, String>() // token -> memberId

    private var seq: Long = 0
    private var queueSeq: Long = 0
    private var track: PartyTrack? = null
    private var queue: MutableList<PartyTrack> = ArrayList()
    private var queueIndex: Int = -1
    private var isPlaying: Boolean = false
    private var positionMs: Long = 0
    private var anchorMs: Long = createdAtMs
    private var updatedBy: String? = null
    private var startedBy: String? = null
    private var startedByName: String? = null
    private var autoplayEnabled: Boolean = autoplayEnabled
    private var streamMode: String = P2pStreamMode.FALLBACK_ONLY.wire
    private var hostAudioAvailable: Boolean = false
    private var updatedAtMs: Long = createdAtMs

    private class StoredMember(
        val memberId: String,
        val userId: String,
        var deviceId: String,
        var displayName: String,
        val avatarUrl: String?,
        val token: String,
        var isHost: Boolean,
        var connected: Boolean,
        val joinedAtMs: Long,
        var lastSeenMs: Long,
        var irohEndpointId: String? = null,
        var controlBudget: Double = IrohPartyProtocol.CONTROL_BUDGET_BURST,
        var controlBudgetAtMs: Long = joinedAtMs,
        var frameBudget: Double = IrohPartyProtocol.FRAME_BUDGET_BURST,
        var frameBudgetAtMs: Long = joinedAtMs,
    ) {
        fun toWire(): PartyMember = PartyMember(
            memberId = memberId,
            userId = userId,
            displayName = displayName,
            avatarUrl = avatarUrl,
            isHost = isHost,
            connected = connected,
            joinedAtMs = joinedAtMs,
            lastSeenMs = lastSeenMs,
            irohEndpointId = irohEndpointId,
        )
    }

    /** Registers the local host device and returns its initial membership. */
    fun registerHost(
        request: JoinRequest,
        hostEndpointId: String? = null,
    ): PartyMembership = synchronized(lock) {
        val now = clockMs()
        val memberId = IrohPartyProtocol.generateSecret(8)
        val token = IrohPartyProtocol.generateSecret(16)
        val normalizedEndpointId = hostEndpointId?.trim()?.takeIf { it.isNotBlank() }
        val stored = StoredMember(
            memberId = memberId,
            userId = request.userId,
            deviceId = request.deviceId,
            displayName = request.displayName.trim().take(PartyIdentity.MAX_NAME_LENGTH),
            avatarUrl = request.avatarUrl,
            token = token,
            isHost = true,
            connected = true,
            joinedAtMs = now,
            lastSeenMs = now,
            irohEndpointId = normalizedEndpointId,
        )
        members[memberId] = stored
        tokens[token] = memberId
        createdAtMs = now
        anchorMs = now
        updatedAtMs = now
        autoplayEnabled = request.autoplayEnabled ?: autoplayEnabled
        PartyMembership(
            code = code,
            token = token,
            you = stored.toWire(),
            party = snapshotLocked(now),
            serverMs = now,
        )
    }

    /** Admits a remote guest after verifying [presentedSecret]. */
    fun join(
        presentedSecret: String,
        request: JoinRequest,
        rejoinToken: String? = null,
        guestEndpointId: String? = null,
        rejoinMemberId: String? = null,
    ): HostDispatchResult = synchronized(lock) {
        val now = clockMs()
        val normalizedEndpointId = guestEndpointId?.trim()?.takeIf { it.isNotBlank() }
        val matchesPrimary = IrohPartyProtocol.constantTimeEquals(presentedSecret, _joinSecret)
        val matchesGrace = !matchesPrimary &&
            graceSecret != null &&
            now <= graceSecretExpiresAtMs &&
            !rejoinMemberId.isNullOrBlank() &&
            IrohPartyProtocol.constantTimeEquals(presentedSecret, graceSecret!!)

        if (!matchesPrimary && !matchesGrace) {
            return HostDispatchResult(directReply = errorFrame("bad_secret", "This invite link is no longer valid."))
        }

        val postWelcome = ArrayList<String>()
        val stored: StoredMember = if (matchesGrace) {
            val candidate = members[rejoinMemberId]
            val endpointMatches = candidate != null && (
                candidate.irohEndpointId.isNullOrBlank() ||
                    (normalizedEndpointId != null && IrohPartyProtocol.constantTimeEquals(normalizedEndpointId, candidate.irohEndpointId!!))
                )
            if (candidate == null || candidate.connected || !endpointMatches) {
                return HostDispatchResult(directReply = errorFrame("bad_secret", "This invite link is no longer valid."))
            }
            candidate.deviceId = request.deviceId
            candidate.displayName = request.displayName.trim().take(PartyIdentity.MAX_NAME_LENGTH)
                .ifBlank { candidate.displayName }
            candidate.connected = true
            candidate.lastSeenMs = now
            if (normalizedEndpointId != null) candidate.irohEndpointId = normalizedEndpointId
            val hostEpId = members.values.firstOrNull { it.isHost }?.irohEndpointId
            if (!hostEpId.isNullOrBlank()) {
                postWelcome.add(IrohPartyProtocol.hostMigrationFrame(hostEpId, _joinSecret, code))
            }
            candidate
        } else {
            val existing = members.values.firstOrNull { it.deviceId == request.deviceId }
            if (existing != null) {
                if (rejoinToken.isNullOrBlank() || !IrohPartyProtocol.constantTimeEquals(rejoinToken, existing.token)) {
                    return HostDispatchResult(
                        directReply = errorFrame(
                            "rejoin_denied",
                            "This device is already in that party. Rejoin from the app it was joined from.",
                        ),
                    )
                }
                existing.displayName = request.displayName.trim().take(PartyIdentity.MAX_NAME_LENGTH)
                    .ifBlank { existing.displayName }
                existing.connected = true
                existing.lastSeenMs = now
                if (normalizedEndpointId != null) existing.irohEndpointId = normalizedEndpointId
                existing
            } else {
                if (members.size >= maxMembers) {
                    return HostDispatchResult(
                        directReply = errorFrame("party_full", "This party is full ($maxMembers devices)."),
                    )
                }
                val memberId = IrohPartyProtocol.generateSecret(8)
                val token = IrohPartyProtocol.generateSecret(16)
                StoredMember(
                    memberId = memberId,
                    userId = request.userId,
                    deviceId = request.deviceId,
                    displayName = request.displayName.trim().take(PartyIdentity.MAX_NAME_LENGTH),
                    avatarUrl = request.avatarUrl,
                    token = token,
                    isHost = false,
                    connected = true,
                    joinedAtMs = now,
                    lastSeenMs = now,
                    irohEndpointId = normalizedEndpointId,
                ).also {
                    members[it.memberId] = it
                    tokens[it.token] = it.memberId
                }
            }
        }

        val welcome = welcomeFrameLocked(stored, now)
        val broadcasts = listOf(
            membersFrameLocked(),
            activityFrame("join", stored.displayName, now, ""),
        )
        HostDispatchResult(
            directReply = welcome,
            postWelcomeFrames = postWelcome,
            broadcasts = broadcasts,
            welcomeMember = stored.toWire() to stored.token,
        )
    }

    /** Removes disconnected non-host members that have been unreachable past [IrohPartyProtocol.HOST_GRACE_MS]. */
    fun sweepExpiredMembers(): HostDispatchResult = synchronized(lock) {
        val now = clockMs()
        val expired = members.values.filter {
            !it.connected && !it.isHost && (now - it.lastSeenMs) >= IrohPartyProtocol.HOST_GRACE_MS
        }
        if (expired.isEmpty()) return HostDispatchResult()
        val broadcasts = ArrayList<String>(1 + expired.size)
        expired.forEach { m ->
            members.remove(m.memberId)
            tokens.remove(m.token)
        }
        broadcasts.add(membersFrameLocked())
        expired.forEach { m ->
            broadcasts.add(activityFrame("leave", m.displayName, now, ""))
        }
        HostDispatchResult(broadcasts = broadcasts)
    }

    /** Promotes [newHostMemberId] to host, rotates the join secret, and announces migration. */
    fun promoteToHost(
        newHostMemberId: String,
        newJoinSecret: String,
        newHostEndpointId: String,
    ): HostDispatchResult = synchronized(lock) {
        val target = members[newHostMemberId]
            ?: return HostDispatchResult(directReply = errorFrame("unknown_member", "Cannot promote an unknown member."))
        val now = clockMs()
        val normalizedEndpointId = newHostEndpointId.trim().takeIf { it.isNotBlank() }
        members.values.forEach { m ->
            if (m.memberId != newHostMemberId && m.isHost) {
                m.isHost = false
            }
        }
        target.isHost = true
        target.connected = true
        target.lastSeenMs = now
        if (normalizedEndpointId != null) {
            target.irohEndpointId = normalizedEndpointId
        }
        _joinSecret = newJoinSecret
        HostDispatchResult(
            broadcasts = listOf(
                IrohPartyProtocol.hostMigrationFrame(newHostEndpointId, newJoinSecret, code),
                membersFrameLocked(),
                activityFrame("host", target.displayName, now, ""),
            ),
        )
    }

    fun membersFrame(): String = synchronized(lock) { membersFrameLocked() }

    fun markDisconnected(memberId: String): HostDispatchResult = synchronized(lock) {
        val m = members[memberId] ?: return HostDispatchResult()
        m.connected = false
        m.lastSeenMs = clockMs()
        HostDispatchResult(broadcasts = listOf(membersFrameLocked()))
    }

    fun removeMember(memberId: String): HostDispatchResult = synchronized(lock) {
        val m = members.remove(memberId) ?: return HostDispatchResult()
        tokens.remove(m.token)
        HostDispatchResult(
            broadcasts = listOf(
                membersFrameLocked(),
                activityFrame("leave", m.displayName, clockMs(), ""),
            ),
        )
    }

    fun handleClientFrame(memberId: String, rawJson: String): HostDispatchResult = synchronized(lock) {
        val member = members[memberId]
            ?: return HostDispatchResult(directReply = errorFrame("bad_token", "This device is not a member of that party."))
        val now = clockMs()
        member.lastSeenMs = now
        if (!spendFrameBudgetLocked(member, now)) return HostDispatchResult()
        val frame = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return HostDispatchResult()

        when (frame["type"]?.jsonPrimitive?.contentOrNull) {
            "ping" -> {
                val clientMs = frame["clientMs"]?.jsonPrimitive?.longOrNull ?: now
                val pong = buildJsonObject {
                    put("type", "pong")
                    put("clientMs", clientMs)
                    put("serverMs", now)
                }.toString()
                HostDispatchResult(directReply = pong)
            }

            "report" -> HostDispatchResult()

            "syncQueue" -> HostDispatchResult(directReply = queueFrameLocked())

            "control" -> {
                if (!spendControlBudgetLocked(member, now)) {
                    return HostDispatchResult(
                        directReply = errorFrame("rate_limited", "Too many requests — slow down a moment."),
                    )
                }
                handleControlLocked(member, frame, now)
            }

            else -> HostDispatchResult()
        }
    }

    private fun spendControlBudgetLocked(member: StoredMember, now: Long): Boolean {
        val elapsedS = (now - member.controlBudgetAtMs).coerceAtLeast(0L) / 1000.0
        member.controlBudget = (member.controlBudget + elapsedS * IrohPartyProtocol.CONTROL_BUDGET_REFILL_PER_SEC)
            .coerceAtMost(IrohPartyProtocol.CONTROL_BUDGET_BURST)
        member.controlBudgetAtMs = now
        if (member.controlBudget < 1.0) return false
        member.controlBudget -= 1.0
        return true
    }

    private fun spendFrameBudgetLocked(member: StoredMember, now: Long): Boolean {
        val elapsedS = (now - member.frameBudgetAtMs).coerceAtLeast(0L) / 1000.0
        member.frameBudget = (member.frameBudget + elapsedS * IrohPartyProtocol.FRAME_BUDGET_REFILL_PER_SEC)
            .coerceAtMost(IrohPartyProtocol.FRAME_BUDGET_BURST)
        member.frameBudgetAtMs = now
        if (member.frameBudget < 1.0) return false
        member.frameBudget -= 1.0
        return true
    }

    fun heartbeatFrame(): String = synchronized(lock) { stateFrameLocked(clockMs()) }

    fun snapshot(): PartySnapshot = synchronized(lock) { snapshotLocked(clockMs()) }

    fun authenticateToken(presentedToken: String): Boolean = synchronized(lock) {
        if (presentedToken.isBlank()) return false
        tokens.keys.any { IrohPartyProtocol.constantTimeEquals(it, presentedToken) }
    }

    fun hostByeFrame(reason: String = "host_ended"): String =
        buildJsonObject {
            put("type", "bye")
            put("reason", reason)
        }.toString()

    private fun handleControlLocked(member: StoredMember, frame: JsonObject, now: Long): HostDispatchResult {
        val action = frame["action"]?.jsonPrimitive?.contentOrNull ?: return HostDispatchResult()
        val mayControl = member.isHost || !hostOnlyControl

        return when (action) {
            "play" -> {
                if (!mayControl) return hostOnlyDenied()
                val pos = frame["positionMs"]?.jsonPrimitive?.longOrNull
                positionMs = (pos ?: positionAtLocked(now)).coerceAtLeast(0L)
                isPlaying = true
                anchorMs = now + IrohPartyProtocol.PLAY_LEAD_MS
                touchLocked(member.memberId, now)
                HostDispatchResult(
                    broadcasts = listOf(
                        stateFrameLocked(now),
                        activityFrame("play", member.displayName, now, ""),
                    ),
                )
            }

            "pause" -> {
                if (!mayControl) return hostOnlyDenied()
                val pos = frame["positionMs"]?.jsonPrimitive?.longOrNull
                positionMs = (pos ?: positionAtLocked(now)).coerceAtLeast(0L)
                isPlaying = false
                anchorMs = now
                touchLocked(member.memberId, now)
                HostDispatchResult(
                    broadcasts = listOf(
                        stateFrameLocked(now),
                        activityFrame("pause", member.displayName, now, ""),
                    ),
                )
            }

            "seek" -> {
                if (!mayControl) return hostOnlyDenied()
                val pos = frame["positionMs"]?.jsonPrimitive?.longOrNull ?: return HostDispatchResult()
                positionMs = pos.coerceAtLeast(0L)
                anchorMs = now + if (isPlaying) IrohPartyProtocol.PLAY_LEAD_MS else 0L
                touchLocked(member.memberId, now)
                HostDispatchResult(broadcasts = listOf(stateFrameLocked(now)))
            }

            "next", "previous" -> {
                if (!mayControl) return hostOnlyDenied()
                val delta = if (action == "next") 1 else -1
                if (!stepLocked(member, delta, now)) return HostDispatchResult()
                HostDispatchResult(
                    broadcasts = listOf(
                        stateFrameLocked(now),
                        queueFrameLocked(),
                        activityFrame(action, member.displayName, now, track?.title.orEmpty()),
                    ),
                )
            }

            "setTrack" -> {
                if (!mayControl) return hostOnlyDenied()
                val newTrack = frame["track"]?.let {
                    runCatching { json.decodeFromJsonElement(PartyTrack.serializer(), it) }.getOrNull()
                } ?: return HostDispatchResult()
                val pos = (frame["positionMs"]?.jsonPrimitive?.longOrNull ?: 0L).coerceAtLeast(0L)
                val playing = frame["isPlaying"]?.jsonPrimitive?.booleanOrNull ?: true
                track = newTrack
                positionMs = pos
                isPlaying = playing
                anchorMs = now + if (isPlaying) IrohPartyProtocol.PLAY_LEAD_MS else 0L
                val idx = nearestIndexOf(queue, newTrack.videoId, queueIndex)
                if (idx >= 0) queueIndex = idx
                startedBy = member.memberId
                startedByName = member.displayName
                touchLocked(member.memberId, now)
                HostDispatchResult(
                    broadcasts = listOf(
                        stateFrameLocked(now),
                        activityFrame("setTrack", member.displayName, now, newTrack.title),
                    ),
                )
            }

            "setQueue" -> {
                if (!mayControl) return hostOnlyDenied()
                val items = frame["queue"]?.let {
                    runCatching {
                        json.decodeFromJsonElement(ListSerializer(PartyTrack.serializer()), it)
                    }.getOrNull()
                } ?: return HostDispatchResult()
                val idx = frame["queueIndex"]?.jsonPrimitive?.intOrNull ?: -1
                setQueueLocked(member.memberId, items, idx, now)
                HostDispatchResult(broadcasts = listOf(queueFrameLocked(), stateFrameLocked(now)))
            }

            "queueAdd" -> {
                if (!mayControl) return hostOnlyDenied()
                val tracks = frame["tracks"]?.let {
                    runCatching {
                        json.decodeFromJsonElement(ListSerializer(PartyTrack.serializer()), it)
                    }.getOrNull()
                } ?: return HostDispatchResult()
                val playNext = frame["playNext"]?.jsonPrimitive?.booleanOrNull ?: false
                if (!addUpcomingLocked(member.memberId, tracks, playNext, now)) return HostDispatchResult()
                HostDispatchResult(
                    broadcasts = listOf(
                        queueFrameLocked(),
                        stateFrameLocked(now),
                        activityFrame("queueAdd", member.displayName, now, tracks.firstOrNull()?.title.orEmpty()),
                    ),
                )
            }

            "queueRemove" -> {
                if (!mayControl) return hostOnlyDenied()
                val videoId = frame["videoId"]?.jsonPrimitive?.contentOrNull ?: return HostDispatchResult()
                if (!removeUpcomingLocked(member.memberId, videoId, now)) return HostDispatchResult()
                HostDispatchResult(broadcasts = listOf(queueFrameLocked(), stateFrameLocked(now)))
            }

            "queueClear" -> {
                if (!mayControl) return hostOnlyDenied()
                if (!clearUpcomingLocked(member.memberId, now)) return HostDispatchResult()
                HostDispatchResult(broadcasts = listOf(queueFrameLocked(), stateFrameLocked(now)))
            }

            "queueMove" -> {
                if (!mayControl) return hostOnlyDenied()
                val fromIdx = frame["fromIndex"]?.jsonPrimitive?.intOrNull ?: return HostDispatchResult()
                val toIdx = frame["toIndex"]?.jsonPrimitive?.intOrNull ?: return HostDispatchResult()
                val videoId = frame["videoId"]?.jsonPrimitive?.contentOrNull
                if (!moveUpcomingLocked(member.memberId, fromIdx, toIdx, videoId, now)) return HostDispatchResult()
                HostDispatchResult(broadcasts = listOf(queueFrameLocked(), stateFrameLocked(now)))
            }

            "setMaxMembers" -> {
                if (!member.isHost) return HostDispatchResult(directReply = errorFrame("host_only", "Only the host can change the party size."))
                val requested = frame["maxMembers"]?.jsonPrimitive?.intOrNull ?: return HostDispatchResult()
                if (requested !in 2..10) return HostDispatchResult(directReply = errorFrame("invalid_capacity", "Party size must be between 2 and 10."))
                if (requested < members.size) return HostDispatchResult(directReply = errorFrame("party_too_small", "Party size cannot be smaller than the current member count."))
                maxMembers = requested
                HostDispatchResult(broadcasts = listOf(membersFrameLocked()))
            }

            "setHostOnlyControl" -> {
                if (!member.isHost) return HostDispatchResult(directReply = errorFrame("host_only", "Only the host can change who controls the music."))
                val enabled = frame["enabled"]?.jsonPrimitive?.booleanOrNull ?: return HostDispatchResult()
                hostOnlyControl = enabled
                HostDispatchResult(broadcasts = listOf(membersFrameLocked()))
            }

            "setAutoplay" -> {
                if (!mayControl) return hostOnlyDenied()
                val enabled = frame["enabled"]?.jsonPrimitive?.booleanOrNull ?: return HostDispatchResult()
                if (autoplayEnabled == enabled) return HostDispatchResult()
                autoplayEnabled = enabled
                touchLocked(member.memberId, now)
                HostDispatchResult(broadcasts = listOf(stateFrameLocked(now)))
            }

            "setStreamMode" -> {
                if (!member.isHost) return HostDispatchResult(directReply = errorFrame("host_only", "Only the host can change P2P audio streaming mode."))
                val requestedMode = frame["streamMode"]?.jsonPrimitive?.contentOrNull?.let(P2pStreamMode::fromWire)
                val available = frame["hostAudioAvailable"]?.jsonPrimitive?.booleanOrNull
                var changed = false
                if (requestedMode != null && requestedMode.wire != streamMode) {
                    streamMode = requestedMode.wire
                    changed = true
                }
                if (available != null && available != hostAudioAvailable) {
                    hostAudioAvailable = available
                    changed = true
                }
                if (!changed) return HostDispatchResult()
                touchLocked(member.memberId, now)
                HostDispatchResult(broadcasts = listOf(stateFrameLocked(now)))
            }

            "kick" -> {
                if (!member.isHost) return HostDispatchResult(directReply = errorFrame("host_only", "Only the host can remove listeners."))
                val targetId = frame["memberId"]?.jsonPrimitive?.contentOrNull ?: return HostDispatchResult()
                if (targetId == member.memberId) return HostDispatchResult()
                val removed = members.remove(targetId) ?: return HostDispatchResult()
                tokens.remove(removed.token)
                HostDispatchResult(
                    broadcasts = listOf(
                        membersFrameLocked(),
                        activityFrame("kick", member.displayName, now, removed.displayName),
                    ),
                    kickedMemberId = targetId,
                )
            }

            else -> HostDispatchResult()
        }
    }

    private fun hostOnlyDenied() =
        HostDispatchResult(directReply = errorFrame("host_only", "Only the host can control playback in this party."))

    private fun stepLocked(member: StoredMember, delta: Int, now: Long): Boolean {
        if (queue.isEmpty()) return false
        val target = queueIndex + delta
        if (target !in queue.indices) return false
        queueIndex = target
        track = queue[target]
        positionMs = 0L
        isPlaying = true
        anchorMs = now + IrohPartyProtocol.PLAY_LEAD_MS
        startedBy = member.memberId
        startedByName = member.displayName
        touchLocked(member.memberId, now)
        return true
    }

    private fun setQueueLocked(memberId: String, items: List<PartyTrack>, requestedIndex: Int, now: Long) {
        var idx = requestedIndex
        val current = track
        if (current != null) {
            if (idx !in items.indices || items[idx].videoId != current.videoId) {
                idx = nearestIndexOf(items, current.videoId, idx)
            }
        }
        val trimmed = if (idx in items.indices) {
            val end = (idx + 1 + IrohPartyProtocol.MAX_UPCOMING_QUEUE).coerceAtMost(items.size)
            items.subList(0, end).toMutableList()
        } else {
            items.take(IrohPartyProtocol.MAX_UPCOMING_QUEUE).toMutableList()
        }
        queue = trimmed
        queueIndex = idx.coerceIn(-1, trimmed.lastIndex)
        touchQueueLocked(memberId, now)
    }

    private fun addUpcomingLocked(memberId: String, tracks: List<PartyTrack>, playNext: Boolean, now: Long): Boolean {
        if (tracks.isEmpty()) return false
        val insertAt = if (playNext) {
            (queueIndex + 1).coerceIn(0, queue.size)
        } else {
            queue.size
        }
        val currentUpcoming = (queue.size - (queueIndex + 1)).coerceAtLeast(0)
        val room = (IrohPartyProtocol.MAX_UPCOMING_QUEUE - currentUpcoming).coerceAtLeast(0)
        val accepted = tracks.take(room)
        if (accepted.isEmpty()) return false
        queue.addAll(insertAt, accepted)
        if (track == null && queue.isNotEmpty()) {
            queueIndex = 0
            track = queue[0]
            positionMs = 0L
        }
        touchQueueLocked(memberId, now)
        return true
    }

    private fun removeUpcomingLocked(memberId: String, videoId: String, now: Long): Boolean {
        val start = (queueIndex + 1).coerceAtLeast(0)
        val idx = (start until queue.size).firstOrNull { queue[it].videoId == videoId } ?: return false
        queue.removeAt(idx)
        touchQueueLocked(memberId, now)
        return true
    }

    private fun clearUpcomingLocked(memberId: String, now: Long): Boolean {
        val keep = (queueIndex + 1).coerceIn(0, queue.size)
        if (keep >= queue.size) return false
        queue = queue.subList(0, keep).toMutableList()
        touchQueueLocked(memberId, now)
        return true
    }

    private fun moveUpcomingLocked(memberId: String, fromIdx: Int, toIdx: Int, videoId: String?, now: Long): Boolean {
        val minUpcoming = queueIndex + 1
        if (minUpcoming >= queue.size) return false
        val actualFrom = if (fromIdx in minUpcoming until queue.size &&
            (videoId == null || queue[fromIdx].videoId == videoId)
        ) {
            fromIdx
        } else if (videoId != null) {
            (minUpcoming until queue.size).firstOrNull { queue[it].videoId == videoId } ?: return false
        } else {
            return false
        }
        val target = toIdx.coerceIn(minUpcoming, queue.lastIndex)
        if (actualFrom == target) return false
        val item = queue.removeAt(actualFrom)
        queue.add(target, item)
        touchQueueLocked(memberId, now)
        return true
    }

    private fun positionAtLocked(now: Long): Long {
        if (!isPlaying) return positionMs
        val elapsed = (now - anchorMs).coerceAtLeast(0L)
        val pos = positionMs + elapsed
        val dur = track?.durationMs
        return if (dur != null && dur > 0L) minOf(pos, dur) else pos
    }

    private fun touchLocked(memberId: String, now: Long) {
        seq++
        updatedBy = memberId
        updatedAtMs = now
    }

    private fun touchQueueLocked(memberId: String, now: Long) {
        queueSeq++
        touchLocked(memberId, now)
    }

    private fun playbackLocked(now: Long): PartyPlayback = PartyPlayback(
        seq = seq,
        track = track,
        queueSeq = queueSeq,
        queueLength = queue.size,
        queueIndex = queueIndex,
        isPlaying = isPlaying,
        positionMs = positionMs,
        anchorMs = anchorMs,
        effectivePositionMs = positionAtLocked(now),
        updatedBy = updatedBy,
        startedBy = startedBy,
        startedByName = startedByName,
        autoplayEnabled = autoplayEnabled,
        streamMode = streamMode,
        hostAudioAvailable = hostAudioAvailable,
        updatedAtMs = updatedAtMs,
    )

    private fun queueLocked(): PartyQueue = PartyQueue(
        seq = queueSeq,
        index = queueIndex,
        items = queue.toList(),
    )

    private fun snapshotLocked(now: Long): PartySnapshot = PartySnapshot(
        code = code,
        createdAtMs = createdAtMs,
        maxMembers = maxMembers,
        hostOnlyControl = hostOnlyControl,
        members = members.values.map { it.toWire() },
        playback = playbackLocked(now),
        queue = queueLocked(),
        serverMs = now,
    )

    private fun welcomeFrameLocked(you: StoredMember, now: Long): String = buildJsonObject {
        put("type", "welcome")
        put("token", you.token)
        put("you", json.encodeToJsonElement(PartyMember.serializer(), you.toWire()))
        put("party", json.encodeToJsonElement(PartySnapshot.serializer(), snapshotLocked(now)))
    }.toString()

    private fun stateFrameLocked(now: Long): String = buildJsonObject {
        put("type", "state")
        put("playback", json.encodeToJsonElement(PartyPlayback.serializer(), playbackLocked(now)))
    }.toString()

    private fun queueFrameLocked(): String = buildJsonObject {
        put("type", "queue")
        put("queue", json.encodeToJsonElement(PartyQueue.serializer(), queueLocked()))
    }.toString()

    private fun membersFrameLocked(): String = buildJsonObject {
        put("type", "members")
        put("members", json.encodeToJsonElement(ListSerializer(PartyMember.serializer()), members.values.map { it.toWire() }))
        put("maxMembers", maxMembers)
        put("hostOnlyControl", hostOnlyControl)
    }.toString()

    private fun activityFrame(action: String, by: String, atMs: Long, detail: String): String =
        buildJsonObject {
            put("type", "activity")
            put("action", action)
            put("by", by)
            put("atMs", atMs)
            put("detail", detail)
        }.toString()

    private fun errorFrame(code: String, message: String): String =
        buildJsonObject {
            put("type", "error")
            put("error", code)
            put("message", message)
        }.toString()

    private fun nearestIndexOf(items: List<PartyTrack>, videoId: String, hint: Int): Int {
        var best = -1
        var bestDist = Int.MAX_VALUE
        items.forEachIndexed { idx, item ->
            if (item.videoId == videoId) {
                val dist = if (hint >= 0) abs(idx - hint) else idx
                if (dist < bestDist) {
                    bestDist = dist
                    best = idx
                }
            }
        }
        return best
    }

    companion object {
        /**
         * Builds a new authoritative host state from [snapshot] when a guest is promoted
         * to host after an unreachable-host timeout. Preserves playback, queue, sequence
         * counters, party settings, and surviving member identities.
         */
        fun migrateFromSnapshot(
            snapshot: PartySnapshot,
            newJoinSecret: String,
            newHostMemberId: String,
            newHostEndpointId: String,
            memberDeviceIds: Map<String, String> = emptyMap(),
            graceSecret: String? = null,
            clockMs: () -> Long = System::currentTimeMillis,
        ): IrohPartyHostState {
            val now = clockMs()
            val normalizedHostEp = newHostEndpointId.trim().takeIf { it.isNotBlank() }
            val state = IrohPartyHostState(
                code = snapshot.code,
                joinSecret = newJoinSecret,
                maxMembers = snapshot.maxMembers,
                autoplayEnabled = snapshot.playback.autoplayEnabled,
                clockMs = clockMs,
            )
            synchronized(state.lock) {
                state.createdAtMs = snapshot.createdAtMs.takeIf { it > 0L } ?: now
                state.maxMembers = snapshot.maxMembers.coerceIn(2, 10)
                state.hostOnlyControl = snapshot.hostOnlyControl
                state.seq = snapshot.playback.seq
                state.queueSeq = maxOf(snapshot.playback.queueSeq, snapshot.queue.seq)
                state.track = snapshot.playback.track
                state.queue = snapshot.queue.items.toMutableList()
                state.queueIndex = if (snapshot.queue.items.isNotEmpty()) {
                    snapshot.queue.index.coerceIn(-1, snapshot.queue.items.lastIndex)
                } else {
                    snapshot.playback.queueIndex
                }
                state.isPlaying = snapshot.playback.isPlaying
                state.positionMs = snapshot.playback.positionMs
                state.anchorMs = snapshot.playback.anchorMs.takeIf { it > 0L } ?: now
                state.updatedBy = snapshot.playback.updatedBy
                state.startedBy = snapshot.playback.startedBy
                state.startedByName = snapshot.playback.startedByName
                state.autoplayEnabled = snapshot.playback.autoplayEnabled
                state.updatedAtMs = snapshot.playback.updatedAtMs.takeIf { it > 0L } ?: now

                if (!graceSecret.isNullOrBlank()) {
                    state.graceSecret = graceSecret
                    state.graceSecretExpiresAtMs = now + IrohPartyProtocol.HOST_GRACE_MS
                }

                snapshot.members.forEach { m ->
                    val isNewHost = m.memberId == newHostMemberId
                    // Drop the old unreachable host while keeping surviving peers.
                    if (!isNewHost && m.isHost) return@forEach
                    val token = IrohPartyProtocol.generateSecret(16)
                    val stored = StoredMember(
                        memberId = m.memberId,
                        userId = m.userId,
                        deviceId = memberDeviceIds[m.memberId] ?: m.memberId,
                        displayName = m.displayName,
                        avatarUrl = m.avatarUrl,
                        token = token,
                        isHost = isNewHost,
                        connected = isNewHost,
                        joinedAtMs = m.joinedAtMs,
                        lastSeenMs = now,
                        irohEndpointId = if (isNewHost) normalizedHostEp ?: m.irohEndpointId else m.irohEndpointId,
                        controlBudgetAtMs = now,
                        frameBudgetAtMs = now,
                    )
                    state.members[stored.memberId] = stored
                    state.tokens[stored.token] = stored.memberId
                }
            }
            return state
        }
    }
}
