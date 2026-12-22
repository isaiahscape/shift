package app.shift.player.data.settings

import android.content.SharedPreferences

/**
 * Settings of what the app no longer has: the online platforms, Liquid Glass.
 *
 * Named so they can be refused wherever an old copy might come back from: the
 * preference file itself, an Auto Backup restore, and an exported backup.
 */
internal object RetiredSettings {

    val KEYS = setOf(
        // A login, not a preference: never restored and never moved to the encrypted store.
        "spotify_spdc_token",
        "disable_spotify_canvas",
        "prioritize_spotify_canvas",
        "spotify_canvas_auto_hide",
        "animated_canvas",
        "canvas_over_cellular",
        "sync_downloaded_playlists",
        "download_liked_songs",
        "app_mode",
        "autoplay_mode",
        "dont_repeat_suggestions",
        "prefer_music_only",
        "smart_version_alignment",
        "square_video_thumbnails",
        "seamless_quality_upgrade",
        "upgrade_length_slack_seconds",
        "loudness_normalization",
        "loudness_off_on_speaker",
        // The Discord button that opened the song on YouTube Music.
        "discord_button_1_text",
        "discord_button_1_visible",
        // The online home page.
        "hide_recents",
        "hide_home_videos",
        "hide_top_picks",
        "hide_home_moods",
        "home_section_overrides",
        "home_shelf_catalog",
        "home_shelf_category_catalog",
        // Liquid Glass, and a Replay switch nothing read.
        "liquid_glass",
        "glass_performance",
        "progressive_blur",
        "replay_genres",
        // One global fixed-volume switch, replaced by an approval saved per DAC.
        "usb_allow_fixed_volume",
        // Shift's volume for every DAC without its own, replaced by volume scaling saved per DAC.
        "usb_software_volume",
        // A Listen Together pill under the player that nothing showed or set.
        "show_listen_together_button",
        // A TV nickname the setup saved but nothing showed or changed.
        "tv_nickname",
    )

    fun removeFrom(prefs: SharedPreferences) {
        val stale = KEYS.filter { prefs.contains(it) }
        if (stale.isEmpty()) return
        prefs.edit().apply { stale.forEach { remove(it) } }.apply()
    }
}
