package app.shift.player.data

import app.shift.player.data.model.Song
import java.util.IdentityHashMap
import java.util.Locale

/** One card of Library's Recently Added: a release, or a song that stands alone. */
internal sealed interface RecentEntry {
    /** Unique among the cards it is listed with. */
    val key: String

    /** When its newest track was added. */
    val addedSeconds: Long

    /** An album of two tracks or more, opened as its page. */
    data class Release(
        val group: LocalGroup,
        override val key: String,
        override val addedSeconds: Long,
    ) : RecentEntry

    /** A song with no album, or the only track of one. [queueIndex] is its place in [RecentlyAdded.tracks]. */
    data class Track(
        val song: Song,
        val queueIndex: Int,
        override val key: String,
        override val addedSeconds: Long,
    ) : RecentEntry
}

/** The cards, newest first, and every track on them in that order: what a tapped song plays on through. */
internal class RecentlyAdded(val entries: List<RecentEntry>, val tracks: List<Song>) {
    companion object {
        val EMPTY = RecentlyAdded(emptyList(), emptyList())
    }
}

/** How many cards Library's Recently Added shows. */
internal const val RECENT_GRID_LIMIT = 60

/**
 * What was added to the library last, as releases and single songs.
 *
 * An album is as new as its newest track and is listed whole, so its card opens
 * all of it. A track without an added date is left out, as it is from the
 * Recently Added list (see [recentlyAddedTracks]).
 */
internal fun recentlyAdded(songs: List<Song>, limit: Int = RECENT_GRID_LIMIT): RecentlyAdded {
    if (limit <= 0 || songs.none { (it.localDateAddedSeconds ?: 0L) > 0L }) return RecentlyAdded.EMPTY

    class Found(val group: LocalGroup?, val song: Song?, val title: String, val added: Long)

    val found = ArrayList<Found>()
    val inAlbum = IdentityHashMap<Song, Boolean>()
    for (album in LocalGroups.albumsOf("local:all", songs, emptyList())) {
        album.songs.forEach { inAlbum[it] = true }
        val added = album.songs.maxOfOrNull { it.localDateAddedSeconds ?: 0L } ?: 0L
        if (added <= 0L) continue
        found += if (album.songs.size == 1) {
            Found(null, album.songs.first(), album.songs.first().title, added)
        } else {
            Found(album, null, album.title, added)
        }
    }
    for (song in songs) {
        val added = song.localDateAddedSeconds ?: 0L
        if (added > 0L && song !in inAlbum) found += Found(null, song, song.title, added)
    }

    val newest = found
        .sortedWith(compareByDescending<Found> { it.added }.thenBy { it.title.lowercase(Locale.ROOT) })
        .take(limit)
    val entries = ArrayList<RecentEntry>(newest.size)
    val tracks = ArrayList<Song>()
    val seen = HashMap<String, Int>()
    for (item in newest) {
        val base = if (item.group != null) "rel:${item.group.browseId}" else "trk:${item.song?.videoId}"
        val count = seen.getOrDefault(base, 0)
        seen[base] = count + 1
        val key = if (count == 0) base else "$base#$count"
        if (item.group != null) {
            entries += RecentEntry.Release(item.group, key, item.added)
            tracks += item.group.songs
        } else if (item.song != null) {
            entries += RecentEntry.Track(item.song, tracks.size, key, item.added)
            tracks += item.song
        }
    }
    return RecentlyAdded(entries, tracks)
}
