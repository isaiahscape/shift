package app.shift.player.data.metadata.applemusic

import kotlinx.serialization.Serializable

/**
 * What Apple Music's public catalogue says about the artists and albums in the
 * user's own library. Read-only page information: nothing here is ever played.
 *
 * Every field Apple may leave out is nullable or defaulted, so a cache file
 * written by this schema still reads when a field is added later.
 */

/** An artist as the iTunes Search API names it. */
@Serializable
data class AmArtist(
    val id: String,
    val name: String,
    val genre: String? = null,
)

/** What the artist's public Apple Music page adds: biography, photo, similar artists. */
@Serializable
data class AmArtistInfo(
    val bio: String? = null,
    /** Artist photo, sized with [AppleMusicParser.artworkUrl]. */
    val imageUrl: String? = null,
    val similar: List<String> = emptyList(),
) {
    val hasContent: Boolean get() = !bio.isNullOrEmpty() || !imageUrl.isNullOrEmpty() || similar.isNotEmpty()
}

/** One song of an artist's top songs or of an album's track list. */
@Serializable
data class AmSong(
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    /** The recording's id, the same in every country's store. */
    val id: String? = null,
)

/** What a song and its artist are called in another country's store. */
@Serializable
data class AmSongName(val id: String, val title: String, val artist: String? = null)

/** A release in an artist's iTunes discography. */
@Serializable
data class AmAlbum(
    val id: String,
    val name: String,
    val artistName: String,
    /** Cover, sized with [AppleMusicParser.artworkUrl]. */
    val artworkUrl: String? = null,
    /** `yyyy-MM-dd`. */
    val releaseDate: String? = null,
    val genre: String? = null,
    val trackCount: Int? = null,
    /** Record label, read from the release's copyright line. */
    val label: String? = null,
)

/**
 * Apple's animated cover ("motion art") for an album: HLS playlists, video only.
 * Only addresses [AppleMusicParser.motionUrl] accepts are ever stored.
 */
@Serializable
data class AmMotionArt(
    val squareHls: String,
    val tallHls: String? = null,
)

/** What the album's public Apple Music page adds: editorial notes and motion art. */
@Serializable
data class AmAlbumPage(
    val notes: String? = null,
    val motion: AmMotionArt? = null,
) {
    val hasContent: Boolean get() = !notes.isNullOrEmpty() || motion != null
}

/** Everything the artist page shows, in one value. */
data class AmArtistData(
    val artist: AmArtist,
    val info: AmArtistInfo?,
    val topSongs: List<AmSong>,
) {
    val hasContent: Boolean get() = artist.genre != null || info?.hasContent == true || topSongs.isNotEmpty()
}

/** Everything the album page and Now Playing show, in one value. */
data class AmAlbumData(
    val album: AmAlbum,
    val notes: String?,
    val motion: AmMotionArt?,
    val tracks: List<AmSong>,
)

/** A lookup that failed for a reason that may pass (offline, timeout, rate limit). Never cached on disk. */
class AmTransientException(message: String, cause: Throwable? = null) : java.io.IOException(message, cause)
