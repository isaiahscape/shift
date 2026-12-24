package app.shift.player.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.LocalGroup
import app.shift.player.data.cider.CiderList
import app.shift.player.data.cider.CiderPc
import app.shift.player.data.cider.CiderPlaylist
import app.shift.player.data.cider.CiderProblem
import app.shift.player.data.cider.CiderRemote
import app.shift.player.data.cider.CiderTrack
import app.shift.player.data.listentogether.ListenTogether
import app.shift.player.data.model.BrowseType
import app.shift.player.data.model.DetailPage
import app.shift.player.data.model.Song
import app.shift.player.data.model.UiState
import app.shift.player.data.settings.AppSettings
import app.shift.player.playback.fromCider
import app.shift.player.playback.message
import app.shift.player.playback.toShownSong
import app.shift.player.ui.components.MessageState
import app.shift.player.ui.components.PAGE_GUTTER
import app.shift.player.ui.components.SongRow
import app.shift.player.ui.components.horizontalSafeInsets
import app.shift.player.ui.components.listCard
import app.shift.player.ui.player.PlayerPlatform
import app.shift.player.ui.theme.ArtworkPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/** The page id of a Cider playlist: nothing is looked up by it. */
internal const val CIDER_PAGE_ID = "cider:"

/**
 * The paired Cider's playlists, as the Playlists list shows them. Kept between
 * visits, so that the list stands at once and is only brought up to date.
 */
internal object CiderPlaylists {
    /** Null while no computer is paired. */
    var list by mutableStateOf<CiderList<CiderPlaylist>?>(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var reading: Job? = null
    private var pc: CiderPc? = null
    private var readAt = 0L

    /** On the main thread. [again] asks even where the last answer is recent. */
    fun refresh(pc: CiderPc?, again: Boolean = false) {
        if (pc != this.pc) {
            reading?.cancel()
            reading = null
            this.pc = pc
            list = null
        }
        if (pc == null || reading?.isActive == true) return
        val recent = SystemClock.elapsedRealtime() - readAt < FRESH_MS
        if (recent && !again && list != null && list?.problem == null) return
        reading = scope.launch {
            CiderRemote.playlists().onEach { next ->
                // What was there stays up until there is as much of it again.
                if (!next.loading || next.items.size >= (list?.items?.size ?: 0)) {
                    list = next.copy(items = next.items.filter { it.id.isNotEmpty() }.distinctBy { it.id })
                }
            }.first { !it.loading }
            readAt = SystemClock.elapsedRealtime()
        }
    }

    private const val FRESH_MS = 30_000L
}

/**
 * The paired Cider's playlists under a heading of their own, after Shift's.
 * They look like the rows above them, without a menu: there is nothing in one
 * that could be done to a playlist of Cider's.
 */
internal fun LazyListScope.ciderPlaylistItems(
    grid: Boolean,
    columns: Int,
    query: String,
    palette: ArtworkPalette,
    onOpen: (CiderPlaylist) -> Unit,
) {
    val list = CiderPlaylists.list
    val shown = list?.items.orEmpty().filter { it.name.contains(query.trim(), ignoreCase = true) }
    // Always there, as it is what asks for the list.
    item(key = "cider-heading") {
        val pc by AppSettings.ciderPc.collectAsStateWithLifecycle()
        LaunchedEffect(pc) { CiderPlaylists.refresh(pc) }
        if (pc != null && (query.isBlank() || shown.isNotEmpty())) CiderHeading(palette)
    }
    if (list == null) return
    if (grid) {
        gridRows(shown, columns, key = { CIDER_PAGE_ID + it.id }) { playlist ->
            AlbumGridCard(
                group = playlist.asGroup(),
                palette = palette,
                selected = false,
                selecting = false,
                onClick = { onOpen(playlist) },
                onLongPress = null,
                onMore = null,
                subtitle = playlist.subtitle(),
            )
        }
    } else {
        itemsIndexed(shown, key = { _, it -> CIDER_PAGE_ID + it.id }, contentType = { _, _ -> "local-album" }) { index, playlist ->
            Box(Modifier.fillMaxWidth().listCard(index, shown.size, folderCardFill(palette))) {
                AlbumRow(
                    group = playlist.asGroup(),
                    palette = palette,
                    selected = false,
                    selecting = false,
                    onClick = { onOpen(playlist) },
                    onLongPress = null,
                    onMore = null,
                    subtitle = playlist.subtitle(),
                )
            }
        }
    }
    if (query.isBlank()) {
        item(key = "cider-end") {
            CiderListEnd(list, empty = R.string.cider_no_playlists) {
                CiderPlaylists.refresh(AppSettings.ciderPc.value, again = true)
            }
        }
    }
}

@Composable
private fun CiderHeading(palette: ArtworkPalette) {
    val name = remember { ListenTogether.nickname().trim() }
    Text(
        text = if (name.isEmpty()) stringResource(R.string.cider_playlists) else stringResource(R.string.cider_playlists_of, name),
        style = MaterialTheme.typography.titleLarge,
        color = palette.onBackground,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 26.dp, bottom = 10.dp),
    )
}

private fun CiderPlaylist.asGroup() = LocalGroup(
    browseId = CIDER_PAGE_ID + id,
    title = name,
    subtitle = "",
    thumbnailUrl = artworkUrl,
    type = BrowseType.PLAYLIST,
    songs = emptyList(),
)

/** A count of none is one Cider did not give. */
@Composable
private fun CiderPlaylist.subtitle(): String {
    val kind = stringResource(R.string.playlist)
    return if (songCount > 0) "$kind · ${pluralStringResource(R.plurals.song_count_plural, songCount, songCount)}" else kind
}

/**
 * One of Cider's playlists, on the page Shift's own have. A tap plays from that
 * song on, on the computer, and hands Now Playing to Cider.
 */
@Composable
fun CiderPlaylistScreen(
    playlist: CiderPlaylist,
    currentSong: Song?,
    isPlaying: Boolean,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    var attempt by remember { mutableIntStateOf(0) }
    val list by remember(playlist.id, attempt) { CiderRemote.songs(playlist.id) }
        .collectAsState(CiderList<CiderTrack>(loading = true))
    val songs = remember(list.items) { list.items.map { it.toShownSong() } }
    val page = remember(playlist) {
        DetailPage(
            browseId = CIDER_PAGE_ID + playlist.id,
            title = playlist.name,
            subtitle = "",
            thumbnailUrl = playlist.artworkUrl,
            songs = UiState.Loading,
            type = BrowseType.PLAYLIST,
        )
    }
    val palette = rememberDetailPalette(imageUrl = playlist.artworkUrl, canUseMesh = false, page = page).palette
    val fullBleedArtwork by AppSettings.fullBleedDetailArtwork.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val play: (Boolean, Int, CiderTrack?) -> Unit = { shuffle, place, track ->
        val host = PlayerPlatform.host
        CiderRemote.play(playlist.id, shuffle, place, track) {
            host.showMessage(context.getString(R.string.cider_play_failed))
        }
        // In a party the player stays Shift's: see [PlayerHost.remoteOutput].
        if (host.remoteOutput.value.available) host.selectRemoteOutput()
    }
    BoxWithConstraints(modifier.fillMaxSize().background(palette.background)) {
        val sleeveSize = (maxWidth * SLEEVE_FRACTION).coerceAtMost(maxHeight * SLEEVE_MAX_HEIGHT)
        val fullBleed = fullBleedArtwork && maxWidth <= maxHeight * FULL_BLEED_MAX_HEIGHT
        LazyColumn(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(horizontalSafeInsets),
            // The header clears the top bar itself: a full-width cover runs under it.
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
        ) {
            item(key = "header") {
                ReleaseHeader(
                    page = page,
                    palette = palette,
                    sleeveSize = sleeveSize,
                    fullBleed = fullBleed,
                    songs = songs,
                    onPlay = { play(false, 0, null) },
                    onShuffle = { play(true, 0, null) },
                    onArtistClick = null,
                )
            }
            items(songs.size, key = { it }, contentType = { "track" }) { place ->
                val song = songs[place]
                val current = currentSong.fromCider && currentSong?.videoId == song.videoId
                SongRow(
                    song = song,
                    modifier = Modifier.listCard(place, songs.size, palette.cardFill()),
                    onClick = { play(false, place, list.items.getOrNull(place)) },
                    rowBackground = Color.Transparent,
                    titleColor = palette.onBackground,
                    subtitleColor = palette.onBackgroundVariant,
                    downloadedTint = null,
                    isCurrent = current,
                    isPlaying = current && isPlaying,
                    activeTint = palette.accent,
                    searchPlayingStyle = true,
                    playsElsewhere = true,
                )
            }
            item(key = "end") { CiderListEnd(list, empty = R.string.cider_no_songs) { attempt++ } }
        }
    }
}

/** What stands under a list: that more is coming, what went wrong, or that there is nothing. */
@Composable
private fun CiderListEnd(list: CiderList<*>, empty: Int, onRetry: () -> Unit) {
    val problem = list.problem
    when {
        problem != null -> MessageState(
            message = stringResource(problem.message),
            // Asking again helps only where it was not Cider that refused.
            actionLabel = stringResource(R.string.retry).takeIf { problem == CiderProblem.Unreachable },
            onAction = onRetry.takeIf { problem == CiderProblem.Unreachable },
        )
        list.loading && list.items.isEmpty() -> Box(
            Modifier.fillMaxWidth().padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(Modifier.size(28.dp))
        }
        !list.loading && list.items.isEmpty() -> MessageState(message = stringResource(empty))
    }
}
