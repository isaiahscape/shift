package app.shift.player.ui

import app.shift.player.TAB_FOLDERS
import app.shift.player.TAB_HOME
import app.shift.player.TAB_LOCAL
import app.shift.player.TAB_PLAYLISTS
import app.shift.player.TAB_SEARCH
import app.shift.player.TAB_START
import app.shift.player.data.LocalGroups
import app.shift.player.data.model.Song
import app.shift.player.data.stats.StoredBucket
import app.shift.player.data.stats.TrackEntry
import app.shift.player.isLibraryTab
import app.shift.player.tabOrStart
import app.shift.player.tabOrder
import app.shift.player.tabRootId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPagesTest {

    private fun song(
        id: String,
        artist: String = "Artist",
        album: String? = null,
        albumArtist: String? = null,
        uri: String? = id,
    ) = Song(
        videoId = id,
        title = "Title",
        artist = artist,
        thumbnailUrl = null,
        albumName = album,
        localUri = uri,
        localAlbumArtist = albumArtist,
    )

    private val library = listOf(
        song("content://1", artist = "Daft Punk", album = "Discovery"),
        song("content://2", artist = "Guest & Host", album = "Together", albumArtist = "Host"),
    )

    @Test
    fun `an artist opens under the spelling the files use`() {
        assertEquals(LocalGroups.artistPageId("local:all", "Daft Punk"), LocalPages.artist("daft punk", library))
    }

    @Test
    fun `one name out of a shared credit opens its own artist page`() {
        assertEquals("Guest", LocalPages.creditedAs("Guest", "Guest & Host", library))
        assertEquals("Host", LocalPages.creditedAs("Host", "Guest & Host", library))
        assertEquals("Nobody", LocalPages.creditedAs("Nobody", "Nobody & Friend", library))
    }

    @Test
    fun `an artist inside a split credit opens as an artist while album-only opens as an album artist`() {
        assertEquals(LocalGroups.artistPageId("local:all", "Host"), LocalPages.artist("Host", library))
        val withAlbumOnly = library + song("content://4", artist = "Session Player", album = "Compilation", albumArtist = "Curator")
        assertEquals(LocalGroups.albumArtistPageId("local:all", "Curator"), LocalPages.artist("Curator", withAlbumOnly))
    }

    @Test
    fun `an album opens by name whatever its case`() {
        val id = LocalPages.album("DISCOVERY", library)
        assertEquals(listOf(library[0]), LocalGroups.songsOf(id.orEmpty(), library, useCachedGroup = false))
    }

    @Test
    fun `a name nothing on the device carries has no page`() {
        assertNull(LocalPages.artist("Nobody", library))
        assertNull(LocalPages.artist("Unknown Artist", listOf(song("content://3", artist = "Unknown Artist"))))
        assertNull(LocalPages.artist(" ", library))
        assertNull(LocalPages.album("Nothing", library))
        assertNull(LocalPages.album(null, library))
    }

    @Test
    fun `a row rebuilt from its id gets its file's address back`() {
        assertEquals("content://media/9", song("content://media/9", uri = null).withFileUri().localUri)
        assertEquals("https://nas/a.flac", song("webdav:https://nas/a.flac", uri = null).withFileUri().localUri)
        assertEquals("smb://nas/music/a.flac", song("smb:nas/music/a.flac", uri = null).withFileUri().localUri)
        assertNull(song("src:addon::1", uri = null).withFileUri().localUri)
        assertNull(song("dQw4w9WgXcQ", uri = null).withFileUri().localUri)
    }

    @Test
    fun `only an old online id with no copy here is unavailable`() {
        val online = song("dQw4w9WgXcQ", uri = null)
        assertTrue(isUnavailable(online, emptySet()))
        assertFalse(isUnavailable(online, setOf("dQw4w9WgXcQ")))
        assertFalse(isUnavailable(online.copy(localUri = "file:///a.m4a"), emptySet()))
        assertFalse(isUnavailable(song("src:addon::1", uri = null), emptySet()))
        assertFalse(isUnavailable(song("webdav:https://nas/a.flac", uri = null), emptySet()))
        assertTrue(isUnavailable(song("sp-miss:1", uri = null), emptySet()))
    }

    @Test
    fun `history is newest first with each track once`() {
        fun month(key: String, vararg plays: Pair<String, Long>) =
            StoredBucket(month = key, tracks = plays.map { (id, at) -> TrackEntry(id = id, title = id, last = at) })
        val months = sequenceOf(
            month("2026-02", "content://a" to 20L, "src:x::b" to 30L),
            month("2026-01", "content://a" to 10L, "content://c" to 5L),
        )
        val rows = listeningHistory(months, limit = 10)
        assertEquals(listOf("src:x::b", "content://a", "content://c"), rows.map { it.videoId })
        assertEquals("content://a", rows[1].localUri)
        assertEquals(listOf("src:x::b"), listeningHistory(months, limit = 1).map { it.videoId })
    }

    @Test
    fun `the app opens on Home, and so does a saved tab that is gone`() {
        assertEquals(TAB_HOME, TAB_START)
        assertEquals(TAB_START, tabOrStart(0))
        assertEquals(TAB_START, tabOrStart(9))
        assertEquals(TAB_LOCAL, tabOrStart(TAB_LOCAL))
        assertEquals(TAB_HOME, tabOrStart(TAB_HOME))
        assertEquals(TAB_SEARCH, tabOrStart(TAB_SEARCH))
        assertEquals(TAB_PLAYLISTS, tabOrStart(TAB_PLAYLISTS))
        assertEquals(TAB_FOLDERS, tabOrStart(TAB_FOLDERS))
    }

    @Test
    fun `Playlists and Folders sit between Library and Search when kept in the bar`() {
        assertEquals(listOf(TAB_HOME, TAB_LOCAL, TAB_PLAYLISTS, TAB_SEARCH), tabOrder(playlists = true, folders = false))
        assertEquals(listOf(TAB_HOME, TAB_LOCAL, TAB_PLAYLISTS, TAB_FOLDERS, TAB_SEARCH), tabOrder(playlists = true, folders = true))
        assertEquals(listOf(TAB_HOME, TAB_LOCAL, TAB_FOLDERS, TAB_SEARCH), tabOrder(playlists = false, folders = true))
        assertEquals(listOf(TAB_HOME, TAB_LOCAL, TAB_SEARCH), tabOrder(playlists = false, folders = false))
    }

    @Test
    fun `each library tab opens its own page`() {
        assertEquals("local:all", tabRootId(TAB_LOCAL))
        assertEquals("local:cat:PLAYLISTS", tabRootId(TAB_PLAYLISTS))
        assertEquals("local:cat:FOLDERS", tabRootId(TAB_FOLDERS))
        assertNull(tabRootId(TAB_HOME))
        assertNull(tabRootId(TAB_SEARCH))
        assertTrue(isLibraryTab(TAB_PLAYLISTS) && isLibraryTab(TAB_FOLDERS) && isLibraryTab(TAB_LOCAL))
        assertFalse(isLibraryTab(TAB_HOME) || isLibraryTab(TAB_SEARCH))
    }
}
