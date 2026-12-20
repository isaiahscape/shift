package app.shift.player

import app.shift.player.data.listentogether.IrohCodeBroker
import app.shift.player.data.listentogether.IrohCodeLookup
import app.shift.player.data.listentogether.IrohCodeRegisterRequest
import app.shift.player.data.listentogether.IrohCodeRegistration
import app.shift.player.data.listentogether.IrohPartyHostState
import app.shift.player.data.listentogether.IrohPartyProtocol
import app.shift.player.data.listentogether.IrohPublicRelays
import app.shift.player.data.listentogether.JoinRequest
import app.shift.player.data.listentogether.PartyMember
import app.shift.player.data.listentogether.PartyPlayback
import app.shift.player.data.listentogether.PartyQueue
import app.shift.player.data.listentogether.PartySnapshot
import app.shift.player.data.listentogether.PartyTrack
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class IrohPartyProtocolTest {
    private val json = IrohPartyProtocol.json

    @Test
    fun frameRoundTripAndBounds() {
        val encoded = IrohPartyProtocol.encodeFrame("""{"type":"ping","clientMs":42}""")
        val header = encoded.copyOfRange(0, 4)
        val length = IrohPartyProtocol.decodeFrameLength(header)
        val body = String(encoded.copyOfRange(4, 4 + length), Charsets.UTF_8)
        assertEquals("""{"type":"ping","clientMs":42}""", body)

        assertThrows(IllegalArgumentException::class.java) {
            IrohPartyProtocol.decodeFrameLength(byteArrayOf(0, 0, 0, 0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            IrohPartyProtocol.decodeFrameLength(byteArrayOf(0x02, 0, 0, 0)) // > 1 MiB
        }
    }

    @Test
    fun joinSecretCapacityAndRejoinRules() {
        var now = 1_000L
        val host = IrohPartyHostState(code = "AB12CD", joinSecret = "secret-xyz", maxMembers = 2, clockMs = { now })
        val hostMember = host.registerHost(JoinRequest(userId = "u1", deviceId = "d1", displayName = "Host"))
        assertTrue(hostMember.you.isHost)

        // Wrong secret refused
        val badSecret = host.join("wrong", JoinRequest("u2", "d2", "Guest"))
        assertTrue(badSecret.directReply.orEmpty().contains("bad_secret"))
        assertNull(badSecret.welcomeMember)

        // Valid join admitted
        val guestJoin = host.join("secret-xyz", JoinRequest("u2", "d2", "Guest"))
        assertNotNull(guestJoin.welcomeMember)
        assertEquals(2, host.snapshot().members.size)

        // Third device refused (full)
        val thirdJoin = host.join("secret-xyz", JoinRequest("u3", "d3", "Third"))
        assertTrue(thirdJoin.directReply.orEmpty().contains("party_full"))

        // Rejoin without token refused; with valid token accepted
        val badRejoin = host.join("secret-xyz", JoinRequest("u2", "d2", "Guest"), rejoinToken = "nope")
        assertTrue(badRejoin.directReply.orEmpty().contains("rejoin_denied"))

        val goodToken = guestJoin.welcomeMember!!.second
        val okRejoin = host.join("secret-xyz", JoinRequest("u2", "d2", "Guest Renamed"), rejoinToken = goodToken)
        assertNotNull(okRejoin.welcomeMember)
        assertEquals("Guest Renamed", okRejoin.welcomeMember!!.first.displayName)
    }

    @Test
    fun controlsHostOnlyLockAndKick() {
        var now = 5_000L
        val host = IrohPartyHostState(code = "ZZ99AA", joinSecret = "s", maxMembers = 5, clockMs = { now })
        val hostId = host.registerHost(JoinRequest("u1", "d1", "Host")).you.memberId
        val guestId = host.join("s", JoinRequest("u2", "d2", "Guest")).welcomeMember!!.first.memberId

        // Host sets track and enables host-only control
        val setTrack = buildJsonObject {
            put("type", "control")
            put("action", "setTrack")
            put("track", json.encodeToJsonElement(PartyTrack.serializer(), PartyTrack("t1", "Song 1", "Artist")))
            put("positionMs", 1000L)
            put("isPlaying", true)
        }.toString()
        val trackRes = host.handleClientFrame(hostId, setTrack)
        assertTrue(trackRes.broadcasts.isNotEmpty())
        assertEquals("Song 1", host.snapshot().playback.track?.title)

        val lock = buildJsonObject {
            put("type", "control")
            put("action", "setHostOnlyControl")
            put("enabled", true)
        }.toString()
        host.handleClientFrame(hostId, lock)
        assertTrue(host.snapshot().hostOnlyControl)

        // Guest control rejected while locked
        val pause = buildJsonObject {
            put("type", "control")
            put("action", "pause")
        }.toString()
        val denied = host.handleClientFrame(guestId, pause)
        val deniedObj = json.parseToJsonElement(denied.directReply!!).jsonObject
        assertEquals("host_only", deniedObj["error"]?.jsonPrimitive?.content)

        // Host pause succeeds
        host.handleClientFrame(hostId, pause)
        assertEquals(false, host.snapshot().playback.isPlaying)

        // Host kicks guest
        val kick = buildJsonObject {
            put("type", "control")
            put("action", "kick")
            put("memberId", guestId)
        }.toString()
        val kicked = host.handleClientFrame(hostId, kick)
        assertEquals(guestId, kicked.kickedMemberId)
        assertEquals(1, host.snapshot().members.size)
    }

    @Test
    fun endpointIdPropagatesAndDisconnectedGuestSweepsAfterGrace() {
        var now = 10_000L
        val host = IrohPartyHostState(code = "SWEEP1", joinSecret = "s", maxMembers = 5, clockMs = { now })
        val hostMember = host.registerHost(JoinRequest("u1", "d1", "Host"), hostEndpointId = "ep-host")
        assertEquals("ep-host", hostMember.you.irohEndpointId)

        val guest = host.join("s", JoinRequest("u2", "d2", "Guest"), guestEndpointId = "ep-guest")
        val guestMember = guest.welcomeMember!!.first
        assertEquals("ep-guest", guestMember.irohEndpointId)
        assertTrue(guest.broadcasts.first().contains("ep-guest"))

        // Disconnect guest and host (host must never be swept)
        host.markDisconnected(guestMember.memberId)
        host.markDisconnected(hostMember.you.memberId)

        // Just before 45s grace expires, nobody is removed
        now += IrohPartyProtocol.HOST_GRACE_MS - 1L
        val before = host.sweepExpiredMembers()
        assertTrue(before.broadcasts.isEmpty())
        assertEquals(2, host.snapshot().members.size)

        // At 45s grace, disconnected guest is swept; host stays
        now += 1L
        val after = host.sweepExpiredMembers()
        assertTrue(after.broadcasts.isNotEmpty())
        assertTrue(after.broadcasts.any { it.contains("\"type\":\"activity\"") && it.contains("\"leave\"") })
        assertEquals(1, host.snapshot().members.size)
        assertEquals(hostMember.you.memberId, host.snapshot().members.first().memberId)
    }

    @Test
    fun perMemberControlAndFrameRateLimits() {
        var now = 20_000L
        val host = IrohPartyHostState(code = "RATE01", joinSecret = "s", maxMembers = 5, clockMs = { now })
        host.registerHost(JoinRequest("u1", "d1", "Host"))
        val guestId = host.join("s", JoinRequest("u2", "d2", "Guest")).welcomeMember!!.first.memberId

        val pause = buildJsonObject {
            put("type", "control")
            put("action", "pause")
        }.toString()

        // Burst of 6 controls allowed
        repeat(6) {
            val res = host.handleClientFrame(guestId, pause)
            assertTrue(res.broadcasts.isNotEmpty())
        }
        // 7th control within the same millisecond is rate limited
        val limited = host.handleClientFrame(guestId, pause)
        val limitedObj = json.parseToJsonElement(limited.directReply!!).jsonObject
        assertEquals("rate_limited", limitedObj["error"]?.jsonPrimitive?.content)

        // Advancing 1s refills 3 control tokens
        now += 1_000L
        repeat(3) {
            val res = host.handleClientFrame(guestId, pause)
            assertTrue(res.broadcasts.isNotEmpty())
        }
        val limitedAgain = host.handleClientFrame(guestId, pause)
        assertTrue(limitedAgain.directReply.orEmpty().contains("rate_limited"))

        // Frame bucket: 40 burst, excess non-control frames dropped cleanly
        now += 10_000L // refill both buckets completely
        val ping = buildJsonObject {
            put("type", "ping")
            put("clientMs", now)
        }.toString()
        repeat(40) {
            val res = host.handleClientFrame(guestId, ping)
            assertNotNull(res.directReply)
        }
        val dropped = host.handleClientFrame(guestId, ping)
        assertNull(dropped.directReply)
        assertTrue(dropped.broadcasts.isEmpty())

        // Advancing 100ms refills 2 frame tokens
        now += 100L
        assertNotNull(host.handleClientFrame(guestId, ping).directReply)
    }

    @Test
    fun electNextHostOrdersDeterministicallyAndFiltersIneligible() {
        val disconnected = PartyMember(memberId = "m1", connected = false, joinedAtMs = 1L, irohEndpointId = "ep1")
        val noEndpoint = PartyMember(memberId = "m2", connected = true, joinedAtMs = 2L, irohEndpointId = "   ")
        val tieB = PartyMember(memberId = "m-b", connected = true, joinedAtMs = 100L, irohEndpointId = "ep-b")
        val tieA = PartyMember(memberId = "m-a", connected = true, joinedAtMs = 100L, irohEndpointId = "ep-a")
        val later = PartyMember(memberId = "m-0", connected = true, joinedAtMs = 200L, irohEndpointId = "ep-0")

        val winner = IrohPartyProtocol.electNextHost(listOf(disconnected, noEndpoint, tieB, later, tieA))
        assertEquals("m-a", winner?.memberId)
        assertNull(IrohPartyProtocol.electNextHost(listOf(disconnected, noEndpoint)))
    }

    @Test
    fun migrateFromSnapshotAndPromoteToHostPreserveState() {
        var now = 50_000L
        val t1 = PartyTrack("v1", "Track One", "Artist A", durationMs = 180_000L)
        val t2 = PartyTrack("v2", "Track Two", "Artist B", durationMs = 210_000L)
        val oldHost = PartyMember("h1", "u1", "Old Host", isHost = true, connected = true, joinedAtMs = 10L, irohEndpointId = "ep-old")
        val guest1 = PartyMember("g1", "u2", "Guest 1", isHost = false, connected = true, joinedAtMs = 20L, irohEndpointId = "ep-g1")
        val guest2 = PartyMember("g2", "u3", "Guest 2", isHost = false, connected = true, joinedAtMs = 30L, irohEndpointId = "ep-g2")

        val snapshot = PartySnapshot(
            code = "MIGR01",
            createdAtMs = 1_000L,
            maxMembers = 6,
            hostOnlyControl = true,
            members = listOf(oldHost, guest1, guest2),
            playback = PartyPlayback(
                seq = 17L,
                track = t2,
                queueSeq = 5L,
                queueLength = 2,
                queueIndex = 1,
                isPlaying = true,
                positionMs = 42_000L,
                anchorMs = 49_500L,
                updatedBy = "h1",
                startedBy = "g1",
                startedByName = "Guest 1",
                autoplayEnabled = true,
                updatedAtMs = 49_500L,
            ),
            queue = PartyQueue(seq = 5L, index = 1, items = listOf(t1, t2)),
            serverMs = now,
        )

        val migrated = IrohPartyHostState.migrateFromSnapshot(
            snapshot = snapshot,
            newJoinSecret = "new-secret",
            newHostMemberId = "g1",
            newHostEndpointId = "ep-g1-new",
            memberDeviceIds = mapOf("g1" to "dev-1", "g2" to "dev-2"),
            graceSecret = "old-secret",
            clockMs = { now },
        )

        val after = migrated.snapshot()
        assertEquals("MIGR01", after.code)
        assertEquals(6, after.maxMembers)
        assertTrue(after.hostOnlyControl)
        assertEquals(17L, after.playback.seq)
        assertEquals(5L, after.playback.queueSeq)
        assertEquals(t2, after.playback.track)
        assertEquals(listOf(t1, t2), after.queue.items)
        assertEquals(1, after.queue.index)
        assertTrue(after.playback.isPlaying)
        assertEquals(42_000L, after.playback.positionMs)
        assertEquals(49_500L, after.playback.anchorMs)
        assertTrue(after.playback.autoplayEnabled)
        assertEquals(listOf("g1", "g2"), after.members.map { it.memberId })
        assertTrue(after.members.first { it.memberId == "g1" }.isHost)
        assertFalse(after.members.first { it.memberId == "g2" }.isHost)
        assertEquals("ep-g1-new", after.members.first { it.memberId == "g1" }.irohEndpointId)

        // Surviving guest2 reconnects using old secret during grace window and receives hostMigration frame
        val graceRejoin = migrated.join(
            presentedSecret = "old-secret",
            request = JoinRequest("u3", "dev-2-rebound", "Guest 2"),
            guestEndpointId = "ep-g2",
            rejoinMemberId = "g2",
        )
        assertNotNull(graceRejoin.welcomeMember)
        assertTrue(graceRejoin.postWelcomeFrames.any { it.contains("\"type\":\"hostMigration\"") && it.contains("new-secret") })

        // Unknown device with old secret is rejected
        val stranger = migrated.join(
            presentedSecret = "old-secret",
            request = JoinRequest("u9", "dev-9", "Stranger"),
            guestEndpointId = "ep-9",
        )
        assertTrue(stranger.directReply.orEmpty().contains("bad_secret"))

        // Graceful promoteToHost rotates secret and broadcasts hostMigration frame
        val promoted = migrated.promoteToHost("g2", "rotated-secret", "ep-g2-host")
        assertEquals("rotated-secret", migrated.joinSecret)
        assertTrue(promoted.broadcasts.any { it.contains("\"type\":\"hostMigration\"") && it.contains("ep-g2-host") })
        assertTrue(migrated.snapshot().members.first { it.memberId == "g2" }.isHost)
        assertFalse(migrated.snapshot().members.first { it.memberId == "g1" }.isHost)
    }

    @Test
    fun irohCodeBrokerJsonRoundTrip() {
        val brokerJson = IrohCodeBroker.json
        val req = IrohCodeRegisterRequest(
            nodeId = "node-abc",
            relayUrl = "https://relay.example.invalid",
            token = "secret-123",
            code = "AB12CD",
        )
        val encodedReq = brokerJson.encodeToString(IrohCodeRegisterRequest.serializer(), req)
        assertEquals(req, brokerJson.decodeFromString(IrohCodeRegisterRequest.serializer(), encodedReq))

        val reg = IrohCodeRegistration(code = "AB12CD", expiresAtMs = 99_999L)
        val encodedReg = brokerJson.encodeToString(IrohCodeRegistration.serializer(), reg)
        assertEquals(reg, brokerJson.decodeFromString(IrohCodeRegistration.serializer(), encodedReg))

        val lookup = IrohCodeLookup(
            code = "AB12CD",
            nodeId = "node-abc",
            relayUrl = "https://relay.example.invalid",
            token = "secret-123",
            expiresAtMs = 99_999L,
        )
        val encodedLookup = brokerJson.encodeToString(IrohCodeLookup.serializer(), lookup)
        assertEquals(lookup, brokerJson.decodeFromString(IrohCodeLookup.serializer(), encodedLookup))
    }

    @Test
    fun irohPublicRelaysMatchesAndPreservesInviteFallback() {
        assertEquals(5, IrohPublicRelays.presets.size)
        val usEast = IrohPublicRelays.presetFor(" https://use1-1.relay.iroh.network/ ")
        assertEquals("use1", usEast?.id)
        assertNull(IrohPublicRelays.presetFor(""))
        assertNull(IrohPublicRelays.presetFor("https://relay.example.invalid"))

        assertEquals(
            listOf("https://use1-1.relay.iroh.network", "https://euw1-1.relay.iroh.network"),
            IrohPublicRelays.relayUrlsFor(
                "https://use1-1.relay.iroh.network/",
                "https://euw1-1.relay.iroh.network/",
            ),
        )
        assertEquals(
            listOf("https://use1-1.relay.iroh.network"),
            IrohPublicRelays.relayUrlsFor(
                "https://use1-1.relay.iroh.network",
                "https://use1-1.relay.iroh.network/",
            ),
        )
        assertTrue(IrohPublicRelays.relayUrlsFor("ftp://bad.example").isEmpty())
    }
}
