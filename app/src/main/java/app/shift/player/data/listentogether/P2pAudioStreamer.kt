package app.shift.player.data.listentogether

import android.content.Context
import android.net.Uri
import app.shift.player.data.AppDiagnostics
import app.shift.player.data.DebugLog as Log
import app.shift.player.data.Http
import app.shift.player.data.smb.SmbAuth
import app.shift.player.data.smb.SmbClient
import app.shift.player.data.smb.SmbConfig
import app.shift.player.data.sources.SourceResolver
import app.shift.player.data.sources.StreamRequest
import computer.iroh.Connection
import computer.iroh.RecvStream
import computer.iroh.SendStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request

/**
 * Host-side audio streamer over the `shift-audio/1` iroh QUIC ALPN.
 *
 * Authenticates each request against active party member tokens, checks
 * [isSharingEnabled], resolves playable bytes across Local, Downloaded, SMB,
 * WebDAV, Jellyfin, and Plex without ever sharing credentials with guests, and
 * streams 64 KB chunks over the encrypted QUIC stream.
 */
internal class P2pAudioStreamer(
    private val context: Context,
    private val authenticateToken: (String) -> Boolean,
    private val isSharingEnabled: () -> Boolean,
    private val maxConcurrentStreams: () -> Int,
    private val resolveTrackUri: (videoId: String) -> String?,
) {
    private val json = P2pAudioProtocol.json
    private val activeStreams = AtomicInteger(0)

    suspend fun handleConnection(conn: Connection) = withContext(Dispatchers.IO) {
        var counted = false
        var gracefulFinish = false
        var stage = "accept_bi"
        try {
            val bi = conn.acceptBi()
            val send = bi.send()
            val recv = bi.recv()
            stage = "read_req"
            val request = readHeader(recv, P2pAudioRequest.serializer()) ?: run {
                AppDiagnostics.record("P2P host fail: bad_request")
                writeErrorAndFinish(send, "bad_request")
                gracefulFinish = true
                return@withContext
            }

            if (!isSharingEnabled()) {
                AppDiagnostics.record("P2P host fail: sharing_disabled")
                writeErrorAndFinish(send, "sharing_disabled")
                gracefulFinish = true
                return@withContext
            }
            if (!authenticateToken(request.token)) {
                AppDiagnostics.record("P2P host fail: bad_token")
                writeErrorAndFinish(send, "bad_token")
                gracefulFinish = true
                return@withContext
            }
            val limit = maxConcurrentStreams().coerceAtLeast(1)
            if (activeStreams.incrementAndGet() > limit) {
                activeStreams.decrementAndGet()
                AppDiagnostics.record("P2P host fail: busy")
                writeErrorAndFinish(send, "busy")
                gracefulFinish = true
                return@withContext
            }
            counted = true

            val rawUri = resolveTrackUri(request.videoId)
            if (rawUri.isNullOrBlank()) {
                AppDiagnostics.record("P2P host fail: track_unavailable")
                writeErrorAndFinish(send, "track_unavailable")
                gracefulFinish = true
                return@withContext
            }

            val scheme = runCatching { Uri.parse(rawUri).scheme?.lowercase() }.getOrNull() ?: "none"
            val quality = P2pStreamQuality.fromWire(request.quality)
            val offset = request.offsetBytes.coerceAtLeast(0L)
            stage = "open_track_$scheme"
            val opened = openTrack(rawUri, quality, offset)
            if (opened == null) {
                AppDiagnostics.record("P2P host fail: open_failed ($scheme)")
                writeErrorAndFinish(send, "open_failed")
                gracefulFinish = true
                return@withContext
            }

            opened.use { source ->
                stage = "write_resp"
                writeResponse(
                    send,
                    P2pAudioResponse(
                        ok = true,
                        mimeType = source.mimeType,
                        totalBytes = source.totalBytes,
                        offsetBytes = source.offsetBytes,
                        seekable = source.seekable,
                    ),
                )
                stage = "stream_body"
                val buf = ByteArray(P2pAudioProtocol.CHUNK_BYTES)
                while (isSharingEnabled()) {
                    val read = source.read(buf)
                    if (read <= 0) break
                    val chunk = if (read == buf.size) buf else buf.copyOf(read)
                    send.writeAll(chunk)
                }
                runCatching { send.finish() }
                gracefulFinish = true
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.w(TAG, "P2P audio stream ended at $stage: ${e.message}")
            AppDiagnostics.record("P2P host error ($stage): ${e.javaClass.simpleName}", e)
        } finally {
            if (counted) activeStreams.decrementAndGet()
            if (gracefulFinish) {
                // Let the guest finish reading EOF or the error response before closing.
                val closedByPeer = withTimeoutOrNull(CLIENT_CLOSE_WAIT_MS) {
                    runCatching { conn.closed() }.isSuccess
                } ?: false
                if (!closedByPeer) runCatching { conn.close(0L, ByteArray(0)) }
            } else {
                runCatching { conn.close(0L, ByteArray(0)) }
            }
        }
    }

    private interface OpenedAudio : AutoCloseable {
        val mimeType: String
        val totalBytes: Long
        val offsetBytes: Long
        val seekable: Boolean
        fun read(buffer: ByteArray): Int
    }

    private suspend fun openTrack(rawUri: String, quality: P2pStreamQuality, offset: Long): OpenedAudio? {
        val uri = runCatching { Uri.parse(rawUri) }.getOrNull() ?: return null
        return when (uri.scheme?.lowercase()) {
            "file" -> openLocalFile(uri.path ?: return null, offset)
            "content" -> openContentUri(uri, offset)
            SmbConfig.SCHEME -> openSmb(rawUri, offset)
            "shift" -> {
                val request = quality.serverCapKbps?.let { StreamRequest.Capped(it) } ?: StreamRequest.Lossless
                val resolved = SourceResolver.resolve(uri, request) ?: return null
                val hintMime = resolved.format.codec?.lowercase()?.let { codec ->
                    P2pAudioProtocol.guessMimeType("track.$codec", fallback = "")
                }?.takeIf { it.isNotBlank() }
                openHttp(resolved.url, resolved.headers, offset, hintMime, useWebDavClient = false)
            }
            "http", "https" -> openHttp(rawUri, emptyMap(), offset, null, useWebDavClient = true)
            else -> null
        }
    }

    private fun openLocalFile(path: String, offset: Long): OpenedAudio? = runCatching {
        val file = File(path)
        if (!file.isFile) return null
        val total = file.length()
        val safeOffset = offset.coerceIn(0L, total)
        val input = FileInputStream(file)
        if (safeOffset > 0L) input.channel.position(safeOffset)
        streamWrapper(input, P2pAudioProtocol.guessMimeType(path), total, safeOffset, seekable = true)
    }.getOrNull()

    private fun openContentUri(uri: Uri, offset: Long): OpenedAudio? = runCatching {
        val resolver = context.contentResolver
        val afd = resolver.openAssetFileDescriptor(uri, "r")
        val total = afd?.length?.takeIf { it >= 0L } ?: -1L
        val mime = resolver.getType(uri) ?: P2pAudioProtocol.guessMimeType(uri.toString())
        val input = if (afd != null) {
            afd.createInputStream()
        } else {
            resolver.openInputStream(uri) ?: return null
        }
        val safeOffset = if (total >= 0L) offset.coerceIn(0L, total) else offset
        if (safeOffset > 0L) skipFully(input, safeOffset)
        streamWrapper(input, mime, total, safeOffset, seekable = total >= 0L)
    }.getOrNull()

    private fun openSmb(rawUri: String, offset: Long): OpenedAudio? = runCatching {
        val relPath = SmbConfig.relativePath(rawUri, SmbAuth.share) ?: return null
        val handle = SmbClient.openFile(relPath)
        val total = handle.length
        var pos = offset.coerceIn(0L, total)
        val mime = P2pAudioProtocol.guessMimeType(rawUri)
        object : OpenedAudio {
            override val mimeType = mime
            override val totalBytes = total
            override val offsetBytes = pos
            override val seekable = true
            override fun read(buffer: ByteArray): Int {
                if (pos >= total) return -1
                val read = handle.read(buffer, pos, 0, minOf(buffer.size.toLong(), total - pos).toInt())
                if (read <= 0) return -1
                pos += read
                return read
            }
            override fun close() {
                runCatching { handle.close() }
            }
        }
    }.getOrNull()

    private fun openHttp(
        url: String,
        headers: Map<String, String>,
        offset: Long,
        hintMime: String?,
        useWebDavClient: Boolean,
    ): OpenedAudio? = runCatching {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        if (offset > 0L) builder.header("Range", "bytes=$offset-")
        val client = if (useWebDavClient) Http.client else Http.transportClient
        val response = client.newCall(builder.build()).execute()
        if (!response.isSuccessful) {
            response.close()
            return null
        }
        val body = response.body
        val isPartial = response.code == 206
        val contentLength = body.contentLength()
        val total = if (isPartial && contentLength >= 0L) {
            offset + contentLength
        } else {
            contentLength
        }
        val actualOffset = if (isPartial) offset else 0L
        val mime = response.header("Content-Type")?.substringBefore(';')?.trim()
            ?.takeIf { it.startsWith("audio/") }
            ?: hintMime?.takeIf { it.startsWith("audio/") }
            ?: P2pAudioProtocol.guessMimeType(url)
        val seekable = isPartial || response.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
        val stream = body.byteStream()
        object : OpenedAudio {
            override val mimeType = mime
            override val totalBytes = total
            override val offsetBytes = actualOffset
            override val seekable = seekable
            override fun read(buffer: ByteArray): Int = stream.read(buffer)
            override fun close() {
                runCatching { response.close() }
            }
        }
    }.getOrNull()

    private fun streamWrapper(
        input: InputStream,
        mime: String,
        total: Long,
        offset: Long,
        seekable: Boolean,
    ): OpenedAudio = object : OpenedAudio {
        override val mimeType = mime
        override val totalBytes = total
        override val offsetBytes = offset
        override val seekable = seekable
        override fun read(buffer: ByteArray): Int = input.read(buffer)
        override fun close() {
            runCatching { input.close() }
        }
    }

    private fun skipFully(input: InputStream, target: Long) {
        var remaining = target
        val skipBuf = ByteArray(8192)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = input.read(skipBuf, 0, minOf(skipBuf.size.toLong(), remaining).toInt())
                if (read < 0) break
                remaining -= read
            }
        }
    }

    private suspend fun <T> readHeader(recv: RecvStream, serializer: kotlinx.serialization.KSerializer<T>): T? {
        val lenBytes = recv.readExact(4u)
        val len = ByteBuffer.wrap(lenBytes).int
        if (len !in 1..P2pAudioProtocol.MAX_HEADER_BYTES) return null
        val payload = recv.readExact(len.toUInt())
        return runCatching { json.decodeFromString(serializer, String(payload, Charsets.UTF_8)) }.getOrNull()
    }

    private suspend fun writeErrorAndFinish(send: SendStream, error: String) {
        writeResponse(send, P2pAudioResponse(ok = false, error = error))
        runCatching { send.finish() }
    }

    private suspend fun writeResponse(send: SendStream, response: P2pAudioResponse) {
        val body = json.encodeToString(P2pAudioResponse.serializer(), response).toByteArray(Charsets.UTF_8)
        val frame = ByteBuffer.allocate(4 + body.size).putInt(body.size).put(body).array()
        send.writeAll(frame)
    }

    private companion object {
        const val TAG = "P2pAudioStreamer"
        const val CLIENT_CLOSE_WAIT_MS = 10_000L
    }
}
