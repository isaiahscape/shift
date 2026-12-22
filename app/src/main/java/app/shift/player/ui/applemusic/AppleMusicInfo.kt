package app.shift.player.ui.applemusic

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.shift.player.R
import app.shift.player.data.LocalGroups
import app.shift.player.data.metadata.applemusic.AmAlbumData
import app.shift.player.data.metadata.applemusic.AmArtistData
import app.shift.player.data.metadata.applemusic.AmSong
import app.shift.player.data.metadata.applemusic.AmSongName
import app.shift.player.data.metadata.applemusic.AppleMusicParser
import app.shift.player.data.metadata.applemusic.AppleMusicRepository
import app.shift.player.data.model.BrowseType
import app.shift.player.data.model.DetailPage
import app.shift.player.data.model.Song
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.sources.TrackMatcher
import app.shift.player.ui.components.PAGE_GUTTER
import app.shift.player.ui.theme.ArtworkPalette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * What Apple Music says about the artist or album a detail page shows, ready
 * to draw. Both halves null while loading, when the setting is off, offline
 * with nothing cached, or when Apple has nothing.
 */
@Immutable
data class AppleMusicPageInfo(
    val artist: AmArtistData? = null,
    val album: AmAlbumData? = null,
    /** For each top song, its index among the page's songs, or -1; null until matched. */
    val topMatches: List<Int>? = null,
    /** The album's songs the page does not have; null until matched. */
    val missing: List<AmSong>? = null,
) {
    /** The artist photo, for a page with no picture of its own. */
    val artistImage: String? get() = artist?.info?.imageUrl

    /** The album cover, for a page with none of its own and no song covers. */
    val albumCover: String? get() = album?.album?.artworkUrl

    companion object {
        val NONE = AppleMusicPageInfo()
    }
}

private val artistPhotoVersion = MutableStateFlow(0)

/**
 * The cached Apple Music main photo for an artist page, reactive when a lookup
 * completes so chrome palettes match the artist photo instead of an album cover.
 */
@Composable
fun rememberAppleArtistPhoto(page: DetailPage?): String? {
    val enabled by AppSettings.appleMusicInfo.collectAsStateWithLifecycle()
    val version by artistPhotoVersion.collectAsStateWithLifecycle()
    if (!enabled || page == null) return null
    val isArtist = page.type == BrowseType.ARTIST || LocalGroups.isArtist(page.browseId)
    if (!isArtist) return null
    return remember(page.browseId, page.title, version) {
        val storefront = AppleMusicRepository.storefrontFor()
        AppleMusicRepository.cachedArtist(page.title, storefront)?.info?.imageUrl
    }
}

/**
 * The Apple Music photo of the artist called [name], for Home's Top artist:
 * what is already known at first, then what a lookup finds. Null when the
 * setting is off, or there is none.
 */
@Composable
fun rememberAppleArtistPhoto(name: String?): String? {
    val enabled by AppSettings.appleMusicInfo.collectAsStateWithLifecycle()
    val storefront = remember { AppleMusicRepository.storefrontFor() }
    var photo by remember(name, enabled) {
        mutableStateOf(name?.takeIf { enabled }?.let { AppleMusicRepository.cachedArtist(it, storefront)?.info?.imageUrl })
    }
    LaunchedEffect(name, enabled) {
        if (enabled && name != null) AppleMusicRepository.artistPhoto(name, storefront)?.let { photo = it }
    }
    return photo
}

/**
 * Looks up the page's artist or album once its name is settled. Everything
 * the page needs is collected here, so the page itself gains one value and no
 * collectors (it is a giant composable; see `DexRegisterBudgetTest`).
 */
@Composable
fun rememberAppleMusicInfo(page: DetailPage, songs: List<Song>, nameSettled: Boolean, artistPage: Boolean): AppleMusicPageInfo {
    val enabled by AppSettings.appleMusicInfo.collectAsStateWithLifecycle()
    val albumPage = page.type == BrowseType.ALBUM && !LocalGroups.isDirectory(page.browseId)
    val albumArtist = remember(page.browseId, songs) { if (albumPage) albumArtistOf(page, songs) else null }
    val storefront = remember { AppleMusicRepository.storefrontFor() }
    var info by remember(page.browseId) {
        mutableStateOf(
            when {
                !enabled -> AppleMusicPageInfo.NONE
                artistPage -> AppleMusicPageInfo(artist = AppleMusicRepository.cachedArtist(page.title, storefront))
                albumArtist != null -> AppleMusicPageInfo(album = AppleMusicRepository.cachedAlbum(page.title, albumArtist, storefront))
                else -> AppleMusicPageInfo.NONE
            },
        )
    }
    LaunchedEffect(page.browseId, page.title, enabled, nameSettled, albumArtist, songs) {
        if (!enabled) {
            info = AppleMusicPageInfo.NONE
            return@LaunchedEffect
        }
        if (!nameSettled) return@LaunchedEffect
        val loaded = when {
            artistPage -> AppleMusicPageInfo(artist = AppleMusicRepository.artist(page.title, storefront) ?: info.artist)
            albumArtist != null -> AppleMusicPageInfo(album = AppleMusicRepository.album(page.title, albumArtist, storefront) ?: info.album)
            else -> AppleMusicPageInfo.NONE
        }
        if (artistPage && loaded.artistImage != null && loaded.artistImage != info.artistImage) {
            artistPhotoVersion.value += 1
        }
        // Matching runs the title parser over every song on the page: off the main thread.
        info = loaded.matchedTo(songs)
        // What is left may be here under its original title, which another
        // country's store has. Asked for only when the files are named that way.
        val unmatched = info.unmatched().takeIf { it.isNotEmpty() } ?: return@LaunchedEffect
        val genre = loaded.artist?.artist?.genre ?: loaded.album?.album?.genre
        val original = withContext(Dispatchers.Default) {
            AppleMusicParser.originalStorefront(songs.map { it.title }, genre)
        }?.takeIf { it != storefront } ?: return@LaunchedEffect
        val names = AppleMusicRepository.namesIn(original, unmatched)
        if (names.isNotEmpty()) info = loaded.matchedTo(songs, names)
    }
    return info
}

/** The credit most of the album's songs share; the page subtitle's first part otherwise. */
internal fun albumArtistOf(page: DetailPage, songs: List<Song>): String? {
    val fromSongs = songs.asSequence().map { it.artist.trim() }.filter { it.isNotEmpty() }
        .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    val fromSubtitle = page.subtitle.split("•", "·").map { it.trim() }
        .firstOrNull { part -> part.isNotEmpty() && !(part.length == 4 && part.all(Char::isDigit)) && part.lowercase() !in KIND_WORDS }
    return (fromSongs ?: fromSubtitle)?.takeUnless(AppleMusicParser::isGenericName)
}

private val KIND_WORDS = setOf("album", "single", "ep", "compilation", "playlist", "artist", "folder")

/**
 * For artist pages, prefers Apple Music's main artist photo over an album
 * cover standing in for one. For albums, keeps the page's own cover first,
 * then its songs' covers, and uses Apple's only when neither exists.
 */
fun DetailPage.withAppleCover(info: AppleMusicPageInfo, songs: List<Song>): DetailPage {
    val isArtist = type == BrowseType.ARTIST || LocalGroups.isArtist(browseId)
    if (isArtist && info.artistImage != null) {
        return copy(thumbnailUrl = info.artistImage)
    }
    if (thumbnailUrl != null || info.albumCover == null) return this
    if (LocalGroups.bestCover(songs) != null) return this
    return copy(thumbnailUrl = info.albumCover)
}

/**
 * The page's list items for [info]: About (biography or album notes), the
 * facts line, top songs and similar artists, and the album's songs the
 * library does not have. Nothing at all while there is nothing to show.
 */
fun LazyListScope.appleMusicInfoItems(
    info: AppleMusicPageInfo,
    songs: List<Song>,
    palette: ArtworkPalette,
    onSongClick: (List<Song>, Int) -> Unit,
) {
    val artist = info.artist
    val album = info.album
    if (artist == null && album == null) return

    val about = artist?.info?.bio ?: album?.notes
    if (about != null || artist?.artist?.genre != null || album != null) {
        item(key = "am-about", contentType = "am-about") {
            AboutCard(
                title = stringResource(if (album != null) R.string.apple_music_about_album else R.string.apple_music_about),
                text = about,
                facts = if (album != null) factsOf(album) else listOfNotNull(artist?.artist?.genre),
                palette = palette,
            )
        }
    }

    val top = artist?.topSongs.orEmpty()
    val matches = info.topMatches
    if (top.isNotEmpty() && matches != null && matches.size == top.size) {
        item(key = "am-top-heading", contentType = "am-heading") {
            Heading(stringResource(R.string.apple_music_top_songs), palette)
        }
        items(top.size, key = { "am-top:$it" }, contentType = { "am-song" }) { index ->
            val match = matches[index]
            AppleSongRow(
                number = index + 1,
                song = top[index],
                owned = match >= 0,
                palette = palette,
                onClick = if (match >= 0) ({ onSongClick(songs, match) }) else null,
            )
        }
    }

    val similar = artist?.info?.similar.orEmpty()
    if (similar.isNotEmpty()) {
        item(key = "am-similar", contentType = "am-similar") {
            SimilarArtists(similar, palette)
        }
    }

    val missing = info.missing.orEmpty()
    if (missing.isNotEmpty() && songs.isNotEmpty()) {
        item(key = "am-missing", contentType = "am-missing") {
            MissingTracks(missing, palette)
        }
    }

    item(key = "am-source", contentType = "am-source") {
        Text(
            text = stringResource(R.string.apple_music_source),
            style = MaterialTheme.typography.labelSmall,
            color = palette.onBackgroundVariant,
            modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 12.dp),
        )
    }
}

/** [this] with each song found among [songs], under its title or the one [names] has for it. */
private suspend fun AppleMusicPageInfo.matchedTo(
    songs: List<Song>,
    names: Map<String, AmSongName> = emptyMap(),
): AppleMusicPageInfo = withContext(Dispatchers.Default) {
    val top = artist?.topSongs?.let { matchAll(it, songs, names) }
    val absent = album?.tracks?.let { tracks ->
        val matches = matchAll(tracks, songs, names)
        tracks.filterIndexed { index, _ -> matches[index] < 0 }
    }
    copy(topMatches = top?.toList(), missing = absent)
}

/** The songs of the page that have not been found in the library. */
private fun AppleMusicPageInfo.unmatched(): List<AmSong> =
    artist?.topSongs?.filterIndexed { index, _ -> topMatches?.getOrNull(index) == -1 }.orEmpty() + missing.orEmpty()

/**
 * For each Apple song, the index of the same recording among [songs], or -1.
 * One not found under its own title is looked for under its name in [names],
 * credited to the artist as either store writes them.
 */
internal fun matchAll(
    apple: List<AmSong>,
    songs: List<Song>,
    names: Map<String, AmSongName> = emptyMap(),
): IntArray = IntArray(apple.size) { i ->
    val wanted = apple[i]
    val seconds = wanted.durationMs?.let { (it / 1000).toInt() }
    fun find(title: String, artist: String?) =
        songs.indexOfFirst { TrackMatcher.matches(it, title, artist.orEmpty(), seconds) }
    val found = find(wanted.title, wanted.artist)
    if (found >= 0) return@IntArray found
    val name = wanted.id?.let { names[it] } ?: return@IntArray found
    find(name.title, wanted.artist).takeIf { it >= 0 } ?: find(name.title, name.artist)
}

@Composable
private fun factsOf(album: AmAlbumData): List<String> {
    val released = album.album.releaseDate?.let { raw ->
        runCatching { LocalDate.parse(raw).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) }.getOrNull()
    }
    val count = album.album.trackCount
    return listOfNotNull(
        album.album.genre,
        released?.let { stringResource(R.string.apple_music_released, it) },
        album.album.label,
        count?.let { pluralStringResource(R.plurals.song_count_plural, it, it) },
    )
}

@Composable
private fun Heading(text: String, palette: ArtworkPalette) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineMedium,
        color = palette.onBackground,
        modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 18.dp, bottom = 8.dp),
    )
}

@Composable
private fun AboutCard(title: String, text: String?, facts: List<String>, palette: ArtworkPalette) {
    if (text == null && facts.isEmpty()) return
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Heading(title, palette)
        Column(
            Modifier
                .padding(horizontal = PAGE_GUTTER)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(palette.elevated)
                .then(if (text != null) Modifier.clickable { expanded = !expanded } else Modifier)
                .padding(horizontal = 18.dp, vertical = 16.dp)
                .animateContentSize(),
        ) {
            if (text != null) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onBackground,
                    maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(if (expanded) R.string.less else R.string.more),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.accent,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (facts.isNotEmpty()) {
                if (text != null) Spacer(Modifier.height(10.dp))
                Text(
                    text = facts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onBackgroundVariant,
                )
            }
        }
    }
}

@Composable
private fun AppleSongRow(number: Int, song: AmSong, owned: Boolean, palette: ArtworkPalette, onClick: (() -> Unit)?) {
    val alpha = if (owned) 1f else 0.45f
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = number.toString(),
            style = MaterialTheme.typography.titleSmall,
            color = palette.onBackgroundVariant.copy(alpha = alpha),
            modifier = Modifier.width(28.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.onBackground.copy(alpha = alpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            song.album?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onBackgroundVariant.copy(alpha = alpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SimilarArtists(names: List<String>, palette: ArtworkPalette) {
    Column(Modifier.fillMaxWidth()) {
        Heading(stringResource(R.string.apple_music_similar_artists), palette)
        FlowRow(
            modifier = Modifier.padding(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            names.forEach { name ->
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.elevated)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun MissingTracks(tracks: List<AmSong>, palette: ArtworkPalette) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Text(
            text = pluralStringResource(R.plurals.apple_music_more_tracks, tracks.size, tracks.size),
            style = MaterialTheme.typography.titleSmall,
            color = palette.accent,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .padding(horizontal = PAGE_GUTTER, vertical = 12.dp),
        )
        if (open) {
            tracks.forEach { track ->
                Text(
                    text = listOfNotNull(track.trackNumber?.toString(), track.title).joinToString("  "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
                )
            }
        }
    }
}

private const val COLLAPSED_LINES = 4
