package app.shift.player.ui.screens

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.OfflinePlaylist
import app.shift.player.data.model.ShelfItem
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.LocalMusicLayout
import app.shift.player.data.sources.BrowseNode
import app.shift.player.data.sources.SourceRegistry
import app.shift.player.data.sources.server.ServerPages
import app.shift.player.data.spotify.LocalPlaylist
import app.shift.player.download.Downloads
import app.shift.player.download.SavedCollection

// The phone's halves of the shared Library page: its list of folders, what
// sits on its "On device" shelf, and the way in to Replay at its head.

/**
 * The phone's folders, drawn as a list under the Replay cards: the song cache when Settings has it shown, and the two remote
 * libraries it can reach.
 */
@Composable
fun libraryLinks(): List<LibraryLink> {
    val webdavConfigured by AppSettings.webdavUrl.collectAsStateWithLifecycle()
    val smbHost by AppSettings.smbHost.collectAsStateWithLifecycle()
    val smbShare by AppSettings.smbShare.collectAsStateWithLifecycle()
    val showCacheFolder by AppSettings.showCacheFolder.collectAsStateWithLifecycle()
    val libraryLayout by AppSettings.localMusicLayout.collectAsStateWithLifecycle()
    val sources by SourceRegistry.configs.collectAsStateWithLifecycle()
    fun link(title: String, subtitle: String, browseId: String, icon: ImageVector = deviceFolderIcon(browseId) ?: Icons.Rounded.Cloud) = LibraryLink(
        item = ShelfItem(
            title = title,
            subtitle = subtitle,
            thumbnailUrl = null,
            videoId = null,
            browseId = browseId,
        ),
        icon = icon,
    )
    return listOfNotNull(
        // A row of Library's own list, so here only while Library is laid out in tabs.
        link(
            stringResource(R.string.downloads),
            stringResource(R.string.downloaded_songs),
            "local:downloads",
        ).takeIf { libraryLayout == LocalMusicLayout.TABS },
        // Opt-in from Settings → Storage: what the song cache is holding from
        // addons. See [app.shift.player.playback.AudioCache.cachedSongs].
        link(
            stringResource(R.string.cached_songs),
            stringResource(R.string.cached_songs_subtitle),
            CACHE_FOLDER_BROWSE_ID,
        ).takeIf { showCacheFolder },
        // Only once set up in Sources; unconfigured, they'd just be dead ends.
        link(
            stringResource(R.string.webdav),
            stringResource(R.string.webdav_subtitle),
            app.shift.player.data.webdav.WebDavConfig.BROWSE_ID,
        ).takeIf { webdavConfigured.isNotBlank() },
        link(
            stringResource(R.string.smb),
            stringResource(R.string.smb_subtitle),
            app.shift.player.data.smb.SmbConfig.BROWSE_ID,
        ).takeIf { smbHost.isNotBlank() && smbShare.isNotBlank() },
    ) + sources
        // One row per signed-in media server that is switched on.
        .filter { it.enabled && it.kind.isMediaServer && it.isComplete }
        .map { config -> link(config.displayName, config.kind.label, ServerPages.rootId(config.id)) }
}

/** The Downloads folder, as Library's row opens it. */
internal fun downloadsItem(context: Context) = ShelfItem(
    title = context.getString(R.string.downloads),
    subtitle = context.getString(R.string.downloaded_songs),
    thumbnailUrl = null,
    videoId = null,
    browseId = "local:downloads",
)

/**
 * This device's playlists as Library cards: the app's own with Liked first,
 * then the ones imported by an earlier version.
 */
fun libraryPlaylistItems(
    context: Context,
    playlists: List<OfflinePlaylist>,
    imported: List<LocalPlaylist>,
): List<ShelfItem> =
    playlists.map { playlist ->
        ShelfItem(
            title = playlist.title,
            subtitle = context.resources.getQuantityString(
                R.plurals.song_count_plural, playlist.songs.size, playlist.songs.size,
            ),
            thumbnailUrl = playlist.customCoverUrl() ?: playlist.songs.firstNotNullOfOrNull { it.thumbnailUrl },
            videoId = null,
            browseId = playlist.browseId,
        )
    } + imported.map { playlist ->
        ShelfItem(
            title = playlist.title,
            subtitle = context.getString(R.string.local_playlist_subtitle, playlist.songs.size),
            thumbnailUrl = playlist.songs.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
            videoId = null,
            browseId = playlist.browseId,
        )
    }

/**
 * The phone's "On device" shelf: the playlists and albums downloaded whole —
 * the same promise the folders above it make, here, now, without a network.
 * Nothing is truncated: the shelf is a row that scrolls, so "all of them"
 * costs nothing.
 */
@Composable
fun libraryDeviceItems(downloadedReleases: List<SavedCollection>): List<ShelfItem> {
    val downloadedPlaylist = stringResource(R.string.downloaded_playlist)
    return downloadedReleases.map { release ->
        ShelfItem(
            title = release.title,
            // The credit the release was downloaded with, because this is also
            // what the page it opens bills itself by — see `headerLines`, which
            // reads the kind and the owner back out of it. Saying "Downloaded
            // playlist" here instead would make that header read "Downloaded
            // playlist" over "PLAYLIST • 12 SONGS", and the shelf this card is on
            // already says where it lives.
            subtitle = release.subtitle.ifBlank { if (release.playlist) downloadedPlaylist else "" },
            thumbnailUrl = release.thumbnailUrl,
            videoId = null,
            browseId = Downloads.pageIdFor(release.id),
        )
    }
}

/**
 * The glyph a device folder is drawn with — its row on the Library page, and
 * the placeholder cover its own page opens on. Null for anything that isn't
 * one of the folders.
 */
fun deviceFolderIcon(browseId: String): ImageVector? = when (browseId) {
    "local:downloads" -> Icons.Rounded.Download
    "local:all" -> Icons.Rounded.Folder
    CACHE_FOLDER_BROWSE_ID -> Icons.Rounded.Storage
    app.shift.player.data.webdav.WebDavConfig.BROWSE_ID -> Icons.Rounded.Cloud
    app.shift.player.data.smb.SmbConfig.BROWSE_ID -> Icons.Rounded.Lan
    // A media server's front page; its albums and playlists keep their own placeholders.
    else -> Icons.Rounded.Dns.takeIf { ServerPages.parse(browseId)?.second == BrowseNode.Root }
}

/** The Cached songs folder's page id — one of the `local:` device folders. */
const val CACHE_FOLDER_BROWSE_ID = "local:cache"
