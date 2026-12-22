package app.shift.player.ui.components

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.LocalGroups
import app.shift.player.data.model.BrowseType
import app.shift.player.data.model.DetailPage
import app.shift.player.data.model.UiState
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.LibrarySort
import app.shift.player.data.settings.LibraryViewType
import app.shift.player.data.settings.LocalMusicLayout
import app.shift.player.data.settings.LocalMusicScanMode
import app.shift.player.data.settings.LocalMusicSort
import app.shift.player.data.settings.SongSort
import app.shift.player.ui.MainViewModel
import app.shift.player.ui.expressive.ExpressiveMenuPopover
import app.shift.player.ui.expressive.GroupInner
import app.shift.player.ui.expressive.MenuGroup
import app.shift.player.ui.expressive.MenuRow
import app.shift.player.ui.expressive.menuColors
import app.shift.player.ui.expressive.pressShape
import app.shift.player.ui.expressive.rememberCoverColors
import app.shift.player.ui.icons.ShiftIcons
import app.shift.player.ui.screens.LocalFolderState
import app.shift.player.ui.screens.LocalFolderTab
import app.shift.player.ui.screens.LocalMusicDialogRequests
import app.shift.player.ui.screens.downloadsItem

// The menus behind the sort button in the top bar. Each grows out of that
// button and goes back into it, like the one behind a song's ⋮.

/** One of these menus, up while [item] is there. Its groups stand a little apart. */
@Composable
private fun <T : Any> SortMenu(
    item: T?,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.(T) -> Unit,
) {
    val open = item != null
    val anchor = remember(open) { if (open) MenuAnchor.consume() else null }
    ExpressiveMenuPopover(
        item = item,
        anchor = anchor,
        onDismiss = onDismiss,
        colors = { rememberCoverColors(artworkUrl = null) },
    ) { shown ->
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { content(shown) }
    }
}

/** [value] while the menu is [open], and what it last was while it goes away. */
@Composable
private fun <T> asLastOpen(open: Boolean, value: T): T {
    val held = remember { mutableStateOf(value) }
    if (!open) return held.value
    SideEffect { held.value = value }
    return value
}

/** The grid behind a Home shelf's "Show all": by name, or as it comes. */
@Composable
internal fun LibrarySortMenu(
    open: Boolean,
    onDismiss: () -> Unit,
) {
    val selected by AppSettings.librarySort.collectAsStateWithLifecycle()
    SortMenu(item = Unit.takeIf { open }, onDismiss = onDismiss) {
        MenuGroup {
            PickRow(stringResource(R.string.sort_default), selected == LibrarySort.DEFAULT) {
                AppSettings.setLibrarySort(LibrarySort.DEFAULT)
                onDismiss()
            }
            SortRow(
                label = stringResource(R.string.sort_title),
                active = selected != LibrarySort.DEFAULT,
                ascending = selected != LibrarySort.TITLE_DESC,
                onClick = {
                    AppSettings.setLibrarySort(
                        if (selected == LibrarySort.TITLE_ASC) LibrarySort.TITLE_DESC else LibrarySort.TITLE_ASC,
                    )
                },
            )
        }
    }
}

/** The track order of an album, playlist or artist: [page] while the menu is wanted. */
@Composable
internal fun SongSortMenu(
    page: DetailPage?,
    selected: SongSort,
    onSelect: (browseId: String, SongSort, dismiss: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    SortMenu(item = page, onDismiss = onDismiss) { shown ->
        val id = shown.browseId
        val specs = remember(id, shown.type, selected) { songSortRows(shown, selected) }
        // Offered whenever the page's tracks carry track tags, on an artist's page too.
        val offerTrackNumber = remember(shown.songs) {
            (shown.songs as? UiState.Success)?.data.orEmpty().any { it.trackNumber != null }
        }
        MenuGroup {
            PickRow(stringResource(R.string.sort_default), selected == SongSort.DEFAULT) {
                onSelect(id, SongSort.DEFAULT, true)
            }
            if (offerTrackNumber) {
                PickRow(stringResource(R.string.sort_track_number), selected == SongSort.TRACK_NUMBER) {
                    onSelect(id, SongSort.TRACK_NUMBER, true)
                }
            }
            specs.forEach { row ->
                val active = selected == row.asc || selected == row.desc
                val ascending = if (active) selected == row.asc else row.defaultOption == row.asc
                SortRow(
                    label = stringResource(row.labelRes),
                    active = active,
                    ascending = ascending,
                    onClick = {
                        onSelect(id, if (!active) row.defaultOption else if (ascending) row.desc else row.asc, false)
                    },
                )
            }
        }
    }
}

private fun songSortRows(page: DetailPage, selected: SongSort): List<CompactSongSortSpec> {
    val isLocalRelease = page.browseId.startsWith("local:")
    val isAlbum = page.type == BrowseType.ALBUM
    val baseSpecs = when {
        isLocalRelease && isAlbum -> LOCAL_ALBUM_SORT_SPECS
        isLocalRelease -> LOCAL_PLAYLIST_SORT_SPECS
        isAlbum -> ONLINE_ALBUM_SORT_SPECS
        else -> ONLINE_PLAYLIST_SORT_SPECS
    }
    // Preserve visibility of any previously saved sort option that is outside this page's default set.
    val extraSpec = ALL_SONG_SORT_SPECS.firstOrNull { spec ->
        (selected == spec.asc || selected == spec.desc) && spec !in baseSpecs
    }
    return if (extraSpec != null) baseSpecs + extraSpec else baseSpecs
}

/**
 * How the device folders are sorted and laid out. Downloads has a setting of its
 * own and every other folder shares one, until a page is given its own in [states].
 */
internal class FolderViews {
    val states = mutableMapOf<String, LocalFolderState>()

    @Composable
    fun sortOf(id: String): LocalMusicSort =
        (if (id == DOWNLOADS) AppSettings.downloadedMusicSort else AppSettings.localMusicSort)
            .collectAsStateWithLifecycle().value

    @Composable
    fun viewTypeOf(id: String): LibraryViewType {
        val shared = (if (id == DOWNLOADS) AppSettings.downloadedMusicViewType else AppSettings.localMusicViewType)
            .collectAsStateWithLifecycle().value
        val state = states[id] ?: return shared
        return state.viewTypes[state.tab] ?: shared
    }

    private companion object {
        const val DOWNLOADS = "local:downloads"
    }
}

/**
 * A device folder's menu: how its tabs are laid out, its sort orders, and what
 * can be done with it. [folder] while the menu is wanted.
 */
@Composable
internal fun FolderMenu(
    folder: String?,
    views: FolderViews,
    viewModel: MainViewModel,
    onOpenFolderPicker: () -> Unit,
    onOpenClearConfirm: () -> Unit,
    onCreatePlaylist: () -> Unit,
    onImportPlaylist: () -> Unit,
    onSortApplied: () -> Unit,
    onDismiss: () -> Unit,
) {
    SortMenu(item = folder, onDismiss = onDismiss) { id ->
        val context = LocalContext.current
        val layoutNow by AppSettings.localMusicLayout.collectAsStateWithLifecycle()
        val scanMode by AppSettings.localMusicScanMode.collectAsStateWithLifecycle()
        val state = views.states[id]
        // The choices that close the menu would otherwise change its rows on the way out.
        val layout = asLastOpen(folder != null, layoutNow)
        val viewType = asLastOpen(folder != null, views.viewTypeOf(id))
        val hiResOnly = asLastOpen(folder != null, state?.hiResOnly == true)
        val downloads = id == "local:downloads"
        val root = id == "local:all"
        val hub = root && layout == LocalMusicLayout.HUB
        val category = LocalFolderTab.fromCategoryBrowseId(id)
        val tab = category ?: state?.tab ?: LocalFolderTab.SONGS
        val configured = root && scanMode != LocalMusicScanMode.NOT_CONFIGURED
        val playlists = category == LocalFolderTab.PLAYLISTS || (root && !hub && tab == LocalFolderTab.PLAYLISTS)
        val closing: (() -> Unit) -> () -> Unit = { action -> { onDismiss(); action() } }

        val canFilterHiRes = !hub && state != null && tab != LocalFolderTab.HI_RES && tab != LocalFolderTab.PLAYLISTS &&
            (root || category != null || LocalGroups.folderOf(id) == "local:all")
        if (root || !hub) {
            MenuGroup {
                if (root) {
                    MenuRow(
                        label = stringResource(if (hub) R.string.local_switch_to_tabs else R.string.local_switch_to_hub),
                        icon = if (hub) ShiftIcons.GridView else ShiftIcons.ListView,
                        onClick = closing { AppSettings.setLocalMusicLayout(if (hub) LocalMusicLayout.TABS else LocalMusicLayout.HUB) },
                        minHeight = ROW_HEIGHT,
                    )
                }
                // A row of Library's list, which its tabs have no place for.
                if (root && !hub) {
                    val item = downloadsItem(context)
                    MenuRow(
                        label = item.title,
                        icon = Icons.Rounded.Download,
                        onClick = closing { item.browseId?.let { viewModel.openDetail(it, item.title, item.subtitle) } },
                        minHeight = ROW_HEIGHT,
                    )
                }
                if (!hub) {
                    val grid = viewType == LibraryViewType.GRID
                    val next = if (grid) LibraryViewType.LIST else LibraryViewType.GRID
                    MenuRow(
                        label = stringResource(if (grid) R.string.switch_to_list_view else R.string.switch_to_grid_view),
                        icon = if (grid) ShiftIcons.ListView else ShiftIcons.GridView,
                        onClick = closing {
                            if (state != null) {
                                state.viewTypes = state.viewTypes + (tab to next)
                                context.folderPrefs().edit().putString("view:$id:${tab.name}", next.name).apply()
                            } else if (downloads) {
                                AppSettings.setDownloadedMusicViewType(next)
                            } else {
                                AppSettings.setLocalMusicViewType(next)
                            }
                        },
                        minHeight = ROW_HEIGHT,
                    )
                }
                if (canFilterHiRes && state != null) {
                    PickRow(
                        label = stringResource(R.string.local_filter_hi_res_only),
                        active = hiResOnly,
                        onClick = closing {
                            state.hiResOnly = !state.hiResOnly
                            context.folderPrefs().edit().putBoolean("hires:$id", state.hiResOnly).apply()
                        },
                    )
                }
            }
        }

        val sorts = if (hub) emptyList() else compactLocalSortRows(tab.sortOptions)
        if (sorts.isNotEmpty()) {
            val folderSort = views.sortOf(id)
            val sort = state?.sortFor(tab, folderSort) ?: folderSort
            MenuGroup {
                sorts.forEach { row ->
                    val active = sort == row.asc || sort == row.desc
                    val ascending = if (active) sort == row.asc else row.defaultOption == row.asc
                    SortRow(
                        label = stringResource(row.labelRes),
                        active = active,
                        ascending = ascending,
                        onClick = {
                            val option = if (!active) row.defaultOption else if (ascending) row.desc else row.asc
                            if (state != null) {
                                state.groupSorts = state.groupSorts + (tab to option)
                                state.savedScrollByTab = state.savedScrollByTab - tab
                                context.folderPrefs().edit().putString("sort:$id:${tab.name}", option.name).apply()
                            } else if (downloads) {
                                AppSettings.setDownloadedMusicSort(option)
                            } else {
                                AppSettings.setLocalMusicSort(option)
                            }
                            onSortApplied()
                        },
                    )
                }
            }
        }

        if (root || playlists || category == LocalFolderTab.FOLDERS) {
            MenuGroup {
                if (root) {
                    ActionRow(R.string.local_customize_categories, Icons.Rounded.Tune, closing {
                        LocalMusicDialogRequests.customizeHubCategories.value = true
                    })
                }
                if (playlists) {
                    ActionRow(R.string.new_playlist, Icons.Rounded.Add, closing(onCreatePlaylist))
                    ActionRow(R.string.import_playlist, Icons.Rounded.FileOpen, closing(onImportPlaylist))
                }
                if (configured) {
                    ActionRow(R.string.local_refresh_index, Icons.Rounded.Refresh, closing(viewModel::refreshLocalLibrary))
                    ActionRow(R.string.local_full_rescan, Icons.Rounded.Sync, closing(viewModel::forceFullLocalRescan))
                }
                if (root || category == LocalFolderTab.FOLDERS) {
                    ActionRow(R.string.local_manage_folders, Icons.Rounded.Folder, closing(onOpenFolderPicker))
                }
                if (configured) {
                    ActionRow(R.string.local_clear_library, Icons.Rounded.DeleteSweep, closing(onOpenClearConfirm))
                }
            }
        }
    }
}

private fun Context.folderPrefs() = getSharedPreferences("local_music_view", Context.MODE_PRIVATE)

/** A little under the song menu's rows: there are more of them here. */
private val ROW_HEIGHT = 52.dp

@Composable
private fun ActionRow(label: Int, icon: ImageVector, onClick: () -> Unit) =
    MenuRow(label = stringResource(label), icon = icon, onClick = onClick, minHeight = ROW_HEIGHT)

/** One choice, ticked while it is the one. */
@Composable
private fun PickRow(label: String, active: Boolean, onClick: () -> Unit) =
    ChoiceRow(label, active, Icons.Rounded.Check, turn = 0f, onClick)

/** One thing to sort by. A second tap turns it round, and its arrow with it. */
@Composable
private fun SortRow(label: String, active: Boolean, ascending: Boolean, onClick: () -> Unit) {
    val turn by animateFloatAsState(
        targetValue = if (ascending) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "sortArrow",
    )
    ChoiceRow(label, active, Icons.Rounded.ArrowDownward, turn, onClick)
}

/** The row lights up and its [mark] grows in as it becomes the one in use. */
@Composable
private fun ChoiceRow(label: String, active: Boolean, mark: ImageVector, turn: Float, onClick: () -> Unit) {
    val colors = menuColors().value
    val interaction = remember { MutableInteractionSource() }
    val fill by animateColorAsState(
        targetValue = if (active) colors.pill else colors.raised,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "sortRow",
    )
    val shown by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "sortMark",
    )
    val content = if (active) colors.onPill else colors.content
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(pressShape(interaction, resting = GroupInner, pressed = 24.dp))
            .drawBehind { drawRect(fill) }
            .semantics { selected = active }
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            )
            .heightIn(min = ROW_HEIGHT)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = content,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(16.dp))
        Icon(
            imageVector = mark,
            contentDescription = null,
            tint = content,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    alpha = shown.coerceIn(0f, 1f)
                    scaleX = shown
                    scaleY = shown
                    rotationZ = turn
                },
        )
    }
}

private data class CompactLocalSortSpec(
    val labelRes: Int,
    val asc: LocalMusicSort,
    val desc: LocalMusicSort,
    val defaultOption: LocalMusicSort,
)

private data class CompactSongSortSpec(
    val labelRes: Int,
    val asc: SongSort,
    val desc: SongSort,
    val defaultOption: SongSort,
)

private val SONG_SORT_TITLE = CompactSongSortSpec(R.string.sort_title, SongSort.TITLE_ASC, SongSort.TITLE_DESC, SongSort.TITLE_ASC)
private val SONG_SORT_ARTIST = CompactSongSortSpec(R.string.sort_artist, SongSort.ARTIST_ASC, SongSort.ARTIST_DESC, SongSort.ARTIST_ASC)
private val SONG_SORT_ALBUM = CompactSongSortSpec(R.string.sort_album, SongSort.ALBUM_ASC, SongSort.ALBUM_DESC, SongSort.ALBUM_ASC)
private val SONG_SORT_GENRE = CompactSongSortSpec(R.string.sort_genre, SongSort.GENRE_ASC, SongSort.GENRE_DESC, SongSort.GENRE_ASC)
private val SONG_SORT_YEAR = CompactSongSortSpec(R.string.sort_year, SongSort.YEAR_ASC, SongSort.YEAR_DESC, SongSort.YEAR_DESC)
private val SONG_SORT_DATE_ADDED = CompactSongSortSpec(R.string.sort_date_added_toggle, SongSort.DATE_ADDED_ASC, SongSort.DATE_ADDED_DESC, SongSort.DATE_ADDED_DESC)
private val SONG_SORT_DATE_MODIFIED = CompactSongSortSpec(R.string.sort_date_modified_toggle, SongSort.DATE_MODIFIED_ASC, SongSort.DATE_MODIFIED_DESC, SongSort.DATE_MODIFIED_DESC)
private val SONG_SORT_DURATION = CompactSongSortSpec(R.string.sort_duration, SongSort.DURATION_ASC, SongSort.DURATION_DESC, SongSort.DURATION_DESC)
private val SONG_SORT_FILENAME = CompactSongSortSpec(R.string.sort_filename, SongSort.FILENAME_ASC, SongSort.FILENAME_DESC, SongSort.FILENAME_ASC)
private val SONG_SORT_SAMPLE_RATE = CompactSongSortSpec(R.string.sort_sample_rate_label, SongSort.SAMPLE_RATE_ASC, SongSort.SAMPLE_RATE_DESC, SongSort.SAMPLE_RATE_DESC)

private val ALL_SONG_SORT_SPECS = listOf(
    SONG_SORT_TITLE,
    SONG_SORT_ARTIST,
    SONG_SORT_ALBUM,
    SONG_SORT_GENRE,
    SONG_SORT_YEAR,
    SONG_SORT_DATE_ADDED,
    SONG_SORT_DATE_MODIFIED,
    SONG_SORT_DURATION,
    SONG_SORT_FILENAME,
    SONG_SORT_SAMPLE_RATE,
)
private val LOCAL_ALBUM_SORT_SPECS = listOf(
    SONG_SORT_TITLE,
    SONG_SORT_GENRE,
    SONG_SORT_DATE_ADDED,
    SONG_SORT_DATE_MODIFIED,
    SONG_SORT_DURATION,
    SONG_SORT_FILENAME,
    SONG_SORT_SAMPLE_RATE,
)
private val LOCAL_PLAYLIST_SORT_SPECS = listOf(
    SONG_SORT_TITLE,
    SONG_SORT_ARTIST,
    SONG_SORT_ALBUM,
    SONG_SORT_GENRE,
    SONG_SORT_YEAR,
    SONG_SORT_DATE_ADDED,
    SONG_SORT_DATE_MODIFIED,
    SONG_SORT_DURATION,
    SONG_SORT_FILENAME,
    SONG_SORT_SAMPLE_RATE,
)
private val ONLINE_ALBUM_SORT_SPECS = listOf(
    SONG_SORT_TITLE,
    SONG_SORT_DURATION,
)
private val ONLINE_PLAYLIST_SORT_SPECS = listOf(
    SONG_SORT_TITLE,
    SONG_SORT_ARTIST,
    SONG_SORT_ALBUM,
    SONG_SORT_DATE_ADDED,
    SONG_SORT_DURATION,
)

private val LOCAL_SORT_SPECS = listOf(
    CompactLocalSortSpec(R.string.sort_title, LocalMusicSort.TITLE_ASC, LocalMusicSort.TITLE_DESC, LocalMusicSort.TITLE_ASC),
    CompactLocalSortSpec(R.string.sort_artist, LocalMusicSort.ARTIST_ASC, LocalMusicSort.ARTIST_DESC, LocalMusicSort.ARTIST_ASC),
    CompactLocalSortSpec(R.string.sort_album, LocalMusicSort.ALBUM_ASC, LocalMusicSort.ALBUM_DESC, LocalMusicSort.ALBUM_ASC),
    CompactLocalSortSpec(R.string.sort_genre, LocalMusicSort.GENRE_ASC, LocalMusicSort.GENRE_DESC, LocalMusicSort.GENRE_ASC),
    CompactLocalSortSpec(R.string.sort_year, LocalMusicSort.YEAR_ASC, LocalMusicSort.YEAR_DESC, LocalMusicSort.YEAR_DESC),
    CompactLocalSortSpec(R.string.sort_date_added_toggle, LocalMusicSort.DATE_ADDED_OLDEST, LocalMusicSort.DATE_ADDED, LocalMusicSort.DATE_ADDED),
    CompactLocalSortSpec(R.string.sort_date_modified_toggle, LocalMusicSort.DATE_MODIFIED_OLDEST, LocalMusicSort.DATE_MODIFIED, LocalMusicSort.DATE_MODIFIED),
    CompactLocalSortSpec(R.string.sort_duration, LocalMusicSort.DURATION_ASC, LocalMusicSort.DURATION_DESC, LocalMusicSort.DURATION_DESC),
    CompactLocalSortSpec(R.string.sort_filename, LocalMusicSort.FILENAME_ASC, LocalMusicSort.FILENAME_DESC, LocalMusicSort.FILENAME_ASC),
    CompactLocalSortSpec(R.string.sort_sample_rate_label, LocalMusicSort.SAMPLE_RATE_ASC, LocalMusicSort.SAMPLE_RATE_DESC, LocalMusicSort.SAMPLE_RATE_DESC),
    CompactLocalSortSpec(R.string.sort_track_number, LocalMusicSort.TRACK_NUMBER_ASC, LocalMusicSort.TRACK_NUMBER_DESC, LocalMusicSort.TRACK_NUMBER_ASC),
    CompactLocalSortSpec(R.string.sort_track_count, LocalMusicSort.TRACK_COUNT_ASC, LocalMusicSort.TRACK_COUNT_DESC, LocalMusicSort.TRACK_COUNT_DESC),
)

/** Collapses ascending/descending [LocalMusicSort] pairs into one compact row per field. */
private fun compactLocalSortRows(sorts: List<LocalMusicSort>): List<CompactLocalSortSpec> {
    if (sorts.isEmpty()) return emptyList()
    val seen = LinkedHashSet<CompactLocalSortSpec>()
    for (option in sorts) {
        val spec = LOCAL_SORT_SPECS.firstOrNull { option == it.asc || option == it.desc }
        if (spec != null) seen += spec
    }
    return seen.toList()
}
