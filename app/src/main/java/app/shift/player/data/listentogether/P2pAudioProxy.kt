package app.shift.player.data.listentogether

import app.shift.player.data.AppDiagnostics
import app.shift.player.data.DebugLog as Log
import computer.iroh.Connection
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Localhost-only (`127.0.0.1`) HTTP loopback proxy that bridges Media3 to a
 * host's `shift-audio/1` QUIC stream without modifying `PlaybackService.kt`.
 *
 * Accepts only requests presenting the random per-session path token and
 * forwards HTTP `Range` offsets directly to the host.
 */
internal class P2pAudioProxy(
    private val openHostAudioConnection: suspend () -> Connection,
    private val getMemberToken: () -> String?,
    private val getQuality: () -> P2pStreamQuality,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = P2pAudioProtocol.json
    private val sessionToken = ByteArray(16).also { SecureRandom().nextBytes(it) }
        .joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var acceptJob: Job? = null

    fun urlFor(videoId: String): String? {
        val port = ensureStarted() ?: return null
        val encoded = runCatching { URLEncoder.encode(videoId, "UTF-8") }.getOrDefault(videoId)
        return "http://127.0.0.1:$port/$sessionToken/$encoded"
    }

    @Synchronized
    private fun ensureStarted(): Int? {
        serverSocket?.takeIf { !it.isClosed }?.let { return it.localPort }
        return runCatching {
            val socket = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
            serverSocket = socket
            acceptJob = scope.launch { acceptLoop(socket) }
            socket.localPort
        }.onFailure { Log.w(TAG, "P2P audio proxy failed to bind: ${it.message}") }.getOrNull()
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private suspend fun acceptLoop(server: ServerSocket) {
        while (scope.isActive && !server.isClosed) {
            val client = try {
                server.accept()
            } catch (e: Exception) {
                if (scope.isActive && !server.isClosed) {
                    Log.w(TAG, "P2P audio proxy accept failed: ${e.message}")
                    AppDiagnostics.record("P2P proxy fail (accept): ${e.javaClass.simpleName}", e)
                }
                break
            }
            scope.launch { handleClient(client) }
        }
    }

    private suspend fun handleClient(client: Socket) {
        var hostConn: Connection? = null
        var headersSent = false
        var stage = "read_request"
        client.use { socket ->
            val out = socket.getOutputStream()
            try {
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.US_ASCII))
                val requestLine = reader.readLine() ?: run {
                    AppDiagnostics.record("P2P proxy fail: empty_request")
                    return
                }
                val parts = requestLine.split(' ')
                if (parts.size < 2 || (parts[0] != "GET" && parts[0] != "HEAD")) {
                    AppDiagnostics.record("P2P proxy fail: method_not_allowed")
                    writeHttpError(out, 405, "Method Not Allowed")
                    return
                }
                val path = parts[1].substringBefore('?')
                val prefix = "/$sessionToken/"
                if (!path.startsWith(prefix)) {
                    AppDiagnostics.record("P2P proxy fail: bad_token_path")
                    writeHttpError(out, 403, "Forbidden")
                    return
                }
                val rawVideoId = path.removePrefix(prefix)
                val videoId = runCatching { URLDecoder.decode(rawVideoId, "UTF-8") }.getOrDefault(rawVideoId)
                var rangeHeader: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(':').trim()
                    }
                }
                val token = getMemberToken()
                if (token.isNullOrBlank()) {
                    AppDiagnostics.record("P2P proxy fail: no_member_token")
                    writeHttpError(out, 403, "Not in party")
                    return
                }
                val requestedOffset = P2pAudioProtocol.parseRangeStart(rangeHeader)
                stage = "connect"
                val conn = withTimeout(CONNECT_TIMEOUT_MS) { openHostAudioConnection() }.also { hostConn = it }
                val (respLen, respBody) = withTimeout(HEADER_TIMEOUT_MS) {
                    stage = "open_bi"
                    val bi = conn.openBi()
                    val send = bi.send()
                    val recv = bi.recv()
                    stage = "write_req"
                    val reqBytes = json.encodeToString(
                        P2pAudioRequest.serializer(),
                        P2pAudioRequest(
                            videoId = videoId,
                            token = token,
                            quality = getQuality().wire,
                            offsetBytes = requestedOffset,
                        ),
                    ).toByteArray(Charsets.UTF_8)
                    send.writeAll(ByteBuffer.allocate(4 + reqBytes.size).putInt(reqBytes.size).put(reqBytes).array())
                    runCatching { send.finish() }

                    stage = "read_resp_len"
                    val len = ByteBuffer.wrap(recv.readExact(4u)).int
                    if (len !in 1..P2pAudioProtocol.MAX_HEADER_BYTES) {
                        return@withTimeout len to null
                    }
                    stage = "read_resp_body"
                    len to (recv to recv.readExact(len.toUInt()))
                }
                if (respBody == null || respLen !in 1..P2pAudioProtocol.MAX_HEADER_BYTES) {
                    AppDiagnostics.record("P2P proxy fail: bad_header_len")
                    writeHttpError(out, 502, "Bad host header")
                    return
                }
                val (recv, respBytes) = respBody
                val resp = json.decodeFromString(
                    P2pAudioResponse.serializer(),
                    String(respBytes, Charsets.UTF_8),
                )
                if (!resp.ok) {
                    val err = resp.error?.takeIf { it.isNotBlank() } ?: "unavailable"
                    AppDiagnostics.record("P2P proxy host_error: $err")
                    writeHttpError(out, 404, err)
                    return
                }
                val isPartial = requestedOffset > 0L && resp.offsetBytes == requestedOffset && resp.totalBytes > 0L
                val status = if (isPartial) "206 Partial Content" else "200 OK"
                val header = buildString {
                    append("HTTP/1.1 $status\r\n")
                    append("Content-Type: ${resp.mimeType}\r\n")
                    append("Connection: close\r\n")
                    if (resp.seekable) append("Accept-Ranges: bytes\r\n")
                    if (resp.totalBytes >= 0L) {
                        val remaining = (resp.totalBytes - resp.offsetBytes).coerceAtLeast(0L)
                        append("Content-Length: $remaining\r\n")
                        if (isPartial) {
                            append("Content-Range: ${P2pAudioProtocol.formatContentRange(resp.offsetBytes, resp.totalBytes)}\r\n")
                        }
                    }
                    append("\r\n")
                }
                stage = "write_http_header"
                out.write(header.toByteArray(Charsets.US_ASCII))
                out.flush()
                headersSent = true
                if (parts[0] == "HEAD") return

                stage = "stream_body"
                while (scope.isActive) {
                    val chunk = recv.read(P2pAudioProtocol.CHUNK_BYTES.toUInt())
                    if (chunk.isEmpty()) break
                    out.write(chunk)
                }
                out.flush()
            } catch (e: Exception) {
                Log.w(TAG, "P2P loopback audio request closed at $stage: ${e.message}")
                AppDiagnostics.record("P2P proxy fail ($stage): ${e.javaClass.simpleName}", e)
                if (!headersSent) {
                    writeHttpError(out, 502, "P2P stream failed")
                }
            } finally {
                runCatching { hostConn?.close(0L, ByteArray(0)) }
            }
        }
    }

    private fun writeHttpError(out: OutputStream, code: Int, message: String) {
        val text = "HTTP/1.1 $code $message\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        runCatching {
            out.write(text.toByteArray(Charsets.US_ASCII))
            out.flush()
        }
    }

    private companion object {
        const val TAG = "P2pAudioProxy"
        const val CONNECT_TIMEOUT_MS = 12_000L
        const val HEADER_TIMEOUT_MS = 10_000L
    }
}
