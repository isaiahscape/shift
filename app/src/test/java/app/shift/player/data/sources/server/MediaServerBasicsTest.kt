package app.shift.player.data.sources.server

import app.shift.player.data.sources.SourceKind
import app.shift.player.data.sources.SourceRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure parts of the media-server layer: addresses, ids, covers and stored configs. */
class MediaServerBasicsTest {

    @After
    fun tearDown() = MediaServerTokens.clearForTest()

    @Test
    fun `the forms people paste for one server are stored as one address`() {
        val stored = "http://192.168.1.10:8096"
        assertEquals(stored, MediaServerHttp.normalizeBase("192.168.1.10:8096"))
        assertEquals(stored, MediaServerHttp.normalizeBase("http://192.168.1.10:8096/"))
        assertEquals(stored, MediaServerHttp.normalizeBase("http://192.168.1.10:8096/web/index.html#!/home"))
        assertEquals("https://media.example.com/jellyfin", MediaServerHttp.normalizeBase("https://Media.Example.com/jellyfin/web/"))
        assertEquals("https://media.example.com", MediaServerHttp.normalizeBase("https://media.example.com:443/"))
        assertEquals("http://[fd00::10]:8096", MediaServerHttp.normalizeBase("http://[fd00::10]:8096/"))
        // And the stored IPv6 form is still an address requests can be built on.
        assertEquals("/System/Info/Public", MediaServerHttp.url("http://[fd00::10]:8096", "System/Info/Public").encodedPath)
    }

    @Test
    fun `the same account on the same server always gets the same id`() {
        val a = MediaServerIds.configId(SourceKind.JELLYFIN, "server-1", "user-1")
        assertEquals(a, MediaServerIds.configId(SourceKind.JELLYFIN, "server-1", "user-1"))
        assertNotEquals(a, MediaServerIds.configId(SourceKind.JELLYFIN, "server-1", "user-2"))
        assertTrue(a.startsWith("jf-"))
        // The id goes inside `src:<id>::<track>`, so it must not contain the separator.
        assertFalse(a.contains("::"))
    }

    @Test
    fun `a saved cover address round-trips, slashes and all, and holds no token`() {
        val uri = ServerArtwork.uri("jf-abc", "/library/metadata/12/thumb/99")
        assertTrue(ServerArtwork.isServerArt(uri))
        assertEquals("jf-abc" to "/library/metadata/12/thumb/99", ServerArtwork.parse(uri))
        assertNull(ServerArtwork.parse("https://example.com/cover.jpg"))
        assertFalse(ServerArtwork.isServerArt(null))
    }

    @Test
    fun `a cover whose server is gone resolves to nothing rather than failing`() {
        assertNull(ServerArtwork.resolve(ServerArtwork.uri("missing", "x")))
    }

    @Test
    fun `a server stored before the newer fields existed still reads`() {
        val old = """[{"id":"a","kind":"JELLYFIN","label":"Old","baseUrl":"https://jf.example.com","enabled":true}]"""
        val read = SourceRegistry.decodeStored(old).single()
        assertEquals(SourceKind.JELLYFIN, read.kind)
        assertNull(read.serverId)
        assertTrue(read.reportPlays)
        assertTrue(read.allowRelay)
    }

    @Test
    fun `a Jellyfin source without a stored sign-in is left out until signed in again`() {
        val stored = """[{"id":"jf-1","kind":"JELLYFIN","baseUrl":"http://host:8096","serverId":"s","userName":"anna"}]"""
        val config = SourceRegistry.decodeStored(stored).single()
        assertEquals(SourceKind.JELLYFIN, config.kind)
        assertFalse(config.isComplete)
        MediaServerTokens.putForTest("jf-1", ServerSession("t", "u", "anna", "s"))
        assertTrue(config.isComplete)
    }
}
