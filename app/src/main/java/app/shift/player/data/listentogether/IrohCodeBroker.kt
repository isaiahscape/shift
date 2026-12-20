package app.shift.player.data.listentogether

import app.shift.player.data.Http
import java.net.URI
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
data class IrohCodeRegisterRequest(
    val nodeId: String,
    val relayUrl: String? = null,
    val token: String,
    val code: String? = null,
)

@Serializable
data class IrohCodeRegistration(
    val code: String,
    val expiresAtMs: Long = 0L,
)

@Serializable
data class IrohCodeLookup(
    val code: String,
    val nodeId: String,
    val relayUrl: String? = null,
    val token: String,
    val expiresAtMs: Long = 0L,
)

/**
 * Optional short-code directory client for P2P Listen Together parties.
 *
 * Maps a short party code to an iroh endpoint address and invite secret on a
 * user-configured server. Uses [Http.transportClient] so ambient WebDAV
 * credentials are never attached.
 */
object IrohCodeBroker {
    private const val REGISTER_PATH = "/api/iroh-codes"
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    internal val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    suspend fun register(
        serverBase: String,
        nodeId: String,
        relayUrl: String?,
        token: String,
        preferredCode: String? = null,
    ): Result<IrohCodeRegistration> = withContext(Dispatchers.IO) {
        try {
            val base = normalizeServerBase(serverBase)
            val cleanNodeId = nodeId.trim()
            val cleanToken = token.trim()
            require(cleanNodeId.isNotBlank()) { "Node ID is required." }
            require(cleanToken.isNotBlank()) { "Invite secret is required." }
            val cleanRelay = normalizeOptionalHttpUrl(relayUrl)
            val cleanCode = preferredCode?.let(::cleanCode)

            val payload = json.encodeToString(
                IrohCodeRegisterRequest.serializer(),
                IrohCodeRegisterRequest(
                    nodeId = cleanNodeId,
                    relayUrl = cleanRelay,
                    token = cleanToken,
                    code = cleanCode,
                ),
            )
            val request = Request.Builder()
                .url("$base$REGISTER_PATH")
                .post(payload.toRequestBody(jsonMediaType))
                .header("Accept", "application/json")
                .build()

            Http.transportClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(parseHttpError(response.code, body))
                }
                val reg = json.decodeFromString(IrohCodeRegistration.serializer(), body)
                if (reg.code.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Broker returned an empty party code."))
                }
                Result.success(reg)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun resolve(
        serverBase: String,
        code: String,
    ): Result<ParsedJamInvite> = withContext(Dispatchers.IO) {
        try {
            val base = normalizeServerBase(serverBase)
            val cleanedCode = cleanCode(code)
                ?: return@withContext Result.failure(IllegalArgumentException("Enter a valid party code."))
            val encodedCode = URLEncoder.encode(cleanedCode, "UTF-8")
            val request = Request.Builder()
                .url("$base$REGISTER_PATH/$encodedCode")
                .get()
                .header("Accept", "application/json")
                .build()

            Http.transportClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(parseHttpError(response.code, body))
                }
                val lookup = json.decodeFromString(IrohCodeLookup.serializer(), body)
                val nodeId = lookup.nodeId.trim()
                val token = lookup.token.trim()
                if (nodeId.isBlank() || token.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Broker response is missing P2P invite details."))
                }
                val relay = normalizeOptionalHttpUrl(lookup.relayUrl)
                Result.success(
                    ParsedJamInvite(
                        code = cleanCode(lookup.code) ?: cleanedCode,
                        nodeId = nodeId,
                        relayUrl = relay,
                        joinToken = token,
                    ),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun normalizeServerBase(serverBase: String): String {
        val trimmed = serverBase.trim().trimEnd('/')
        require(trimmed.isNotBlank()) { "Server address is required." }
        require(
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true),
        ) {
            "Server address must start with http:// or https://."
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: throw IllegalArgumentException("Invalid server address.")
        require(!uri.host.isNullOrBlank()) { "Invalid server address." }
        return trimmed
    }

    private fun normalizeOptionalHttpUrl(url: String?): String? {
        val trimmed = url?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return null
        require(
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true),
        ) {
            "Relay URL must start with http:// or https://."
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: throw IllegalArgumentException("Invalid relay URL.")
        require(!uri.host.isNullOrBlank()) { "Invalid relay URL." }
        return trimmed
    }

    private fun cleanCode(raw: String): String? {
        val cleaned = raw.filter { it.isLetterOrDigit() }.uppercase()
        return cleaned.takeIf { it.length == ListenTogether.CODE_LENGTH }
    }

    private fun parseHttpError(statusCode: Int, body: String): ListenTogether.PartyException {
        val apiError = runCatching { json.decodeFromString(ApiError.serializer(), body) }.getOrNull()
        val code = apiError?.code?.takeIf { it.isNotBlank() } ?: "http_$statusCode"
        val message = apiError?.message?.takeIf { it.isNotBlank() } ?: "Code lookup failed (HTTP $statusCode)."
        return ListenTogether.PartyException(code, message)
    }
}
