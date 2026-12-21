package app.shift.player.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Settings' main page: every category is reachable, once. */
class SettingsHomeGroupsTest {

    @Test
    fun `every category but Library is in exactly one group`() {
        val listed = SETTINGS_HOME_GROUPS.flatMap { it.second }
        assertEquals(listed.size, listed.toSet().size)
        assertEquals(SettingsCategory.entries.toSet() - SettingsCategory.LOCAL_MUSIC, listed.toSet())
    }

    @Test
    fun `Library is not among the groups, as it sits under Sources`() {
        assertFalse(SETTINGS_HOME_GROUPS.any { SettingsCategory.LOCAL_MUSIC in it.second })
    }
}
