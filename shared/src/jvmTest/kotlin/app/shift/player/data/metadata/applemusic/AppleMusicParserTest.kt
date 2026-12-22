package app.shift.player.data.metadata.applemusic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fixtures are synthetic: the shape of Apple's responses, none of its text. */
class AppleMusicParserTest {

    private fun artistJson(vararg names: String) = """
        {"resultCount":${names.size},"results":[${names.mapIndexed { i, n ->
            """{"wrapperType":"artist","artistName":"$n","artistId":${100 + i},"primaryGenreName":"Rock"}"""
        }.joinToString(",")}]}
    """.trimIndent()

    private fun album(id: Int, name: String) =
        """{"wrapperType":"collection","collectionId":$id,"collectionName":"$name","artistName":"Band",
           "artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/x/cover.jpg/100x100bb.jpg",
           "releaseDate":"2016-05-08T07:00:00Z","primaryGenreName":"Alternative","trackCount":11,
           "copyright":"℗ 2016 Band LLP under exclusive license to Some Records Ltd"}"""

    @Test
    fun `exact artist name wins over relevance order`() {
        val list = AppleMusicParser.parseArtists(artistJson("Band Tribute", "band"))
        assertEquals("band", AppleMusicParser.bestArtist("Band", list)?.name)
        assertEquals("101", AppleMusicParser.bestArtist("Band", list)?.id)
    }

    @Test
    fun `an artist Apple does not know matches nobody`() {
        val list = AppleMusicParser.parseArtists(artistJson("Someone", "Other", "Band (UK)"))
        assertNull(AppleMusicParser.bestArtist("Nobody", list))
        assertNull(AppleMusicParser.bestArtist("Nobody", emptyList()))
        assertEquals("Band (UK)", AppleMusicParser.bestArtist("Band", list)?.name)
    }

    @Test
    fun `album fields are read and the cover is sized up`() {
        val albums = AppleMusicParser.parseAlbums("""{"results":[${album(5, "Pool")}]}""")
        val a = albums.single()
        assertEquals("5", a.id)
        assertEquals("2016-05-08", a.releaseDate)
        assertEquals("Some Records Ltd", a.label)
        assertEquals(11, a.trackCount)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/x/cover.jpg/1500x1500bb.jpg", a.artworkUrl)
    }

    @Test
    fun `album matching prefers exact edition then base name then containment`() {
        val albums = AppleMusicParser.parseAlbums(
            """{"results":[${album(1, "Fearless")},${album(2, "Fearless (Taylor's Version)")},${album(3, "Midnights (3am Edition)")},${album(4, "The Long Title Album")}]}""",
        )
        assertEquals("2", AppleMusicParser.bestAlbum("Fearless (Taylor’s Version)", albums)?.id)
        assertEquals("1", AppleMusicParser.bestAlbum("fearless", albums)?.id)
        assertEquals("3", AppleMusicParser.bestAlbum("Midnights", albums)?.id)
        assertEquals("4", AppleMusicParser.bestAlbum("Long Title Album", albums)?.id)
        assertNull(AppleMusicParser.bestAlbum("Abc", albums))
        assertNull(AppleMusicParser.bestAlbum("Unrelated", albums))
    }

    @Test
    fun `labels come out of copyright lines`() {
        assertEquals("Y Music", AppleMusicParser.labelFromCopyright("© 1997 Y Music"))
        assertEquals("Z", AppleMusicParser.labelFromCopyright("This Compilation ℗ 2020 Z"))
        assertEquals("Q Records", AppleMusicParser.labelFromCopyright("(P) 2001-2003 Q Records."))
        assertNull(AppleMusicParser.labelFromCopyright("℗ 2016"))
        assertNull(AppleMusicParser.labelFromCopyright(null))
    }

    @Test
    fun `artwork addresses are sized from templates and fixed sizes`() {
        assertEquals("https://a/x/300x300bb.jpg", AppleMusicParser.artworkUrl("https://a/x/{w}x{h}{c}.{f}", 300))
        assertEquals("https://a/x/600x600bb.png", AppleMusicParser.artworkUrl("https://a/x/1200x630cw.png", 600))
        assertNull(AppleMusicParser.artworkUrl(" ", 300))
    }

    @Test
    fun `songs keep order fields and skip non tracks`() {
        val songs = AppleMusicParser.parseSongs(
            """{"results":[{"wrapperType":"collection","collectionId":1},
               {"wrapperType":"track","trackName":"One","trackTimeMillis":200000,"trackNumber":1,"discNumber":1,"artistName":"Band"}]}""",
        )
        assertEquals(1, songs.size)
        assertEquals(200_000L, songs[0].durationMs)
        assertNull(songs[0].id)
        val listed = AppleMusicParser.parseSongs("""{"results":[{"wrapperType":"track","trackId":6804610345,"trackName":"One"}]}""")
        assertEquals("6804610345", listed.single().id)
    }

    @Test
    fun `the store to ask for original titles goes by how the files are named`() {
        fun store(vararg titles: String, genre: String? = null) = AppleMusicParser.originalStorefront(titles.toList(), genre)
        assertNull(store("Odd Dice", "Beyoncé", "99 Problems", "...", ""))
        assertEquals("jp", store("Odd Dice", "青のすみか (Cover)"))
        assertEquals("jp", store("反照は背理"))
        assertEquals("kr", store("좋은 날"))
        assertEquals("ru", store("Группа крови"))
        assertEquals("th", store("รักแรกพบ"))
        assertEquals("il", store("שיר"))
        // Characters alone could be either: Apple's genre tells.
        assertEquals("tw", store("千里之外", genre = "Mandopop"))
        assertEquals("tw", store("千里之外"))
        assertEquals("jp", store("起死開戦", genre = "Anime"))
    }

    @Test
    fun `malformed input never throws`() {
        assertTrue(AppleMusicParser.parseArtists("not json").isEmpty())
        assertTrue(AppleMusicParser.parseAlbums("{").isEmpty())
        assertNull(AppleMusicParser.parseArtistPage("<html><body>nothing</body></html>")?.bio)
        assertEquals(AmAlbumPage(), AppleMusicParser.parseAlbumPage("<html></html>"))
    }

    private fun serialized(json: String) =
        """<html><head><script type="application/json" id="serialized-server-data">$json</script></head><body></body></html>"""

    @Test
    fun `artist page reads bio photo and similar artists from page data`() {
        val html = serialized(
            """{"data":[{"data":{"sections":[
              {"id":"artists_1_default.marker.ArtistDetailHeader-ArtistDetailHeader","items":[{"bio":"First line &amp; more.\n\n\nSecond.",
                "artwork":{"dictionary":{"url":"https://is1-ssl.mzstatic.com/image/thumb/p/{w}x{h}{c}.{f}"}}}]},
              {"id":"artists_1_default.marker.SimilarArtists-CircleLockupSection","items":[{"title":"A"},{"title":"B"},{"title":"a"}]}
            ]}}]}""",
        )
        val info = AppleMusicParser.parseArtistPage(html)!!
        assertEquals("First line & more.\n\nSecond.", info.bio)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/p/1500x1500bb.jpg", info.imageUrl)
        assertEquals(listOf("A", "B"), info.similar)
    }

    @Test
    fun `artist page falls back to JSON-LD and Open Graph, and drops placeholders`() {
        val html = """<html><head>
            <meta property="og:image" content="https://music.apple.com/assets/meta/apple-music.png">
            <script type="application/ld+json">{"@type":"MusicGroup","name":"X","description":"Listen to X on Apple Music. Stream songs.","image":{"url":"https://a/i/400x400bb.jpg"}}</script>
            <meta property="og:description" content="A real &quot;bio&quot;.">
            </head><body></body></html>"""
        val info = AppleMusicParser.parseArtistPage(html)!!
        assertEquals("A real \"bio\".", info.bio)
        assertEquals("https://a/i/1500x1500bb.jpg", info.imageUrl)
    }

    @Test
    fun `album page reads notes and motion art and rejects foreign video hosts`() {
        val html = serialized(
            """{"data":[{"data":{"sections":[{"id":"album-detail-header-section - 9","items":[{
              "modalPresentationDescriptor":{"paragraphText":"Notes<br>line two"},
              "videoArtwork":{"dictionary":{"motionDetailSquare":{"video":"https://mvod.itunes.apple.com/a/b/P1_default.m3u8"}}},
              "tallVideoArtwork":{"dictionary":{"motionDetailTall":{"video":"https://evil.example/P2_default.m3u8"}}}
            }]}]}}]}""",
        )
        val page = AppleMusicParser.parseAlbumPage(html)!!
        assertEquals("Notes\nline two", page.notes)
        assertEquals("https://mvod.itunes.apple.com/a/b/P1_default.m3u8", page.motion?.squareHls)
        assertNull(page.motion?.tallHls)
    }

    @Test
    fun `motion urls must be https on the Apple video host and end in m3u8`() {
        assertNull(AppleMusicParser.motionUrl("http://mvod.itunes.apple.com/x.m3u8"))
        assertNull(AppleMusicParser.motionUrl("https://mvod.itunes.apple.com/x.mp4"))
        assertNull(AppleMusicParser.motionUrl("https://mvod.itunes.apple.com.evil.example/x.m3u8"))
        assertEquals("https://mvod.itunes.apple.com/x.m3u8", AppleMusicParser.motionUrl("https://mvod.itunes.apple.com/x.m3u8"))
    }

    @Test
    fun `names, storefronts and generic credits`() {
        assertEquals("ac/dc & friends", AppleMusicParser.normalize("  AC/DC   &  Friends "))
        assertEquals("de", AppleMusicParser.storefront("DE"))
        assertEquals("us", AppleMusicParser.storefront("419"))
        assertEquals("us", AppleMusicParser.storefront(null))
        assertTrue(AppleMusicParser.isGenericName("Various Artists"))
        assertTrue(AppleMusicParser.isGenericName("  "))
        assertEquals("Album", AppleMusicParser.baseName("Album (Deluxe) [Remaster]"))
    }
}
