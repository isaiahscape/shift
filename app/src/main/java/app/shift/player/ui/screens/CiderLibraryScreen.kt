package app.shift.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.shift.player.R
import app.shift.player.data.cider.CiderList
import app.shift.player.data.cider.CiderPlaylist
import app.shift.player.data.cider.CiderProblem
import app.shift.player.data.cider.CiderRemote
import app.shift.player.data.cider.CiderTrack
import app.shift.player.data.model.Song
import app.shift.player.playback.fromCider
import app.shift.player.playback.message
import app.shift.player.playback.toShownSong
import app.shift.player.ui.components.MessageState
import app.shift.player.ui.components.SongRow
import app.shift.player.ui.components.thumbnailBorder
import app.shift.player.ui.graphics.rememberCompactArtworkRequest
import app.shift.player.ui.icons.SfIcons
import app.shift.player.ui.player.PlayerPlatform
import coil3.compose.AsyncImage

private val COVER_SHAPE = RoundedCornerShape(12.dp)
private const val COVER_PX = 400

/** The playlists of the paired computer's Cider. They play there: nothing of them is on this device. */
@Composable
fun CiderPlaylistsScreen(
    onOpen: (CiderPlaylist) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    var attempt by remember { mutableIntStateOf(0) }
    val list by remember(attempt) { CiderRemote.playlists() }
        .collectAsState(CiderList<CiderPlaylist>(loading = true))
    LazyVerticalGrid(
        columns = GridCells.Adaptive(140.dp),
        modifier = modifier.fillMaxSize().padding(horizontal = GROUP_INSET),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(list.items) { playlist ->
            Column(Modifier.clip(COVER_SHAPE).clickable { onOpen(playlist) }) {
                CiderCover(playlist.artworkUrl, Modifier.fillMaxWidth().aspectRatio(1f))
                Spacer(Modifier.height(8.dp))
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                SongCount(playlist.songCount)
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            ListEnd(list, empty = R.string.cider_no_playlists) { attempt++ }
        }
    }
}

/** One playlist: a tap plays from that song on, on the computer, and hands Now Playing to Cider. */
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
    val context = LocalContext.current
    val play: (Boolean, Int, CiderTrack?) -> Unit = { shuffle, place, track ->
        val host = PlayerPlatform.host
        CiderRemote.play(playlist.id, shuffle, place, track) {
            host.showMessage(context.getString(R.string.cider_play_failed))
        }
        // In a party the player stays Shift's: see [PlayerHost.remoteOutput].
        if (host.remoteOutput.value.available) host.selectRemoteOutput()
    }
    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item(key = "header") {
            Column(Modifier.fillMaxWidth().padding(horizontal = GROUP_INSET)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CiderCover(playlist.artworkUrl, Modifier.size(112.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = playlist.name,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        SongCount(maxOf(playlist.songCount, list.items.size))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val any = list.items.isNotEmpty()
                    Button(onClick = { play(false, 0, null) }, enabled = any, modifier = Modifier.weight(1f)) {
                        ButtonLabel(Icons.Rounded.PlayArrow, stringResource(R.string.play))
                    }
                    FilledTonalButton(onClick = { play(true, 0, null) }, enabled = any, modifier = Modifier.weight(1f)) {
                        ButtonLabel(Icons.Rounded.Shuffle, stringResource(R.string.shuffle))
                    }
                }
            }
        }
        items(list.items.size, key = { it }, contentType = { "song" }) { place ->
            val track = list.items[place]
            val song = remember(track) { track.toShownSong() }
            val current = currentSong.fromCider && currentSong?.videoId == song.videoId
            SongRow(
                song = song,
                onClick = { play(false, place, track) },
                downloadedTint = null,
                isCurrent = current,
                isPlaying = current && isPlaying,
                playsElsewhere = true,
            )
        }
        item(key = "end") { ListEnd(list, empty = R.string.cider_no_songs) { attempt++ } }
    }
}

@Composable
private fun ButtonLabel(icon: ImageVector, text: String) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(8.dp))
    Text(text, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun SongCount(count: Int) {
    Text(
        text = pluralStringResource(R.plurals.song_count_plural, count, count),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** What stands under a list: that more is coming, what went wrong, or that there is nothing. */
@Composable
private fun ListEnd(list: CiderList<*>, empty: Int, onRetry: () -> Unit) {
    val problem = list.problem
    when {
        problem != null -> MessageState(
            message = stringResource(problem.message),
            // Asking again helps only where it was not Cider that refused.
            actionLabel = stringResource(R.string.retry).takeIf { problem == CiderProblem.Unreachable },
            onAction = onRetry.takeIf { problem == CiderProblem.Unreachable },
        )
        list.loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(28.dp))
        }
        list.items.isEmpty() -> MessageState(message = stringResource(empty))
    }
}

@Composable
private fun CiderCover(url: String?, modifier: Modifier) {
    Box(
        modifier = modifier.clip(COVER_SHAPE).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = SfIcons.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
        )
        if (url != null) {
            AsyncImage(
                model = rememberCompactArtworkRequest(url, COVER_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().thumbnailBorder(COVER_SHAPE),
            )
        }
    }
}
