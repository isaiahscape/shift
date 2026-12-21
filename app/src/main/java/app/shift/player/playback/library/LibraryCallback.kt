package app.shift.player.playback.library

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import app.shift.player.playback.ControllerAccess
import app.shift.player.playback.LastPlayed
import app.shift.player.playback.TRANSPORT_ONLY_PLAYER_COMMANDS
import app.shift.player.playback.resolveControllerAccess
import app.shift.player.playback.safeCurrentIndex
import android.os.Bundle
import android.util.LruCache
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import app.shift.player.R
import app.shift.player.data.LocalMediaRepository
import app.shift.player.data.OfflinePlaylists
import app.shift.player.data.model.PlaybackSourceType
import app.shift.player.data.model.Song
import app.shift.player.data.model.isUnresolvedSpotify
import app.shift.player.download.Downloads
import app.shift.player.playback.ACTION_CLEAR_BOUNDED_CONTEXT
import app.shift.player.playback.ACTION_QUEUE_CLEAR_WITH_UNDO
import app.shift.player.playback.ACTION_QUEUE_DRAG
import app.shift.player.playback.ACTION_QUEUE_MOVE_TO_USER
import app.shift.player.playback.ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO
import app.shift.player.playback.ACTION_QUEUE_REMOVE_WITH_UNDO
import app.shift.player.playback.ACTION_QUEUE_REPLAY_HISTORY
import app.shift.player.playback.ACTION_QUEUE_UNDO
import app.shift.player.playback.ACTION_START_BOUNDED_CONTEXT
import app.shift.player.playback.ACTION_TOGGLE_FAVORITE
import app.shift.player.playback.ACTION_TOGGLE_SHUFFLE
import app.shift.player.playback.BoundedContextRequests
import app.shift.player.playback.BoundedQueuePlanner
import app.shift.player.playback.EXTRA_QUEUE_DRAG_ACTIVE
import app.shift.player.playback.PartySync
import app.shift.player.playback.QueueShuffle
import app.shift.player.playback.QueueSource
import app.shift.player.playback.cast.CastController
import app.shift.player.playback.cast.CastPlayback
import app.shift.player.playback.moveQueueEntryToUser
import app.shift.player.playback.queue.SessionQueue
import app.shift.player.playback.queue.clearBoundedContext
import app.shift.player.playback.queue.moveQueueEntryToUser
import app.shift.player.playback.queue.prepareBoundedContext
import app.shift.player.playback.queue.removeQueueEntriesWithUndo
import app.shift.player.playback.queue.removeQueueWithUndo
import app.shift.player.playback.queue.replayFromHistory
import app.shift.player.playback.queue.startBoundedContext
import app.shift.player.playback.queue.toggleShuffleFromSession
import app.shift.player.playback.queue.undoQueueEdit
import app.shift.player.playback.removeQueueEntriesWithUndo
import app.shift.player.playback.replayFromHistory
import app.shift.player.playback.toMediaItem
import app.shift.player.playback.toSong
import app.shift.player.playback.undoQueueEdit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import app.shift.player.playback.session.SessionCommands

/**
 * Handles browsing and content resolution for Android Auto and other MediaBrowser clients.
 */
internal class LibraryCallback(
    private val context: Context,
    private val scope: CoroutineScope,
    private val songCache: LruCache<String, Song>,
    private val catalog: AutoBrowseCatalog,
    private val queue: SessionQueue,
    private val host: Host,
) : MediaLibrarySession.Callback {
    /** What session commands ask of the player's owner, on the main thread. */
    interface Host {
        val mediaSession: MediaLibrarySession?
        val player: ExoPlayer?
        val partySync: PartySync?
        val castPlayback: CastPlayback

        fun canLike(item: MediaItem?): Boolean
        fun refreshCustomLayouts()
    }

    private val mediaSession: MediaLibrarySession?
        get() = host.mediaSession
    private val player: ExoPlayer?
        get() = host.player
    private val partySync: PartySync?
        get() = host.partySync
    private val castPlayback: CastPlayback
        get() = host.castPlayback

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        val access = resolveControllerAccess(
            packageName = controller.packageName,
            ownPackage = context.packageName,
            trusted = controller.isTrusted,
            mediaNotification = session.isMediaNotificationController(controller),
            automotive = session.isAutomotiveController(controller),
            autoCompanion = session.isAutoCompanionController(controller),
            notificationListener = runCatching {
                controller.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
            }.getOrDefault(false),
        )
        when (access) {
            ControllerAccess.REJECT -> return MediaSession.ConnectionResult.reject()
            ControllerAccess.TRANSPORT_ONLY -> {
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailablePlayerCommands(TRANSPORT_ONLY_PLAYER_COMMANDS)
                    .setAvailableSessionCommands(androidx.media3.session.SessionCommands.EMPTY)
                    .build()
            }
            ControllerAccess.FULL -> Unit
        }
        val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
            .buildUpon()
            .add(SessionCommands.favoriteCommand)
            .add(SessionCommands.boundedContextCommand)
            .add(SessionCommands.clearBoundedContextCommand)
            .add(SessionCommands.shuffleCommand)
            .add(SessionCommands.queueDragCommand)
            .add(SessionCommands.queueMoveToUserCommand)
            .add(SessionCommands.queueReplayHistoryCommand)
            .add(SessionCommands.queueRemoveUndoCommand)
            .add(SessionCommands.queueRemoveEntriesUndoCommand)
            .add(SessionCommands.queueClearUndoCommand)
            .add(SessionCommands.queueUndoCommand)
            .build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
            .setAvailableSessionCommands(sessionCommands)
            .build()
    }

    override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) {
        if (session.isAutoCompanionController(controller) || session.isAutomotiveController(controller)) {
            host.refreshCustomLayouts()
        }
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        when (customCommand.customAction) {
            ACTION_QUEUE_REMOVE_WITH_UNDO, ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO,
            ACTION_QUEUE_CLEAR_WITH_UNDO, ACTION_QUEUE_UNDO -> {
                val editArgs = Bundle(args)
                return scope.future {
                    queue.queueMoveMutex.withLock {
                        val success = when (customCommand.customAction) {
                            ACTION_QUEUE_UNDO -> queue.undoQueueEdit(editArgs)
                            ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO ->
                                queue.removeQueueEntriesWithUndo(editArgs)
                            else -> queue.removeQueueWithUndo(
                                editArgs,
                                customCommand.customAction == ACTION_QUEUE_CLEAR_WITH_UNDO,
                            )
                        }
                        SessionResult(if (success) SessionResult.RESULT_SUCCESS else SessionError.ERROR_INVALID_STATE)
                    }
                }
            }
            ACTION_QUEUE_MOVE_TO_USER -> {
                val moveArgs = Bundle(args)
                return scope.future {
                    queue.queueMoveMutex.withLock {
                        SessionResult(
                            if (queue.moveQueueEntryToUser(moveArgs)) SessionResult.RESULT_SUCCESS
                            else SessionError.ERROR_INVALID_STATE,
                        )
                    }
                }
            }
            ACTION_QUEUE_REPLAY_HISTORY -> {
                val replayArgs = Bundle(args)
                return scope.future {
                    queue.queueMoveMutex.withLock {
                        SessionResult(
                            if (queue.replayFromHistory(replayArgs)) SessionResult.RESULT_SUCCESS
                            else SessionError.ERROR_INVALID_STATE,
                        )
                    }
                }
            }
            ACTION_START_BOUNDED_CONTEXT -> queue.startBoundedContext(args)
            ACTION_CLEAR_BOUNDED_CONTEXT -> queue.clearBoundedContext()
            ACTION_TOGGLE_SHUFFLE -> queue.toggleShuffleFromSession()
            ACTION_QUEUE_DRAG -> {
                if (args.getBoolean(EXTRA_QUEUE_DRAG_ACTIVE, false)) {
                    partySync?.beginQueueDrag()
                } else {
                    partySync?.endQueueDrag()
                }
            }
            // A widget or watch drawn before the track changed can still
            // send this for one the player offers no Like on.
            ACTION_TOGGLE_FAVORITE -> session.player.currentMediaItem
                ?.takeIf(host::canLike)
                ?.let { OfflinePlaylists.toggleLike(it.toSong()) }
            else -> return Futures.immediateFuture(
                SessionResult(SessionError.ERROR_NOT_SUPPORTED),
            )
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val isRecent = params?.isRecent == true ||
            params?.extras?.getBoolean("android.service.media.extra.RECENT") == true ||
            params?.extras?.getBoolean("androidx.media.MediaBrowserCompat.EXTRA_RECENT") == true

        val rootId = if (isRecent) MEDIA_RECENTS_ID else MEDIA_ROOT_ID
        val rootExtras = catalog.buildContentStyleBundle(
            CONTENT_STYLE_GRID_ITEM_HINT_VALUE,
            CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
        )
        val rootItem = MediaItem.Builder()
            .setMediaId(rootId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(context.getString(R.string.app_name))
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setFolderType(MediaMetadata.FOLDER_TYPE_MIXED)
                    .setExtras(rootExtras)
                    .build(),
            )
            .build()
        val rootParams = LibraryParams.Builder()
            .setExtras(rootExtras)
            .build()
        return Futures.immediateFuture(LibraryResult.ofItem(rootItem, rootParams))
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
        val isGridFolder = parentId == MEDIA_ROOT_ID || parentId == MEDIA_PLAYLISTS_ID
        val returnParams = LibraryParams.Builder().setExtras(
            catalog.buildContentStyleBundle(
                if (isGridFolder) CONTENT_STYLE_GRID_ITEM_HINT_VALUE else CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
                CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
            ),
        ).build()
        val items: List<MediaItem> = when (parentId) {
            MEDIA_ROOT_ID -> listOf(
                catalog.createFolderItem(MEDIA_RECENTS_ID, context.getString(R.string.auto_recents), folderType = MediaMetadata.FOLDER_TYPE_PLAYLISTS),
                catalog.createFolderItem(MEDIA_PLAYLISTS_ID, context.getString(R.string.playlists), folderType = MediaMetadata.FOLDER_TYPE_PLAYLISTS, isGrid = true),
                catalog.createFolderItem(MEDIA_LIKED_ID, context.getString(R.string.auto_liked), folderType = MediaMetadata.FOLDER_TYPE_PLAYLISTS),
                catalog.createFolderItem(MEDIA_MORE_ID, context.getString(R.string.more), folderType = MediaMetadata.FOLDER_TYPE_MIXED),
            )
            MEDIA_MORE_ID -> listOf(
                catalog.createFolderItem(MEDIA_DOWNLOADS_ID, context.getString(R.string.downloads), folderType = MediaMetadata.FOLDER_TYPE_MIXED),
                catalog.createFolderItem(MEDIA_LOCAL_MUSIC_ID, context.getString(R.string.local_music), folderType = MediaMetadata.FOLDER_TYPE_MIXED),
            )
            MEDIA_RECENTS_ID -> {
                val songs = catalog.recentSongs()
                songs.forEach { songCache.put(it.videoId, it) }
                if (songs.isNotEmpty()) catalog.autoBrowseItems(songs, QueueSource(context.getString(R.string.auto_recents), PlaybackSourceType.BROWSE, parentId)) else listOf(
                    catalog.createInfoItem(
                        "msg:empty_recents",
                        context.getString(R.string.auto_empty_recents_title),
                        context.getString(R.string.auto_empty_recents_subtitle),
                    ),
                )
            }
            MEDIA_LIKED_ID -> {
                val songs = catalog.likedSongs()
                songs.forEach { songCache.put(it.videoId, it) }
                if (songs.isNotEmpty()) catalog.autoBrowseItems(
                    songs,
                    QueueSource(
                        context.getString(R.string.auto_liked),
                        PlaybackSourceType.BROWSE,
                        OfflinePlaylists.PREFIX + OfflinePlaylists.LIKED_ID,
                    ),
                ) else listOf(
                    catalog.createInfoItem(
                        "msg:empty_liked",
                        context.getString(R.string.auto_empty_liked_title),
                        context.getString(R.string.auto_empty_liked_subtitle),
                    ),
                )
            }
            MEDIA_DOWNLOADS_ID -> {
                val downloaded = Downloads.getDownloadedSongs(context)
                downloaded.forEach { songCache.put(it.videoId, it) }
                if (downloaded.isNotEmpty()) catalog.autoBrowseItems(downloaded, QueueSource(context.getString(R.string.downloads), PlaybackSourceType.BROWSE, parentId)) else listOf(
                    catalog.createInfoItem(
                        "msg:empty_downloads",
                        context.getString(R.string.auto_empty_offline_title),
                        context.getString(R.string.auto_empty_offline_subtitle),
                    ),
                )
            }
            MEDIA_PLAYLISTS_ID -> catalog.playlistItems().ifEmpty {
                listOf(
                    catalog.createInfoItem(
                        "msg:empty_playlists",
                        context.getString(R.string.auto_empty_playlists_title),
                    ),
                )
            }
            MEDIA_LOCAL_MUSIC_ID -> {
                val local = LocalMediaRepository.getLocalMusic(context)
                if (local.isNotEmpty()) {
                    catalog.paginate(local, page, pageSize).forEach { songCache.put(it.videoId, it) }
                    catalog.autoBrowseItems(local, QueueSource(context.getString(R.string.local_music), PlaybackSourceType.BROWSE, parentId))
                } else listOf(
                    catalog.createInfoItem(
                        "msg:empty_local",
                        context.getString(R.string.auto_empty_offline_title),
                        context.getString(R.string.auto_empty_offline_subtitle),
                    ),
                )
            }
            else -> {
                when {
                    parentId.startsWith("playlist:") -> {
                        val browseId = parentId.removePrefix("playlist:")
                        val songs = catalog.playlistSongs(browseId)
                        songs.forEach { songCache.put(it.videoId, it) }
                        val source = QueueSource(
                            OfflinePlaylists.get(browseId)?.title ?: context.getString(R.string.playlists),
                            PlaybackSourceType.BROWSE,
                            browseId,
                        )
                        catalog.autoBrowseItems(songs, source)
                    }
                    else -> {
                        val cachedSong = songCache[parentId]
                        if (cachedSong != null) {
                            listOf(cachedSong.toMediaItem())
                        } else {
                            emptyList()
                        }
                    }
                }
            }
        }
        val pageItems = catalog.paginate(items, page, pageSize)
        catalog.rememberBrowsePage(pageItems)
        LibraryResult.ofItemList(ImmutableList.copyOf(pageItems), returnParams)
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = scope.future(Dispatchers.IO) {
        if (mediaId.startsWith("auto-browse:")) {
            val selection = runCatching { autoBrowseSelection(mediaId) }.getOrNull()
            if (selection != null) {
                val (context, index) = selection
                return@future LibraryResult.ofItem(
                    context.songs[index].toMediaItem().buildUpon().setMediaId(mediaId).build(), null,
                )
            }
        }
        val item = when (mediaId) {
            MEDIA_ROOT_ID -> MediaItem.Builder()
                .setMediaId(MEDIA_ROOT_ID)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(context.getString(R.string.app_name))
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setFolderType(MediaMetadata.FOLDER_TYPE_MIXED)
                        .build(),
                ).build()
            MEDIA_RECENTS_ID -> catalog.createFolderItem(MEDIA_RECENTS_ID, context.getString(R.string.auto_recents), folderType = MediaMetadata.FOLDER_TYPE_PLAYLISTS)
            MEDIA_PLAYLISTS_ID -> catalog.createFolderItem(MEDIA_PLAYLISTS_ID, context.getString(R.string.playlists), folderType = MediaMetadata.FOLDER_TYPE_PLAYLISTS, isGrid = true)
            MEDIA_MORE_ID -> catalog.createFolderItem(MEDIA_MORE_ID, context.getString(R.string.more), folderType = MediaMetadata.FOLDER_TYPE_MIXED)
            MEDIA_LIKED_ID -> catalog.createFolderItem(MEDIA_LIKED_ID, context.getString(R.string.auto_liked), folderType = MediaMetadata.FOLDER_TYPE_PLAYLISTS)
            MEDIA_DOWNLOADS_ID -> catalog.createFolderItem(MEDIA_DOWNLOADS_ID, context.getString(R.string.downloads))
            MEDIA_LOCAL_MUSIC_ID -> catalog.createFolderItem(MEDIA_LOCAL_MUSIC_ID, context.getString(R.string.local_music))
            else -> {
                if (mediaId.startsWith("msg:")) {
                    catalog.createInfoItem(
                        mediaId,
                        context.getString(R.string.auto_unavailable_title),
                        context.getString(R.string.auto_unavailable_subtitle),
                    )
                } else {
                    val cached = catalog.findBrowseSong(mediaId)
                    if (cached != null) {
                        cached.toMediaItem()
                    } else if (mediaId.startsWith("playlist:")) {
                        catalog.createGridPlaylistItem(
                            mediaId = mediaId,
                            title = OfflinePlaylists.get(mediaId.removePrefix("playlist:"))?.title
                                ?: context.getString(R.string.playlists),
                        )
                    } else {
                        catalog.createInfoItem(
                            "msg:unavailable|$mediaId",
                            context.getString(R.string.auto_unavailable_title),
                            context.getString(R.string.auto_unavailable_subtitle),
                        )
                    }
                }
            }
        }
        LibraryResult.ofItem(item, null)
    }

    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future(Dispatchers.IO) {
        // 1. If player currently holds items in its queue, resume from it
        val activePlayer = player
        if (activePlayer != null && activePlayer.mediaItemCount > 0) {
            // A head unit gets the same bounded window used for queue
            // restoration, not a multi-megabyte Binder payload of thousands
            // of fully-described MediaItems.
            val count = activePlayer.mediaItemCount
            val currentIndex = safeCurrentIndex(activePlayer.currentMediaItemIndex, count)
            val window = LastPlayed.window(count, currentIndex)
            val currentItems = window.map { activePlayer.getMediaItemAt(it) }
            val startIndex = currentIndex - window.first
            val startPositionMs = activePlayer.currentPosition.coerceAtLeast(0L)
            return@future MediaSession.MediaItemsWithStartPosition(
                ImmutableList.copyOf(currentItems),
                startIndex,
                startPositionMs,
            )
        }

        // 2. Fallback to local downloaded songs (offline-ready). Capped, as is
        // the device library below: this answers a headset's play button
        // with nothing queued, which has no use for the whole collection.
        val downloaded = Downloads.getDownloadedSongs(context)
        if (downloaded.isNotEmpty()) {
            val items = downloaded.take(BoundedQueuePlanner.MAX_PHYSICAL_CONTEXT).map { it.toMediaItem() }
            return@future MediaSession.MediaItemsWithStartPosition(
                ImmutableList.copyOf(items),
                0,
                0L,
            )
        }

        // 3. Fallback to device local music
        val localSongs = LocalMediaRepository.getLocalMusic(context)
        if (localSongs.isNotEmpty()) {
            val items = localSongs.take(BoundedQueuePlanner.MAX_PHYSICAL_CONTEXT).map { it.toMediaItem() }
            return@future MediaSession.MediaItemsWithStartPosition(
                ImmutableList.copyOf(items),
                0,
                0L,
            )
        }

        // Return empty instead of throwing an unhandled exception to prevent crash
        MediaSession.MediaItemsWithStartPosition(
            ImmutableList.of(),
            0,
            0L,
        )
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = scope.future(Dispatchers.IO) {
        val songs = catalog.searchAll(query)
        catalog.storeSearchResults(query, songs)
        session.notifySearchResultChanged(browser, query, songs.size, params)
        LibraryResult.ofVoid(params)
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
        val songs = catalog.searchResults[query]
            ?: catalog.searchAll(query).also { catalog.storeSearchResults(query, it) }
        songs.forEach { songCache.put(it.videoId, it) }
        val items = songs.map { it.toMediaItem() }
        val pageItems = catalog.paginate(items, page, pageSize)
        catalog.rememberBrowsePage(pageItems)
        LibraryResult.ofItemList(ImmutableList.copyOf(pageItems), params)
    }

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future(Dispatchers.IO) {
        val selected = (if (startIndex in mediaItems.indices) mediaItems[startIndex] else null)
            ?: mediaItems.singleOrNull()
            ?: mediaItems.firstOrNull { it.mediaId.startsWith("auto-browse:") }
        if (selected?.mediaId?.startsWith("auto-browse:") == true) {
            val (context, index) = try {
                autoBrowseSelection(selected.mediaId)
            } catch (expired: AutoBrowseCatalog.ExpiredBrowseContextException) {
                // Report the stale row to the requesting controller. Failing the
                // future rejects the request before it can replace the active queue.
                withContext(Dispatchers.Main) {
                    mediaSession.sendError(
                        controller,
                        SessionError(SessionError.ERROR_BAD_VALUE, "Reopen the folder and select the track again"),
                    )
                }
                throw expired
            }
            val bounded = withContext(Dispatchers.Main) {
                if (CastController.state.value.casting || castPlayback.active) return@withContext null
                val token = BoundedContextRequests.put(
                    BoundedContextRequests.Request(
                        songs = context.songs,
                        startIndex = index,
                        source = context.source,
                        continuationToken = null,
                        shuffle = QueueShuffle.enabled.value,
                    ),
                )
                val request = checkNotNull(BoundedContextRequests.take(token))
                val result = queue.prepareBoundedContext(request)
                if (result == null) {
                    BoundedContextRequests.discard(token)
                    error("Player unavailable or browse context contains no playable tracks")
                }
                MediaSession.MediaItemsWithStartPosition(
                    result.mediaItems, result.startIndex, startPositionMs.coerceAtLeast(0L),
                )
            }
            if (bounded != null) return@future bounded
            // Cast uses an explicit queue. Resolve browser-only ids to real tracks.
            val songs = context.songs
            require(!songs[index].isUnresolvedSpotify) { "Selected track is unavailable" }
            val castIndex = (0 until index).count { !songs[it].isUnresolvedSpotify }
            val items = songs.filterNot { it.isUnresolvedSpotify }.map { it.toMediaItem() }
            return@future MediaSession.MediaItemsWithStartPosition(
                ImmutableList.copyOf(items), castIndex, startPositionMs.coerceAtLeast(0L),
            )
        }
        val resolved = resolveMediaItems(mediaItems)
        val validIndex = startIndex.coerceIn(0, (resolved.size - 1).coerceAtLeast(0))
        MediaSession.MediaItemsWithStartPosition(
            ImmutableList.copyOf(resolved),
            validIndex,
            startPositionMs.coerceAtLeast(0L),
        )
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
    ): ListenableFuture<List<MediaItem>> = scope.future(Dispatchers.IO) {
        resolveMediaItems(mediaItems)
    }

    private fun autoBrowseSelection(mediaId: String): Pair<AutoBrowseCatalog.AutoBrowseContext, Int> {
        val parts = mediaId.split(':')
        require(parts.size == 3 && parts[0] == "auto-browse") { "Invalid browse id" }
        val context = synchronized(catalog.autoBrowseContexts) { catalog.autoBrowseContexts[parts[1]] }
        if (context == null) throw AutoBrowseCatalog.ExpiredBrowseContextException()
        val index = parts[2].toIntOrNull()
        require(index != null && index in context.songs.indices) { "Invalid browse index" }
        return context to index
    }

    private suspend fun resolveMediaItems(mediaItems: List<MediaItem>): List<MediaItem> {
        val resolved = mutableListOf<MediaItem>()
        for (item in mediaItems) {
            val id = item.mediaId
            val searchQuery = item.requestMetadata.searchQuery
            val remembered = songCache[id]
            when {
                // Adding one browsed track to an existing queue must resolve
                // the browser-only id too, without replacing that queue.
                id.startsWith("auto-browse:") -> {
                    val selection = runCatching { autoBrowseSelection(id) }.getOrNull()
                    if (selection != null) {
                        val (context, index) = selection
                        resolved.add(context.songs[index].toMediaItem())
                    }
                }
                !searchQuery.isNullOrBlank() -> {
                    val cached = catalog.searchResults[searchQuery]
                    val songs = cached?.takeIf { it.isNotEmpty() } ?: catalog.searchAll(searchQuery)
                    songs.forEach { songCache.put(it.videoId, it) }
                    if (songs.isNotEmpty()) {
                        resolved.addAll(songs.map { it.toMediaItem() })
                    }
                }
                id.startsWith("playlist:") -> {
                    val songs = catalog.playlistSongs(id.removePrefix("playlist:"))
                    songs.forEach { songCache.put(it.videoId, it) }
                    resolved.addAll(songs.map { it.toMediaItem() })
                }
                id == MEDIA_ROOT_ID || id == MEDIA_RECENTS_ID -> {
                    resolved.addAll(catalog.recentSongs().map { it.toMediaItem() })
                }
                id == MEDIA_LIKED_ID -> {
                    resolved.addAll(catalog.likedSongs().map { it.toMediaItem() })
                }
                id == MEDIA_DOWNLOADS_ID -> {
                    val downloaded = Downloads.getDownloadedSongs(context)
                    downloaded.forEach { songCache.put(it.videoId, it) }
                    resolved.addAll(downloaded.map { it.toMediaItem() })
                }
                id == MEDIA_PLAYLISTS_ID -> {
                    val first = OfflinePlaylists.playlists.value.firstOrNull { !it.isLiked }
                    val songs = first?.let { catalog.playlistSongs(it.browseId) }.orEmpty()
                    songs.forEach { songCache.put(it.videoId, it) }
                    resolved.addAll(songs.map { it.toMediaItem() })
                }
                id == MEDIA_LOCAL_MUSIC_ID -> {
                    val local = LocalMediaRepository.getLocalMusic(context)
                    local.forEach { songCache.put(it.videoId, it) }
                    resolved.addAll(local.map { it.toMediaItem() })
                }
                remembered != null -> {
                    resolved.add(remembered.toMediaItem())
                }
                item.localConfiguration != null -> {
                    resolved.add(item)
                }
                item.requestMetadata.mediaUri != null -> {
                    val uri = item.requestMetadata.mediaUri!!
                    val videoId = uri.getQueryParameter("v") ?: uri.lastPathSegment.orEmpty()
                    if (videoId.isNotEmpty() && !videoId.startsWith("http")) {
                        val cached = songCache[videoId]
                        if (cached != null) {
                            resolved.add(cached.toMediaItem())
                        } else {
                            resolved.add(Song(videoId = videoId, title = item.mediaMetadata.title?.toString() ?: "Track", artist = item.mediaMetadata.artist?.toString() ?: "Artist", thumbnailUrl = null).toMediaItem())
                        }
                    } else {
                        resolved.add(item.buildUpon().setUri(uri).build())
                    }
                }
                else -> {
                    val song = if (item.mediaMetadata.title.isNullOrBlank()) catalog.findBrowseSong(id) else null
                    resolved.add((song ?: item.toSong()).toMediaItem())
                }
            }
        }
        return if (resolved.isEmpty()) mediaItems else resolved
    }
}
