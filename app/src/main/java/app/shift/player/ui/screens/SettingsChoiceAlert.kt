package app.shift.player.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.settings.AppFont
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.AudioQuality
import app.shift.player.data.settings.AutomixPerformanceMode
import app.shift.player.data.settings.DownloadQuality
import app.shift.player.data.settings.MotionArtQuality
import app.shift.player.ui.components.ChoiceAlert
import java.util.Locale

/**
 * One of the settings that are [SettingsChoiceKind.inPopUp], over the page its
 * row is on. A pick is saved at once and closes it. Nothing for the others,
 * which have a page: see [SettingsChoicePage].
 */
@Composable
internal fun SettingsChoiceAlert(choice: SettingsChoiceKind, onDismiss: () -> Unit) {
    when (choice) {
        SettingsChoiceKind.AUDIO_QUALITY_WIFI, SettingsChoiceKind.AUDIO_QUALITY_CELLULAR -> {
            val wifi = choice == SettingsChoiceKind.AUDIO_QUALITY_WIFI
            val selected by (if (wifi) AppSettings.audioQualityWifi else AppSettings.audioQualityCellular)
                .collectAsStateWithLifecycle()
            Choice(
                choice = choice,
                // Best first — the option most people want shouldn't be last.
                options = AudioQuality.entries.reversed(),
                selected = selected,
                label = { it.localizedLabel() },
                detail = { stringResource(R.string.quality_hourly, it.detail, it.hourly) },
                message = stringResource(
                    R.string.audio_quality_connection,
                    stringResource(if (wifi) R.string.wifi else R.string.mobile_data).lowercase(Locale.getDefault()),
                ),
                // Writes the one ceiling being edited and nothing else: the
                // ceiling in force is read per stream off the connection.
                onSelect = if (wifi) AppSettings::setAudioQualityWifi else AppSettings::setAudioQualityCellular,
                onDismiss = onDismiss,
            )
        }
        // Priced per track rather than per hour, unlike the streaming
        // ceilings: a stream is paid for again on every replay, a download once.
        SettingsChoiceKind.DOWNLOAD_QUALITY -> {
            val selected by AppSettings.downloadQuality.collectAsStateWithLifecycle()
            Choice(
                choice = choice,
                options = DownloadQuality.entries.reversed(),
                selected = selected,
                label = { it.localizedLabel() },
                detail = { stringResource(R.string.quality_per_track, it.detail, it.perTrack) },
                message = stringResource(R.string.download_quality_dialog_subtitle),
                onSelect = AppSettings::setDownloadQuality,
                onDismiss = onDismiss,
            )
        }
        SettingsChoiceKind.AUTOMIX_PERFORMANCE -> {
            val selected by AppSettings.automixPerformanceMode.collectAsStateWithLifecycle()
            Choice(
                choice = choice,
                options = AutomixPerformanceMode.entries,
                selected = selected,
                label = { it.localizedLabel() },
                detail = {
                    stringResource(
                        when (it) {
                            AutomixPerformanceMode.EFFICIENT -> R.string.automix_mode_efficient_subtitle
                            AutomixPerformanceMode.BALANCED -> R.string.automix_mode_balanced_subtitle
                            AutomixPerformanceMode.PERFORMANCE -> R.string.automix_mode_performance_subtitle
                        },
                    )
                },
                message = stringResource(R.string.automix_performance_warning),
                onSelect = AppSettings::setAutomixPerformanceMode,
                onDismiss = onDismiss,
            )
        }
        SettingsChoiceKind.FONT -> {
            val selected by AppSettings.appFont.collectAsStateWithLifecycle()
            Choice(
                choice = choice,
                options = AppFont.entries,
                selected = selected,
                label = { it.localizedLabel() },
                detail = { it.description() },
                message = stringResource(R.string.font_footer),
                onSelect = AppSettings::setAppFont,
                onDismiss = onDismiss,
            )
        }
        SettingsChoiceKind.MOTION_ART_WIFI, SettingsChoiceKind.MOTION_ART_CELLULAR -> {
            val wifi = choice == SettingsChoiceKind.MOTION_ART_WIFI
            val selected by (if (wifi) AppSettings.motionArtQualityWifi else AppSettings.motionArtQualityCellular)
                .collectAsStateWithLifecycle()
            Choice(
                choice = choice,
                options = MotionArtQuality.entries.reversed(),
                selected = selected,
                label = { it.localizedLabel() },
                detail = { it.detail() },
                message = stringResource(R.string.motion_art_quality_footer),
                onSelect = if (wifi) AppSettings::setMotionArtQualityWifi else AppSettings::setMotionArtQualityCellular,
                onDismiss = onDismiss,
            )
        }
        else -> Unit
    }
}

@Composable
private fun <T> Choice(
    choice: SettingsChoiceKind,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    detail: @Composable (T) -> String,
    message: String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val labels = options.map { label(it) }
    val details = options.map { detail(it) }
    ChoiceAlert(
        title = stringResource(choice.title),
        message = message,
        options = options,
        selected = selected,
        label = { labels[options.indexOf(it)] },
        detail = { details[options.indexOf(it)] },
        onSelect = {
            onSelect(it)
            onDismiss()
        },
        onDismiss = onDismiss,
        inOwnWindow = true,
    )
}
