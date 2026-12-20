package app.shift.player.data.settings

import app.shift.player.ui.screens.ALL_LOCAL_HUB_CATEGORIES
import app.shift.player.ui.screens.LocalFolderTab
import app.shift.player.ui.screens.homeShortcuts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HubCategoriesTest {

    private val all = ALL_LOCAL_HUB_CATEGORIES.map { it.tab.name }

    private fun listed(off: Set<String>, on: Set<String>): List<String> {
        val hidden = HubCategories.hidden(off, on)
        return all.filter { it !in hidden }
    }

    @Test
    fun `Library opens on playlists, artists, albums and songs`() {
        assertEquals(listOf("PLAYLISTS", "ARTISTS", "ALBUMS", "SONGS"), listed(emptySet(), emptySet()))
    }

    @Test
    fun `every category left out at first is one Library has`() {
        assertTrue(all.containsAll(HubCategories.DEFAULT_HIDDEN))
        assertEquals(all.size, LocalFolderTab.entries.size)
    }

    @Test
    fun `a category left out at first is listed once switched on`() {
        val (off, on) = HubCategories.switched(emptySet(), emptySet(), "GENRES", visible = true, total = all.size)
        assertEquals(emptySet<String>(), off)
        assertEquals(setOf("GENRES"), on)
        assertEquals(listOf("PLAYLISTS", "ARTISTS", "ALBUMS", "SONGS", "GENRES"), listed(off, on))
    }

    @Test
    fun `switching it off again is the listener's own choice`() {
        val (off, on) = HubCategories.switched(emptySet(), setOf("GENRES"), "GENRES", visible = false, total = all.size)
        assertEquals(setOf("GENRES"), off)
        assertEquals(emptySet<String>(), on)
        assertEquals(HubCategories.DEFAULT_HIDDEN, HubCategories.hidden(off, on))
    }

    @Test
    fun `one of the four can be switched off and back on`() {
        val (off, on) = HubCategories.switched(emptySet(), emptySet(), "SONGS", visible = false, total = all.size)
        assertEquals(listOf("PLAYLISTS", "ARTISTS", "ALBUMS"), listed(off, on))
        val back = HubCategories.switched(off, on, "SONGS", visible = true, total = all.size)
        assertEquals(emptySet<String>() to emptySet<String>(), back)
    }

    @Test
    fun `the last category listed stays`() {
        val off = setOf("PLAYLISTS", "ARTISTS", "ALBUMS")
        assertEquals(listOf("SONGS"), listed(off, emptySet()))
        assertEquals(
            off to emptySet<String>(),
            HubCategories.switched(off, emptySet(), "SONGS", visible = false, total = all.size),
        )
    }

    @Test
    fun `what an earlier version hid stays hidden`() {
        val saved = setOf("ARTISTS", "FOLDERS")
        assertEquals(listOf("PLAYLISTS", "ALBUMS", "SONGS"), listed(saved, emptySet()))
    }

    @Test
    fun `Home keeps the shortcuts Library only starts without`() {
        // Home reads what was switched off, not what Library leaves out.
        assertEquals(homeShortcuts(emptySet()), homeShortcuts(HubCategories.switched(emptySet(), emptySet(), "GENRES", true, all.size).first))
        val (off, _) = HubCategories.switched(emptySet(), emptySet(), "GENRES", visible = false, total = all.size)
        assertEquals(homeShortcuts(emptySet()) - LocalFolderTab.GENRES, homeShortcuts(off))
    }
}
