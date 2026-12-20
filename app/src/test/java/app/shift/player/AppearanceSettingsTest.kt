package app.shift.player

import app.shift.player.data.settings.AppAccent
import app.shift.player.data.settings.AppBackground
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.NowPlayingLayout
import app.shift.player.data.settings.ThemeMode
import app.shift.player.data.settings.accentOrDefault
import app.shift.player.data.settings.layoutOrDefault
import app.shift.player.data.settings.migratedAmoledTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppearanceSettingsTest {

    @Test
    fun amoledBecomesDarkOnBlack() {
        assertEquals(ThemeMode.DARK to AppBackground.BLACK_AND_WHITE, migratedAmoledTheme("AMOLED", null))
    }

    @Test
    fun amoledKeepsABackgroundPickedSince() {
        assertEquals(ThemeMode.DARK to AppBackground.COLOURFUL, migratedAmoledTheme("AMOLED", "COLOURFUL"))
        assertEquals(ThemeMode.DARK to AppBackground.BLACK_AND_WHITE, migratedAmoledTheme("AMOLED", "something newer"))
    }

    @Test
    fun everyOtherThemeIsLeftAlone() {
        for (theme in listOf(null, "DARK", "LIGHT", "SYSTEM", "unknown")) {
            assertNull(theme, migratedAmoledTheme(theme, null))
        }
    }

    @Test
    fun accentFollowsThePhoneUntilOneIsPicked() {
        assertEquals(AppAccent.WALLPAPER, accentOrDefault(null, hasWallpaperColours = true))
        assertEquals(AppAccent.SHIFT, accentOrDefault(null, hasWallpaperColours = false))
        assertEquals(AppAccent.WALLPAPER, accentOrDefault("something newer", hasWallpaperColours = true))
        assertEquals(AppAccent.SHIFT, accentOrDefault("something newer", hasWallpaperColours = false))
    }

    @Test
    fun aPickedAccentIsKeptWhereItCanBe() {
        for (accent in AppAccent.entries) {
            assertEquals(accent, accentOrDefault(accent.name, hasWallpaperColours = true))
        }
        assertEquals(AppAccent.BLACK_AND_WHITE, accentOrDefault("BLACK_AND_WHITE", hasWallpaperColours = false))
        assertEquals(AppAccent.SHIFT, accentOrDefault("WALLPAPER", hasWallpaperColours = false))
        assertEquals(AppAccent.SHIFT, accentOrDefault("RECHORD", hasWallpaperColours = true))
        assertEquals(AppAccent.SHIFT, accentOrDefault("RECHORD", hasWallpaperColours = false))
    }

    @Test
    fun vinylIsForWhoeverNeverPickedASkin() {
        assertEquals(NowPlayingLayout.VINYL, layoutOrDefault(null))
        assertEquals(NowPlayingLayout.VINYL, layoutOrDefault("something newer"))
        for (layout in NowPlayingLayout.entries) assertEquals(layout, layoutOrDefault(layout.name))
    }

    @Test
    fun theNewChoicesTravelInABackup() {
        val chosen = mapOf(
            "app_background" to "BLACK_AND_WHITE",
            "app_accent" to "SHIFT",
            "match_album_art" to false,
            "now_playing_layout" to "STAGE",
            "hide_stage_volume_bar" to true,
        )
        assertEquals(chosen, AppSettings.exportable(chosen))
        val plan = AppSettings.planImport(existing = mapOf("app_background" to "COLOURFUL", "match_album_art" to true), values = chosen)
        assertEquals(chosen, plan.merged)
    }
}
