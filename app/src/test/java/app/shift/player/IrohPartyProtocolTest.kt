package app.shift.player

import app.shift.player.data.listentogether.IrohPartyHostState
import app.shift.player.data.listentogether.IrohPartyProtocol
import app.shift.player.data.listentogether.JoinRequest
import app.shift.player.data.listentogether.PartyTrack
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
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
}
