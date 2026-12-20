package app.shift.player.data.listentogether

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

data class ParsedJamInvite(
    val code: String,
    val serverUrl: String? = null,
    val nodeId: String? = null,
    val relayUrl: String? = null,
    val joinToken: String? = null,
) {
    val isP2p: Boolean get() = !nodeId.isNullOrBlank()
}

/** Relays a Shift party invite from [app.shift.player.MainActivity] to Compose. */
object JamInviteLink {

    private const val EXTRA_CONSUMED = "shift.jamInviteConsumed"
    private const val CUSTOM_SCHEME = "shift"
    private const val CUSTOM_HOST = "party"

    private val _pending = MutableStateFlow<ParsedJamInvite?>(null)
    val pending: StateFlow<ParsedJamInvite?> = _pending.asStateFlow()

    /** Reads an invite from a cold launch or a new intent on the existing task. */
    fun consume(intent: Intent?): Boolean {
        if (
            intent == null ||
            intent.action != Intent.ACTION_VIEW ||
            intent.getBooleanExtra(EXTRA_CONSUMED, false)
        ) return false

        val invite = parseInvite(intent.dataString) ?: return false
        intent.putExtra(EXTRA_CONSUMED, true)
        _pending.value = invite
        return true
    }

    fun handled() {
        _pending.value = null
    }

    /** Parses `shift://party/<CODE>?server=<SERVER>` or `shift://party/iroh?node=<ID>&token=<SECRET>&relay=<URL>&code=<CODE>`. */
    fun parseInvite(value: String?): ParsedJamInvite? {
        val uri = runCatching { URI(value ?: return null) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val query = uri.rawQuery
        val server = extractQueryParam(query, "server")?.let { sanitizeServerUrl(it) }

        if (scheme == CUSTOM_SCHEME && host == CUSTOM_HOST) {
            val pathPart = uri.path.orEmpty().trim('/')
            if (pathPart.equals(IROH_PATH, ignoreCase = true)) {
                val node = extractQueryParam(query, "node")?.trim()?.takeIf { it.isNotBlank() } ?: return null
                val token = extractQueryParam(query, "token")?.trim()?.takeIf { it.isNotBlank() } ?: return null
                val rawRelay = extractQueryParam(query, "relay")?.trim()?.takeIf { it.isNotBlank() }
                val relay = rawRelay?.let { candidate ->
                    val sanitized = sanitizeServerUrl(candidate) ?: return null
                    if (!sanitized.startsWith("https://", ignoreCase = true) &&
                        !sanitized.startsWith("http://", ignoreCase = true)
                    ) return null
                    sanitized
                }
                val code = extractQueryParam(query, "code")?.let(::cleanCode) ?: IROH_FALLBACK_CODE
                return ParsedJamInvite(
                    code = code,
                    nodeId = node,
                    relayUrl = relay,
                    joinToken = token,
                )
            }
            val candidate = pathPart.takeIf { it.isNotBlank() } ?: extractQueryParam(query, "code") ?: return null
            val code = cleanCode(candidate) ?: return null
            return ParsedJamInvite(code = code, serverUrl = server)
        }

        return null
    }

    /** Builds a shareable P2P party link for QR codes and messaging. */
    fun irohUrl(nodeId: String, relayUrl: String?, token: String, code: String): String {
        val enc = { s: String -> runCatching { URLEncoder.encode(s, "UTF-8") }.getOrDefault(s) }
        val params = buildList {
            add("node=${enc(nodeId.trim())}")
            if (!relayUrl.isNullOrBlank()) add("relay=${enc(relayUrl.trim().trimEnd('/'))}")
            add("token=${enc(token.trim())}")
            val cleaned = cleanCode(code)
            if (cleaned != null) add("code=$cleaned")
        }
        return "$CUSTOM_SCHEME://$CUSTOM_HOST/$IROH_PATH?${params.joinToString("&")}"
    }

    private const val IROH_PATH = "iroh"
    private const val IROH_FALLBACK_CODE = "P2P000"

    /** The link to share: the invite page on [server], which holds the party, or the app's own link without one. */
    fun url(code: String, server: String?): String {
        val base = server?.trim()?.trimEnd('/')
        return if (base.isNullOrBlank()) schemeUrl(code) else "$base/invite/${code.uppercase()}"
    }

    fun schemeUrl(code: String, customServer: String? = null): String {
        val normalizedCode = code.uppercase()
        val base = customServer?.trim()?.trimEnd('/')
        return if (!base.isNullOrBlank()) {
            val encoded = runCatching { URLEncoder.encode(base, "UTF-8") }.getOrDefault(base)
            "shift://party/$normalizedCode?server=$encoded"
        } else {
            "shift://party/$normalizedCode"
        }
    }

    private fun cleanCode(raw: String): String? {
        val cleaned = raw.filter { it.isLetterOrDigit() }.uppercase()
        return if (cleaned.length == ListenTogether.CODE_LENGTH) cleaned else null
    }

    private fun extractQueryParam(query: String?, paramName: String): String? {
        if (query.isNullOrBlank()) return null
        return query.split('&').asSequence()
            .map { it.split('=', limit = 2) }
            .firstOrNull { it.isNotEmpty() && it[0].equals(paramName, ignoreCase = true) }
            ?.getOrNull(1)
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
    }

    private fun sanitizeServerUrl(raw: String?): String? {
        val trimmed = raw?.trim()?.trimEnd('/') ?: return null
        if (trimmed.isBlank()) return null
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        if (uri.host.isNullOrBlank()) return null
        return withScheme
    }
}

