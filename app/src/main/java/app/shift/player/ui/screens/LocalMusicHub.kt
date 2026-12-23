package app.shift.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RecentActors
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import app.shift.player.data.settings.AppSettings
import app.shift.player.ui.graphics.rememberCompactArtworkRequest
import app.shift.player.R
import app.shift.player.data.LocalGroup
import app.shift.player.data.LocalGroups
import app.shift.player.data.matchesSearch
import app.shift.player.data.LocalLibraryIndex
import app.shift.player.data.RecentEntry
import app.shift.player.data.RecentlyAdded
import app.shift.player.data.recentlyAdded
import app.shift.player.data.model.Song
import app.shift.player.data.model.artworkAt
import app.shift.player.data.model.playingRowMatcher
import app.shift.player.ui.expressive.Corners
import app.shift.player.ui.expressive.GroupOuter
import app.shift.player.ui.expressive.gridCorners
import app.shift.player.ui.expressive.pressShape
import app.shift.player.ui.components.LIST_CARD_GAP
import app.shift.player.ui.components.LIST_CARD_INNER
import app.shift.player.ui.components.LIST_CARD_OUTER
import app.shift.player.ui.components.PAGE_GUTTER
import app.shift.player.ui.components.libraryGrid
import app.shift.player.ui.components.listCard
import app.shift.player.ui.components.SongRow
import app.shift.player.ui.components.menuAnchor
import app.shift.player.ui.components.thumbnailBorder
import app.shift.player.data.settings.HubCategories
import androidx.compose.runtime.getValue
import app.shift.player.ui.theme.ArtworkPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

internal data class LocalHubSearchResult(
    val artists: List<LocalGroup> = emptyList(),
    val albums: List<LocalGroup> = emptyList(),
    val playlists: List<LocalGroup> = emptyList(),
    val folders: List<LocalGroup> = emptyList(),
    val songs: List<Song> = emptyList(),
)

internal fun computeLocalHubSearch(
    allSongs: List<Song>,
    playlists: List<LocalGroup> = emptyList(),
    query: String,
): LocalHubSearchResult {
    if (query.isBlank() || (allSongs.isEmpty() && playlists.isEmpty())) return LocalHubSearchResult()
    val term = app.shift.player.data.SearchTerm(query)
    val matchedSongs = allSongs.filter { it.matchesSearch(term) }
    val matchedAlbums = LocalGroups.albumsOf("local:all", allSongs, emptyList())
        .filter { term.matches(it.title) || term.matches(it.subtitle) }
        .take(8)
    val matchedArtists = LocalGroups.artistsOf("local:all", allSongs)
        .filter { term.matches(it.title) }
        .take(6)
    val matchedPlaylists = playlists
        .filter { term.matches(it.title) }
        .take(6)
    val matchedFolders = LocalGroups.foldersOf("local:all", allSongs)
        .filter { term.matches(it.title) || term.matches(it.subtitle) }
        .take(6)
    return LocalHubSearchResult(
        artists = matchedArtists,
        albums = matchedAlbums,
        playlists = matchedPlaylists,
        folders = matchedFolders,
        songs = matchedSongs,
    )
}

/**
 * What Library's grid shows, or nothing while it is not [active]. Grouped off
 * the main thread, as it sorts the whole library into albums to find the newest
 * of them, and one snapshot at a time: a scan hands over many, and only the
 * latest is worth the work. The cards on screen stay until the next are ready.
 */
@Composable
internal fun rememberHubRecentlyAdded(active: Boolean, songs: List<Song>): RecentlyAdded {
    val latest by rememberUpdatedState(if (active) songs else emptyList())
    var recent by remember { mutableStateOf(RecentlyAdded.EMPTY) }
    LaunchedEffect(Unit) {
        snapshotFlow { latest }.conflate().collect { pending ->
            recent = if (pending.isEmpty()) {
                RecentlyAdded.EMPTY
            } else {
                withContext(Dispatchers.Default) { recentlyAdded(pending) }
            }
        }
    }
    return recent
}

/**
 * Library's front page (`local:all`): its categories as one joined list, in two
 * columns where there is room, then what was added last as a grid of covers.
 * When [searching] is true and [query] is non-blank, renders live grouped
 * search results across local Artists, Albums, and Songs instead.
 */
internal fun LazyListScope.localMusicHubItems(
    folder: LocalFolder,
    allSongs: List<Song>,
    query: String,
    searching: Boolean,
    searchResult: LocalHubSearchResult,
    scanProgress: LocalLibraryIndex.ScanProgress,
    palette: ArtworkPalette,
    currentSong: Song?,
    isPlaying: Boolean,
    hiddenCategories: Set<String> = emptySet(),
    availableWidth: Dp = 360.dp,
    /** The grid under the categories; empty leaves it and its heading off the page. */
    recent: RecentlyAdded = RecentlyAdded.EMPTY,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
) {
    if (folder.isNotConfigured && !scanProgress.isActive && allSongs.isEmpty() && query.isBlank()) {
        item(key = "local-setup-optin") {
            LocalMusicSetupView(
                palette = palette,
                onSearchAll = folder.onSearchAllFolders,
                onSearchSpecific = folder.onSearchSpecificFolders,
            )
        }
        // Add-on songs may be saved long before the phone's own files are scanned.
        downloadsRowItem(folder)
        ciderRowItem(folder)
        return
    }

    if (scanProgress.phase != LocalLibraryIndex.ScanPhase.IDLE || scanProgress.revokedFolders.isNotEmpty()) {
        item(key = "local-scan-status") {
            LocalScanProgressBanner(
                progress = LocalLibraryIndex.progress.collectAsStateWithLifecycle().value,
                palette = palette,
                onRetry = folder.onRefreshIndex,
                onCancel = folder.onCancelScan,
                onManageFolders = folder.onManageFolders,
            )
        }
    }
    if (folder.onManageFolders != null) {
        item(key = "local-bg-status") {
            LocalBackgroundStatusLine(
                palette = palette,
                scanActive = scanProgress.isActive,
            )
        }
    }

    if (searching && query.isNotBlank()) {
        val matchedSongs = searchResult.songs
        val matchedAlbums = searchResult.albums
        val matchedArtists = searchResult.artists
        val matchedPlaylists = searchResult.playlists
        val matchedFolders = searchResult.folders

        if (matchedArtists.isEmpty() && matchedAlbums.isEmpty() && matchedPlaylists.isEmpty() &&
            matchedFolders.isEmpty() && matchedSongs.isEmpty()
        ) {
            item(key = "hub-search-empty") {
                app.shift.player.ui.components.MessageState(
                    stringResource(R.string.nothing_matches, query.trim()),
                )
            }
            return
        }

        if (matchedArtists.isNotEmpty()) {
            item(key = "hub-search-artists-hdr", contentType = "hub-header") {
                HubSectionHeader(stringResource(R.string.artists), palette)
            }
            itemsIndexed(matchedArtists, key = { _, it -> "hub-art:${it.browseId}" }, contentType = { _, _ -> "hub-group" }) { index, group ->
                LocalGroupSearchRow(
                    modifier = Modifier.listCard(index, matchedArtists.size, MaterialTheme.colorScheme.surfaceContainerHigh),
                    group = group,
                    palette = palette,
                    onClick = { folder.onOpenGroup(group) },
                    onMore = { folder.onGroupLongPress(group) },
                )
            }
        }
        if (matchedAlbums.isNotEmpty()) {
            item(key = "hub-search-albums-hdr", contentType = "hub-header") {
                HubSectionHeader(stringResource(R.string.albums), palette)
            }
            itemsIndexed(matchedAlbums, key = { _, it -> "hub-alb:${it.browseId}" }, contentType = { _, _ -> "hub-group" }) { index, group ->
                LocalGroupSearchRow(
                    modifier = Modifier.listCard(index, matchedAlbums.size, MaterialTheme.colorScheme.surfaceContainerHigh),
                    group = group,
                    palette = palette,
                    onClick = { folder.onOpenGroup(group) },
                    onMore = { folder.onGroupLongPress(group) },
                )
            }
        }
        if (matchedPlaylists.isNotEmpty()) {
            item(key = "hub-search-playlists-hdr", contentType = "hub-header") {
                HubSectionHeader(stringResource(R.string.playlists), palette)
            }
            itemsIndexed(matchedPlaylists, key = { _, it -> "hub-pl:${it.browseId}" }, contentType = { _, _ -> "hub-group" }) { index, group ->
                LocalGroupSearchRow(
                    modifier = Modifier.listCard(index, matchedPlaylists.size, MaterialTheme.colorScheme.surfaceContainerHigh),
                    group = group,
                    palette = palette,
                    onClick = { folder.onOpenGroup(group) },
                    onMore = { folder.onGroupLongPress(group) },
                )
            }
        }
        if (matchedFolders.isNotEmpty()) {
            item(key = "hub-search-folders-hdr", contentType = "hub-header") {
                HubSectionHeader(stringResource(R.string.folders), palette)
            }
            itemsIndexed(matchedFolders, key = { _, it -> "hub-fld:${it.browseId}" }, contentType = { _, _ -> "hub-group" }) { index, group ->
                LocalGroupSearchRow(
                    modifier = Modifier.listCard(index, matchedFolders.size, MaterialTheme.colorScheme.surfaceContainerHigh),
                    group = group,
                    palette = palette,
                    onClick = { folder.onOpenGroup(group) },
                    onMore = { folder.onGroupLongPress(group) },
                )
            }
        }
        if (matchedSongs.isNotEmpty()) {
            item(key = "hub-search-songs-hdr", contentType = "hub-header") {
                HubSectionHeader(stringResource(R.string.songs), palette)
            }
            val isCurrentRow = playingRowMatcher(matchedSongs, currentSong)
            items(
                count = matchedSongs.size,
                key = { "hub-song:${matchedSongs[it].videoId}:$it" },
                contentType = { "hub-song" },
            ) { index ->
                val song = matchedSongs[index]
                SongRow(
                    song = song,
                    modifier = Modifier.listCard(index, matchedSongs.size, MaterialTheme.colorScheme.surfaceContainerHigh),
                    isCurrent = isCurrentRow(song),
                    isPlaying = isCurrentRow(song) && isPlaying,
                    searchPlayingStyle = true,
                    activeTint = palette.accent,
                    titleColor = palette.onBackground,
                    subtitleColor = palette.onBackgroundVariant,
                    rowBackground = androidx.compose.ui.graphics.Color.Transparent,
                    downloadedTint = null,
                    showDuration = false,
                    onClick = { onSongClick(matchedSongs, index) },
                    onLongPress = { onSongLongPress(song) },
                    onMore = { onSongLongPress(song) },
                    onSwipeToQueue = { onSongSwipe(song) },
                )
            }
        }
        return
    }

    item(key = "hub-categories") {
        val categories = ALL_LOCAL_HUB_CATEGORIES.filter { it.tab.name !in hiddenCategories }
            .ifEmpty { ALL_LOCAL_HUB_CATEGORIES.filter { it.tab == LocalFolderTab.SONGS } }
        val rows = hubRows(categories, hasDownloads = folder.onOpenCategory != null)
        val columns = if (availableWidth >= TWO_COLUMNS_FROM) 2 else 1
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PAGE_GUTTER, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(LIST_CARD_GAP),
        ) {
            rows.chunked(columns).forEachIndexed { rowIndex, row ->
                // As tall as the taller of two, where one name takes a second line.
                Row(
                    modifier = Modifier.height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(LIST_CARD_GAP),
                ) {
                    row.forEachIndexed { column, category ->
                        val title = category?.tab?.label() ?: stringResource(R.string.downloads)
                        HubCategoryRow(
                            icon = category?.icon ?: Icons.Rounded.Download,
                            title = title,
                            corners = gridCorners(
                                index = rowIndex * columns + column,
                                count = rows.size,
                                columns = columns,
                                outer = LIST_CARD_OUTER,
                                inner = LIST_CARD_INNER,
                            ),
                            onClick = { folder.onOpenCategory?.invoke(category?.tab, title) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    ciderRowItem(folder)

    if (recent.entries.isEmpty()) return
    item(key = "hub-recent-hdr", contentType = "hub-header") {
        val title = LocalFolderTab.RECENTLY_ADDED.label()
        Box(Modifier.padding(top = 14.dp)) {
            SectionHeader(
                title = title,
                // The whole list, which the grid is only the newest of.
                onShowAll = folder.onOpenCategory?.let { open -> { open(LocalFolderTab.RECENTLY_ADDED, title) } },
            )
        }
    }
    val isRecentPlaying = playingRowMatcher(recent.tracks, currentSong)
    gridRows(
        items = recent.entries,
        columns = libraryGrid(availableWidth - PAGE_GUTTER * 2).columns,
        key = { it.key },
    ) { entry ->
        when (entry) {
            is RecentEntry.Release -> AlbumGridCard(
                group = entry.group,
                palette = palette,
                selected = false,
                selecting = false,
                onClick = folder.onOpenGroup,
                onLongPress = { folder.onGroupLongPress(entry.group) },
                onMore = { folder.onGroupLongPress(entry.group) },
            )
            is RecentEntry.Track -> {
                val current = isRecentPlaying(entry.song)
                SongGridCard(
                    song = entry.song,
                    selected = false,
                    selecting = false,
                    isCurrent = current,
                    isPlaying = current && isPlaying,
                    palette = palette,
                    // Plays on through the rest of the grid, as a row of the list would.
                    onClick = { onSongClick(recent.tracks, entry.queueIndex) },
                    onLongPress = { onSongLongPress(entry.song) },
                    onMore = { onSongLongPress(entry.song) },
                )
            }
        }
    }
}

/**
 * Library's rows: its categories, with Downloads (null) after the ones that
 * lead the list: playlists, artists, albums and songs.
 */
internal fun hubRows(categories: List<CustomizableHubCategory>, hasDownloads: Boolean): List<CustomizableHubCategory?> {
    if (!hasDownloads) return categories
    val leading = categories.takeWhile { it.tab in LEADING_TABS }
    return leading + null + categories.drop(leading.size)
}

private val LEADING_TABS = setOf(
    LocalFolderTab.PLAYLISTS,
    LocalFolderTab.ARTISTS,
    LocalFolderTab.ALBUMS,
    LocalFolderTab.SONGS,
)

/** Downloads on its own, where Library has no list to put it in. */
internal fun LazyListScope.downloadsRowItem(folder: LocalFolder?) {
    val onOpen = folder?.onOpenCategory ?: return
    item(key = "hub-downloads") {
        val title = stringResource(R.string.downloads)
        HubCategoryRow(
            icon = Icons.Rounded.Download,
            title = title,
            corners = Corners(LIST_CARD_OUTER),
            onClick = { onOpen(null, title) },
            modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 12.dp).fillMaxWidth(),
        )
    }
}

/** What Cider plays, apart from the categories, which are of what is on this device. Nothing while no Cider is paired. */
private fun LazyListScope.ciderRowItem(folder: LocalFolder) {
    if (folder.onOpenCategory == null) return
    item(key = "hub-cider") {
        val pc by AppSettings.ciderPc.collectAsStateWithLifecycle()
        if (pc != null) {
            HubCategoryRow(
                icon = Icons.Rounded.Computer,
                title = "Cider",
                corners = Corners(LIST_CARD_OUTER),
                onClick = folder.onOpenCider,
                modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 8.dp).fillMaxWidth(),
            )
        }
    }
}

/** From this width on the categories stand in two columns. */
private val TWO_COLUMNS_FROM = 600.dp

/** One category: its glyph, its name and the way in, as one piece of the list. */
@Composable
private fun HubCategoryRow(
    icon: ImageVector,
    title: String,
    corners: Corners,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .clip(pressShape(interaction, corners, pressed = GroupOuter))
            .background(scheme.surfaceContainerHigh)
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            )
            .heightIn(min = 54.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun HubSectionHeader(title: String, palette: ArtworkPalette) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = palette.onBackgroundVariant,
        modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 14.dp, bottom = 6.dp),
    )
}

@Composable
private fun LocalGroupSearchRow(
    group: LocalGroup,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isArtistGroup = LocalGroups.isArtist(group.browseId)
    val isDirGroup = LocalGroups.isDirectory(group.browseId)
    val isLikedOffline = app.shift.player.data.OfflinePlaylists.isLikedPage(group.browseId)
    val collage = remember(group.browseId, group.songs) {
        if (group.type == app.shift.player.data.model.BrowseType.PLAYLIST || isDirGroup) {
            LocalGroups.latestUniqueCovers(
                group.songs,
                newestFirst = false,
                byDateAdded = isDirGroup,
                limit = 4,
            )
        } else emptyList()
    }
    val coverArt = remember(group.browseId, group.thumbnailUrl, group.songs, collage) {
        collage.firstOrNull() ?: group.thumbnailUrl?.takeIf(String::isNotBlank) ?: LocalGroups.bestCover(group.songs)
    }
    val thumbShape = if (isArtistGroup) CircleShape else RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = PAGE_GUTTER, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(thumbShape)
                .background(palette.onBackground.copy(alpha = 0.08f))
                .thumbnailBorder(thumbShape),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isLikedOffline -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.linearGradient(listOf(Color(0xFFE91E63), Color(0xFF8E24AA)))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
                collage.size >= 4 -> ArtworkCollageSleeve(
                    covers = collage,
                    decodePx = 96,
                    modifier = Modifier.fillMaxSize(),
                )
                else -> {
                    Icon(
                        imageVector = when {
                            isArtistGroup -> Icons.Rounded.Person
                            isDirGroup -> Icons.Rounded.Folder
                            group.type == app.shift.player.data.model.BrowseType.ALBUM -> Icons.Rounded.Album
                            else -> Icons.Rounded.LibraryMusic
                        },
                        contentDescription = null,
                        tint = palette.onBackgroundVariant,
                        modifier = Modifier.size(22.dp),
                    )
                    if (coverArt != null) {
                        AsyncImage(
                            model = rememberCompactArtworkRequest(
                                coverArt.artworkAt(160),
                                160,
                                opaque = coverArt.startsWith("localcover:"),
                            ),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = group.title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(R.plurals.song_count_plural, group.songs.size, group.songs.size),
                style = MaterialTheme.typography.bodySmall,
                color = palette.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        androidx.compose.material3.IconButton(
            onClick = onMore,
            modifier = Modifier.menuAnchor(),
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.local_more_actions),
                tint = palette.onBackgroundVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

internal data class CustomizableHubCategory(
    val tab: LocalFolderTab,
    val icon: ImageVector,
)

/** Every category there is, in the order Library lists them. */
internal val ALL_LOCAL_HUB_CATEGORIES = listOf(
    CustomizableHubCategory(LocalFolderTab.PLAYLISTS, Icons.AutoMirrored.Rounded.QueueMusic),
    CustomizableHubCategory(LocalFolderTab.ARTISTS, Icons.Rounded.Person),
    CustomizableHubCategory(LocalFolderTab.ALBUMS, Icons.Rounded.Album),
    CustomizableHubCategory(LocalFolderTab.SONGS, Icons.Rounded.MusicNote),
    CustomizableHubCategory(LocalFolderTab.HI_RES, Icons.Rounded.GraphicEq),
    CustomizableHubCategory(LocalFolderTab.ALBUM_ARTISTS, Icons.Rounded.RecentActors),
    CustomizableHubCategory(LocalFolderTab.GENRES, Icons.Rounded.Category),
    CustomizableHubCategory(LocalFolderTab.YEARS, Icons.Rounded.CalendarToday),
    CustomizableHubCategory(LocalFolderTab.FOLDERS, Icons.Rounded.Folder),
    CustomizableHubCategory(LocalFolderTab.RECENTLY_ADDED, Icons.Rounded.NewReleases),
    CustomizableHubCategory(LocalFolderTab.RECENTLY_PLAYED, Icons.Rounded.History),
    CustomizableHubCategory(LocalFolderTab.MOST_PLAYED, Icons.Rounded.TrendingUp),
)

/**
 * Scrollable dialog for hiding/showing any of the 12 Local Music categories in both the
 * menu list and the classic horizontal Tabs layout (always keeps at least 1 visible).
 */
@Composable
fun LocalHubCustomizeDialog(
    hiddenCategories: Set<String>,
    onToggle: (tabName: String, visible: Boolean) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val visibleCount = ALL_LOCAL_HUB_CATEGORIES.count { it.tab.name !in hiddenCategories }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.local_customize_categories))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.local_customize_categories_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                ALL_LOCAL_HUB_CATEGORIES.forEach { entry ->
                    val visible = entry.tab.name !in hiddenCategories
                    val canDisable = !visible || visibleCount > 1
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = canDisable) {
                                onToggle(entry.tab.name, !visible)
                            }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = entry.icon,
                            contentDescription = null,
                            tint = if (visible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = entry.tab.label(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = visible,
                            enabled = canDisable,
                            onCheckedChange = { onToggle(entry.tab.name, it) },
                        )
                    }
                }
            }
        },
        dismissButton = {
            // Only once the list is no longer the one Library starts with.
            if (hiddenCategories != HubCategories.DEFAULT_HIDDEN) {
                TextButton(onClick = onReset) {
                    Text(stringResource(R.string.reset_order))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.done))
            }
        },
    )
}
