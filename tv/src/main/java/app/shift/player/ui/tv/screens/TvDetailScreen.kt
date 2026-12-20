package app.shift.player.ui.tv.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import app.shift.player.R
import app.shift.player.ui.applemusic.AppleMusicPageInfo
import app.shift.player.ui.applemusic.rememberAppleMusicInfo
import androidx.media3.session.MediaController
import app.shift.player.data.LocalGroups
import app.shift.player.data.model.BrowseType
import app.shift.player.data.model.DetailPage
import app.shift.player.data.model.Song
import app.shift.player.data.model.UiState
import app.shift.player.playback.PlayerState
import app.shift.player.ui.LocalPages
import app.shift.player.ui.MainViewModel
import app.shift.player.ui.playableOrAll
import app.shift.player.ui.tv.components.ProvideTvComfortScrolling
import app.shift.player.ui.tv.components.TvActivityIndicator
import app.shift.player.ui.tv.components.TvArtwork
import app.shift.player.ui.tv.components.TvButton
import app.shift.player.ui.tv.components.TvChromeScrollEffect
import app.shift.player.ui.tv.components.TvEmptyState
import app.shift.player.ui.tv.components.TvSongRow
import app.shift.player.ui.tv.components.rememberDominantCardColor
import app.shift.player.ui.tv.dialogs.TvSongMenu
import app.shift.player.ui.tv.theme.TvDimensions
import app.shift.player.ui.tv.theme.TvGlass
import app.shift.player.ui.tv.theme.TvType
import kotlinx.coroutines.launch

@Composable
fun TvDetailScreen(
    browseId: String,
    initialTitle: String,
    initialSubtitle: String,
    initialThumbnailUrl: String?,
    type: BrowseType,
    viewModel: MainViewModel,
    mediaController: MediaController?,
    playerState: PlayerState,
    onNavigateToDetail: (browseId: String, title: String, subtitle: String, thumbnailUrl: String?, type: BrowseType) -> Unit,
    onNavigateToNowPlaying: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val detailStack by viewModel.detailStack.collectAsState()
    val page = detailStack.lastOrNull { it.browseId == browseId }
    var menuSong by remember { mutableStateOf<Song?>(null) }
    val play = rememberTvPlay(mediaController, onNavigateToNowPlaying)

    LaunchedEffect(browseId) {
        if (page == null) viewModel.openDetail(browseId, initialTitle, initialSubtitle, initialThumbnailUrl, type)
    }
    // The page is already on the stack by the time it can be retried, so it is read again in place.
    val access = rememberTvMusicAccess {
        viewModel.startLocalScanAll()
        viewModel.reloadLocalDetail(browseId)
    }
    val needsAccess = !access.granted && LocalGroups.folderOf(browseId) == LocalPages.LIBRARY

    TvReleaseContent(
        page = page,
        title = page?.title ?: initialTitle,
        subtitle = page?.subtitle ?: initialSubtitle,
        artworkUrl = page?.thumbnailUrl ?: initialThumbnailUrl,
        type = page?.type ?: type,
        playingId = playerState.song?.videoId,
        isPlaying = playerState.isPlaying,
        onPlay = play,
        onSongMenu = { menuSong = it },
        onRetry = { viewModel.reloadLocalDetail(browseId) },
        onRequestPermission = access.request.takeIf { needsAccess },
        modifier = modifier,
    )

    menuSong?.let { song ->
        TvSongMenu(
            song = song,
            mediaController = mediaController,
            onNavigateToDetail = onNavigateToDetail,
            onDismiss = { menuSong = null },
        )
    }
}

/**
 * An album, an artist or a playlist, as Apple Music lays one out: a header — the large
 * cover, then title, artist, how long it runs, the blurb and the circle action
 * row — over a full-width track list with hairline separators. Albums number
 * their tracks; the others show each track's own cover. The page is washed in a
 * colour taken from the cover.
 */
@Composable
private fun TvReleaseContent(
    page: DetailPage?,
    title: String,
    subtitle: String,
    artworkUrl: String?,
    type: BrowseType,
    playingId: String?,
    isPlaying: Boolean,
    onPlay: (List<Song>, Int) -> Unit,
    onSongMenu: (Song) -> Unit,
    onRetry: () -> Unit,
    /** Set when what is missing is the permission to read this TV's music. */
    onRequestPermission: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val songsState = page?.songs
    val songs = (songsState as? UiState.Success)?.data.orEmpty()
    val numbered = type == BrowseType.ALBUM
    // What Apple Music says about this artist or album; nothing while off or unknown.
    val appleInfo = page?.let {
        rememberAppleMusicInfo(
            page = it,
            songs = songs,
            nameSettled = songsState !is UiState.Loading,
            artistPage = type == BrowseType.ARTIST || LocalGroups.isArtist(it.browseId),
        )
    } ?: AppleMusicPageInfo.NONE
    val shownArtwork = artworkUrl ?: appleInfo.albumCover ?: appleInfo.artistImage
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    TvChromeScrollEffect(listState)

    // The cover's colour, washed down from the top of the page.
    val tint = animateColorAsState(
        targetValue = rememberDominantCardColor(shownArtwork, Color.Transparent),
        animationSpec = tween(500),
        label = "releaseTint",
    )

    ProvideTvComfortScrolling(top = TvDimensions.ContentTop, bottom = 58.dp) {
        LazyColumn(
            state = listState,
            modifier = modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        Brush.verticalGradient(
                            0f to tint.value.copy(alpha = tint.value.alpha * 0.8f),
                            0.75f to Color.Transparent,
                        ),
                    )
                },
            contentPadding = PaddingValues(top = TvDimensions.ContentTop + 5.dp, bottom = 45.dp),
        ) {
            item(key = "header") {
                TvReleaseHeader(
                    title = title,
                    subtitle = subtitle,
                    artworkUrl = shownArtwork,
                    summary = songs.summary(),
                    canPlay = songs.isNotEmpty(),
                    onPlay = { onPlay(songs.playableOrAll(), 0) },
                    onShuffle = { onPlay(songs.playableOrAll().shuffled(), 0) },
                    onActionsFocused = { scope.launch { listState.animateScrollToItem(0) } },
                )
            }

            when (songsState) {
                null, UiState.Loading -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(top = 32.dp), contentAlignment = Alignment.Center) {
                        TvActivityIndicator()
                    }
                }
                is UiState.Error -> item(key = "error") {
                    if (onRequestPermission != null) {
                        TvEmptyState(
                            title = "Allow Access to Music",
                            message = "Shift needs permission to read music on this TV and on connected USB drives.",
                            modifier = Modifier.height(224.dp),
                            action = { TvButton(text = "Allow Access", onClick = onRequestPermission) },
                        )
                    } else {
                        // An empty folder arrives as an error too, so the heading fits both.
                        TvEmptyState(
                            title = "Nothing to Play",
                            message = songsState.message,
                            modifier = Modifier.height(224.dp),
                            action = { TvButton(text = "Try Again", onClick = onRetry) },
                        )
                    }
                }
                is UiState.Success -> if (songs.isEmpty()) {
                    item(key = "empty") {
                        TvEmptyState(
                            title = "No Songs",
                            message = "There's nothing to play here yet.",
                            modifier = Modifier.height(208.dp),
                        )
                    }
                } else {
                    itemsIndexed(songs, key = { index, song -> "${song.videoId}#$index" }) { index, song ->
                        TvTrackLine(
                            song = song,
                            number = if (numbered) index + 1 else null,
                            isCurrent = song.videoId == playingId,
                            isPlaying = isPlaying,
                            divider = index < songs.lastIndex,
                            onClick = { onPlay(songs, index) },
                            onLongClick = { onSongMenu(song) },
                        )
                    }
                }
            }

            val about = appleInfo.artist?.info?.bio ?: appleInfo.album?.notes
            if (about != null) {
                item(key = "am-about") { TvAppleAbout(about) }
            }
        }
    }
}

/**
 * Apple Music's biography or album notes under the tracks: a focusable card so
 * the remote can reach it, four lines until it is clicked open.
 */
@Composable
private fun TvAppleAbout(text: String) {
    var expanded by remember(text) { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvDimensions.SafeMarginHorizontal)
            .padding(top = 28.dp),
    ) {
        Text(
            text = stringResource(R.string.apple_music_about),
            style = TvType.Body.copy(fontSize = 20.sp, fontWeight = FontWeight.W700),
            color = TvGlass.TextPrimary,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = text,
            style = TvType.Callout,
            color = TvGlass.TextSecondary,
            maxLines = if (expanded) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (focused) TvGlass.Hairline else Color.Transparent,
                    RoundedCornerShape(12.dp),
                )
                .onFocusChanged { focused = it.isFocused }
                .clickable { expanded = !expanded }
                .padding(12.dp),
        )
        Text(
            text = stringResource(R.string.apple_music_source),
            style = TvType.Callout,
            color = TvGlass.TextSecondary,
            modifier = Modifier.padding(top = 8.dp, start = 12.dp),
        )
    }
}

/** The release's header: the cover beside what it is, how long it runs, and the actions. */
@Composable
private fun TvReleaseHeader(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    summary: String?,
    canPlay: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onActionsFocused: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvDimensions.SafeMarginHorizontal)
            .padding(bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        val shape = RoundedCornerShape(10.dp)
        TvArtwork(
            url = artworkUrl,
            px = 720,
            shape = shape,
            modifier = Modifier
                .size(232.dp)
                .shadow(24.dp, shape),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = TvType.LargeTitle.copy(fontSize = 31.sp, lineHeight = 36.sp, fontWeight = FontWeight.W800),
                color = TvGlass.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Text(
                    text = subtitle,
                    style = TvType.Body.copy(fontSize = 16.sp, fontWeight = FontWeight.W600),
                    color = TvGlass.AppleRed,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!summary.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(text = summary, style = TvType.Callout, color = TvGlass.TextSecondary, maxLines = 1)
            }
            Spacer(Modifier.height(19.dp))
            TvActionRow(
                canPlay = canPlay,
                onPlay = onPlay,
                onShuffle = onShuffle,
                onFocused = onActionsFocused,
            )
        }
    }
}

/** A track line: a [TvSongRow] with a hairline under it, inset to the text. */
@Composable
private fun TvTrackLine(
    song: Song,
    number: Int?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    divider: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = TvDimensions.SafeMarginHorizontal - 11.dp)) {
        TvSongRow(
            song = song,
            number = number,
            showArtwork = number == null,
            isCurrent = isCurrent,
            isPlaying = isPlaying,
            onClick = onClick,
            onLongClick = onLongClick,
        )
        if (divider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (number != null) 43.dp else 56.dp, end = 11.dp)
                    .height(1.dp)
                    .background(TvGlass.Hairline),
            )
        }
    }
}

/** "12 songs, 45 minutes" — from the tracks' own durations. */
private fun List<Song>.summary(): String? {
    if (isEmpty()) return null
    val totalSeconds = sumOf { song ->
        song.durationText
            ?.split(":")
            ?.mapNotNull { it.trim().toLongOrNull() }
            ?.fold(0L) { acc, part -> acc * 60 + part }
            ?: 0L
    }
    val count = if (size == 1) "1 song" else "$size songs"
    val minutes = totalSeconds / 60
    return when {
        totalSeconds <= 0 -> count
        minutes >= 60 -> "$count, ${minutes / 60} hr ${minutes % 60} min"
        else -> "$count, $minutes minutes"
    }
}
