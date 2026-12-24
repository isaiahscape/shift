package app.shift.player.data.cider

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.Serializable

/** A playlist in the library of the Apple Music account Cider is signed in to. */
data class CiderPlaylist(val id: String, val name: String, val songCount: Int, val artworkUrl: String?)

data class CiderTrack(
    val title: String,
    val artist: String,
    val album: String,
    val artworkUrl: String?,
    val durationMs: Long,
) {
    /** The library and the queue can differ in the rest for one and the same song. */
    fun isSameAs(title: String, artist: String): Boolean = this.title == title && this.artist == artist
}

/**
 * A stretch of Cider's queue. [first] is the place of the first of [tracks] in
 * the whole of it, and [current] the place of the song playing. Places, not
 * rows of [tracks], are what Cider is told.
 */
data class CiderQueue(val first: Int, val current: Int, val tracks: List<CiderTrack>) {

    /** The row of [tracks] that is playing, looked for around where Cider says it is; -1 when it is not among them. */
    fun rowOf(title: String, artist: String): Int = nearest(title, artist, current - first) ?: -1

    private fun nearest(title: String, artist: String, row: Int): Int? =
        tracks.indices.filter { tracks[it].isSameAs(title, artist) }.minByOrNull { kotlin.math.abs(it - row) }

    /** The place of [track], which should be [place]: the nearest to it, where the song is in here more than once. */
    fun placeOf(track: CiderTrack, place: Int): Int? =
        nearest(track.title, track.artist, place - first)?.plus(first)

    fun moved(from: Int, to: Int): CiderQueue {
        val rows = tracks.toMutableList()
        if (from - first !in rows.indices || to - first !in rows.indices) return this
        rows.add(to - first, rows.removeAt(from - first))
        val now = when {
            from == current -> to
            from < current && to >= current -> current - 1
            from > current && to <= current -> current + 1
            else -> current
        }
        return copy(current = now, tracks = rows)
    }

    fun without(place: Int): CiderQueue {
        if (place - first !in tracks.indices) return this
        return copy(
            current = if (place < current) current - 1 else current,
            tracks = tracks.filterIndexed { row, _ -> row != place - first },
        )
    }
}

/** How the song playing stands in the listener's Apple Music. [rating] is 1 for loved, -1 for disliked, else 0. */
internal data class CiderSongStatus(val inLibrary: Boolean, val rating: Int) {
    /**
     * This without the change from [before] to [asked], which Cider would not have.
     * What was changed since, by another tap, stays.
     */
    fun without(before: CiderSongStatus, asked: CiderSongStatus) = CiderSongStatus(
        inLibrary = if (asked.inLibrary != before.inLibrary && inLibrary == asked.inLibrary) before.inLibrary else inLibrary,
        rating = if (asked.rating != before.rating && rating == asked.rating) before.rating else rating,
    )
}

/** Cider makes these to the song it is playing, whichever that is by then: see [CiderRemote.change]. */
internal enum class CiderSongChange { Love, Dislike, ClearRating, AddToLibrary, RemoveFromLibrary }

/** What there is of a list so far. */
data class CiderList<T>(
    val items: List<T> = emptyList(),
    val loading: Boolean = false,
    val problem: CiderProblem? = null,
)

internal sealed interface CiderAnswer<out T> {
    data class Ok<T>(val value: T) : CiderAnswer<T>
    data class Failed(val problem: CiderProblem) : CiderAnswer<Nothing>
}

/** [total] is null where Cider does not say. */
internal data class CiderPage<T>(val items: List<T>, val total: Int?)

/** Loads page after page, handing out what there is after each. [load] is given how many to skip. */
internal fun <T> ciderPages(load: suspend (Int) -> CiderAnswer<CiderPage<T>>): Flow<CiderList<T>> = flow {
    emit(CiderList(loading = true))
    var items = emptyList<T>()
    while (true) {
        when (val answer = load(items.size)) {
            is CiderAnswer.Failed -> {
                emit(CiderList(items, problem = answer.problem))
                return@flow
            }
            is CiderAnswer.Ok -> {
                val page = answer.value
                items = items + page.items
                val more = page.items.isNotEmpty() && items.size < MAX_ITEMS &&
                    if (page.total != null) items.size < page.total else page.items.size >= CIDER_PAGE
                emit(CiderList(items, loading = more))
                if (!more) return@flow
            }
        }
    }
}

/**
 * Waits for a playlist to have become Cider's queue, which takes it a few
 * seconds, and says where [track] is in it. [before] is the queue there was: one
 * that still says the same is the old one, unless it stays so, when the same
 * playlist was started again. Null when it never turned up.
 */
internal suspend fun placeOnceLoaded(
    track: CiderTrack,
    place: Int,
    before: CiderQueue?,
    nowMs: () -> Long,
    pause: suspend (Long) -> Unit,
    read: suspend () -> CiderQueue?,
): Int? {
    val since = nowMs()
    while (nowMs() - since < LOAD_LIMIT_MS) {
        pause(LOAD_POLL_MS)
        val queue = read() ?: continue
        if (queue.tracks == before?.tracks && nowMs() - since < SAME_AGAIN_MS) continue
        queue.placeOf(track, place)?.let { return it }
    }
    return null
}

internal fun parseCiderPlaylists(json: String): CiderPage<CiderPlaylist> {
    val answer = ciderJson.decodeFromString<PlaylistsAnswer>(json)
    val items = requireNotNull(answer.data?.items) { "not a list" }
    return CiderPage(
        items.map { CiderPlaylist(it.id.orEmpty(), it.name.orEmpty(), it.trackCount ?: 0, it.artwork.https()) },
        answer.meta?.total,
    )
}

internal fun parseCiderSongStatus(json: String): CiderSongStatus {
    val data = requireNotNull(ciderJson.decodeFromString<StatusAnswer>(json).data) { "not a status" }
    return CiderSongStatus(data.inLibrary, data.rating.toInt())
}

/** Every row is kept, also one with nothing in it: a song's place in the list is how it is asked for. */
internal fun parseCiderSongs(json: String): CiderPage<CiderTrack> {
    val answer = ciderJson.decodeFromString<SongsAnswer>(json)
    val items = requireNotNull(answer.data?.items) { "not a list" }
    return CiderPage(items.map { it.toTrack() }, answer.meta?.total)
}

internal fun parseCiderQueue(json: String, first: Int): CiderQueue {
    val data = requireNotNull(ciderJson.decodeFromString<QueueAnswer>(json).data) { "not a queue" }
    return CiderQueue(first, data.position ?: 0, data.items.orEmpty().map { (it.track?.attributes ?: LibrarySong()).toTrack() })
}

private fun LibrarySong.toTrack() = CiderTrack(
    title = name.orEmpty(),
    artist = artistName.orEmpty(),
    album = albumName.orEmpty(),
    artworkUrl = artwork.https(),
    durationMs = (durationMs ?: durationInMillis ?: 0.0).toLong().coerceAtLeast(0),
)

private fun LibraryArtwork?.https(): String? =
    this?.url?.replace("{w}", "600")?.replace("{h}", "600")?.takeIf { it.startsWith("https://") }

/** As many as Apple Music gives at once. */
internal const val CIDER_PAGE = 100
private const val MAX_ITEMS = 3_000
private const val LOAD_POLL_MS = 500L
private const val LOAD_LIMIT_MS = 20_000L
private const val SAME_AGAIN_MS = 5_000L

@Serializable
private data class StatusAnswer(val data: SongStatus? = null)

@Serializable
private data class SongStatus(val inLibrary: Boolean = false, val rating: Double = 0.0)

@Serializable
private data class ListMeta(val total: Int? = null)

@Serializable
private data class PlaylistsAnswer(val data: PlaylistItems? = null, val meta: ListMeta? = null)

@Serializable
private data class PlaylistItems(val items: List<LibraryPlaylist>? = null)

@Serializable
private data class LibraryPlaylist(
    val id: String? = null,
    val name: String? = null,
    val trackCount: Int? = null,
    val artwork: LibraryArtwork? = null,
)

@Serializable
private data class SongsAnswer(val data: SongItems? = null, val meta: ListMeta? = null)

@Serializable
private data class SongItems(val items: List<LibrarySong>? = null)

/** The library says `durationMs` and the queue `durationInMillis`. */
@Serializable
private data class LibrarySong(
    val name: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val durationMs: Double? = null,
    val durationInMillis: Double? = null,
    val artwork: LibraryArtwork? = null,
)

@Serializable
private data class LibraryArtwork(val url: String? = null)

@Serializable
private data class QueueAnswer(val data: QueueItems? = null)

@Serializable
private data class QueueItems(val items: List<QueueItem>? = null, val position: Int? = null)

@Serializable
private data class QueueItem(val track: QueueTrack? = null)

@Serializable
private data class QueueTrack(val attributes: LibrarySong? = null)
