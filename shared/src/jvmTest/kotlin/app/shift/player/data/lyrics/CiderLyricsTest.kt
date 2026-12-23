package app.shift.player.data.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CiderLyricsTest {

    private fun sung(json: String) = CiderLyrics.parse(json).filterNot { it.isGap }

    @Test
    fun linesAndWordsAreReadInSeconds() {
        val lines = sung(
            """{"data":{"id":"1","source":{"provider":"apple-music","timingType":"Word","language":"en"},"writers":["W"],
            "lines":[{"start":12.3,"end":15.1,"text":"First line","empty":false,
            "words":[{"start":12.3,"end":13.0,"text":"First "},{"start":13.0,"end":15.1,"text":"line"}]},
            {"start":16,"end":18,"text":"","empty":true},{"start":18.5,"end":20,"text":"Second","isDuet":true}]}}""",
        )
        assertEquals(listOf("First line", "Second"), lines.map { it.text })
        assertEquals(12_300L, lines[0].timeMs)
        assertEquals(listOf("First", "line"), lines[0].words.map { it.text })
        assertEquals(13_000L, lines[0].words[1].startMs)
        assertEquals(LyricAlignment.End, lines[1].alignment)
    }

    @Test
    fun theDocumentIsPreferredToTheLines() {
        val ttml = """<tt xmlns=\"http://www.w3.org/ns/ttml\"><body><div><p begin=\"1.000\" end=\"3.000\">""" +
            """<span begin=\"1.000\" end=\"2.000\">From</span> <span begin=\"2.000\" end=\"3.000\">ttml</span></p></div></body></tt>"""
        val lines = sung("""{"data":{"source":{"timingType":"Word"},"lines":[{"start":1,"end":3,"text":"From lines"}],"ttml":"$ttml"}}""")
        assertEquals("From ttml", lines.single().text)
        assertTrue(lines.single().isWordSynced)
        // One that can't be read leaves the lines.
        assertEquals("From lines", sung("""{"data":{"lines":[{"start":1,"end":3,"text":"From lines"}],"ttml":"<broken"}}""").single().text)
    }

    /** As Cider 4.1 answers for a song timed by the line. */
    @Test
    fun aLineTimedDocumentIsReadAsLines() {
        val ttml = """<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:itunes=\"http://music.apple.com/lyric-ttml-internal\" """ +
            """xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\" itunes:timing=\"Line\" xml:lang=\"tl\"><head><metadata>""" +
            """<ttm:agent type=\"person\" xml:id=\"v1\"/></metadata></head><body dur=\"4:06.145\">""" +
            """<div begin=\"16.951\" end=\"25.360\" itunes:songPart=\"Verse\">""" +
            """<p begin=\"16.951\" end=\"21.097\" itunes:key=\"L1\" ttm:agent=\"v1\">One</p>""" +
            """<p begin=\"21.286\" end=\"25.360\" itunes:key=\"L2\" ttm:agent=\"v1\">Two</p></div></body></tt>"""
        val lines = sung(
            """{"data":{"id":"1","lines":[{"empty":true,"end":16.941,"start":0,"text":""},
            {"empty":false,"end":21.097,"start":16.951,"text":"One"}],
            "source":{"language":"tl","provider":"Apple Music","timingType":"Line"},"ttml":"$ttml","writers":["W"]}}""",
        )
        assertEquals(listOf("One", "Two"), lines.map { it.text })
        assertEquals(listOf(16_951L, 21_286L), lines.map { it.timeMs })
    }

    @Test
    fun untimedLyricsClaimNoTimes() {
        val lines = sung("""{"data":{"source":{"timingType":"None"},"lines":[{"start":0,"end":0,"text":"One"},{"start":0,"end":0,"text":"Two"}]}}""")
        assertEquals(listOf("One", "Two"), lines.map { it.text })
        assertTrue(lines.all { it.timeMs == 0L && !it.isWordSynced })
    }

    @Test
    fun aBackingVocalGoesUnderItsLine() {
        val line = sung(
            """{"data":{"source":{"timingType":"Line"},"lines":[{"start":1,"end":3,"text":"Lead"},
            {"start":2,"end":3,"text":"ooh","isBackground":true}]}}""",
        ).single()
        assertEquals("ooh", line.background?.text)
    }

    @Test
    fun nothingSungIsNoLyrics() {
        assertTrue(CiderLyrics.parse("""{"data":{"lines":[{"start":1,"end":2,"text":" ","empty":true}]}}""").isEmpty())
        assertFailsWith<IllegalArgumentException> { CiderLyrics.parse("{}") }
        assertFailsWith<IllegalArgumentException> { CiderLyrics.parse("<html>") }
    }

    @Test
    fun ciderIsOfferedForItsOwnSongAlone() {
        assertTrue(LyricsSource.CIDER !in LyricsSource.offered)
        assertEquals(LyricsSource.offered.toSet(), LyricsSource.choices(emptyList(), LyricsSource.offered.toSet()).toSet())
        assertEquals(LyricsSource.CIDER, LyricsSource.choices(emptyList(), setOf(LyricsSource.CIDER)).first())
    }
}
