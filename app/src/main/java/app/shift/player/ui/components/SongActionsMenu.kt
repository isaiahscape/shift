package app.shift.player.ui.components

import app.shift.player.ui.components.trackArtSize
import androidx.compose.ui.layout.ContentScale
import app.shift.player.R

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import app.shift.player.ui.expressive.menuPageTransform
import app.shift.player.ui.expressive.rememberMenuStill
import app.shift.player.ui.player.PlayerBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import app.shift.player.ui.player.ThinSlider
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import app.shift.player.data.LocalLibraryIndex
import app.shift.player.data.lyrics.LyricsSource
import app.shift.player.data.model.LikeStatus
import app.shift.player.data.model.ROW_ART_PX
import app.shift.player.data.model.Song
import app.shift.player.data.model.artworkAt
import app.shift.player.data.webdav.WebDavUploads
import app.shift.player.download.DownloadState
import app.shift.player.download.Downloads
import app.shift.player.playback.SleepTimer
import app.shift.player.data.settings.AppSettings
import app.shift.player.sharedui.resources.Res as SharedRes
import app.shift.player.sharedui.resources.choose_lyrics_provider
import app.shift.player.ui.LocalPages
import app.shift.player.ui.LyricsProviderState
import app.shift.player.ui.isUnavailable
import org.jetbrains.compose.resources.stringResource as sharedStringResource
import app.shift.player.ui.components.thumbnailBorder
import app.shift.player.ui.expressive.ExpressiveMenuPopover
import app.shift.player.ui.expressive.GroupInner
import app.shift.player.ui.expressive.LocalMenuHasHeader
import app.shift.player.ui.expressive.MenuGroup
import app.shift.player.ui.expressive.MenuHeader
import app.shift.player.ui.expressive.MenuIcons
import app.shift.player.ui.expressive.MenuPageHeader
import app.shift.player.ui.expressive.MenuRow
import app.shift.player.ui.expressive.MenuSavedMark
import app.shift.player.ui.expressive.MenuStar
import app.shift.player.ui.expressive.PlayerQuickActions
import app.shift.player.ui.expressive.PlayerQuickRow
import app.shift.player.ui.expressive.menuColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/** State snapshot for the anchored lyrics provider page inside [SongActionsMenu]. */
@Immutable
internal data class LyricsProviderMenuState(
    val currentSource: LyricsSource?,
    val states: Map<LyricsSource, LyricsProviderState>,
    val onSelect: (LyricsSource) -> Unit,
)

/**
 * Long-press menu for a track, in the shape music apps normally use.
 *
 * The rating and playlists lead, because they are what the menu is opened for;
 * the queue and navigation rows below it were always the fallback for "I meant
 * to do something with this song".
 *
 * Like and Add to playlist file a track under this device's own playlists (see
 * [app.shift.player.data.OfflinePlaylists]), which hold files: a row that
 * has none — an add-on's stream, or a song kept from an online catalogue the
 * app no longer has — does not offer them.
 *
 * [quick] is the player's extra: repeat, shuffle and a sleep timer aren't
 * properties of some row in a list, so they only appear where they mean something.
 *
 * [onDownload] is only the *start* of a download — cancelling one and deleting
 * a saved file are answered here, because neither needs anything the caller
 * has. Starting one might: below API 29 it needs a storage permission that only
 * an Activity can ask for.
 *
 * Only what is on the panel, in the cover's colours: the frame is the host's,
 * [ExpressiveMenuPopover] out of the ⋮ or the player's ⋯ that opened it, or
 * [HeldContextMenu] under the row a hold lifted. That row is the menu's heading
 * already, so there the cover and the name are left off and the rating is a row.
 */
@Composable
internal fun SongActionsMenu(
    song: Song,
    likeStatus: LikeStatus,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    /** Null hides the row: the track's source has nothing to download, or it is a file already. */
    onDownload: (() -> Unit)?,
    /**
     * Copies this track to the WebDAV server. Null hides the row — the caller
     * passes one only for a readable device file while a server is
     * configured. Uploading while another upload of the same track runs just
     * re-runs it; the conflict dialog keeps that idempotent.
     */
    onUploadToWebDav: (() -> Unit)? = null,
    onToggleLike: () -> Unit,
    /**
     * Said once the song has gone into a playlist from the menu's own Add to
     * playlist page: the host closes the menu and shows [String].
     */
    onPlaylistNotice: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    modifier: Modifier = Modifier,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    /**
     * Takes this track out of the song cache. Null hides the row — the caller
     * passes one only while the cache actually holds some of it.
     */
    onRemoveFromCache: (() -> Unit)? = null,
    /**
     * Hides a Local Music track from Shift's library without deleting the audio file.
     * Null hides the row for online tracks and non-local contexts.
     */
    onRemoveFromLibrary: (() -> Unit)? = null,
    onEditTags: (() -> Unit)? = null,
    onChangeArtwork: (() -> Unit)? = null,
    onOpenFolder: (() -> Unit)? = null,
    onDeleteFromDevice: (() -> Unit)? = null,
    /**
     * The player's row of joined buttons: repeat, shuffle, the next album, the
     * next mix and the sleep timer. Null everywhere else, where none of them is
     * about the song.
     */
    quick: PlayerQuickActions? = null,
    /**
     * Copies what the app logged while starting this track. Null everywhere
     * except the player, where "this track" means something.
     */
    onCopyLog: (() -> Unit)? = null,
    /** Opens the timing control offered only by the main player's menu. */
    onLyricsOffset: (() -> Unit)? = null,
    /** Anchored lyrics provider chooser page, offered only from the player's menu. */
    lyricsProvider: LyricsProviderMenuState? = null,
    onNowPlayingLayout: (() -> Unit)? = null,
    /** Queue rows already belong to the queue, so hide its insertion actions. */
    fromQueue: Boolean = false,
    /** Enters multi-select mode in the queue with this row checked. */
    onSelectSongs: (() -> Unit)? = null,
) {
    // The menu's pages take the place of its rows inside the same card, the
    // card's height springing to each: see [menuPageTransform].
    var page by remember(song.videoId) { mutableStateOf(SongMenuPage.Rows) }
    val playlistRow = remember { RowAnchor() }
    val still = rememberMenuStill()
    // Back from a page goes up a level; the menu's own handler closes it from the rows.
    PlayerBackHandler(enabled = page != SongMenuPage.Rows) { page = page.parent() }

    AnimatedContent(
        targetState = page,
        modifier = modifier.fillMaxWidth(),
        transitionSpec = {
            // Add to playlist grows out of its row and goes back into it.
            val growing = initialState == SongMenuPage.Rows && targetState == SongMenuPage.AddToPlaylist
            val shrinking = initialState == SongMenuPage.AddToPlaylist && targetState == SongMenuPage.Rows
            menuPageTransform(
                still = still,
                growFrom = if (growing) playlistRow.measure() else null,
                shrinkTo = if (shrinking) playlistRow.last else null,
            )
        },
        label = "songMenuPage",
    ) { shown ->
        when (shown) {
            SongMenuPage.SongInfo -> SongInfoPage(song, onBack = { page = SongMenuPage.Rows })
            SongMenuPage.LyricsProvider -> lyricsProvider?.let {
                LyricsProviderPage(
                    currentSource = it.currentSource,
                    states = it.states,
                    onSelect = it.onSelect,
                    onBack = { page = SongMenuPage.Rows },
                )
            }
            SongMenuPage.AddToPlaylist -> AddToPlaylistPage(song, onBack = { page = SongMenuPage.Rows }, onNotice = onPlaylistNotice)
            SongMenuPage.SleepTimer -> SleepTimerPicker(
                onBack = { page = SongMenuPage.Rows },
                onCustom = { page = SongMenuPage.CustomSleepTimer },
            )
            SongMenuPage.CustomSleepTimer -> CustomSleepTimerPage(
                initialMinutes = SleepTimer.minutes.value?.takeIf { it !in SleepTimer.PRESETS } ?: 90,
                onBack = { page = SongMenuPage.SleepTimer },
                onStart = { minutes ->
                    SleepTimer.start(minutes)
                    page = SongMenuPage.Rows
                },
            )
            SongMenuPage.Rows -> Box(Modifier.onGloballyPositioned { playlistRow.box = it }) {
                SongMenuRows(
                    song = song,
                    likeStatus = likeStatus,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                    onDownload = onDownload,
                    onUploadToWebDav = onUploadToWebDav,
                    onToggleLike = onToggleLike,
                    onOpenAlbum = onOpenAlbum,
                    onOpenArtist = onOpenArtist,
                    onRemoveFromPlaylist = onRemoveFromPlaylist,
                    onRemoveFromCache = onRemoveFromCache,
                    onRemoveFromLibrary = onRemoveFromLibrary,
                    onEditTags = onEditTags,
                    onChangeArtwork = onChangeArtwork,
                    onOpenFolder = onOpenFolder,
                    onDeleteFromDevice = onDeleteFromDevice,
                    quick = quick,
                    onCopyLog = onCopyLog,
                    onLyricsOffset = onLyricsOffset,
                    lyricsProvider = lyricsProvider,
                    onNowPlayingLayout = onNowPlayingLayout,
                    fromQueue = fromQueue,
                    onSelectSongs = onSelectSongs,
                    onPage = { page = it },
                    playlistRowModifier = Modifier.onGloballyPositioned { playlistRow.row = it },
                )
            }
        }
    }
}

/**
 * Where a row sits on the menu's rows, as a fraction of their height, for a
 * page to grow out of it. Read when the page opens; kept for it to shrink back.
 */
private class RowAnchor {
    var box: LayoutCoordinates? = null
    var row: LayoutCoordinates? = null
    var last: Float = 0.5f
        private set

    fun measure(): Float {
        val box = box
        val row = row
        if (box != null && row != null && box.isAttached && row.isAttached && box.size.height > 0) {
            val y = box.localPositionOf(row, Offset.Zero).y + row.size.height / 2f
            last = (y / box.size.height).coerceIn(0f, 1f)
        }
        return last
    }
}

/** The menu's rows: everything the song menu offers before any page is opened. */
@Composable
private fun SongMenuRows(
    song: Song,
    likeStatus: LikeStatus,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onDownload: (() -> Unit)?,
    onUploadToWebDav: (() -> Unit)?,
    onToggleLike: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onRemoveFromPlaylist: (() -> Unit)?,
    onRemoveFromCache: (() -> Unit)?,
    onRemoveFromLibrary: (() -> Unit)?,
    onEditTags: (() -> Unit)?,
    onChangeArtwork: (() -> Unit)?,
    onOpenFolder: (() -> Unit)?,
    onDeleteFromDevice: (() -> Unit)?,
    quick: PlayerQuickActions?,
    onCopyLog: (() -> Unit)?,
    onLyricsOffset: (() -> Unit)?,
    lyricsProvider: LyricsProviderMenuState?,
    onNowPlayingLayout: (() -> Unit)?,
    fromQueue: Boolean,
    onSelectSongs: (() -> Unit)?,
    onPage: (SongMenuPage) -> Unit,
    playlistRowModifier: Modifier,
) {
    val liked = likeStatus == LikeStatus.LIKE
    // A file on this device or a file server: what the device's playlists hold.
    val isOffline = song.localUri != null

    val saved by Downloads.saved.collectAsStateWithLifecycle()
    // Nothing to queue: an online song from an earlier version, with no copy here.
    val queueable = !fromQueue && !isUnavailable(song, saved.keys)

    Column(Modifier.fillMaxWidth()) {
        val hasHeader = LocalMenuHasHeader.current
        if (hasHeader) {
            MenuHeader(
                artworkUrl = rememberRemoteArtworkUrl(song),
                subtitle = song.artist,
                trailing = {
                    if (song.videoId in saved) MenuSavedMark()
                    if (isOffline) MenuStar(liked, onToggleLike)
                },
            ) { colors ->
                ExplicitSongTitle(
                    song = song,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = colors.content,
                    badgeColor = colors.contentDim,
                )
            }
        }
        quick?.let {
            PlayerQuickRow(
                actions = it,
                onSleepTimer = { onPage(SongMenuPage.SleepTimer) },
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
        MenuGroup {
            if (fromQueue && onSelectSongs != null) {
                MenuRow(stringResource(R.string.select_songs), MenuIcons.SelectSongs, onSelectSongs)
            }
            // Kept up after a tap, so the new state shows in place.
            if (isOffline && !hasHeader) {
                MenuRow(
                    label = stringResource(R.string.like),
                    icon = if (liked) MenuIcons.Star else MenuIcons.StarOutline,
                    onClick = onToggleLike,
                    modifier = Modifier.semantics { toggleableState = ToggleableState(liked) },
                )
            }
            if (isOffline) {
                MenuRow(
                    label = stringResource(R.string.add_to_playlist),
                    icon = MenuIcons.AddToPlaylist,
                    onClick = { onPage(SongMenuPage.AddToPlaylist) },
                    modifier = playlistRowModifier,
                )
            }
            onRemoveFromPlaylist?.let {
                MenuRow(stringResource(R.string.remove_from_playlist), MenuIcons.RemoveFromPlaylist, it)
            }
            if (queueable) {
                MenuRow(stringResource(R.string.play_next), MenuIcons.PlayNext, onPlayNext)
                MenuRow(stringResource(R.string.add_to_queue), MenuIcons.AddToQueue, onAddToQueue)
            }
            DownloadRow(song, isOffline, onDownload)
            WebDavUploadRow(song, isOffline, onUploadToWebDav)
            GoToRows(song, onOpenAlbum, onOpenArtist, onOpenFolder)
            MenuRow(stringResource(R.string.song_info), MenuIcons.Info, { onPage(SongMenuPage.SongInfo) })
            // The player's own: about the track playing right now rather than
            // about the song as a thing in a library.
            onNowPlayingLayout?.let {
                MenuRow(stringResource(R.string.now_playing_layout), MenuIcons.Layout, it)
            }
            // Local files and completed downloads use the same player lyric
            // clock (including embedded synced lyrics), so they need this
            // control just as much as streamed songs do.
            lyricsProvider?.let {
                MenuRow(
                    label = sharedStringResource(SharedRes.string.choose_lyrics_provider),
                    icon = MenuIcons.Lyrics,
                    value = it.currentSource?.label,
                    onClick = { onPage(SongMenuPage.LyricsProvider) },
                )
            }
            onLyricsOffset?.let { MenuRow(stringResource(R.string.lyrics_offset), MenuIcons.Offset, it) }
            onEditTags?.let { MenuRow(stringResource(R.string.local_edit_tags), MenuIcons.Edit, it) }
            onChangeArtwork?.let { MenuRow(stringResource(R.string.change_artwork), MenuIcons.Image, it) }
            onRemoveFromCache?.let { MenuRow(stringResource(R.string.remove_from_cache), MenuIcons.Delete, it) }
            onRemoveFromLibrary?.let { MenuRow(stringResource(R.string.local_remove_from_library), MenuIcons.Hide, it) }
            onDeleteFromDevice?.let {
                MenuRow(
                    label = stringResource(R.string.local_delete_from_device),
                    icon = MenuIcons.DeleteForever,
                    onClick = it,
                    iconTint = MaterialTheme.colorScheme.error,
                )
            }
            // Last: the one row here nobody reaches for by accident.
            onCopyLog?.let { MenuRow(stringResource(R.string.copy_log), MenuIcons.Log, it) }
        }
    }
}

/** The pages this song leads to, each named under the row that opens it. */
@Composable
private fun GoToRows(
    song: Song,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenFolder: (() -> Unit)?,
) {
    val isLocalFile = song.localUri != null &&
        (song.videoId.startsWith("content://") || song.videoId.startsWith("file://"))
    val albumId = if (isLocalFile) {
        song.albumName?.takeIf { it.isNotBlank() }?.let { album ->
            app.shift.player.data.LocalGroups.albumPageId("local:all", album)
        }
    } else {
        remember(song.albumName) { LocalPages.album(song.albumName, LocalLibraryIndex.songs.value) }
    }
    val artistId = if (isLocalFile) {
        song.artist.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) }?.let { artist ->
            app.shift.player.data.LocalGroups.artistPageId("local:all", artist)
        }
    } else {
        remember(song.artist) { LocalPages.artist(song.artist, LocalLibraryIndex.songs.value) }
    }
    albumId?.let { id ->
        MenuRow(
            label = stringResource(R.string.open_album),
            icon = MenuIcons.Album,
            onClick = { onOpenAlbum(id) },
            description = song.albumName,
        )
    }
    artistId?.let { id ->
        MenuRow(
            label = stringResource(R.string.open_artist),
            icon = MenuIcons.Artist,
            onClick = { onOpenArtist(id) },
            description = song.artist.takeIf { it.isNotBlank() },
        )
    }
    onOpenFolder?.let { openFolder ->
        MenuRow(
            label = stringResource(R.string.local_open_folder),
            icon = MenuIcons.Folder,
            onClick = openFolder,
            description = song.localPath?.replace('\\', '/')?.substringBeforeLast('/', "")
                ?.substringAfterLast('/')?.takeIf { it.isNotEmpty() },
        )
    }
}

/**
 * One row carrying the whole life of a download: start it, watch it, cancel it,
 * and delete what it produced.
 *
 * A row rather than a screen because that is the size of the decision. The
 * files land in the device's own Music folder, which already has a manager
 * — the Files app — and building a second one inside this app would be
 * duplicating it in a worse place. What this app uniquely knows is which *song*
 * a file belongs to, and that is exactly what this row says.
 *
 * The state comes straight from [Downloads] rather than through the caller: it
 * changes while the menu is open, and threading a flow through the menu's
 * signature would buy nothing over reading it where it's drawn — the same
 * arrangement the sleep timer row already uses.
 */
@Composable
private fun DownloadRow(song: Song, isOffline: Boolean, onDownload: (() -> Unit)?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val active by Downloads.active.collectAsStateWithLifecycle()
    val saved by Downloads.saved.collectAsStateWithLifecycle()

    // The record is a claim about a folder the user manages themselves, so it
    // is checked against the disk rather than trusted — re-checked whenever the
    // record for this track changes, which is what makes the row settle onto
    // "Saved" the moment a download finishes.
    //
    // Seeded with the record rather than with null so that moment isn't a
    // flicker: a finished download clears the running state and writes the
    // record in the same breath, and starting pessimistic would show "Download"
    // again for as long as the check off the main thread takes.
    val recorded = saved[song.videoId]
    val file by produceState(recorded?.let(Uri::parse), song.videoId, recorded) {
        value = Downloads.savedUri(context, song.videoId)
    }

    // A failure is worth stating once. Leaving it set would have the row still
    // reporting last week's dead connection the next time the menu is opened.
    DisposableEffect(song.videoId) {
        onDispose { Downloads.dismissFailure(song.videoId) }
    }

    when (val state = active[song.videoId]) {
        is DownloadState.Queued -> MenuRow(
            label = stringResource(R.string.queued),
            icon = MenuIcons.Download,
            onClick = { Downloads.cancel(song.videoId) },
            value = stringResource(R.string.cancel),
        )

        is DownloadState.Running -> MenuRow(
            label = stringResource(R.string.download_notification_title),
            icon = MenuIcons.Download,
            onClick = { Downloads.cancel(song.videoId) },
            // Indeterminate until the first response names a length; a
            // stuck "0%" reads as broken where a bare label reads as starting.
            value = if (state.fraction > 0f) "${(state.fraction * 100).toInt()}%" else null,
        )

        is DownloadState.Failed -> MenuRow(
            label = state.reason,
            icon = MenuIcons.Failed,
            onClick = onDownload ?: {},
            value = stringResource(R.string.retry).takeIf { onDownload != null },
            // Not the artwork's colour: a failure has to stay legible as a
            // failure whatever the sleeve happens to be tinted.
            iconTint = MaterialTheme.colorScheme.error,
        )

        null -> if (file != null) {
            MenuRow(
                label = stringResource(R.string.saved_to_downloads),
                icon = MenuIcons.Downloaded,
                onClick = { scope.launch { Downloads.delete(context, song.videoId) } },
                value = stringResource(R.string.delete),
            )
        } else if (!isOffline && onDownload != null) {
            MenuRow(stringResource(R.string.download), MenuIcons.Download, onDownload)
        }
    }
}

/**
 * Sends a device file to the WebDAV server. Sits beside the download row
 * because it is the same idea in the other direction — and like that row it
 * reads its state where it is drawn rather than threading it through the
 * menu's signature.
 *
 * Shown only for readable local files. A track already on the server, or a
 * stream with no bytes on this device, has nothing to send up.
 */
@Composable
private fun WebDavUploadRow(
    song: Song,
    isOffline: Boolean,
    onUpload: (() -> Unit)?,
) {
    onUpload ?: return
    if (!isOffline || !WebDavUploads.isUploadable(song)) return
    val active by WebDavUploads.active.collectAsStateWithLifecycle()
    when (val state = active[song.videoId]) {
        is WebDavUploads.TrackState.Running -> MenuRow(
            label = stringResource(R.string.upload_to_webdav),
            icon = MenuIcons.Upload,
            // In flight already; there is no cancel, so the row only reports.
            onClick = {},
            value = "${(state.fraction * 100).toInt()}%",
        )
        is WebDavUploads.TrackState.Failed -> MenuRow(
            label = state.reason,
            icon = MenuIcons.Upload,
            onClick = onUpload,
            value = stringResource(R.string.try_again),
            iconTint = MaterialTheme.colorScheme.error,
        )
        else -> MenuRow(stringResource(R.string.upload_to_webdav), MenuIcons.Upload, onUpload)
    }
}

/** End of track or a duration, plus a way out once one is running. */
@Composable
private fun SleepTimerPicker(onBack: () -> Unit, onCustom: () -> Unit) {
    val chosen by SleepTimer.minutes.collectAsStateWithLifecycle()
    val afterTrack by SleepTimer.afterTrack.collectAsStateWithLifecycle()
    val countdown = sleepTimerCountdown()
    // A running timer no preset matches is a custom one: the row ticks and names it.
    val custom = chosen?.takeIf { it !in SleepTimer.PRESETS }

    Column(Modifier.fillMaxWidth()) {
        MenuPageHeader(
            title = stringResource(R.string.sleep_timer),
            subtitle = when {
                countdown != null -> stringResource(R.string.pause_countdown, countdown)
                afterTrack -> stringResource(R.string.pause_after_song)
                else -> stringResource(R.string.pause_after_a_while)
            },
            onBack = onBack,
        )
        MenuGroup {
            // Finishing the song is the one people reach for at the end of a
            // listen, so it leads rather than sitting under the durations.
            SleepOption(stringResource(R.string.after_this_song), selected = afterTrack) {
                SleepTimer.startAfterTrack()
                onBack()
            }
            SleepTimer.PRESETS.forEach { minutes ->
                SleepOption(
                    label = if (minutes == 60) {
                        stringResource(R.string.one_hour)
                    } else {
                        pluralStringResource(R.plurals.minute_count, minutes, minutes)
                    },
                    selected = minutes == chosen,
                ) {
                    SleepTimer.start(minutes)
                    onBack()
                }
            }
            SleepOption(
                label = custom?.let {
                    stringResource(R.string.sleep_timer_custom) + " · " + sleepDuration(it)
                } ?: stringResource(R.string.sleep_timer_custom),
                selected = custom != null,
            ) { onCustom() }
        }
        MenuGroup(Modifier.padding(top = 10.dp)) {
            val fadeOut by AppSettings.sleepTimerFadeOut.collectAsStateWithLifecycle()
            SleepOption(stringResource(R.string.sleep_timer_fade_out), selected = fadeOut) {
                AppSettings.setSleepTimerFadeOut(!fadeOut)
            }
            if (chosen != null || afterTrack) {
                MenuRow(
                    label = stringResource(R.string.turn_off_timer),
                    icon = MenuIcons.Close,
                    onClick = {
                        SleepTimer.cancel()
                        onBack()
                    },
                )
            }
        }
    }
}

/**
 * Any length up to twelve hours, set the way the player's lyrics offset is:
 * a large readout over the player's own thin slider, with − and + for a
 * single step either way. A page of this menu rather than an alert on top
 * of it, so it stays on the panel like the presets it sits with.
 */
@Composable
private fun CustomSleepTimerPage(
    initialMinutes: Int,
    onBack: () -> Unit,
    onStart: (Int) -> Unit,
) {
    var minutes by remember { mutableIntStateOf(initialMinutes) }
    val colors = menuColors().value

    Column(Modifier.fillMaxWidth()) {
        MenuPageHeader(
            title = stringResource(R.string.sleep_timer_custom),
            subtitle = stringResource(R.string.pause_after_a_while),
            onBack = onBack,
        )
        MenuGroup {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(GroupInner))
                    .background(colors.raised)
                    .padding(horizontal = 10.dp, vertical = 18.dp),
            ) {
                Text(
                    text = sleepDuration(minutes),
                    style = MaterialTheme.typography.displaySmallEmphasized,
                    color = colors.content,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StepButton(
                        label = "−",
                        contentDescription = stringResource(R.string.less),
                        color = colors.content,
                        enabled = minutes > SleepTimer.STEP_MINUTES,
                    ) { minutes -= SleepTimer.STEP_MINUTES }
                    ThinSlider(
                        value = SleepTimer.fractionOf(minutes),
                        onValueChange = { minutes = SleepTimer.minutesAt(it) },
                        idleHeight = 6.dp,
                        activeHeight = 10.dp,
                        activeColor = colors.progress,
                        inactiveColor = colors.progressTrack,
                        modifier = Modifier.weight(1f),
                    )
                    StepButton(
                        label = "+",
                        contentDescription = stringResource(R.string.more),
                        color = colors.content,
                        enabled = minutes < SleepTimer.MAX_MINUTES,
                    ) { minutes += SleepTimer.STEP_MINUTES }
                }
            }
            MenuRow(
                label = stringResource(R.string.start_sleep_timer),
                icon = MenuIcons.SleepTimer,
                onClick = { onStart(minutes) },
            )
        }
    }
}

@Composable
private fun StepButton(
    label: String,
    contentDescription: String,
    color: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { this.contentDescription = contentDescription },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge,
            color = color.copy(alpha = if (enabled) 1f else 0.3f),
        )
    }
}

/** "45 min", or "1h 25m" from an hour up. */
@Composable
private fun sleepDuration(minutes: Int): String = if (minutes >= 60) {
    stringResource(R.string.hours_minutes_short, minutes / 60, minutes % 60)
} else {
    stringResource(R.string.minutes_short, minutes)
}

/** A choice in the sleep timer's pages: the tick leads, in the glyph column. */
@Composable
private fun SleepOption(label: String, selected: Boolean, onClick: () -> Unit) {
    MenuRow(
        label = label,
        icon = if (selected) MenuIcons.Check else null,
        onClick = onClick,
        modifier = Modifier.semantics { this.selected = selected },
        minHeight = 52.dp,
    )
}

/** Live "m:ss" until the sleep timer fires, or null when none is running. */
@Composable
internal fun sleepTimerCountdown(): String? {
    val deadline by SleepTimer.deadline.collectAsStateWithLifecycle()
    val remaining by produceState<Long?>(initialValue = SleepTimer.remainingMs(), deadline) {
        while (deadline != null) {
            value = SleepTimer.remainingMs()
            delay(1_000)
        }
        value = null
    }
    return remaining?.let {
        val seconds = it / 1000
        "%d:%02d".format(Locale.ROOT, seconds / 60, seconds % 60)
    }
}

/**
 * One line of the playlist picker's sheet, the full width of it.
 *
 * [tint] is for rows whose icon carries state and is otherwise the ordinary
 * foreground. [accent] colours the trailing [value].
 */
@Composable
internal fun ActionRow(
    icon: ImageVector,
    label: String,
    value: String? = null,
    tint: Color? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val foreground = MaterialTheme.colorScheme.onBackground
    val alpha = if (enabled) 1f else 0.4f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = (tint ?: foreground).copy(alpha = alpha),
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(18.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = foreground.copy(alpha = alpha),
            modifier = Modifier.weight(1f),
        )
        if (value != null) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                color = accent.copy(alpha = alpha),
                maxLines = 1,
            )
        }
    }
}

/**
 * The track the playlist picker is adding, drawn at its head — the same track
 * the menu it was opened from was about.
 *
 * [title] is set when that track's artwork and artist preview an album instead.
 *
 * [subtitleColor] is for ground other than the flat theme background, where
 * the usual dim grey may not hold.
 */
@Composable
internal fun SheetTrackHeader(
    song: Song,
    modifier: Modifier = Modifier,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    title: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = song.artworkAt(ROW_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .trackArtSize(52.dp, song.isVideo)
                .clip(RoundedCornerShape(8.dp))
                .thumbnailBorder(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            if (title == null) {
                ExplicitSongTitle(
                    song = song,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            } else {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = subtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The heading over a sheet's second half — "Add to playlist". */
@Composable
internal fun SheetHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 4.dp),
    )
}
