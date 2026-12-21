package app.shift.player.data.sources

/**
 * The kinds of source this build knows how to talk to.
 *
 * Fixed and small on purpose: every protocol the app speaks is one someone can
 * read in this repo, and a source can't teach the app a new way to behave after
 * it ships. What varies per *instance* — which server, under what name — is
 * [SourceConfig].
 *
 * Stored configs name their kind, so a kind removed from here is dropped when
 * the list is read back — see [SourceRegistry.decodeStored].
 */
enum class SourceKind(
    val label: String,
    val detail: String,
    /** The chips under the name on the sources screen. */
    val labels: List<String>,
    /** Whether an instance needs a URL before it can do anything — and so needs an editor. */
    val needsServer: Boolean,
) {
    /**
     * A Jellyfin server the user signed in to. Browsed, searched and streamed
     * with the account's own access token; the stored file is played as it is
     * whenever it fits the quality asked for. See
     * [MediaServerSource][app.shift.player.data.sources.server.MediaServerSource].
     */
    JELLYFIN(
        label = "Jellyfin",
        detail = "Your own Jellyfin server. Shift signs in with your account and plays your library from it.",
        labels = listOf("FLAC", "Lossless", "Hi-Res"),
        needsServer = true,
    ),

    /**
     * A Plex Media Server, found by signing in with a Plex account or reached
     * at an address with a server token. Music always comes from the server
     * itself; see [PlexClient][app.shift.player.data.sources.server.plex.PlexClient].
     */
    PLEX(
        label = "Plex",
        detail = "Your own Plex Media Server. Shift signs in with your Plex account, or a server token, and plays your library from it.",
        labels = listOf("FLAC", "Lossless", "Hi-Res"),
        needsServer = true,
    ),
    ;

    /** Whether this kind is a media server the user signs in to. Every kind is, today; kept as the question callers ask. */
    val isMediaServer: Boolean get() = this == JELLYFIN || this == PLEX
}
