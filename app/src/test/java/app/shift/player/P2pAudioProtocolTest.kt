package app.shift.player

import app.shift.player.data.listentogether.IrohPartyHostState
import app.shift.player.data.listentogether.JoinRequest
import app.shift.player.data.listentogether.P2pAudioProtocol
import app.shift.player.data.listentogether.P2pAudioRequest
import app.shift.player.data.listentogether.P2pAudioResponse
import app.shift.player.data.listentogether.P2pStreamMode
import app.shift.player.data.listentogether.P2pStreamQuality
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class P2pAudioProtocolTest {
    @Test
    fun rangeParsingAndContentRange() {
        assertEquals(0L, P2pAudioProtocol.parseRangeStart(null))
        assertEquals(0L, P2pAudioProtocol.parseRangeStart(""))
        assertEquals(0L, P2pAudioProtocol.parseRangeStart("invalid"))
        assertEquals(1024L, P2pAudioProtocol.parseRangeStart("bytes=1024-"))
        assertEquals(4096L, P2pAudioProtocol.parseRangeStart("bytes=4096-8192"))
        assertEquals("bytes 100-999/1000", P2pAudioProtocol.formatContentRange(100L, 1000L))
    }

    @Test
    fun streamModeAndQualityWireRoundTrip() {
        assertEquals(P2pStreamMode.FALLBACK_ONLY, P2pStreamMode.fromWire(null))
        assertEquals(P2pStreamMode.FALLBACK_ONLY, P2pStreamMode.fromWire("fallback"))
        assertEquals(P2pStreamMode.ALWAYS_FROM_HOST, P2pStreamMode.fromWire("host"))
        assertEquals(P2pStreamQuality.ORIGINAL, P2pStreamQuality.fromWire(null))
        assertEquals(P2pStreamQuality.DATA_SAVER, P2pStreamQuality.fromWire("data_saver"))
        assertEquals(160, P2pStreamQuality.DATA_SAVER.serverCapKbps)
    }

    @Test
    fun mimeGuessingAndHeaderSerialization() {
        assertEquals("audio/flac", P2pAudioProtocol.guessMimeType("file:///music/track.flac"))
        assertEquals("audio/mp4", P2pAudioProtocol.guessMimeType("https://host/song.m4a?token=abc"))
        assertEquals("audio/opus", P2pAudioProtocol.guessMimeType("smb://nas/a.opus"))

        val req = P2pAudioRequest(videoId = "v1", token = "tok", quality = "data_saver", offsetBytes = 2048L)
        val decodedReq = P2pAudioProtocol.json.decodeFromString(
            P2pAudioRequest.serializer(),
            P2pAudioProtocol.json.encodeToString(P2pAudioRequest.serializer(), req),
        )
        assertEquals(req, decodedReq)

        val resp = P2pAudioResponse(ok = true, mimeType = "audio/flac", totalBytes = 9000L, offsetBytes = 2048L, seekable = true)
        val decodedResp = P2pAudioProtocol.json.decodeFromString(
            P2pAudioResponse.serializer(),
            P2pAudioProtocol.json.encodeToString(P2pAudioResponse.serializer(), resp),
        )
        assertEquals(resp, decodedResp)
    }

    @Test
    fun hostAuthenticatesAudioTokensAndBroadcastsStreamMode() {
        val host = IrohPartyHostState(code = "AA11BB", joinSecret = "sec")
        val hostJoin = host.registerHost(JoinRequest("u1", "d1", "Host"))
        val guestJoin = host.join("sec", JoinRequest("u2", "d2", "Guest")).welcomeMember!!

        assertTrue(host.authenticateToken(hostJoin.token))
        assertTrue(host.authenticateToken(guestJoin.second))
        assertFalse(host.authenticateToken("invalid-token"))

        // Guest cannot change stream mode
        val guestAttempt = buildJsonObject {
            put("type", "control")
            put("action", "setStreamMode")
            put("streamMode", P2pStreamMode.ALWAYS_FROM_HOST.wire)
        }.toString()
        val denied = host.handleClientFrame(guestJoin.first.memberId, guestAttempt)
        assertTrue(denied.directReply.orEmpty().contains("host_only"))

        // Host can switch stream mode to always from host
        val hostAttempt = buildJsonObject {
            put("type", "control")
            put("action", "setStreamMode")
            put("streamMode", P2pStreamMode.ALWAYS_FROM_HOST.wire)
            put("hostAudioAvailable", true)
        }.toString()
        host.handleClientFrame(hostJoin.you.memberId, hostAttempt)
        assertEquals(P2pStreamMode.ALWAYS_FROM_HOST.wire, host.snapshot().playback.streamMode)
        assertTrue(host.snapshot().playback.hostAudioAvailable)
    }
}
