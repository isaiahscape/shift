package app.shift.player.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VerticalAlignCenter
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.LyricsAlignment
import app.shift.player.data.settings.LyricsWeight
import app.shift.player.ui.components.PillSegmentedControl
import app.shift.player.ui.expressive.CardGap
import app.shift.player.ui.expressive.ExpressiveSwitch
import app.shift.player.ui.icons.SfIcons
import kotlin.math.roundToInt

/**
 * Shared lyrics appearance and global sync offset controls across Default,
 * Vinyl, and Stage (modeled on windiffuse's overlay settings).
 */
@Composable
internal fun LyricsAppearanceSettings(modifier: Modifier = Modifier) {
    val config by AppSettings.winDiffuseLyrics.collectAsStateWithLifecycle()
    val globalOffset by AppSettings.lyricsOffsetMs.collectAsStateWithLifecycle()
    val update = AppSettings::setWinDiffuseLyrics

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsGroup {
            SliderRow(
                icon = Icons.Rounded.FormatSize,
                title = stringResource(R.string.wd_lyrics_size),
                value = "${config.textSizeSp.roundToInt()} sp",
                sliderValue = config.textSizeSp,
                onSliderValue = { update(config.copy(textSizeSp = it)) },
                valueRange = 14f..40f,
                steps = 25,
            )
            CardGap()
            SliderRow(
                icon = Icons.Rounded.Opacity,
                title = stringResource(R.string.wd_lyrics_opacity),
                value = "${(config.opacity * 100f).roundToInt()}%",
                sliderValue = config.opacity,
                onSliderValue = { update(config.copy(opacity = it)) },
                valueRange = 0.2f..1f,
                steps = 15,
            )
            CardGap()
            SliderRow(
                icon = Icons.Rounded.VerticalAlignCenter,
                title = stringResource(R.string.wd_lyrics_position),
                value = "${(config.verticalPosition * 100f).roundToInt()}%",
                sliderValue = config.verticalPosition,
                onSliderValue = { update(config.copy(verticalPosition = it)) },
                valueRange = 0.1f..0.9f,
                steps = 15,
            )
            CardGap()
            SliderRow(
                icon = SfIcons.AutoAwesome,
                title = stringResource(R.string.wd_lyrics_glow),
                value = "${(config.glowStrength * 100f).roundToInt()}%",
                sliderValue = config.glowStrength,
                onSliderValue = { update(config.copy(glowStrength = it)) },
                valueRange = 0f..1f,
                steps = 19,
            )
            CardGap()
            SliderRow(
                icon = Icons.Rounded.Timer,
                title = stringResource(R.string.wd_lyrics_offset),
                value = if (globalOffset > 0) "+$globalOffset ms" else "$globalOffset ms",
                sliderValue = globalOffset.toFloat().coerceIn(-3000f, 3000f),
                onSliderValue = { raw ->
                    val snapped = ((raw / 50f).roundToInt() * 50).coerceIn(-3000, 3000)
                    AppSettings.setLyricsOffsetMs(snapped)
                },
                valueRange = -3000f..3000f,
                steps = 119,
                subtitle = stringResource(R.string.wd_lyrics_offset_subtitle),
            )
        }

        SettingsGroup {
            SettingsRow(
                icon = SfIcons.Notes,
                title = stringResource(R.string.wd_lyrics_context),
                trailing = { Text("${config.contextLines * 2 + 1}") },
                onClick = {},
            )
            PillSegmentedControl(
                options = listOf("1", "3", "5"),
                selectedIndex = config.contextLines.coerceIn(0, 2),
                onSelect = { update(config.copy(contextLines = it)) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
            CardGap()
            SettingsRow(
                icon = Icons.AutoMirrored.Rounded.FormatAlignLeft,
                title = stringResource(R.string.wd_lyrics_alignment),
                onClick = {},
            )
            PillSegmentedControl(
                options = listOf(
                    stringResource(R.string.wd_align_left),
                    stringResource(R.string.wd_align_center),
                    stringResource(R.string.wd_align_right),
                ),
                selectedIndex = config.alignment.ordinal,
                onSelect = { update(config.copy(alignment = LyricsAlignment.entries[it])) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
            CardGap()
            SettingsRow(
                icon = Icons.Rounded.FormatSize,
                title = stringResource(R.string.wd_lyrics_weight),
                onClick = {},
            )
            PillSegmentedControl(
                options = listOf("Light", "Regular", "Semi", "Bold", "Black"),
                selectedIndex = config.fontWeight.ordinal,
                onSelect = { update(config.copy(fontWeight = LyricsWeight.entries[it])) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }

        SettingsGroup {
            SettingsRow(
                icon = SfIcons.MusicNote,
                title = stringResource(R.string.wd_lyrics_word_sweep),
                trailing = {
                    ExpressiveSwitch(
                        checked = config.wordSweep,
                        onCheckedChange = { update(config.copy(wordSweep = it)) },
                    )
                },
                onClick = { update(config.copy(wordSweep = !config.wordSweep)) },
            )
            CardGap()
            SettingsRow(
                icon = SfIcons.Appearance,
                title = stringResource(R.string.wd_lyrics_match_album),
                trailing = {
                    ExpressiveSwitch(
                        checked = config.matchAlbumColors,
                        onCheckedChange = { update(config.copy(matchAlbumColors = it)) },
                    )
                },
                onClick = { update(config.copy(matchAlbumColors = !config.matchAlbumColors)) },
            )
            CardGap()
            SettingsRow(
                icon = SfIcons.BlurOn,
                title = stringResource(R.string.wd_lyrics_shadow),
                trailing = {
                    ExpressiveSwitch(
                        checked = config.textShadow,
                        onCheckedChange = { update(config.copy(textShadow = it)) },
                    )
                },
                onClick = { update(config.copy(textShadow = !config.textShadow)) },
            )
            CardGap()
            SettingsRow(
                icon = Icons.Rounded.PauseCircleOutline,
                title = stringResource(R.string.wd_lyrics_hide_paused),
                trailing = {
                    ExpressiveSwitch(
                        checked = config.hideWhenPaused,
                        onCheckedChange = { update(config.copy(hideWhenPaused = it)) },
                    )
                },
                onClick = { update(config.copy(hideWhenPaused = !config.hideWhenPaused)) },
            )
        }
    }
}
