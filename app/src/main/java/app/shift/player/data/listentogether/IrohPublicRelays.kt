package app.shift.player.data.listentogether

/**
 * Curated public iroh relay region backed by the existing `iroh_custom_relay`
 * preference (`""` = automatic nearest public relay).
 */
internal data class IrohRelayPreset(
    val id: String,
    val url: String,
    val host: String,
)

internal object IrohPublicRelays {
    val presets: List<IrohRelayPreset> = listOf(
        IrohRelayPreset("use1", "https://use1-1.relay.iroh.network", "use1-1.relay.iroh.network"),
        IrohRelayPreset("usw1", "https://usw1-1.relay.iroh.network", "usw1-1.relay.iroh.network"),
        IrohRelayPreset("euw1", "https://euw1-1.relay.iroh.network", "euw1-1.relay.iroh.network"),
        IrohRelayPreset("euc1", "https://euc1-1.relay.iroh.network", "euc1-1.relay.iroh.network"),
        IrohRelayPreset("aps1", "https://aps1-1.relay.iroh.network", "aps1-1.relay.iroh.network"),
    )

    fun normalize(url: String?): String = url?.trim()?.trimEnd('/').orEmpty()

    fun presetFor(url: String?): IrohRelayPreset? {
        val norm = normalize(url)
        if (norm.isEmpty()) return null
        return presets.firstOrNull { normalize(it.url).equals(norm, ignoreCase = true) }
    }

    /** Combines a pinned relay URL with an optional invite fallback relay URL without duplicates. */
    fun relayUrlsFor(selectedUrl: String?, inviteRelayUrl: String? = null): List<String> = buildList {
        val primary = normalize(selectedUrl).takeIf(::isHttpUrl) ?: return@buildList
        add(primary)
        val fallback = normalize(inviteRelayUrl).takeIf(::isHttpUrl)
        if (fallback != null && !fallback.equals(primary, ignoreCase = true)) {
            add(fallback)
        }
    }

    private fun isHttpUrl(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
}
