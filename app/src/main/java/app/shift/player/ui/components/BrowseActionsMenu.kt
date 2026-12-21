package app.shift.player.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.model.BrowseType
import app.shift.player.data.model.Song
import app.shift.player.data.model.UserPlaylist
import app.shift.player.download.DownloadState
import app.shift.player.download.Downloads
import app.shift.player.ui.expressive.ExpressiveMenuPopover
import app.shift.player.ui.expressive.LocalMenuHasHeader
import app.shift.player.ui.expressive.MenuGroup
import app.shift.player.ui.expressive.MenuHeader
import app.shift.player.ui.expressive.MenuIcons
import app.shift.player.ui.expressive.MenuRow

/**
 * The album or playlist a long-press is acting on.
 *
 * Deliberately not one of the browse models: every surface in the app describes
 * a release with a different type — a [app.shift.player.data.model.ShelfItem]
 * on the home feed, a [app.shift.player.data.model.DetailPage] on the page
 * itself, a plain album
 * name on the Local Music tab — and the menu needs the same five things from
 * all of them.
 */
data class BrowseTarget(
    /**
     * What to fetch the track list with, or null when there is nothing to
     * fetch: a Local Music album is a grouping of rows already on screen, not
     * a page anything can be asked for.
     */
    val browseId: String?,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String? = null,
    val type: BrowseType = BrowseType.OTHER,
    /**
     * The tracks already in hand. Empty for a card whose page was never
     * opened — the queue actions then fetch the listing themselves, which is
     * why they are offered either way.
     */
    val songs: List<Song> = emptyList(),
    /**
     * Set when this is a playlist kept on this device that the user can rename
     * and delete. Filled in where the menu is raised rather than by whatever
     * built the target.
     */
    val playlist: UserPlaylist? = null,
    /**
     * False when the menu was opened from the page it would otherwise navigate
     * to — the release page's own overflow. Play, Shuffle and Open are already
     * on that page, so there they are left off the menu.
     */
    val fromCard: Boolean = true,
    /**
     * The id this release is recorded under in [app.shift.player.download.Downloads.collections],
     * when it was downloaded whole — set so the caller can offer
     * "Delete download".
     *
     * Left for the caller to resolve rather than derived here: a card off the
     * Local Music screen has no browse id to derive it from at all (see
     * `albumEntries` in `LocalMusicScreen`), while a real page's id needs
     * `Downloads.recordIdOf` run on it first for a downloaded playlist. Both are
     * questions about the download record, not about what this menu is.
     */
    val downloadId: String? = null,
)

/**
 * Long-press menu for an album or playlist — the collection-level counterpart
 * to [SongActionsMenu], and like it only what is on the panel: the frame is the
 * host's, [ExpressiveMenuPopover] off a ⋯ or [HeldContextMenu] under a held card.
 *
 * Every action is optional, and which ones a caller passes is how the same
 * menu serves a card on the home feed and the page that card opens. A card
 * has no other way to play its album without navigating to it, so it gets Play
 * and Shuffle; the page's own header already carries both, so there they are
 * null and the menu is the queue rows and the download.
 *
 * The queue rows are always offered. They are the reason this menu exists: a
 * release is exactly the kind of thing someone wants *after* what is playing
 * rather than instead of it, and until now the only way to queue one was to
 * open it and long-press its tracks one at a time.
 *
 * Deleting asks a second time, in place. A playlist is the only thing in this
 * app whose loss can't be undone by tapping the same row again, and a
 * mis-tapped card in a shelf is exactly how it would happen.
 */
@Composable
fun BrowseActionsMenu(
    target: BrowseTarget,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    modifier: Modifier = Modifier,
    onPlay: (() -> Unit)? = null,
    onShuffle: (() -> Unit)? = null,
    onAddToPlaylists: (() -> Unit)? = null,
    /** Null where the menu was opened from the page it would navigate to. */
    onOpen: (() -> Unit)? = null,
    onDownloadAll: (() -> Unit)? = null,
    /**
     * Set for a playlist on the Library tab's shelf, where pinning moves it to
     * the front. Null everywhere else (albums, artists), where "pin" has
     * nothing to mean.
     */
    isPinned: Boolean = false,
    onTogglePin: (() -> Unit)? = null,
    onRename: ((String) -> Unit)? = null,
    /**
     * Opens the reorder page for one of this device's playlists.
     */
    onReorder: (() -> Unit)? = null,
    /** Exports a local playlist as a standard UTF-8 `.m3u8` file via SAF Save picker. */
    onExportPlaylist: (() -> Unit)? = null,
    /** Opens the artwork picker to replace cover art for a whole local album. */
    onChangeAlbumArt: (() -> Unit)? = null,
    /** Launches the Photo Picker to set a manual custom cover for a local playlist. */
    onChangeCover: (() -> Unit)? = null,
    /** Clears a local playlist's custom cover to restore the 2x2 collage. */
    onResetCover: (() -> Unit)? = null,
    /** Adds a local music folder to excluded folders so its tracks stay out of Local Music. */
    onExcludeFolder: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    /**
     * Removes the files this release was downloaded as, when it was downloaded
     * whole — see [BrowseTarget.downloadId]. Independent of [onDelete], which
     * takes a playlist's record away and leaves the files.
     */
    onDeleteDownload: (() -> Unit)? = null,
    /**
     * Rename: a text field and its keyboard have no place on a menu floating
     * over the page, so the row hands the job to the host, which raises a
     * sheet holding only the form — this, composed again with [startRenaming].
     */
    onRenameInSheet: (() -> Unit)? = null,
    startRenaming: Boolean = false,
) {
    var renaming by remember { mutableStateOf(startRenaming) }

    val playlist = target.playlist
    if (renaming && playlist != null && onRename != null) {
        RenamePlaylistForm(
            playlist = playlist,
            onBack = { renaming = false },
            onRename = onRename,
            modifier = modifier,
        )
        return
    }

    Column(modifier.fillMaxWidth()) {
        if (LocalMenuHasHeader.current) {
            MenuHeader(
                artworkUrl = target.thumbnailUrl,
                subtitle = target.subtitle,
                artworkShape = if (target.type == BrowseType.ARTIST) CircleShape else RoundedCornerShape(18.dp),
            ) { colors ->
                Text(
                    text = target.title,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = colors.content,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        MenuGroup {
            val addToPlaylists: @Composable () -> Unit = {
                onAddToPlaylists?.let {
                    MenuRow(stringResource(R.string.add_to_playlist), MenuIcons.AddToPlaylist, it)
                }
            }
            if (!target.fromCard) addToPlaylists()
            onPlay?.let { MenuRow(stringResource(R.string.play), MenuIcons.Play, it) }
            onShuffle?.let { MenuRow(stringResource(R.string.shuffle), MenuIcons.Shuffle, it) }
            if (target.fromCard) addToPlaylists()
            MenuRow(stringResource(R.string.play_next), MenuIcons.PlayNext, onPlayNext)
            MenuRow(stringResource(R.string.add_to_queue), MenuIcons.AddToQueue, onAddToQueue)
            onDownloadAll?.let { download ->
                // Saying which of the three it is, rather than offering the same row
                // whatever the state — this is where a release is asked for now that
                // its page's header spends that spot on the search, and a menu that
                // can't say "already on the device" leaves the question open. The
                // tap is left live in every state: [Downloads.enqueue] leaves a
                // track that is saved, queued or running alone.
                val active by Downloads.active.collectAsStateWithLifecycle()
                val requested by Downloads.requested.collectAsStateWithLifecycle()
                val savedCopies by Downloads.savedCopies.collectAsStateWithLifecycle()
                val saveMode by app.shift.player.data.settings.AppSettings.downloadSaveMode.collectAsStateWithLifecycle()
                val folderUri by app.shift.player.data.settings.AppSettings.downloadFolderUri.collectAsStateWithLifecycle()
                val songTemplate by app.shift.player.data.settings.AppSettings.downloadTemplate.collectAsStateWithLifecycle()
                val playlistTemplate by app.shift.player.data.settings.AppSettings.downloadPlaylistTemplate.collectAsStateWithLifecycle()
                val waiting = target.browseId?.let { requested[it] }.orEmpty().any { id ->
                    when (active[id]) {
                        is DownloadState.Queued, is DownloadState.Running -> true
                        else -> false
                    }
                }
                val origin = remember(target.browseId, target.title, target.type) {
                    target.browseId?.takeIf { target.type != BrowseType.ARTIST }?.let { id ->
                        app.shift.player.download.DownloadOrigin(
                            collectionId = id,
                            title = target.title,
                            isPlaylist = target.type == BrowseType.PLAYLIST,
                        )
                    }
                }
                val downloaded = remember(
                    waiting,
                    target.songs,
                    origin,
                    savedCopies,
                    saveMode,
                    folderUri,
                    songTemplate,
                    playlistTemplate,
                ) {
                    !waiting && target.songs.isNotEmpty() && target.songs.all { song ->
                        val folder = Downloads.targetFolderFor(song, origin)
                        Downloads.copyInFolder(
                            videoId = song.videoId,
                            relativeFolder = folder,
                            copies = savedCopies,
                            mode = saveMode,
                            customTreeUri = folderUri,
                        ) != null
                    }
                }
                MenuRow(
                    label = stringResource(R.string.download_all),
                    icon = when {
                        waiting -> MenuIcons.Waiting
                        downloaded -> MenuIcons.Downloaded
                        else -> MenuIcons.Download
                    },
                    onClick = download,
                    value = when {
                        waiting -> stringResource(R.string.downloading)
                        downloaded -> stringResource(R.string.downloaded)
                        else -> null
                    },
                )
            }
            onOpen?.let { MenuRow(target.type.localizedOpenLabel(), target.type.menuIcon(), it) }
            onTogglePin?.let {
                MenuRow(stringResource(if (isPinned) R.string.unpin else R.string.pin), MenuIcons.Pin, it)
            }
            if (onRename != null) {
                MenuRow(
                    label = stringResource(R.string.rename),
                    icon = MenuIcons.Edit,
                    onClick = { if (onRenameInSheet != null) onRenameInSheet() else renaming = true },
                )
            }
            onReorder?.let { MenuRow(stringResource(R.string.reorder_songs), MenuIcons.Reorder, it) }
            onExportPlaylist?.let { MenuRow(stringResource(R.string.export_playlist), MenuIcons.Share, it) }
            onChangeAlbumArt?.let { MenuRow(stringResource(R.string.change_album_art), MenuIcons.Image, it) }
            onChangeCover?.let { MenuRow(stringResource(R.string.change_cover), MenuIcons.Image, it) }
            onResetCover?.let { MenuRow(stringResource(R.string.reset_cover), MenuIcons.Reset, it) }
            onExcludeFolder?.let { MenuRow(stringResource(R.string.local_exclude_folder), MenuIcons.ExcludeFolder, it) }
            onDelete?.let { delete ->
                ConfirmedRow(
                    label = stringResource(R.string.delete_playlist),
                    question = stringResource(R.string.delete_playlist_confirmation, target.title),
                    onConfirmed = delete,
                )
            }
            onDeleteDownload?.let { delete ->
                ConfirmedRow(
                    label = stringResource(R.string.delete_download),
                    question = stringResource(R.string.delete_download_confirmation, target.title),
                    onConfirmed = delete,
                )
            }
        }
    }
}

/** A deletion: the first tap turns the row into the question, the second answers it. */
@Composable
private fun ConfirmedRow(label: String, question: String, onConfirmed: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    MenuRow(
        label = if (asking) question else label,
        icon = MenuIcons.Delete,
        onClick = { if (asking) onConfirmed() else asking = true },
        iconTint = MaterialTheme.colorScheme.error.takeIf { asking },
    )
}

private fun BrowseType.menuIcon() = when (this) {
    BrowseType.ALBUM -> MenuIcons.Album
    BrowseType.ARTIST -> MenuIcons.Artist
    BrowseType.PLAYLIST -> MenuIcons.Playlist
    BrowseType.OTHER -> MenuIcons.Open
}

@Composable
private fun BrowseType.localizedOpenLabel(): String = when (this) {
    BrowseType.ALBUM -> stringResource(R.string.open_album)
    BrowseType.ARTIST -> stringResource(R.string.open_artist)
    BrowseType.PLAYLIST -> stringResource(R.string.open_playlist)
    BrowseType.OTHER -> stringResource(R.string.open)
}
