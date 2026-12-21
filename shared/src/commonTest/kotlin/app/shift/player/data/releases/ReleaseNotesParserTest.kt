package app.shift.player.data.releases

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReleaseNotesParserTest {

    private val v110 = """
        # Shift v1.1.0

        A new front page, one look for every list, and a calmer, solid design.

        ## What's New

        - **Home.** The app opens on a page that greets you.
          *Where to find it:* **Home**, the first tab
        - **Library.** Your own music now lives under Library.
          *Where to find it:* **Library → the sort button → Customize categories**
        - **One look for every list.** Songs, albums and playlists sit on neat joined cards.

        ## Improvements & Fixes

        - Songs use the full width of the screen.
        - Menus and dialogs are solid and easy to read.

        ## License

        Shift is free software under the GPL-3.0.
    """.trimIndent()

    @Test
    fun readsTheVersionSummaryFeaturesAndFixes() {
        val notes = ReleaseNotesParser.parse(v110)!!
        assertEquals("1.1.0", notes.version)
        assertEquals("A new front page, one look for every list, and a calmer, solid design.", notes.summary)
        assertEquals(3, notes.features.size)
        assertEquals("Home", notes.features[0].title)
        assertEquals("The app opens on a page that greets you.", notes.features[0].text)
        assertEquals("Home, the first tab", notes.features[0].whereToFind)
        assertEquals("Library → the sort button → Customize categories", notes.features[1].whereToFind)
        assertNull(notes.features[2].whereToFind)
        assertEquals(listOf("Songs use the full width of the screen.", "Menus and dialogs are solid and easy to read."), notes.fixes)
    }

    @Test
    fun aSectionItDoesNotKnowEndsTheReading() {
        val notes = ReleaseNotesParser.parse(v110)!!
        assertTrue(notes.fixes.none { "GPL" in it })
    }

    @Test
    fun windowsLineEndingsReadTheSame() {
        assertEquals(ReleaseNotesParser.parse(v110), ReleaseNotesParser.parse(v110.replace("\n", "\r\n")))
    }

    @Test
    fun aBodyInAnotherFormatIsNotRead() {
        assertNull(ReleaseNotesParser.parse("Just some words about bug fixes, no headings at all."))
        assertNull(ReleaseNotesParser.parse(""))
        assertNull(ReleaseNotesParser.parse(null))
    }

    @Test
    fun theHeadlineIsTheNameWhenItSaysMore() {
        assertEquals("Menus that grow", ReleaseNotesParser.headline("Menus that grow", "v1.2.0", "Summary. More."))
        assertEquals("Summary.", ReleaseNotesParser.headline("Shift v1.2.0", "v1.2.0", "Summary. More."))
        assertEquals("Summary.", ReleaseNotesParser.headline(null, "v1.2.0", "Summary. More."))
        assertEquals("Shift 1.2 brings menus.", ReleaseNotesParser.headline(null, "v1.2.0", "Shift 1.2 brings menus. And more."))
        assertEquals("Big update", ReleaseNotesParser.headline("Big update", null, "Summary."))
    }

    @Test
    fun markdownIsStrippedToWords() {
        assertEquals("Settings → Appearance", ReleaseNotesParser.stripMarkdown("**Settings → Appearance**"))
        assertEquals("see the page", ReleaseNotesParser.stripMarkdown("see [the page](https://example.invalid)"))
        assertEquals("tap play", ReleaseNotesParser.stripMarkdown("tap *play*"))
    }

    @Test
    fun theSummaryUnderTheTitleNeverRepeatsIt() {
        val oneLine = "Stage, USB DAC, and more."
        val headline = ReleaseNotesParser.headline("Shift v1.2.1", "v1.2.1", oneLine)
        assertEquals(oneLine, headline)
        assertNull(ReleaseNotesParser.summaryBelow(headline, oneLine))

        val twoLines = "Mix it, new bar tabs, and a tidier Settings. Shape the mix between any two songs yourself."
        val title = ReleaseNotesParser.headline("Shift v1.2.2", "v1.2.2", twoLines)
        assertEquals("Mix it, new bar tabs, and a tidier Settings.", title)
        assertEquals("Shape the mix between any two songs yourself.", ReleaseNotesParser.summaryBelow(title, twoLines))

        // A release named for itself keeps its whole summary underneath.
        assertEquals(twoLines, ReleaseNotesParser.summaryBelow("Big summer update", twoLines))
        assertNull(ReleaseNotesParser.summaryBelow("Anything", null))
    }
}
