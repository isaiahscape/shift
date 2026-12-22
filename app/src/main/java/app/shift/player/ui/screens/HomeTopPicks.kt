package app.shift.player.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.shift.player.R
import app.shift.player.data.LocalArtwork
import app.shift.player.data.LocalGroups
import app.shift.player.data.model.BrowseType
import app.shift.player.data.model.HomeShelf
import app.shift.player.data.model.ShelfItem
import app.shift.player.data.model.Song
import app.shift.player.data.model.artworkAt
import app.shift.player.data.picks.PickMix
import app.shift.player.data.picks.TopPicks
import app.shift.player.data.picks.artistKey
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.LocalMusicScanMode
import app.shift.player.ui.MainViewModel
import app.shift.player.ui.TopPicksStore
import app.shift.player.ui.components.PAGE_GUTTER
import app.shift.player.ui.components.ShimmerBox
import app.shift.player.ui.expressive.GroupOuter
import app.shift.player.ui.expressive.pressShape
import app.shift.player.ui.graphics.rememberCompactArtworkRequest
import app.shift.player.ui.navigation.AppRoute
import app.shift.player.ui.replay.year.ReplayYear
import coil3.compose.AsyncImage
import java.time.LocalDate
import java.util.Locale

/**
 * Home's Top picks: a row of large cards made from what is listened to on this
 * device, with the button of the year's Replay under it while December has one.
 *
 * It collects everything it shows itself, so none of it recomposes the app
 * around it. With nothing to show yet, there is no row and no heading.
 */
@Composable
internal fun HomeTopPicks(viewModel: MainViewModel, year: ReplayYearBadge?) {
    val picks by TopPicksStore.picks.collectAsStateWithLifecycle()
    val scanMode by AppSettings.localMusicScanMode.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current
    // Again each time the app comes back: the day, the network and what has
    // been played may all have moved on.
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { TopPicksStore.keepFresh() }
    }
    val cards = pickCards(picks, viewModel)
    // Somebody who has set no music up has nothing on its way.
    val loading = picks == null && scanMode != LocalMusicScanMode.NOT_CONFIGURED
    Column(Modifier.fillMaxWidth()) {
        if (loading || cards.isNotEmpty()) {
            Box(Modifier.semantics(mergeDescendants = true) { heading() }) {
                SectionHeader(title = stringResource(R.string.top_picks))
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                val size = pickCardSize(maxWidth, LocalConfiguration.current.screenHeightDp.dp)
                if (loading) PickRowSkeleton(size) else PickRow(cards, size, maxWidth)
            }
        }
        // The Replay page offers its year at any time; Home only as it ends.
        year?.takeIf { ReplayYear.yearShown(LocalDate.now()) == it.year }?.let { badge ->
            ReplayYearButton(
                badge = badge,
                height = REPLAY_YEAR_BUTTON_HEIGHT,
                modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, bottom = 18.dp),
            )
        }
    }
}

private class PickCard(
    val key: String,
    val icon: ImageVector,
    val title: String,
    /** The small line over the title. */
    val label: String,
    val artworkUrl: String?,
    val onClick: () -> Unit,
)

/** The cards there is something behind, in their order. */
@Composable
private fun pickCards(picks: TopPicks?, viewModel: MainViewModel): List<PickCard> {
    val hidden by AppSettings.localHubSwitchedOff.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val yourMixes = stringResource(R.string.your_mixes)
    val onRepeat = stringResource(R.string.on_repeat)
    val recentlyAdded = LocalFolderTab.RECENTLY_ADDED.label()
    val topArtist = stringResource(R.string.top_artist)
    return remember(picks, hidden, context, yourMixes, onRepeat, recentlyAdded, topArtist, viewModel) {
        if (picks == null) return@remember emptyList()
        buildList {
            if (picks.mixes.isNotEmpty()) {
                add(
                    PickCard(
                        key = "mixes",
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        title = yourMixes,
                        label = picks.mixes.take(NAMED).joinToString { it.artist },
                        artworkUrl = LocalGroups.bestCover(picks.mixOnCard().songs),
                        onClick = {
                            val items = picks.mixes.map { it.shelfItem(context.getString(R.string.artist_mix, it.artist)) }
                            viewModel.navigator.push(AppRoute.LibraryShowAll(HomeShelf(yourMixes, items)))
                        },
                    ),
                )
            }
            picks.onRepeat.firstOrNull()?.let { song ->
                val cover = LocalGroups.bestCover(picks.onRepeat)
                add(
                    PickCard("repeat", Icons.Rounded.Repeat, onRepeat, song.credit(), cover) {
                        viewModel.openDetail(TopPicks.REPEAT_ID, onRepeat, thumbnailUrl = cover, type = BrowseType.PLAYLIST)
                    },
                )
            }
            // Hidden in Library, it has no shortcut on Home either.
            picks.recent.firstOrNull()?.takeIf { LocalFolderTab.RECENTLY_ADDED.name !in hidden }?.let { song ->
                add(
                    PickCard(
                        "recent", Icons.Rounded.NewReleases, recentlyAdded, song.credit(), LocalGroups.bestCover(picks.recent),
                    ) { viewModel.openLocalCategory(LocalFolderTab.RECENTLY_ADDED, recentlyAdded) },
                )
            }
            picks.artist?.let { artist ->
                add(
                    PickCard("artist", Icons.Rounded.Person, artist.name, topArtist, artist.artworkUrl) {
                        viewModel.openDetail(
                            artist.browseId, artist.name, context.getString(R.string.artist), type = BrowseType.ARTIST,
                        )
                    },
                )
            }
        }
    }
}

private fun Song.credit(): String = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" · ")

/**
 * The mix whose cover Your mixes wears. The artist played most leads it, and is
 * often on every other card too, so it is the first by someone who isn't.
 */
internal fun TopPicks.mixOnCard(): PickMix {
    val shown = setOfNotNull(
        artist?.name?.lowercase(Locale.ROOT),
        onRepeat.firstOrNull()?.let(::artistKey),
        recent.firstOrNull()?.let(::artistKey),
    )
    return mixes.firstOrNull { it.artist.lowercase(Locale.ROOT) !in shown } ?: mixes.first()
}

/** A mix as a card of the grid Your mixes opens: named by its artist, with who else is on it. */
private fun PickMix.shelfItem(title: String) = ShelfItem(
    title = title,
    subtitle = songs.map { it.artist }.filter { it.isNotBlank() }.distinct()
        .filterNot { it.equals(artist, ignoreCase = true) }.take(NAMED).joinToString(),
    thumbnailUrl = LocalGroups.bestCover(songs),
    videoId = null,
    browseId = id,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PickRow(cards: List<PickCard>, size: DpSize, rowWidth: Dp) {
    val row = rememberLazyListState()
    // The row holds on to the card it starts with, so one that joins in front of
    // it would wait out of sight. At its start, it stays at its start.
    val keys = cards.map { it.key }
    remember(keys) {
        Snapshot.withoutReadObservation {
            if (row.firstVisibleItemIndex == 0 && row.firstVisibleItemScrollOffset == 0) row.requestScrollToItem(0)
        }
        keys
    }
    val still by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    LazyRow(
        state = row,
        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
        // Every card comes to rest where the first one does. Where several
        // fit there is nothing to line up, and the last would be pulled back.
        flingBehavior = if (size.width * 2 + CARD_GAP > rowWidth - PAGE_GUTTER * 2) {
            rememberSnapFlingBehavior(lazyListState = row, snapPosition = SnapPosition.Start)
        } else {
            ScrollableDefaults.flingBehavior()
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(cards, key = { it.key }, contentType = { "pick" }) { card ->
            PickCardView(card, size, if (still) Modifier else Modifier.growsIntoRow(row, card.key))
        }
    }
}

/**
 * Keeps a card a little small while part of it is still past the edge of the
 * row, and full size once it is all there. Read as the row is drawn, so
 * scrolling recomposes nothing.
 *
 * It shrinks towards the middle of the row, which keeps the gap beside it.
 */
@Composable
private fun Modifier.growsIntoRow(row: LazyListState, key: Any): Modifier {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return graphicsLayer {
        val info = row.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return@graphicsLayer
        val scale = pickScale(item.offset, item.size, info.viewportStartOffset, info.viewportEndOffset)
        scaleX = scale
        scaleY = scale
        val leaving = item.offset < info.viewportStartOffset
        transformOrigin = TransformOrigin(if (leaving != rtl) 1f else 0f, 0.5f)
    }
}

/** How large a card [size] long at [offset] is drawn in a row that shows [start] to [end]. */
internal fun pickScale(offset: Int, size: Int, start: Int, end: Int): Float {
    if (size <= 0) return 1f
    val outside = maxOf(start - offset, offset + size - end, 0)
    return 1f - SHRINK * (outside.toFloat() / size).coerceAtMost(1f)
}

/**
 * A card nearly as wide as the page, with enough of the next beside it to show
 * there is one. Held back where that would fill the height of the window: a
 * phone on its side, a car's screen, a tablet.
 */
internal fun pickCardSize(rowWidth: Dp, windowHeight: Dp): DpSize {
    val width = minOf(rowWidth - PAGE_GUTTER - CARD_GAP - PEEK, MAX_CARD_WIDTH, windowHeight * MAX_HEIGHT_SHARE * CARD_RATIO)
        .coerceAtLeast(MIN_CARD_WIDTH)
    return DpSize(width, width / CARD_RATIO)
}

@Composable
private fun PickCardView(card: PickCard, size: DpSize, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(size)
            .clip(pressShape(interaction, resting = GroupOuter, pressed = 18.dp))
            .background(scheme.primaryContainer)
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClick = card.onClick,
            )
            .semantics { contentDescription = "${card.title}, ${card.label}" },
    ) {
        // Under the cover, for when there is none or it doesn't load.
        Icon(
            imageVector = card.icon,
            contentDescription = null,
            tint = scheme.onPrimaryContainer,
            modifier = Modifier.align(Alignment.Center).size(56.dp),
        )
        val px = with(LocalDensity.current) { size.width.roundToPx() }.coerceAtMost(MAX_ART_PX)
        val url = card.artworkUrl?.takeUnless(LocalArtwork::isKnownMissing)
        AsyncImage(
            model = rememberCompactArtworkRequest(url.artworkAt(px), px, opaque = url?.startsWith("localcover:") == true),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // White on a dark foot whatever the theme, as it lies on a cover.
        Column(
            verticalArrangement = Arrangement.Bottom,
            modifier = Modifier
                .fillMaxSize()
                .background(FADE)
                .padding(horizontal = 18.dp, vertical = 16.dp)
                .clearAndSetSemantics {},
        ) {
            Text(
                text = card.label,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = card.title,
                style = if (size.width < ROOMY_CARD) {
                    MaterialTheme.typography.titleLargeEmphasized
                } else {
                    MaterialTheme.typography.headlineSmallEmphasized
                },
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The row while its picks are worked out, so that it lands in place. */
@Composable
private fun PickRowSkeleton(size: DpSize) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds()
            .horizontalScroll(rememberScrollState(), enabled = false)
            .padding(horizontal = PAGE_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
    ) {
        repeat(2) { ShimmerBox(Modifier.size(size), RoundedCornerShape(GroupOuter)) }
    }
}

private val FADE = Brush.verticalGradient(
    0f to Color.Transparent,
    0.4f to Color.Black.copy(alpha = 0.12f),
    1f to Color.Black.copy(alpha = 0.8f),
)

private const val CARD_RATIO = 1.48f
private val CARD_GAP = 12.dp
private val PEEK = 48.dp
private val MAX_CARD_WIDTH = 420.dp
private val MIN_CARD_WIDTH = 220.dp
private const val MAX_HEIGHT_SHARE = 0.45f

/** From this width a title has room for larger type. */
private val ROOMY_CARD = 300.dp

/** How much smaller a card that is all past the edge is than one in place. */
private const val SHRINK = 0.1f

private const val MAX_ART_PX = 1080

/** How many artists a line names. */
private const val NAMED = 3

/** Tall enough for a thumb, as it is a button of its own here. */
private val REPLAY_YEAR_BUTTON_HEIGHT = 44.dp
