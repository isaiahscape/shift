package app.shift.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.halilibo.richtext.markdown.Markdown
import com.halilibo.richtext.ui.RichTextStyle
import com.halilibo.richtext.ui.material3.RichText
import app.shift.player.R
import app.shift.player.data.AppUpdateChecker

/** The old alert metrics, still used by the player's Cast card and pipeline rows. */
internal val ALERT_WIDTH = 270.dp
internal val ALERT_CORNER = 14.dp
internal val ACTION_HEIGHT = 44.dp

/**
 * The dim behind the alert. Flat on purpose — the glass is the card, and
 * blurring the wallpaper *behind* it too leaves nothing for the card to be
 * frosted against, which is what made this read as a grey box before.
 */
internal val SCRIM_COLOR = Color.Black.copy(alpha = 0.28f)

private val DOWNLOAD_ROW_HEIGHT = 4.dp

/** How much of the card's height the release notes are allowed to fill before scrolling. */
private val NOTES_MAX_HEIGHT = 220.dp

/**
 * Once-per-launch nudge that a newer build is on GitHub Releases — the top
 * bar's [Icons.Rounded.Upgrade][androidx.compose.material.icons.rounded.Upgrade]
 * icon is the quiet, always-there version of this; this is the one-time,
 * hard-to-miss version shown the moment the check comes back.
 *
 * The app's alert ([AlertScaffold]): headline, message, the release's notes,
 * then pill buttons with the main one filled.
 *
 * The update round trip happens here rather than in a browser: Download pulls
 * the release's APK into the app cache (a wavy bar shows how far), then Install
 * hands it to the system installer. Where the release carries no APK at all,
 * the actions fall back to opening the releases page.
 *
 * Sits over the whole app as an overlay rather than an Android [Dialog][androidx.compose.ui.window.Dialog].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdateAvailableDialog(
    version: String,
    notes: String?,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: () -> Unit,
    onOpenReleasePage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by AppUpdateChecker.download.collectAsStateWithLifecycle()

    // Tapping outside reads the same as Remind Me Later — nothing about this
    // update is mandatory. Mid-download it only closes the alert; the download
    // keeps going and the top-bar icon reopens this.
    AlertScaffold(onDismiss = onDismiss, modifier = modifier) {
        AlertHeader(
            title = stringResource(R.string.software_update),
            message = when (state) {
                is AppUpdateChecker.DownloadState.Downloading ->
                    stringResource(R.string.update_downloading_body, version)
                is AppUpdateChecker.DownloadState.Ready ->
                    stringResource(R.string.update_ready_body, version)
                is AppUpdateChecker.DownloadState.Failed ->
                    stringResource(R.string.update_failed_body, version)
                else ->
                    stringResource(R.string.update_available_body, version)
            },
        )
        AlertBody {
            val downloading = state as? AppUpdateChecker.DownloadState.Downloading
            if (downloading != null) {
                if (downloading.fraction > 0f) {
                    LinearWavyProgressIndicator(
                        progress = { downloading.fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
            if (state is AppUpdateChecker.DownloadState.Failed) {
                Text(
                    text = (state as AppUpdateChecker.DownloadState.Failed).message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            // The release's own notes, rendered as Markdown rather than
            // dumped as raw text — GitHub release bodies lean on headings,
            // bullet lists and bold for the changelog, and those are the
            // whole point of reading this before installing.
            if (!notes.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.whats_new),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 6.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .heightIn(max = NOTES_MAX_HEIGHT)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    // RichText's Material3 Text leans on LocalContentColor and
                    // LocalTextStyle, which nothing here provides, and sets its
                    // headings at sizes of its own (36sp for the first) unless
                    // told. So the notes are the app's body type, with the
                    // app's titles for their headings.
                    val type = MaterialTheme.typography
                    val notesStyle = remember(type) {
                        RichTextStyle(
                            paragraphSpacing = 6.sp,
                            headingStyle = { level, _ ->
                                when (level) {
                                    0 -> type.titleLarge
                                    1 -> type.titleMedium
                                    else -> type.titleSmall
                                }
                            },
                        )
                    }
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                        ProvideTextStyle(type.bodyMedium) {
                            RichText(style = notesStyle) {
                                Markdown(notes)
                            }
                        }
                    }
                }
            }
        }

        AlertButtons {
            when (state) {
                is AppUpdateChecker.DownloadState.Downloading -> {
                    AlertAction(label = stringResource(R.string.cancel), emphasised = false, onClick = onCancelDownload)
                }
                is AppUpdateChecker.DownloadState.Ready -> {
                    AlertAction(label = stringResource(R.string.later), emphasised = false, onClick = onDismiss, closes = true)
                    AlertAction(label = stringResource(R.string.install_now), emphasised = true, onClick = onInstall)
                }
                is AppUpdateChecker.DownloadState.Failed -> {
                    AlertAction(label = stringResource(R.string.open_releases_page), emphasised = false, onClick = onOpenReleasePage)
                    AlertAction(label = stringResource(R.string.try_again), emphasised = true, onClick = onDownload)
                }
                else -> {
                    AlertAction(label = stringResource(R.string.remind_me_later), emphasised = false, onClick = onDismiss, closes = true)
                    AlertAction(label = stringResource(R.string.download_now), emphasised = true, onClick = onDownload)
                }
            }
        }
    }
}

/** Hairline separator — [HorizontalDivider][androidx.compose.material3.HorizontalDivider]'s 1dp reads as a bar at this scale. */
@Composable
internal fun AlertRule(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)),
    )
}
