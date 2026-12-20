package app.shift.player.ui

import app.shift.player.data.LocalGroups
import app.shift.player.data.LocalLibraryIndex
import app.shift.player.data.model.Song
import app.shift.player.data.model.splitArtistCredits
import app.shift.player.data.smb.SmbConfig
import app.shift.player.data.sources.SourceRegistry
import app.shift.player.data.stats.StoredBucket
import app.shift.player.data.webdav.WebDavConfig
import app.shift.player.download.Downloads
import app.shift.player.ui.components.isFromRemovedCatalogue

/**
 * The page in Local Music for an artist or album known only by name — a chart
 * row, an add-on's track, the credit in the player. Null where nothing on the
 * device carries that name, which is what decides whether the name is a link.
 */
internal object LocalPages {
    const val LIBRARY = "local:all"

    /**
     * An artist page groups on the exact credit, so the id is built from the
     * spelling the files use. Names tried in turn: the track artist, then the
     * album artist, whose page also holds tracks with a guest in their credit.
     */
    fun artist(name: String?, library: List<Song>): String? {
        val wanted = name?.trim()?.takeIf { it.isNotEmpty() && !it.equals(UNKNOWN_ARTIST, ignoreCase = true) }
            ?: return null
        library.firstOrNull { it.artist.trim().equals(wanted, ignoreCase = true) }
            ?.let { return LocalGroups.artistPageId(LIBRARY, it.artist) }
        library.firstNotNullOfOrNull { song ->
            splitArtistCredits(song.artist).firstOrNull { it.equals(wanted, ignoreCase = true) }
        }?.let { return LocalGroups.artistPageId(LIBRARY, it) }
        return library.firstNotNullOfOrNull { song ->
            LocalGroups.normalizeAlbumArtist(song.localAlbumArtist)?.takeIf { it.equals(wanted, ignoreCase = true) }
        }?.let { LocalGroups.albumArtistPageId(LIBRARY, it) }
    }

    /**
     * [name] when it has a page of its own, else the whole [credit] it was picked
     * out of: a file tagged "A & B" is filed under that, not under A.
     */
    fun creditedAs(name: String, credit: String, library: List<Song> = LocalLibraryIndex.songs.value): String =
        if (artist(name, library) == null && artist(credit, library) != null) credit else name

    fun album(name: String?, library: List<Song>): String? {
        val wanted = name?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return library.firstOrNull { it.albumName?.trim().equals(wanted, ignoreCase = true) }
            ?.let { LocalGroups.albumPageId(LIBRARY, wanted) }
    }

    private const val UNKNOWN_ARTIST = "Unknown Artist"
}

/**
 * A row rebuilt from its id alone — history, a Replay chart — given back the
 * address its file plays from. An id that names no file is left as it is.
 */
internal fun Song.withFileUri(): Song {
    if (localUri != null) return this
    val uri = when {
        videoId.startsWith("content://") || videoId.startsWith("file://") -> videoId
        WebDavConfig.isWebDavId(videoId) -> WebDavConfig.fileUrlOf(videoId)
        SmbConfig.isSmbId(videoId) -> "smb://" + videoId.removePrefix("smb:")
        else -> null
    } ?: return this
    return copy(localUri = uri)
}

/**
 * What was played on this device, most recently first, each track once. Read
 * off the same record Replay counts from, so it covers files, file servers and
 * add-ons alike.
 */
internal fun listeningHistory(months: Sequence<StoredBucket>, limit: Int): List<Song> {
    val seen = HashSet<String>()
    val rows = ArrayList<Song>()
    for (month in months) {
        month.tracks.sortedByDescending { it.last }.forEach { track ->
            if (rows.size < limit && seen.add(track.id)) {
                rows += Song(
                    videoId = track.id,
                    title = track.title,
                    artist = track.artist,
                    thumbnailUrl = track.art,
                    albumName = track.album,
                ).withFileUri()
            }
        }
        if (rows.size >= limit) break
    }
    return rows
}

/**
 * Whether Download has anything to fetch [song] with: it is a row of a server
 * that is switched on and lets this account download, and is not a file
 * already.
 */
internal fun canDownload(song: Song): Boolean {
    if (song.localUri != null) return false
    val configId = SourceRegistry.parseTrackKey(song.videoId)?.first ?: return false
    return SourceRegistry.config(configId)?.let { it.enabled && it.allowDownloads } == true
}

/**
 * A song kept from an online catalogue an earlier version had, with no copy on
 * this device: still listed, dimmed, and left out of any queue.
 */
internal fun isUnavailable(song: Song, downloaded: Set<String>): Boolean =
    song.isFromRemovedCatalogue() && song.videoId !in downloaded

/**
 * What Play and Shuffle start from: the rows that can be played, or all of them
 * when none can, so the tap is still answered with why nothing started.
 */
internal fun List<Song>.playableOrAll(): List<Song> {
    val downloaded = Downloads.saved.value.keys
    return filterNot { isUnavailable(it, downloaded) }.ifEmpty { this }
}
