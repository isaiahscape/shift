package app.shift.player.ui.screens

import app.shift.player.ui.applemusic.MotionArtPlayers
import app.shift.player.playback.smart.AutomixPack
import app.shift.player.ui.expressive.ExpressiveChoice
import app.shift.player.ui.icons.SfIcons
import app.shift.player.ui.player.DiffuseLink
import app.shift.player.wear.WatchInstaller
import android.content.Context
import androidx.annotation.StringRes
import android.content.Intent
import android.media.AudioFormat
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LightMode
import app.shift.player.data.settings.KeepScreenOnMode
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOff
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.MotionPhotosOff
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.WebAssetOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.Wifi
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import app.shift.player.data.lyrics.translationLanguageName
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import app.shift.player.ui.components.LIST_CARD_OUTER
import app.shift.player.ui.expressive.CardGap
import app.shift.player.ui.expressive.ExpressiveSwitch
import app.shift.player.ui.expressive.JoinedCards
import app.shift.player.ui.expressive.LocalJoinedCards
import app.shift.player.ui.expressive.joinedCards
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import app.shift.player.ui.icons.ShiftIcons
import app.shift.player.data.sources.SourceRegistry
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.material3.IconButton
import androidx.compose.foundation.shape.CircleShape
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import kotlin.math.abs
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil3.SingletonImageLoader
import app.shift.player.ui.components.PillSegmentedControl
import app.shift.player.ui.components.languageDisplayNameRes
import app.shift.player.ui.components.MessageState
import app.shift.player.ui.components.SearchField
import app.shift.player.ui.performance.resolvePerformanceRefreshRate
import app.shift.player.ui.performance.supportedPerformanceRefreshRates
import app.shift.player.data.NerdStats
import app.shift.player.data.listentogether.ListenTogether
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.MotionArtQuality
import app.shift.player.data.settings.OutputPcmMode
import app.shift.player.data.settings.BitPerfectMode
import app.shift.player.playback.AudioOutputStatus
import app.shift.player.playback.audio.bitperfect.BitPerfectDriver
import app.shift.player.playback.audio.bitperfect.BitPerfectOutput
import app.shift.player.playback.audio.bitperfect.DacMemory
import app.shift.player.playback.audio.bitperfect.DacVolume
import app.shift.player.playback.audio.bitperfect.UsbVolumeMode
import app.shift.player.playback.audio.bitperfect.VolumeScaling
import app.shift.player.playback.audio.bitperfect.usb.ConnectedDac
import app.shift.player.playback.audio.bitperfect.usb.DacVolumeInfo
import app.shift.player.playback.audio.bitperfect.usb.UsbHearingGuard
import app.shift.player.data.settings.AutomixPerformanceMode
import app.shift.player.R
import app.shift.player.data.settings.AudioQuality
import app.shift.player.data.settings.DownloadQuality
import app.shift.player.data.settings.ThemeMode
import app.shift.player.data.ProjectLinks
import app.shift.player.data.settings.AppAccent
import app.shift.player.data.settings.AppBackground
import app.shift.player.data.settings.AppFont
import app.shift.player.data.settings.LyricsStyle
import app.shift.player.data.settings.NowPlayingLayout
import app.shift.player.data.settings.PlayerTheme
import app.shift.player.data.stats.Backup
import app.shift.player.playback.AudioCache
import app.shift.player.ui.player.LyricsStyleSample
import app.shift.player.ui.player.NowPlayingLayoutPicker
import app.shift.player.ui.player.lyricsStyleLabel
import app.shift.player.ui.player.nowPlayingLayoutLabel
import app.shift.player.ui.player.VinylAppearanceEditor
import app.shift.player.ui.player.fullBleedArtworkAvailable
import app.shift.player.data.AppDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import java.util.Locale

/**
 * Grouped settings, in the shape phones have taught people to expect: inset
 * cards of rows, a leading glyph per row, the current value on the right, and a
 * plain-language footer under any group whose effect isn't obvious from its
 * title. Anything with more than two choices opens a sheet rather than pushing
 * a row of chips into the layout.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    /** The window's width, for the gates that depend on it. */
    windowWidth: Dp,
    onAccountScrobbling: () -> Unit,
    onEqualizer: () -> Unit,
    onOpenReplay: () -> Unit,
    /** Opens [DriveBackupScreen], under Backup and Restore. */
    onDriveBackup: () -> Unit,
    onLyricsSources: () -> Unit,
    onTranslationLanguage: () -> Unit,
    onSources: () -> Unit,
    onListenTogether: () -> Unit,
    onWearOs: () -> Unit,
    onAppLanguage: () -> Unit,
    onEditSignatureApi: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    /**
     * The category this page is, or null for the main page — which lists the
     * categories rather than their rows, until something is typed into its
     * search field.
     */
    section: SettingsCategory? = null,
    /** Opens one category as a page of its own. */
    onOpenSection: (SettingsCategory) -> Unit = {},
    /** Opens a choice with more options than its row can show, as a page. */
    onOpenChoice: (SettingsChoiceKind) -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = rememberSettingsPrefs()
    with(prefs) {
    val playingDolbyAtmos = playingFormat?.isDolbyAtmos == true
    var showLocalFolderPicker by remember { mutableStateOf(false) }
    var confirmClearLocalLibrary by remember { mutableStateOf(false) }
    val currentDisplay = LocalView.current.display
    val supportedRefreshRates = remember(currentDisplay) {
        currentDisplay.supportedPerformanceRefreshRates()
    }
    val selectedPerformanceRefreshRate = remember(currentDisplay, performanceRefreshRate) {
        currentDisplay.resolvePerformanceRefreshRate(performanceRefreshRate)
    }

    LaunchedEffect(selectedPerformanceRefreshRate, performanceRefreshRate) {
        if (selectedPerformanceRefreshRate != performanceRefreshRate) {
            AppSettings.setPerformanceRefreshRate(selectedPerformanceRefreshRate)
        }
    }

    // Filters the rows below — see [SettingsSearch]. Blank shows everything,
    // exactly as if the field weren't there.
    // Saveable so a search survives a trip into one of the pages it found.
    var searchQuery by rememberSaveable { mutableStateOf("") }
    // What the last export or import did, shown on the row that did it rather
    // than as a toast: a backup is the one action here whose outcome nobody can
    // check by looking at the app afterwards. Held per direction, or an import's
    // result reports itself under the word "Export".
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var importStatus by remember { mutableStateOf<String?>(null) }
    var resetStatsStatus by remember { mutableStateOf<String?>(null) }
    var confirmImport by remember { mutableStateOf(false) }
    var confirmResetStats by remember { mutableStateOf(false) }
    var resetLocalHistoryChecked by remember { mutableStateOf(false) }
    var confirmClearSongCache by remember { mutableStateOf(false) }
    var confirmResetDacSettings by remember { mutableStateOf(false) }
    val dacAttached by BitPerfectOutput.dacAttached.collectAsStateWithLifecycle()
    val leadInChoice by BitPerfectOutput.leadInChoice.collectAsStateWithLifecycle()
    val reconnectOnRateChange by BitPerfectOutput.reconnectOnRateChange.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { BitPerfectOutput.refreshDacAttached(context) }
    // An unplug closes the question for good: it must not come back with the next DAC.
    LaunchedEffect(dacAttached) { if (!dacAttached) confirmResetDacSettings = false }
    var showPerformanceWarning by remember { mutableStateOf(false) }
    var showPerformanceConfirmation by remember { mutableStateOf(false) }
    val backupScope = rememberCoroutineScope()

    val batterySettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        showPerformanceConfirmation = true
    }
    /**
     * Both halves go through the system document picker rather than a path of
     * this app's own choosing. That is what puts the file somewhere the user can
     * actually find it — Drive, Files, a folder they already back up — and it
     * means neither direction needs a storage permission, since the grant
     * arrives with the document they picked.
     */
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { target ->
        if (target == null) return@rememberLauncherForActivityResult
        backupScope.launch {
            exportStatus = Backup.exportTo(context, target).fold(
                onSuccess = { months ->
                    context.getString(R.string.export_succeeded, context.countOfMonths(months))
                },
                onFailure = {
                    context.getString(R.string.export_failed, it.message ?: context.getString(R.string.unknown_error))
                },
            )
        }
    }
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { source ->
        if (source == null) return@rememberLauncherForActivityResult
        backupScope.launch {
            importStatus = Backup.importFrom(context, source).fold(
                onSuccess = {
                    context.getString(R.string.import_succeeded, context.countOfMonths(it.months), it.from)
                },
                onFailure = {
                    context.getString(R.string.import_failed, it.message ?: context.getString(R.string.unknown_error))
                },
            )
        }
    }

    val version = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.0"
    }

    // Made fresh on every pass rather than remembered: it tallies the rows
    // that answered to the query, and that tally has to start from zero each
    // time the query changes.
    //
    // A category page shows all of its rows, so it searches for nothing. The
    // main page searches every category at once: typed into, it lays out the
    // rows that answer from all of them, as the single page Settings once was.
    val search = SettingsSearch(if (section == null) searchQuery else "", inPage = section != null)
    val searching = section == null && searchQuery.isNotBlank()
    fun shows(category: SettingsCategory) = section == category || searching
    val watchAvailable = remember { WatchInstaller.available(context) }

    // What is left after a keystroke is a different list, and the offset the
    // last one was scrolled to means nothing in it.
    val scrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    var isFirstSearchComposition by remember { mutableStateOf(true) }
    LaunchedEffect(searchQuery) {
        if (isFirstSearchComposition) {
            // Skip the initial composition — on Activity recreation, and on
            // coming back from a page opened here: rememberSaveable already
            // restored the scroll position and the query it belongs to.
            isFirstSearchComposition = false
        } else {
            isFirstSearchComposition = false
            scrollState.scrollTo(0)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scrollState)
            .padding(contentPadding),
    ) {
        if (section != null) {
            SettingsPageTitle(stringResource(section.title))
        } else {
            SettingsMainHeading(query = searchQuery, onQueryChange = { searchQuery = it })

            // Nameless while searching: a header answers for all its rows, and
            // "music" would turn up the account.
            SearchableSettingsGroup(
                search,
                header = if (searching) null else stringResource(R.string.settings_group_your_music),
            ) {
                val sourceTitle = stringResource(R.string.source)
                val sourceSubtitle = stringResource(R.string.sources_subtitle)
                row(
                    sourceTitle,
                    sourceSubtitle,
                    "jellyfin",
                    "plex",
                    "lossless",
                    "webdav",
                    "smb",
                ) {
                    SettingsRow(
                        icon = SfIcons.Extension,
                        title = sourceTitle,
                        subtitle = sourcesSummary(),
                        subtitleMaxLines = 1,
                        onDisc = true,
                        onClick = onSources,
                    )
                }
                // Right under Sources: the library is the music those sources fill.
                if (!searching) libraryRow(prefs, onOpenSection)
                val listenTogetherTitle = stringResource(R.string.listen_together)
                row(listenTogetherTitle, "jam", "party", "sync", "friends") {
                    SettingsRow(
                        icon = SfIcons.Groups,
                        title = listenTogetherTitle,
                        subtitle = party.code?.let {
                            stringResource(R.string.listen_together_in_party, it)
                        } ?: stringResource(R.string.listen_together_subtitle),
                        badge = party.members.size.takeIf { party.inParty && it > 1 }?.toString(),
                        subtitleMaxLines = 2,
                        onDisc = true,
                        live = party.inParty,
                        onClick = onListenTogether,
                    )
                }
                val accountTitle = stringResource(R.string.account_integrations)
                // What the row opens is the scrobbling screen, so the services it
                // signs into are worth typing at this field even though none of
                // them is named on the row itself.
                row(accountTitle, "discord", "scrobbling", "last.fm", "listenbrainz", "cider") {
                    SettingsRow(
                        icon = SfIcons.Person,
                        title = accountTitle,
                        subtitle = "${stringResource(R.string.discord)} · ListenBrainz",
                        onDisc = true,
                        onClick = onAccountScrobbling,
                    )
                }
            }

            // The categories, each a page of its own — until there is a query,
            // when their rows answer here instead (below).
            if (!searching) {
                SettingsCategoryList(
                    prefs = prefs,
                    onOpen = onOpenSection,
                    onWearOs = onWearOs.takeIf { watchAvailable },
                )
            }
        }

        if (shows(SettingsCategory.AUDIO_QUALITY)) {
            SearchableSettingsGroup(
                search,
                header = stringResource(R.string.audio_quality),
            ) {
                val directSourceTitle = stringResource(R.string.direct_source_stream)
                row(directSourceTitle, "server", "direct", "prefetch", "read-ahead", "source") {
                    // Off for the length of a party: holding every fetch until a
                    // track is about to play would leave this phone behind the
                    // others at each sync — see [DirectSourceGate.isActive].
                    SettingsSubRow(
                        icon = SfIcons.Cloud,
                        title = directSourceTitle,
                        checked = directSourceStream && !party.inParty,
                        onCheckedChange = AppSettings::setDirectSourceStream,
                        subtitle = stringResource(R.string.direct_source_stream_in_party).takeIf { party.inParty },
                        enabled = !party.inParty,
                    )
                }
                val onWifiTitle = stringResource(R.string.on_wifi)
                row(onWifiTitle, "wi-fi", "streaming quality") {
                    SettingsRow(
                        icon = SfIcons.Wifi,
                        title = onWifiTitle,
                        badge = stringResource(R.string.in_use).takeIf { metered == false },
                        value = wifiQuality.localizedLabel(),
                        onClick = { onOpenChoice(SettingsChoiceKind.AUDIO_QUALITY_WIFI) },
                    )
                }
                val onMobileDataTitle = stringResource(R.string.on_mobile_data)
                row(onMobileDataTitle, "cellular", "streaming quality") {
                    SettingsRow(
                        icon = SfIcons.SignalCellularAlt,
                        title = onMobileDataTitle,
                        badge = stringResource(R.string.in_use).takeIf { metered == true },
                        value = cellularQuality.localizedLabel(),
                        onClick = { onOpenChoice(SettingsChoiceKind.AUDIO_QUALITY_CELLULAR) },
                    )
                }
                // Sits with the quality ceilings rather than with Playback: it
                // decides which version of a track gets fetched, the same question
                // the two rows above answer, and not how one is played back.
                //
                // Greyed rather than hidden where the device can't decode E-AC-3.
                // A missing row reads as a feature the app doesn't have; a disabled
                // one with a reason under it is the difference between "Shift
                // has no Atmos" and "this phone has no Dolby decoder", and only the
                // second is true. The stored preference is left untouched either
                // way — see [AppSettings.dolbyAtmos].
                val dolbyAtmosTitle = stringResource(R.string.dolby_atmos)
                row(dolbyAtmosTitle, "dolby", "atmos", "surround", "e-ac-3", "usb", "bitperfect", "addon", divided = false) {
                    SettingsRow(
                        iconPainter = painterResource(R.drawable.ic_dolby_atmos),
                        title = dolbyAtmosTitle,
                        subtitle = stringResource(R.string.dolby_atmos_subtitle),
                        trailing = {
                            ExpressiveSwitch(
                                checked = dolbyAtmos,
                                onCheckedChange = AppSettings::setDolbyAtmos,
                            )
                        },
                        onClick = { AppSettings.setDolbyAtmos(!dolbyAtmos) },
                    )
                }
            }
        }

        // Its own group rather than rows bolted onto the two above, because a
        // download is not a third kind of connection. The ceilings answer "what
        // does this minute cost"; these answer "what am I keeping, and when may
        // it be fetched" — and those two questions only make sense read
        // together, which is what puts them side by side here.
        if (shows(SettingsCategory.DOWNLOADS)) SearchableSettingsGroup(search, header = stringResource(R.string.downloads)) {
            val downloadQualityTitle = stringResource(R.string.download_quality)
            row(downloadQualityTitle, "offline", "lossless") {
                SettingsRow(
                    icon = SfIcons.Download,
                    title = downloadQualityTitle,
                    subtitle = stringResource(R.string.download_quality_subtitle, downloadQuality.perTrack),
                    value = downloadQuality.localizedLabel(),
                    onClick = { onOpenChoice(SettingsChoiceKind.DOWNLOAD_QUALITY) },
                )
            }
            // Reads as part of Download quality above it, not as a setting
            // of its own — same treatment as Play animated cover over
            // cellular gets under Animated cover art.
            val downloadWifiOnlyTitle = stringResource(R.string.download_wifi_only)
            row(downloadWifiOnlyTitle, "wi-fi", "cellular", divided = false) {
                SettingsSubRow(
                    icon = SfIcons.Wifi,
                    title = downloadWifiOnlyTitle,
                    checked = wifiOnlyDownloads,
                    onCheckedChange = AppSettings::setWifiOnlyDownloads,
                    badge = stringResource(R.string.blocking).takeIf { wifiOnlyDownloads && metered == true },
                )
            }
            val saveToTitle = stringResource(R.string.download_save_to)
            row(saveToTitle, "music folder", "storage", "sd card", "folder", "private") {
                SettingsRow(
                    icon = SfIcons.Folder,
                    title = saveToTitle,
                    subtitle = stringResource(R.string.download_save_to_subtitle),
                    value = downloadSaveModeValueLabel(downloadSaveMode, downloadFolderUri),
                    onClick = { onOpenChoice(SettingsChoiceKind.DOWNLOAD_SAVE_TO) },
                )
            }
            val songTemplateTitle = stringResource(R.string.download_template_title)
            row(songTemplateTitle, "template", "folder", "naming", "album", "artist") {
                SettingsRow(
                    icon = SfIcons.FileUpload,
                    title = songTemplateTitle,
                    subtitle = downloadTemplate,
                    onClick = { onOpenChoice(SettingsChoiceKind.DOWNLOAD_TEMPLATE) },
                )
            }
            val playlistTemplateTitle = stringResource(R.string.download_playlist_template_title)
            row(playlistTemplateTitle, "playlist", "template", "folder", "naming") {
                SettingsRow(
                    icon = SfIcons.PlaylistPlay,
                    title = playlistTemplateTitle,
                    subtitle = downloadPlaylistTemplate,
                    onClick = { onOpenChoice(SettingsChoiceKind.DOWNLOAD_PLAYLIST_TEMPLATE) },
                )
            }
        }

        if (shows(SettingsCategory.USB_DAC)) {
            ConnectedDacSection(search)
            UsbDacSettingsSection(
                search = search,
                context = context,
                bitPerfectMode = bitPerfectMode,
                bitPerfectStatus = bitPerfectStatus,
                bitPerfectReady = bitPerfectReady,
                outputStatus = outputStatus,
                usbBitPerfectDriver = usbBitPerfectDriver,
                dacVolume = dacVolume,
                usbHasHardwareVolume = usbHasHardwareVolume,
                fixedVolumeDevice = fixedVolumeDevice,
                softwareVolume = softwareVolume,
                dacAttached = dacAttached,
                reconnectOnRateChange = reconnectOnRateChange,
                leadInChoice = leadInChoice,
                convertForLimitedDac = convertForLimitedDac,
                onConfirmResetDac = { confirmResetDacSettings = true },
            )
        }
        if (shows(SettingsCategory.PLAYBACK)) PlaybackSettings(prefs, search, onOpenChoice, onEqualizer)

        if (shows(SettingsCategory.APPEARANCE)) {
            AppearanceSettings(prefs, search, searching, onOpenChoice, onEditSignatureApi, onLyricsSources, onTranslationLanguage)
        }

        if (shows(SettingsCategory.PERFORMANCE)) SearchableSettingsGroup(search, header = stringResource(R.string.performance)) {
            val highPerformanceModeTitle = stringResource(R.string.high_performance_mode)
            row(highPerformanceModeTitle, "frame rate", "refresh rate", "hz", "battery", "smooth") {
                SettingsRow(
                    icon = SfIcons.Performance,
                    title = highPerformanceModeTitle,
                    subtitle = if (highPerformanceMode) {
                        stringResource(R.string.high_performance_active, selectedPerformanceRefreshRate)
                    } else {
                        stringResource(R.string.high_performance_subtitle)
                    },
                    trailing = {
                        ExpressiveSwitch(
                            checked = highPerformanceMode,
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    showPerformanceWarning = true
                                } else {
                                    AppSettings.setHighPerformanceMode(false)
                                }
                            },
                        )
                    },
                    onClick = {
                        if (highPerformanceMode) {
                            AppSettings.setHighPerformanceMode(false)
                        } else {
                            showPerformanceWarning = true
                        }
                    },
                )
            }
            if (highPerformanceMode) {
                val refreshRateTitle = stringResource(R.string.refresh_rate)
                row(refreshRateTitle, "hz", "frame rate") {
                    SettingsRow(
                        icon = SfIcons.FrameRate,
                        title = refreshRateTitle,
                    )
                    SegmentedControl(
                        options = supportedRefreshRates.map { "$it Hz" },
                        selectedIndex = supportedRefreshRates.indexOf(selectedPerformanceRefreshRate),
                        onSelect = { index ->
                            AppSettings.setPerformanceRefreshRate(supportedRefreshRates[index])
                        },
                        modifier = Modifier.padding(
                            start = TEXT_INSET,
                            end = ROW_INSET,
                            bottom = 14.dp,
                        ),
                    )
                }
            }
        }

        if (shows(SettingsCategory.LOCAL_MUSIC)) SearchableSettingsGroup(search, header = stringResource(R.string.local_music)) {
            val localMusicFolderTitle = stringResource(R.string.local_music_folder)
            val folderSummary = localFoldersSummary(localMusicScanMode, localMusicFolders)
            row(localMusicFolderTitle, "folder", "offline", "files", "sd", "usb", "ssd") {
                SettingsRow(
                    icon = SfIcons.Folder,
                    title = localMusicFolderTitle,
                    subtitle = folderSummary,
                    onClick = { showLocalFolderPicker = true },
                )
            }
            val legacyScanTitle = stringResource(R.string.local_legacy_scan_title)
            val internalLabel = stringResource(R.string.local_storage_internal)
            val legacyModeLabel = when (localLegacyScanMode) {
                app.shift.player.data.settings.LocalLegacyScanMode.AUTO -> stringResource(R.string.local_legacy_scan_auto)
                app.shift.player.data.settings.LocalLegacyScanMode.ENABLED -> stringResource(R.string.local_legacy_scan_enabled)
                app.shift.player.data.settings.LocalLegacyScanMode.DISABLED -> stringResource(R.string.local_legacy_scan_disabled)
            }
            val detectedSummary = remember(localLegacyScanMode, internalLabel) {
                app.shift.player.data.LocalStorageVolumes.readableVolumeSummary(context, internalLabel)
            }
            val legacyActive = remember(localLegacyScanMode) {
                app.shift.player.data.LocalStorageVolumes.shouldUseLegacyScan(context, localLegacyScanMode)
            }
            val legacySubtitle = if (legacyActive && detectedSummary != null) {
                stringResource(R.string.local_legacy_scan_subtitle_detected, legacyModeLabel, detectedSummary)
            } else {
                stringResource(R.string.local_legacy_scan_subtitle_standard, legacyModeLabel)
            }
            row(legacyScanTitle, "legacy", "external", "ssd", "sd", "usb", "car", "storage") {
                SettingsRow(
                    icon = SfIcons.Storage,
                    title = legacyScanTitle,
                    subtitle = legacySubtitle,
                    onClick = {
                        val next = when (localLegacyScanMode) {
                            app.shift.player.data.settings.LocalLegacyScanMode.AUTO ->
                                app.shift.player.data.settings.LocalLegacyScanMode.ENABLED
                            app.shift.player.data.settings.LocalLegacyScanMode.ENABLED ->
                                app.shift.player.data.settings.LocalLegacyScanMode.DISABLED
                            app.shift.player.data.settings.LocalLegacyScanMode.DISABLED ->
                                app.shift.player.data.settings.LocalLegacyScanMode.AUTO
                        }
                        AppSettings.setLocalLegacyScanMode(next)
                    },
                )
            }
            val localLayoutTitle = stringResource(R.string.local_music_layout)
            row(localLayoutTitle, "local", "menu", "tabs", "pills", "hub", "layout") {
                Column {
                    SettingsRow(
                        icon = SfIcons.Tune,
                        title = localLayoutTitle,
                        subtitle = stringResource(R.string.local_music_layout_subtitle),
                    )
                    val layouts = listOf(
                        app.shift.player.data.settings.LocalMusicLayout.HUB,
                        app.shift.player.data.settings.LocalMusicLayout.TABS,
                    )
                    SegmentedControl(
                        options = listOf(
                            stringResource(R.string.local_music_layout_hub),
                            stringResource(R.string.local_music_layout_tabs),
                        ),
                        selectedIndex = layouts.indexOf(localMusicLayout).coerceAtLeast(0),
                        onSelect = { AppSettings.setLocalMusicLayout(layouts[it]) },
                        modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
                    )
                }
            }
            val filterNonMusicAudioTitle = stringResource(R.string.filter_non_music_audio)
            val scrollStyleTitle = stringResource(R.string.library_scroll_style_title)
            row(scrollStyleTitle, "scroll", "bar", "alphabet", "index", "fast", "a-z") {
                Column {
                    SettingsRow(
                        icon = SfIcons.Tune,
                        title = scrollStyleTitle,
                        subtitle = stringResource(R.string.library_scroll_style_subtitle),
                    )
                    val styles = listOf(
                        app.shift.player.data.settings.LibraryScrollStyle.ALPHABET,
                        app.shift.player.data.settings.LibraryScrollStyle.SCROLL_BAR,
                    )
                    SegmentedControl(
                        options = listOf(
                            stringResource(R.string.library_scroll_style_alphabet),
                            stringResource(R.string.library_scroll_style_bar),
                        ),
                        selectedIndex = styles.indexOf(libraryScrollStyle).coerceAtLeast(0),
                        onSelect = { AppSettings.setLibraryScrollStyle(styles[it]) },
                        modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
                    )
                }
            }
            row(filterNonMusicAudioTitle, "podcast", "recording", "voice") {
                SettingsRow(
                    icon = SfIcons.FilterAlt,
                    title = filterNonMusicAudioTitle,
                    subtitle = stringResource(R.string.filter_non_music_audio_subtitle),
                    trailing = {
                        ExpressiveSwitch(
                            checked = filterNonMusicAudio,
                            onCheckedChange = AppSettings::setFilterNonMusicAudio,
                        )
                    },
                    onClick = { AppSettings.setFilterNonMusicAudio(!filterNonMusicAudio) },
                )
            }
            if (filterNonMusicAudio) {
                val minDurTitle = stringResource(R.string.local_min_duration_title)
                val minDurLabel = if (localMusicMinDurationSec == 0) {
                    stringResource(R.string.local_min_duration_off)
                } else {
                    stringResource(R.string.local_min_duration_seconds, localMusicMinDurationSec)
                }
                row(minDurTitle, "duration", "short", "tolerance", "seconds", "recording") {
                    SliderRow(
                        icon = SfIcons.Clock,
                        title = minDurTitle,
                        subtitle = minDurLabel,
                        value = if (localMusicMinDurationSec == 0) {
                            stringResource(R.string.local_min_duration_off)
                        } else {
                            "${localMusicMinDurationSec}s"
                        },
                        sliderValue = localMusicMinDurationSec.toFloat(),
                        onSliderValue = { AppSettings.setLocalMusicMinDurationSec(it.roundToInt()) },
                        valueRange = 0f..AppSettings.MAX_LOCAL_MIN_DURATION_SEC.toFloat(),
                        steps = (AppSettings.MAX_LOCAL_MIN_DURATION_SEC / AppSettings.LOCAL_MIN_DURATION_STEP_SEC) - 1,
                    )
                }
            }
            val respectNomediaTitle = stringResource(R.string.local_respect_nomedia_title)
            row(respectNomediaTitle, "nomedia", "hidden", "scan", "folder", "skip") {
                SettingsRow(
                    icon = SfIcons.Folder,
                    title = respectNomediaTitle,
                    subtitle = stringResource(R.string.local_respect_nomedia_subtitle),
                    trailing = {
                        ExpressiveSwitch(
                            checked = localMusicRespectNomedia,
                            onCheckedChange = AppSettings::setLocalMusicRespectNomedia,
                        )
                    },
                    onClick = { AppSettings.setLocalMusicRespectNomedia(!localMusicRespectNomedia) },
                )
            }
            if (localMusicScanMode != app.shift.player.data.settings.LocalMusicScanMode.NOT_CONFIGURED) {
                val fullRescanTitle = stringResource(R.string.local_full_rescan)
                row(fullRescanTitle, "rescan", "refresh", "index", "local") {
                    SettingsRow(
                        icon = SfIcons.Cached,
                        title = fullRescanTitle,
                        subtitle = stringResource(R.string.local_refresh_index),
                        onClick = {
                            app.shift.player.data.LocalLibraryIndex.startScan(context, forceFull = true)
                        },
                    )
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    val allFilesIntent = remember(context) {
                        android.content.Intent(
                            android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            android.net.Uri.parse("package:${context.packageName}"),
                        )
                    }
                    val canOpenAllFiles = remember(context) {
                        allFilesIntent.resolveActivity(context.packageManager) != null
                    }
                    if (canOpenAllFiles) {
                        val allFilesGranted = android.os.Environment.isExternalStorageManager()
                        val allFilesTitle = stringResource(R.string.local_all_files_access_title)
                        row(allFilesTitle, "all files", "storage", "permission", "tags", "local") {
                            SettingsRow(
                                icon = SfIcons.Folder,
                                title = allFilesTitle,
                                subtitle = stringResource(
                                    if (allFilesGranted) R.string.local_all_files_access_granted
                                    else R.string.local_all_files_access_not_granted,
                                ),
                                onClick = { runCatching { context.startActivity(allFilesIntent) } },
                            )
                        }
                    }
                }
                val ignoredLocalUris by AppSettings.localMusicIgnoredUris.collectAsStateWithLifecycle()
                if (ignoredLocalUris.isNotEmpty()) {
                    val restoreTitle = stringResource(R.string.local_restore_hidden_songs)
                    row(restoreTitle, "hidden", "ignored", "restore", "local") {
                        SettingsRow(
                            icon = SfIcons.Cached,
                            title = restoreTitle,
                            subtitle = stringResource(R.string.local_restore_hidden_subtitle, ignoredLocalUris.size),
                            onClick = {
                                backupScope.launch {
                                    app.shift.player.data.LocalLibraryIndex.restoreHiddenSongs(context)
                                    android.widget.Toast.makeText(
                                        context,
                                        R.string.local_hidden_songs_restored,
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                        )
                    }
                }
                val clearLocalTitle = stringResource(R.string.local_clear_library)
                val isClearingLocal by app.shift.player.data.LocalLibraryIndex.clearing.collectAsStateWithLifecycle()
                row(clearLocalTitle, "clear", "reset", "local", "library") {
                    SettingsRow(
                        icon = SfIcons.DeleteSweep,
                        title = if (isClearingLocal) stringResource(R.string.local_clearing_library) else clearLocalTitle,
                        subtitle = stringResource(R.string.local_clear_library_confirm_message),
                        onClick = { if (!isClearingLocal) confirmClearLocalLibrary = true },
                    )
                }
            }
        }

        if (showLocalFolderPicker) {
            LocalFolderPickerDialog(
                initialMode = localMusicScanMode,
                initialFolders = localMusicFolders,
                initialExcludedFolders = localMusicExcludedFolders,
                onConfirm = { mode, folders, excluded ->
                    showLocalFolderPicker = false
                    AppSettings.setLocalMusicFolders(folders)
                    AppSettings.setLocalMusicExcludedFolders(excluded)
                    AppSettings.setLocalMusicScanMode(mode)
                    app.shift.player.data.LocalLibraryIndex.startScan(context, forceFull = false, restart = true)
                },
                onDismiss = { showLocalFolderPicker = false },
            )
        }

        if (confirmClearLocalLibrary) {
            val scheme = MaterialTheme.colorScheme
            AlertDialog(
                onDismissRequest = { confirmClearLocalLibrary = false },
                containerColor = scheme.surface,
                titleContentColor = scheme.onSurface,
                textContentColor = scheme.onSurfaceVariant,
                tonalElevation = 0.dp,
                title = { Text(stringResource(R.string.local_clear_library_confirm_title)) },
                text = { Text(stringResource(R.string.local_clear_library_confirm_message)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmClearLocalLibrary = false
                            backupScope.launch {
                                app.shift.player.data.LocalLibraryIndex.clearLibrary(context)
                            }
                        },
                        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                            contentColor = app.shift.player.ui.theme.AccentRed,
                        ),
                    ) {
                        Text(stringResource(R.string.local_clear_library))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { confirmClearLocalLibrary = false },
                        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                            contentColor = scheme.onSurface,
                        ),
                    ) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }

        if (shows(SettingsCategory.STORAGE)) {
            StorageSettingsSection(
                search = search,
                cacheLimitBytes = cacheLimitBytes,
                showCacheFolder = showCacheFolder,
                onRequestClearSongCache = { confirmClearSongCache = true },
            )
        }

        // Only in a build that carries the watch app — see app/build.gradle.kts.
        // On the main page it is listed with the categories; here it answers
        // a search.
        if (searching && watchAvailable) {
            SearchableSettingsGroup(search) {
                row(stringResource(R.string.wear_os_section), "watch", "wear os", "galaxy watch", "pixel watch", "install") {
                    WearOsSettingsRow(onClick = onWearOs)
                }
            }
        }

        if (shows(SettingsCategory.YOUR_DATA)) SearchableSettingsGroup(search, header = stringResource(R.string.your_data)) {
            val replayTitle = stringResource(R.string.replay)
            row(replayTitle, "stats", "history", "wrapped") {
                SettingsRow(
                    icon = SfIcons.BarChart,
                    title = replayTitle,
                    subtitle = stringResource(R.string.replay_subtitle),
                    onClick = onOpenReplay,
                )
            }
            val exportDataTitle = stringResource(R.string.export_data)
            row(exportDataTitle, "backup") {
                SettingsRow(
                    icon = SfIcons.FileUpload,
                    title = exportDataTitle,
                    subtitle = exportStatus ?: stringResource(R.string.export_data_subtitle),
                    onClick = { exportPicker.launch(Backup.suggestedName()) },
                )
            }
            val importDataTitle = stringResource(R.string.import_data)
            row(importDataTitle, "backup", "restore") {
                SettingsRow(
                    icon = SfIcons.FileDownload,
                    title = importDataTitle,
                    subtitle = importStatus ?: stringResource(R.string.import_data_subtitle),
                    onClick = { confirmImport = true },
                )
            }
            val driveBackupTitle = stringResource(R.string.drive_backup_title)
            row(driveBackupTitle, "backup", "restore", "google", "drive", "cloud", "sync") {
                DriveBackupSettingsRow(title = driveBackupTitle, onClick = onDriveBackup)
            }
            val resetStatsTitle = stringResource(R.string.reset_listening_stats)
            row(resetStatsTitle, "reset", "clear", "delete", "replay", "stats", "history") {
                SettingsRow(
                    icon = SfIcons.DeleteSweep,
                    title = resetStatsTitle,
                    subtitle = resetStatsStatus ?: stringResource(R.string.reset_listening_stats_subtitle),
                    onClick = {
                        resetLocalHistoryChecked = false
                        confirmResetStats = true
                    },
                )
            }
        }

        if (shows(SettingsCategory.DIAGNOSTICS)) {
            val exportTitle = stringResource(R.string.export_diagnostic_log)
            val reportError = stringResource(R.string.diagnostic_report_error)
            val diagnosticsScope = rememberCoroutineScope()
            val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
                if (uri != null) diagnosticsScope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use {
                                it.write(AppDiagnostics.report(context))
                            }
                        }
                    }
                    if (result.isFailure) Toast.makeText(context, reportError, Toast.LENGTH_SHORT).show()
                }
            }
            SearchableSettingsGroup(search, header = stringResource(R.string.diagnostics)) {
                row(exportTitle, "crash", "logs") {
                    SettingsRow(
                        icon = SfIcons.Download,
                        title = exportTitle,
                        onClick = {
                            runCatching { export.launch("shift-diagnostics.txt") }
                                .onFailure { Toast.makeText(context, reportError, Toast.LENGTH_SHORT).show() }
                        },
                    )
                }
            }
        }

        // No footer: it only restated the stop-on-close row's own subtitle,
        // which sits four rows above it and says the same thing in fewer words.
        if (shows(SettingsCategory.MISCELLANEOUS)) SearchableSettingsGroup(search, header = stringResource(R.string.miscellaneous)) {
            val playNextOnSwipeTitle = stringResource(R.string.play_next_on_swipe)
            row(playNextOnSwipeTitle, "swipe", "queue") {
                SettingsRow(
                    icon = SfIcons.PlaylistPlay,
                    title = playNextOnSwipeTitle,
                    subtitle = if (swipeToPlayNext) {
                        stringResource(R.string.swipe_plays_next)
                    } else {
                        stringResource(R.string.swipe_adds_to_queue)
                    },
                    trailing = {
                        ExpressiveSwitch(
                            checked = swipeToPlayNext,
                            onCheckedChange = AppSettings::setSwipeToPlayNext,
                        )
                    },
                    onClick = { AppSettings.setSwipeToPlayNext(!swipeToPlayNext) },
                )
            }
            val stopMusicOnCloseTitle = stringResource(R.string.stop_music_on_close)
            row(stopMusicOnCloseTitle, "notification", "background") {
                SettingsRow(
                    icon = SfIcons.MusicOff,
                    title = stopMusicOnCloseTitle,
                    subtitle = stringResource(R.string.stop_music_on_close_subtitle),
                    trailing = {
                        ExpressiveSwitch(
                            checked = stopOnTaskRemoved,
                            onCheckedChange = AppSettings::setStopOnTaskRemoved,
                        )
                    },
                    onClick = { AppSettings.setStopOnTaskRemoved(!stopOnTaskRemoved) },
                )
            }
            val hideStatusBarTitle = stringResource(R.string.hide_status_bar_in_player)
            row(hideStatusBarTitle, "status bar", "immersive", "fullscreen", "player") {
                SettingsRow(
                    icon = SfIcons.WebAssetOff,
                    title = hideStatusBarTitle,
                    subtitle = stringResource(R.string.hide_status_bar_in_player_subtitle),
                    trailing = {
                        ExpressiveSwitch(
                            checked = hideStatusBarInPlayer,
                            onCheckedChange = AppSettings::setHideStatusBarInPlayer,
                        )
                    },
                    onClick = { AppSettings.setHideStatusBarInPlayer(!hideStatusBarInPlayer) },
                )
            }
            val showQueueHistoryTitle = stringResource(R.string.show_queue_history)
            row(showQueueHistoryTitle, "player", "queue", "history", "previously played") {
                SettingsRow(
                    icon = SfIcons.History,
                    title = showQueueHistoryTitle,
                    subtitle = stringResource(R.string.show_queue_history_subtitle),
                    trailing = {
                        ExpressiveSwitch(
                            checked = showQueueHistory,
                            onCheckedChange = AppSettings::setShowQueueHistory,
                        )
                    },
                    onClick = { AppSettings.setShowQueueHistory(!showQueueHistory) },
                )
            }
            val hideSongStatusTitle = stringResource(R.string.hide_song_status)
            row(hideSongStatusTitle, "player", "playing from", "played by") {
                SettingsRow(
                    icon = SfIcons.VisibilityOff,
                    title = hideSongStatusTitle,
                    // The default layout and Stage never show it.
                    subtitle = nowPlayingLayoutLabel(NowPlayingLayout.VINYL) + ", " +
                        nowPlayingLayoutLabel(NowPlayingLayout.POSTER) + " · " +
                        stringResource(R.string.hide_song_status_subtitle),
                    trailing = {
                        ExpressiveSwitch(
                            checked = hideSongStatus,
                            onCheckedChange = AppSettings::setHideSongStatus,
                        )
                    },
                    onClick = { AppSettings.setHideSongStatus(!hideSongStatus) },
                )
            }
            val bestPartTitle = stringResource(R.string.show_best_part)
            row(bestPartTitle, "best part", "chorus", "skip", "replayed", "highlight") {
                SettingsRow(
                    icon = SfIcons.MusicNote,
                    title = bestPartTitle,
                    subtitle = stringResource(R.string.show_best_part_subtitle),
                    trailing = {
                        ExpressiveSwitch(
                            checked = bestPart,
                            onCheckedChange = AppSettings::setShowBestPart,
                        )
                    },
                    onClick = { AppSettings.setShowBestPart(!bestPart) },
                )
            }
            val showNerdStatsTitle = stringResource(R.string.show_nerd_stats)
            row(showNerdStatsTitle, "debug", "bitrate", "codec") {
                SettingsRow(
                    icon = SfIcons.BarChart,
                    title = showNerdStatsTitle,
                    subtitle = stringResource(R.string.show_nerd_stats_subtitle),
                    trailing = {
                        ExpressiveSwitch(
                            checked = nerdStats,
                            onCheckedChange = AppSettings::setShowNerdStats,
                        )
                    },
                    onClick = { AppSettings.setShowNerdStats(!nerdStats) },
                )
            }
        }

        if (shows(SettingsCategory.LANGUAGE)) SearchableSettingsGroup(search, header = stringResource(R.string.language)) {
            val appLanguageTitle = stringResource(R.string.app_language)
            row(appLanguageTitle, "locale", "translate") {
                val selectedLanguage = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
                    ?: Locale.getDefault().toLanguageTag()
                SettingsRow(
                    icon = SfIcons.Language,
                    title = appLanguageTitle,
                    subtitle = stringResource(languageDisplayNameRes(selectedLanguage)),
                    onClick = onAppLanguage,
                )
            }
        }

        if (section == SettingsCategory.CREDITS) {
            CreditsSection()
        } else if (searching) {
            CreditsSearchGroup(search = search, onOpenSection = onOpenSection)
        }

        // Read after every group above has had its turn at the query, which is
        // what makes this an accurate "nothing here" rather than a guess.
        if (searching && !search.anyMatch) {
            MessageState(stringResource(R.string.settings_search_empty, searchQuery))
        }

        // The version line is the page's colophon, not a setting: it belongs to
        // the whole list, so it goes when the list is narrowed to a few rows.
        if (section == null && searchQuery.isBlank()) {
            SettingsColophon(
                version = version,
                onOpenCredits = { onOpenSection(SettingsCategory.CREDITS) },
            )
        }
    }

    // Everything in the Cached songs folder goes with it, so say so first.
    if (confirmClearSongCache) {
        AlertDialog(
            onDismissRequest = { confirmClearSongCache = false },
            title = { Text(stringResource(R.string.clear_song_cache_title)) },
            text = { Text(stringResource(R.string.clear_song_cache_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearSongCache = false
                    AudioCache.clear {
                        Toast.makeText(context, context.getString(R.string.song_cache_cleared), Toast.LENGTH_SHORT).show()
                    }
                }) {
                    Text(stringResource(R.string.clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearSongCache = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (confirmResetDacSettings && dacAttached) {
        AlertDialog(
            onDismissRequest = { confirmResetDacSettings = false },
            title = { Text(stringResource(R.string.reset_dac_settings)) },
            text = { Text(stringResource(R.string.reset_dac_settings_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmResetDacSettings = false
                    BitPerfectOutput.resetSavedDacSettings(context)
                }) {
                    Text(stringResource(R.string.reset_dac_settings_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmResetDacSettings = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    // Deleting also turns Automix off: left on, its next analysis pass would
    // simply download the model again.
    // Asked before the picker opens rather than after a file is chosen: the
    // thing being confirmed is that this device's own history is about to be
    // thrown away, and that is true whichever file gets picked.
    if (confirmImport) {
        AlertDialog(
            onDismissRequest = { confirmImport = false },
            title = { Text(stringResource(R.string.import_backup_title)) },
            text = {
                Text(stringResource(R.string.import_backup_warning))
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmImport = false
                    importPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                }) {
                    Text(stringResource(R.string.choose_file))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmImport = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (confirmResetStats) {
        val resetDoneMessage = stringResource(R.string.reset_listening_stats_done)
        AlertDialog(
            onDismissRequest = { confirmResetStats = false },
            title = { Text(stringResource(R.string.reset_listening_stats_title)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(R.string.reset_listening_stats_warning))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { resetLocalHistoryChecked = !resetLocalHistoryChecked }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = resetLocalHistoryChecked,
                            onCheckedChange = { resetLocalHistoryChecked = it },
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.reset_listening_stats_include_local),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val includeLocal = resetLocalHistoryChecked
                    confirmResetStats = false
                    backupScope.launch {
                        app.shift.player.data.stats.ListeningRecorder.resetSession()
                        app.shift.player.data.stats.ListeningStats.clearAll()
                        withContext(Dispatchers.IO) {
                            app.shift.player.data.backup.ReplaySync.clearSynced(context)
                        }
                        if (includeLocal) {
                            app.shift.player.data.LocalPlayHistory.clear()
                        }
                        resetStatsStatus = resetDoneMessage
                    }
                }) {
                    Text(
                        text = stringResource(R.string.reset_listening_stats_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmResetStats = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showPerformanceWarning) {
        AlertDialog(
            onDismissRequest = { showPerformanceWarning = false },
            title = { Text(stringResource(R.string.high_performance_before_enabling)) },
            text = { Text(stringResource(R.string.high_performance_battery_warning)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPerformanceWarning = false
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                        val settingsIntent = intent.takeIf {
                            it.resolveActivity(context.packageManager) != null
                        } ?: Intent(Settings.ACTION_SETTINGS)
                        batterySettingsLauncher.launch(settingsIntent)
                    },
                ) {
                    Text(stringResource(R.string.open_battery_settings))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPerformanceWarning = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showPerformanceConfirmation) {
        AlertDialog(
            onDismissRequest = { showPerformanceConfirmation = false },
            title = { Text(stringResource(R.string.enable_high_performance_title)) },
            text = { Text(stringResource(R.string.enable_high_performance_confirmation)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPerformanceConfirmation = false
                        AppSettings.setHighPerformanceMode(true)
                    },
                ) {
                    Text(stringResource(R.string.enable))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPerformanceConfirmation = false }) {
                    Text(stringResource(R.string.not_yet))
                }
            },
        )
    }
    }
}

private class SettingsPrefs(
    val wifiQuality: AudioQuality,
    val cellularQuality: AudioQuality,
    val metered: Boolean?,
    val crossfade: Int,
    val playbackFadeMs: Int,
    val smartFade: Boolean,
    val automixPerformance: AutomixPerformanceMode,
    val skipSilence: Boolean,
    val sleepTimerFadeOut: Boolean,
    val dolbyAtmos: Boolean,
    val directSourceStream: Boolean,
    val spatialAudio: Boolean,
    val nerdStats: Boolean,
    val bestPart: Boolean,
    val reduceAnimation: Boolean,
    val reduceDynamicBlur: Boolean,
    val disableBlendEffects: Boolean,
    val lyricsBlur: Boolean,
    val signatureApiEnabled: Boolean,
    val signatureApiUrl: String,
    val fullBleedDetailArtwork: Boolean,
    val detailMeshBackground: Boolean,
    val nowPlayingLayout: app.shift.player.data.settings.NowPlayingLayout,
    val lyricsStyle: app.shift.player.data.settings.LyricsStyle,
    val showTotalDuration: Boolean,
    val syncedLyrics: Boolean,
    val hideLyricsPreview: Boolean,
    val lyricsSources: Set<app.shift.player.data.lyrics.LyricsSource>,
    val translationLanguage: String,
    val autoRomanizeLyrics: Boolean,
    val theme: ThemeMode,
    val appFont: AppFont,
    val bitPerfectMode: BitPerfectMode,
    val usbBitPerfectDriver: BitPerfectMode,
    val bitPerfectStatusState: androidx.compose.runtime.State<BitPerfectOutput.Status>,
    val bitPerfectReady: Boolean,
    val softwareVolumeState: androidx.compose.runtime.State<Float?>,
    val dacVolumeState: androidx.compose.runtime.State<app.shift.player.playback.audio.bitperfect.usb.UsbVolume.Snapshot?>,
    val usbHasHardwareVolume: Boolean,
    val fixedVolumeDevice: BitPerfectOutput.FixedVolumeDevice?,
    val convertForLimitedDac: Boolean,
    val playResetsShuffle: Boolean,
    val continueNextAlbum: Boolean,
    val outputStatusState: androidx.compose.runtime.State<AudioOutputStatus.Snapshot>,
    val playingFormatState: androidx.compose.runtime.State<app.shift.player.data.NerdStats.Snapshot?>,
    val cacheLimitBytes: Long,
    val showCacheFolder: Boolean,
    val downloadQuality: DownloadQuality,
    val wifiOnlyDownloads: Boolean,
    val downloadSaveMode: app.shift.player.data.settings.DownloadSaveMode,
    val downloadFolderUri: String?,
    val downloadTemplate: String,
    val downloadPlaylistTemplate: String,
    val stopOnTaskRemoved: Boolean,
    val hideStatusBarInPlayer: Boolean,
    val hideSongStatus: Boolean,
    val showQueueHistory: Boolean,
    val swipeToPlayNext: Boolean,
    val filterNonMusicAudio: Boolean,
    val localMusicFolderUri: String?,
    val localMusicScanMode: app.shift.player.data.settings.LocalMusicScanMode,
    val localMusicFolders: List<app.shift.player.data.settings.LocalScanFolder>,
    val localMusicExcludedFolders: List<app.shift.player.data.settings.LocalScanFolder>,
    val localLegacyScanMode: app.shift.player.data.settings.LocalLegacyScanMode,
    val libraryScrollStyle: app.shift.player.data.settings.LibraryScrollStyle,
    val localMusicLayout: app.shift.player.data.settings.LocalMusicLayout,
    val localMusicRespectNomedia: Boolean,
    val localMusicMinDurationSec: Int,
    val highPerformanceMode: Boolean,
    val performanceRefreshRate: Int,
    val partyState: androidx.compose.runtime.State<ListenTogether.State>,
) {
    val bitPerfectStatus by bitPerfectStatusState
    val softwareVolume by softwareVolumeState
    val dacVolume by dacVolumeState
    val outputStatus by outputStatusState
    val playingFormat by playingFormatState
    val party by partyState
}

@Composable
private fun rememberSettingsPrefs(): SettingsPrefs {
    val wifiQuality by AppSettings.audioQualityWifi.collectAsStateWithLifecycle()
    val cellularQuality by AppSettings.audioQualityCellular.collectAsStateWithLifecycle()
    val metered by AppSettings.meteredConnection.collectAsStateWithLifecycle()
    val crossfade by AppSettings.crossfadeSeconds.collectAsStateWithLifecycle()
    val playbackFadeMs by AppSettings.playbackFadeMs.collectAsStateWithLifecycle()
    val smartFade by AppSettings.smartFadeEnabled.collectAsStateWithLifecycle()
    val automixPerformance by AppSettings.automixPerformanceMode.collectAsStateWithLifecycle()
    val skipSilence by AppSettings.skipSilence.collectAsStateWithLifecycle()
    val sleepTimerFadeOut by AppSettings.sleepTimerFadeOut.collectAsStateWithLifecycle()
    val dolbyAtmos by AppSettings.dolbyAtmos.collectAsStateWithLifecycle()
    val directSourceStream by AppSettings.directSourceStream.collectAsStateWithLifecycle()
    val spatialAudio by AppSettings.spatialAudio.collectAsStateWithLifecycle()
    val nerdStats by AppSettings.showNerdStats.collectAsStateWithLifecycle()
    val bestPart by AppSettings.showBestPart.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val disableBlendEffects by AppSettings.disableBlendEffects.collectAsStateWithLifecycle()
    val lyricsBlur by AppSettings.lyricsBlur.collectAsStateWithLifecycle()
    val signatureApiEnabled by AppSettings.signatureApiEnabled.collectAsStateWithLifecycle()
    val signatureApiUrl by AppSettings.signatureApiUrl.collectAsStateWithLifecycle()
    val fullBleedDetailArtwork by AppSettings.fullBleedDetailArtwork.collectAsStateWithLifecycle()
    val detailMeshBackground by AppSettings.detailMeshBackground.collectAsStateWithLifecycle()
    val nowPlayingLayout by AppSettings.nowPlayingLayout.collectAsStateWithLifecycle()
    val lyricsStyle by AppSettings.lyricsStyle.collectAsStateWithLifecycle()
    val showTotalDuration by AppSettings.showTotalDuration.collectAsStateWithLifecycle()
    val syncedLyrics by AppSettings.syncedLyrics.collectAsStateWithLifecycle()
    val hideLyricsPreview by AppSettings.hideLyricsPreview.collectAsStateWithLifecycle()
    val lyricsSources by AppSettings.lyricsSources.collectAsStateWithLifecycle()
    val translationLanguage by AppSettings.translationLanguage.collectAsStateWithLifecycle()
    val autoRomanizeLyrics by AppSettings.autoRomanizeLyrics.collectAsStateWithLifecycle()
    val theme by AppSettings.themeMode.collectAsStateWithLifecycle()
    val appFont by AppSettings.appFont.collectAsStateWithLifecycle()
    val bitPerfectMode by AppSettings.bitPerfectMode.collectAsStateWithLifecycle()
    val usbBitPerfectDriver by AppSettings.usbBitPerfectDriver.collectAsStateWithLifecycle()
    val bitPerfectStatusState = BitPerfectOutput.status.collectAsStateWithLifecycle()
    val bitPerfectReady by BitPerfectOutput.ready.collectAsStateWithLifecycle()
    val softwareVolumeState = app.shift.player.playback.audio.bitperfect.DacVolume.softwareLevel.collectAsStateWithLifecycle()
    val dacVolumeState = BitPerfectOutput.hardwareVolume.collectAsStateWithLifecycle()
    val usbHasHardwareVolume by BitPerfectOutput.usbHasHardwareVolume.collectAsStateWithLifecycle()
    val fixedVolumeDevice by BitPerfectOutput.fixedVolumeDevice.collectAsStateWithLifecycle()
    val convertForLimitedDac by AppSettings.convertForLimitedDac.collectAsStateWithLifecycle()
    val playResetsShuffle by AppSettings.playResetsShuffle.collectAsStateWithLifecycle()
    val continueNextAlbum by AppSettings.continueNextAlbum.collectAsStateWithLifecycle()
    val outputStatusState = AudioOutputStatus.current.collectAsStateWithLifecycle()
    val playingFormatState = NerdStats.current.collectAsStateWithLifecycle()
    val cacheLimitBytes by AppSettings.audioCacheLimitBytes.collectAsStateWithLifecycle()
    val showCacheFolder by AppSettings.showCacheFolder.collectAsStateWithLifecycle()
    val downloadQuality by AppSettings.downloadQuality.collectAsStateWithLifecycle()
    val wifiOnlyDownloads by AppSettings.wifiOnlyDownloads.collectAsStateWithLifecycle()
    val downloadSaveMode by AppSettings.downloadSaveMode.collectAsStateWithLifecycle()
    val downloadFolderUri by AppSettings.downloadFolderUri.collectAsStateWithLifecycle()
    val downloadTemplate by AppSettings.downloadTemplate.collectAsStateWithLifecycle()
    val downloadPlaylistTemplate by AppSettings.downloadPlaylistTemplate.collectAsStateWithLifecycle()
    val stopOnTaskRemoved by AppSettings.stopOnTaskRemoved.collectAsStateWithLifecycle()
    val hideStatusBarInPlayer by AppSettings.hideStatusBarInPlayer.collectAsStateWithLifecycle()
    val hideSongStatus by AppSettings.hideSongStatus.collectAsStateWithLifecycle()
    val showQueueHistory by AppSettings.showQueueHistory.collectAsStateWithLifecycle()
    val swipeToPlayNext by AppSettings.swipeToPlayNext.collectAsStateWithLifecycle()
    val filterNonMusicAudio by AppSettings.filterNonMusicAudio.collectAsStateWithLifecycle()
    val localMusicFolderUri by AppSettings.localMusicFolderUri.collectAsStateWithLifecycle()
    val localMusicScanMode by AppSettings.localMusicScanMode.collectAsStateWithLifecycle()
    val localMusicFolders by AppSettings.localMusicFolders.collectAsStateWithLifecycle()
    val localMusicExcludedFolders by AppSettings.localMusicExcludedFolders.collectAsStateWithLifecycle()
    val localLegacyScanMode by AppSettings.localLegacyScanMode.collectAsStateWithLifecycle()
    val libraryScrollStyle by AppSettings.libraryScrollStyle.collectAsStateWithLifecycle()
    val localMusicLayout by AppSettings.localMusicLayout.collectAsStateWithLifecycle()
    val localMusicRespectNomedia by AppSettings.localMusicRespectNomedia.collectAsStateWithLifecycle()
    val localMusicMinDurationSec by AppSettings.localMusicMinDurationSec.collectAsStateWithLifecycle()
    val highPerformanceMode by AppSettings.highPerformanceMode.collectAsStateWithLifecycle()
    val performanceRefreshRate by AppSettings.performanceRefreshRate.collectAsStateWithLifecycle()
    val partyState = ListenTogether.state.collectAsStateWithLifecycle()
    return SettingsPrefs(
        wifiQuality = wifiQuality,
        cellularQuality = cellularQuality,
        metered = metered,
        crossfade = crossfade,
        playbackFadeMs = playbackFadeMs,
        smartFade = smartFade,
        automixPerformance = automixPerformance,
        skipSilence = skipSilence,
        sleepTimerFadeOut = sleepTimerFadeOut,
        dolbyAtmos = dolbyAtmos,
        directSourceStream = directSourceStream,
        spatialAudio = spatialAudio,
        nerdStats = nerdStats,
        bestPart = bestPart,
        reduceAnimation = reduceAnimation,
        reduceDynamicBlur = reduceDynamicBlur,
        disableBlendEffects = disableBlendEffects,
        lyricsBlur = lyricsBlur,
        signatureApiEnabled = signatureApiEnabled,
        signatureApiUrl = signatureApiUrl,
        fullBleedDetailArtwork = fullBleedDetailArtwork,
        detailMeshBackground = detailMeshBackground,
        nowPlayingLayout = nowPlayingLayout,
        lyricsStyle = lyricsStyle,
        showTotalDuration = showTotalDuration,
        syncedLyrics = syncedLyrics,
        hideLyricsPreview = hideLyricsPreview,
        lyricsSources = lyricsSources,
        translationLanguage = translationLanguage,
        autoRomanizeLyrics = autoRomanizeLyrics,
        theme = theme,
        appFont = appFont,
        bitPerfectMode = bitPerfectMode,
        usbBitPerfectDriver = usbBitPerfectDriver,
        bitPerfectStatusState = bitPerfectStatusState,
        bitPerfectReady = bitPerfectReady,
        softwareVolumeState = softwareVolumeState,
        dacVolumeState = dacVolumeState,
        usbHasHardwareVolume = usbHasHardwareVolume,
        fixedVolumeDevice = fixedVolumeDevice,
        convertForLimitedDac = convertForLimitedDac,
        playResetsShuffle = playResetsShuffle,
        continueNextAlbum = continueNextAlbum,
        outputStatusState = outputStatusState,
        playingFormatState = playingFormatState,
        cacheLimitBytes = cacheLimitBytes,
        showCacheFolder = showCacheFolder,
        downloadQuality = downloadQuality,
        wifiOnlyDownloads = wifiOnlyDownloads,
        downloadSaveMode = downloadSaveMode,
        downloadFolderUri = downloadFolderUri,
        downloadTemplate = downloadTemplate,
        downloadPlaylistTemplate = downloadPlaylistTemplate,
        stopOnTaskRemoved = stopOnTaskRemoved,
        hideStatusBarInPlayer = hideStatusBarInPlayer,
        hideSongStatus = hideSongStatus,
        showQueueHistory = showQueueHistory,
        swipeToPlayNext = swipeToPlayNext,
        filterNonMusicAudio = filterNonMusicAudio,
        localMusicFolderUri = localMusicFolderUri,
        localMusicScanMode = localMusicScanMode,
        localMusicFolders = localMusicFolders,
        localMusicExcludedFolders = localMusicExcludedFolders,
        localLegacyScanMode = localLegacyScanMode,
        libraryScrollStyle = libraryScrollStyle,
        localMusicLayout = localMusicLayout,
        localMusicRespectNomedia = localMusicRespectNomedia,
        localMusicMinDurationSec = localMusicMinDurationSec,
        highPerformanceMode = highPerformanceMode,
        performanceRefreshRate = performanceRefreshRate,
        partyState = partyState,
    )
}

/** "3 months of listening" — the unit a backup is actually measured in. */
internal fun Context.countOfMonths(months: Int): String = if (months == 0) {
    getString(R.string.no_listening_history)
} else {
    resources.getQuantityString(R.plurals.listening_month_count, months, months)
}

@Composable
private fun AudioQuality.localizedLabel(): String = stringResource(
    when (this) {
        AudioQuality.LOW -> R.string.low
        AudioQuality.MEDIUM -> R.string.medium
        AudioQuality.HIGH -> R.string.high
        AudioQuality.LOSSLESS -> R.string.lossless
    },
)

@Composable
private fun DownloadQuality.localizedLabel(): String = stringResource(
    when (this) {
        DownloadQuality.STANDARD -> R.string.standard
        DownloadQuality.HIGH -> R.string.high
        DownloadQuality.LOSSLESS -> R.string.lossless
    },
)

@Composable
private fun ReplayGainSettingsControls(bitPerfectReady: Boolean) {
    val mode by AppSettings.replayGainMode.collectAsStateWithLifecycle()
    val preampDb by AppSettings.replayGainPreampDb.collectAsStateWithLifecycle()
    val preventClipping by AppSettings.replayGainPreventClipping.collectAsStateWithLifecycle()
    val modes = listOf(
        app.shift.player.data.settings.ReplayGainMode.OFF,
        app.shift.player.data.settings.ReplayGainMode.TRACK,
        app.shift.player.data.settings.ReplayGainMode.ALBUM,
        app.shift.player.data.settings.ReplayGainMode.SMART,
    )
    val labels = listOf(
        stringResource(R.string.replaygain_mode_off),
        stringResource(R.string.replaygain_mode_track),
        stringResource(R.string.replaygain_mode_album),
        stringResource(R.string.replaygain_mode_smart),
    )
    BypassedByBitPerfect(bitPerfectReady) {
        Column(Modifier.fillMaxWidth()) {
            SettingsRow(
                icon = SfIcons.GraphicEq,
                title = stringResource(R.string.replaygain_title),
                subtitle = stringResource(R.string.replaygain_subtitle),
            )
            SegmentedControl(
                options = labels,
                selectedIndex = modes.indexOf(mode).coerceAtLeast(0),
                onSelect = { AppSettings.setReplayGainMode(modes[it]) },
                modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
            )
            if (mode != app.shift.player.data.settings.ReplayGainMode.OFF) {
                val formattedPreamp = if (preampDb >= 0f) {
                    String.format(java.util.Locale.US, "+%.1f dB", preampDb)
                } else {
                    String.format(java.util.Locale.US, "%.1f dB", preampDb)
                }
                SliderRow(
                    icon = SfIcons.Tune,
                    title = stringResource(R.string.replaygain_preamp),
                    subtitle = stringResource(R.string.replaygain_preamp_subtitle),
                    value = formattedPreamp,
                    sliderValue = preampDb,
                    onSliderValue = AppSettings::setReplayGainPreampDb,
                    valueRange = -6f..6f,
                    steps = 23,
                )
                SettingsSubRow(
                    icon = SfIcons.VolumeUp,
                    title = stringResource(R.string.replaygain_prevent_clipping),
                    subtitle = stringResource(R.string.replaygain_prevent_clipping_subtitle),
                    checked = preventClipping,
                    onCheckedChange = AppSettings::setReplayGainPreventClipping,
                    titleMaxLines = 2,
                )
            }
        }
    }
}

/**
 * Appearance's page, in sections. Kept apart from [SettingsScreen], which has no DEX
 * register to spare: each [SearchableSettingsGroup] is inline. Typing "appearance" into
 * the search still finds every row (its `page`).
 */
@Composable
private fun AppearanceSettings(
    prefs: SettingsPrefs,
    search: SettingsSearch,
    searching: Boolean,
    onOpenChoice: (SettingsChoiceKind) -> Unit,
    onEditSignatureApi: () -> Unit,
    onLyricsSources: () -> Unit,
    onTranslationLanguage: () -> Unit,
) = with(prefs) {
    val page = stringResource(R.string.appearance)
    SearchableSettingsGroup(search, header = stringResource(R.string.settings_section_theme), page = page, keepHeader = true) {
        val themeTitle = stringResource(R.string.theme)
        row(themeTitle, "dark mode", "light mode") {
            SettingsRow(icon = Icons.Rounded.Brightness4, title = themeTitle)
            ExpressiveChoice(
                options = ThemeMode.entries.map { it.localizedLabel() },
                selectedIndex = ThemeMode.entries.indexOf(theme),
                onSelect = { AppSettings.setThemeMode(ThemeMode.entries[it]) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        colourRows()
        val fontTitle = stringResource(R.string.font)
        row(fontTitle, "typeface", "google sans", "legacy") {
            SettingsRow(
                icon = SfIcons.Font,
                title = fontTitle,
                // The rest of the app has a typeface of its own.
                subtitle = stringResource(R.string.used_in_now_playing),
                value = appFont.localizedLabel(),
                onClick = { onOpenChoice(SettingsChoiceKind.FONT) },
            )
        }
    }
    SearchableSettingsGroup(search, header = stringResource(R.string.now_playing), page = page, keepHeader = true) {
        val layoutTitle = stringResource(R.string.now_playing_layout)
        row(layoutTitle, "player", "skin", "vinyl", "poster", "stage", "default") {
            SettingsRow(
                icon = SfIcons.Appearance,
                title = layoutTitle,
                subtitle = nowPlayingLayoutLabel(nowPlayingLayout),
                onClick = { onOpenChoice(SettingsChoiceKind.NOW_PLAYING_LAYOUT) },
            )
        }
        if (searching) {
            val defaultOptions = listOf(
                R.string.full_screen_cover_art to listOf("artwork", "cover", "player", "default"),
                R.string.player_theme to listOf("theme", "player", "default"),
            )
            for ((option, keywords) in defaultOptions) {
                val label = stringResource(option)
                row(label, *keywords.toTypedArray()) {
                    SettingsRow(
                        icon = SfIcons.Appearance,
                        title = label,
                        subtitle = nowPlayingLayoutLabel(NowPlayingLayout.DEFAULT),
                        onClick = { onOpenChoice(SettingsChoiceKind.DEFAULT_LAYOUT_SETTINGS) },
                    )
                }
            }
            val vinylTitle = stringResource(R.string.vinyl_appearance)
            row(vinylTitle, "vinyl", "record", "color", "finish", "disc", "pinwheel", "gold") {
                SettingsRow(
                    icon = SfIcons.Appearance,
                    title = vinylTitle,
                    subtitle = nowPlayingLayoutLabel(NowPlayingLayout.VINYL),
                    onClick = { onOpenChoice(SettingsChoiceKind.VINYL_APPEARANCE) },
                )
            }
            val posterVisTitle = stringResource(R.string.poster_visualizer)
            row(posterVisTitle, "poster", "visualizer", "bars", "equalizer", "spectrum") {
                SettingsRow(
                    icon = SfIcons.Appearance,
                    title = posterVisTitle,
                    subtitle = nowPlayingLayoutLabel(NowPlayingLayout.POSTER),
                    onClick = { onOpenChoice(SettingsChoiceKind.POSTER_LAYOUT_SETTINGS) },
                )
            }
            val posterInteractiveLyricsTitle = stringResource(R.string.poster_interactive_lyrics)
            row(posterInteractiveLyricsTitle, "poster", "interactive", "lyrics", "animated", "spotlight") {
                SettingsRow(
                    icon = SfIcons.AutoAwesome,
                    title = posterInteractiveLyricsTitle,
                    subtitle = nowPlayingLayoutLabel(NowPlayingLayout.POSTER),
                    onClick = { onOpenChoice(SettingsChoiceKind.POSTER_LAYOUT_SETTINGS) },
                )
            }
            for ((layout, page) in listOf(
                NowPlayingLayout.DEFAULT to SettingsChoiceKind.DEFAULT_LAYOUT_SETTINGS,
                NowPlayingLayout.VINYL to SettingsChoiceKind.VINYL_LAYOUT_SETTINGS,
                NowPlayingLayout.POSTER to SettingsChoiceKind.POSTER_LAYOUT_SETTINGS,
                NowPlayingLayout.STAGE to SettingsChoiceKind.STAGE_LAYOUT_SETTINGS,
            )) {
                val label = stringResource(R.string.hide_volume_bar)
                val skin = nowPlayingLayoutLabel(layout)
                row(label, skin, "$label $skin", "$skin $label", "volume") {
                    SettingsRow(
                        icon = SfIcons.VolumeOff,
                        title = label,
                        subtitle = skin,
                        onClick = { onOpenChoice(page) },
                    )
                }
                val audioInfoLabel = stringResource(R.string.show_audio_info)
                row(audioInfoLabel, skin, stringResource(R.string.audio_info_under_bar), "flac", "bitrate", "sample rate", "bit depth", "channels", "lossless") {
                    SettingsRow(
                        icon = SfIcons.GraphicEq,
                        title = audioInfoLabel,
                        subtitle = skin,
                        onClick = { onOpenChoice(page) },
                    )
                }
            }
            val amoledPlayerLabel = stringResource(R.string.player_amoled_black)
            row(amoledPlayerLabel, "amoled", "oled", "black", "player", "now playing") {
                SettingsRow(
                    icon = SfIcons.Appearance,
                    title = amoledPlayerLabel,
                    subtitle = stringResource(R.string.player_amoled_black_subtitle),
                    onClick = { onOpenChoice(SettingsChoiceKind.NOW_PLAYING_LAYOUT) },
                )
            }
            val stageDiffuseLabel = stringResource(R.string.stage_diffuse_background)
            row(stageDiffuseLabel, "stage", "diffuse", "blur", "background", "glow", "amoled") {
                SettingsRow(
                    icon = SfIcons.Gradient,
                    title = stageDiffuseLabel,
                    subtitle = nowPlayingLayoutLabel(NowPlayingLayout.STAGE),
                    onClick = { onOpenChoice(SettingsChoiceKind.STAGE_LAYOUT_SETTINGS) },
                )
            }
        }
        val keepScreenOnTitle = stringResource(R.string.keep_screen_on)
        row(keepScreenOnTitle, "awake", "sleep", "timeout", "display", "now playing", "screen") {
            KeepScreenOnSettingsRow(keepScreenOnTitle)
        }
        val showTotalDurationTitle = stringResource(R.string.show_total_duration)
        row(showTotalDurationTitle, "seek bar", "remaining time", "duration", "song length") {
            SettingsRow(
                icon = SfIcons.Clock,
                title = showTotalDurationTitle,
                subtitle = stringResource(R.string.show_total_duration_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = showTotalDuration,
                        onCheckedChange = AppSettings::setShowTotalDuration,
                    )
                },
                onClick = { AppSettings.setShowTotalDuration(!showTotalDuration) },
            )
        }
        // One call, no locals: the rows and their state live in appleMusicRows.
        appleMusicRows(onOpenChoice)
    }
    SearchableSettingsGroup(search, header = stringResource(R.string.settings_section_lyrics), page = page, keepHeader = true) {
        val syncedLyricsTitle = stringResource(R.string.synced_lyrics)
        // Carries the keywords of the rows that only appear once it is on,
        // so searching "lrclib" or "translation" while off still finds the toggle.
        row(syncedLyricsTitle, "lyrics", "translation", "lrclib", "poster") {
            SettingsRow(
                icon = SfIcons.Notes,
                title = syncedLyricsTitle,
                subtitle = stringResource(R.string.synced_lyrics_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = syncedLyrics,
                        onCheckedChange = AppSettings::setSyncedLyrics,
                    )
                },
                onClick = { AppSettings.setSyncedLyrics(!syncedLyrics) },
            )
        }
        if (syncedLyrics) {
            val hideLyricsTitle = stringResource(R.string.hide_lyrics_preview)
            row(hideLyricsTitle, "lyrics", "hide", "preview") {
                SettingsRow(
                    icon = SfIcons.VisibilityOff,
                    title = hideLyricsTitle,
                    subtitle = stringResource(R.string.hide_lyrics_preview_subtitle),
                    trailing = {
                        ExpressiveSwitch(
                            checked = hideLyricsPreview,
                            onCheckedChange = AppSettings::setHideLyricsPreview,
                        )
                    },
                    onClick = { AppSettings.setHideLyricsPreview(!hideLyricsPreview) },
                )
            }
        }
        val lyricsStyleTitle = stringResource(R.string.lyrics_style)
        row(lyricsStyleTitle, "lyrics", "motion", "karaoke") {
            SettingsRow(
                icon = SfIcons.MusicNote,
                title = lyricsStyleTitle,
                subtitle = lyricsStyleLabel(lyricsStyle),
                onClick = { onOpenChoice(SettingsChoiceKind.LYRICS_STYLE) },
            )
        }
        val lyricsAppearanceTitle = stringResource(R.string.wd_lyrics_appearance)
        row(lyricsAppearanceTitle, "lyrics", "windiffuse", "size", "glow", "shadow", "alignment", "offset", "album") {
            SettingsRow(
                icon = SfIcons.Appearance,
                title = lyricsAppearanceTitle,
                subtitle = stringResource(R.string.wd_lyrics_appearance_subtitle),
                trailing = { Chevron() },
                onClick = { onOpenChoice(SettingsChoiceKind.LYRICS_APPEARANCE) },
            )
        }
        // Nothing to choose between while the feature is off, and the
        // sources are third-party services being reached on the user's
        // connection — which is the part worth being able to narrow.
        if (syncedLyrics) {
            val lyricsBlurTitle = stringResource(R.string.blur_unfocused_lyrics)
            row(lyricsBlurTitle, "lyrics", "blur") {
                SettingsRow(
                    icon = SfIcons.BlurOn,
                    title = lyricsBlurTitle,
                    subtitle = stringResource(R.string.blur_unfocused_lyrics_subtitle),
                    trailing = {
                        ExpressiveSwitch(
                            checked = lyricsBlur,
                            onCheckedChange = AppSettings::setLyricsBlur,
                        )
                    },
                    onClick = { AppSettings.setLyricsBlur(!lyricsBlur) },
                )
            }
            val lyricsSourcesTitle = stringResource(R.string.lyrics_sources)
            row(lyricsSourcesTitle, "lyrics", "lrclib") {
                SettingsRow(
                    icon = SfIcons.Language,
                    title = lyricsSourcesTitle,
                    subtitle = lyricsSources
                        .sortedBy { it.ordinal }
                        .joinToString(", ") { it.label }
                        .ifEmpty { stringResource(R.string.no_lyrics_sources_enabled) },
                    trailing = { Chevron() },
                    onClick = onLyricsSources,
                )
            }
            val translationLanguageTitle = stringResource(R.string.translation_language)
            row(translationLanguageTitle, "lyrics", "translate") {
                SettingsRow(
                    icon = SfIcons.Translate,
                    title = translationLanguageTitle,
                    subtitle = if (translationLanguage.isBlank()) {
                        stringResource(R.string.translation_language_subtitle)
                    } else {
                        translationLanguageName(
                            translationLanguage,
                            AppCompatDelegate.getApplicationLocales().get(0) ?: Locale.getDefault(),
                        )
                    },
                    trailing = { Chevron() },
                    onClick = onTranslationLanguage,
                )
            }
            val autoRomanizeTitle = stringResource(R.string.auto_romanize_lyrics)
            row(autoRomanizeTitle, "lyrics", "romanize", "pronunciation") {
                SettingsRow(
                    icon = SfIcons.Language,
                    title = autoRomanizeTitle,
                    subtitle = stringResource(R.string.auto_romanize_lyrics_subtitle),
                    trailing = {
                        ExpressiveSwitch(
                            checked = autoRomanizeLyrics,
                            onCheckedChange = AppSettings::setAutoRomanizeLyrics,
                        )
                    },
                    onClick = { AppSettings.setAutoRomanizeLyrics(!autoRomanizeLyrics) },
                )
            }
        }
    }
    SearchableSettingsGroup(search, header = stringResource(R.string.settings_section_pages), page = page, keepHeader = true) {
        barTabRows()
        // Listed at every width: the page itself keeps the framed sleeve
        // wherever a square the window's width wouldn't fit — see
        // [ReleaseHeader].
        val fullScreenDetailCoverTitle = stringResource(R.string.full_screen_detail_cover)
        row(fullScreenDetailCoverTitle, "artwork", "album", "playlist", "cover") {
            SettingsRow(
                icon = SfIcons.Fullscreen,
                title = fullScreenDetailCoverTitle,
                subtitle = stringResource(R.string.full_screen_detail_cover_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = fullBleedDetailArtwork,
                        onCheckedChange = AppSettings::setFullBleedDetailArtwork,
                    )
                },
                onClick = { AppSettings.setFullBleedDetailArtwork(!fullBleedDetailArtwork) },
            )
        }
        val detailMeshBackgroundTitle = stringResource(R.string.detail_mesh_background)
        row(detailMeshBackgroundTitle, "mesh", "artwork", "album", "artist", "gradient", "blend") {
            SettingsRow(
                icon = SfIcons.Gradient,
                title = detailMeshBackgroundTitle,
                subtitle = stringResource(R.string.detail_mesh_background_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = detailMeshBackground,
                        onCheckedChange = AppSettings::setDetailMeshBackground,
                    )
                },
                onClick = { AppSettings.setDetailMeshBackground(!detailMeshBackground) },
            )
        }
        val artistSignaturesTitle = stringResource(R.string.artist_signatures)
        row(artistSignaturesTitle, "signature", "artist", "logo") {
            SettingsRow(
                icon = SfIcons.Draw,
                title = artistSignaturesTitle,
                subtitle = stringResource(R.string.artist_signatures_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = signatureApiEnabled,
                        onCheckedChange = AppSettings::setSignatureApiEnabled,
                    )
                },
                onClick = { AppSettings.setSignatureApiEnabled(!signatureApiEnabled) },
            )
        }
        if (signatureApiEnabled) {
            val signatureUrlTitle = stringResource(R.string.artist_signatures_url)
            row(signatureUrlTitle, "signature", "api", "url", divided = false) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onEditSignatureApi)
                        .padding(start = TEXT_INSET, end = ROW_INSET, top = 4.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = signatureApiUrl.ifBlank {
                            stringResource(R.string.artist_signatures_unconfigured)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(16.dp))
                    Chevron()
                }
            }
        }
    }
    SearchableSettingsGroup(search, header = stringResource(R.string.settings_section_motion), page = page, keepHeader = true) {
        val reduceAnimationTitle = stringResource(R.string.reduce_animation)
        row(reduceAnimationTitle, "motion") {
            SettingsRow(
                icon = SfIcons.MotionPhotosOff,
                title = reduceAnimationTitle,
                subtitle = stringResource(R.string.reduce_animation_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = reduceAnimation,
                        onCheckedChange = AppSettings::setReduceAnimation,
                    )
                },
                onClick = { AppSettings.setReduceAnimation(!reduceAnimation) },
            )
        }
        val reduceDynamicBlurTitle = stringResource(R.string.reduce_dynamic_blur)
        row(reduceDynamicBlurTitle, "blur", "performance") {
            SettingsRow(
                icon = SfIcons.BlurOff,
                title = reduceDynamicBlurTitle,
                subtitle = stringResource(R.string.reduce_dynamic_blur_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = reduceDynamicBlur,
                        onCheckedChange = AppSettings::setReduceDynamicBlur,
                    )
                },
                onClick = { AppSettings.setReduceDynamicBlur(!reduceDynamicBlur) },
            )
        }
        val disableBlendEffectsTitle = stringResource(R.string.disable_blend_effects)
        row(disableBlendEffectsTitle, "blend", "blending", "colour", "color", "tint", "player", "menu") {
            SettingsRow(
                icon = SfIcons.Gradient,
                title = disableBlendEffectsTitle,
                subtitle = stringResource(R.string.disable_blend_effects_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = disableBlendEffects,
                        onCheckedChange = AppSettings::setDisableBlendEffects,
                    )
                },
                onClick = { AppSettings.setDisableBlendEffects(!disableBlendEffects) },
            )
        }
    }
}

/**
 * Playback's page, in sections; apart from [SettingsScreen] for the same reason as
 * [AppearanceSettings].
 */
@Composable
private fun PlaybackSettings(
    prefs: SettingsPrefs,
    search: SettingsSearch,
    onOpenChoice: (SettingsChoiceKind) -> Unit,
    onEqualizer: () -> Unit,
) = with(prefs) {
    val page = stringResource(R.string.playback)
    val playingDolbyAtmos = playingFormat?.isDolbyAtmos == true
    SearchableSettingsGroup(search, header = stringResource(R.string.settings_group_sound), page = page, keepHeader = true, footer = stringResource(R.string.bit_perfect_bypassed_footer).takeIf { bitPerfectReady }) {
        // The system panel is not listed here as well. A device with a
        // Dolby or Dirac panel has something Shift cannot reproduce and
        // keeps its row — but one level in, at the foot of the equaliser
        // screen, rather than as a second equaliser entry alongside ours.
        val equalizerTitle = stringResource(R.string.equalizer)
        row(equalizerTitle, "eq", "bass", "treble") {
            BypassedByBitPerfect(bitPerfectReady) {
                SettingsRow(
                    icon = SfIcons.Tune,
                    title = equalizerTitle,
                    subtitle = stringResource(R.string.equalizer_subtitle),
                    onClick = onEqualizer,
                )
            }
        }
        val spatialAudioTitle = stringResource(R.string.spatial_audio)
        row(spatialAudioTitle, "surround", "3d") {
            BypassedByBitPerfect(bitPerfectReady) {
                SettingsRow(
                    icon = SfIcons.SurroundSound,
                    title = spatialAudioTitle,
                    // Widening a JOC stream would fight the object-based mix
                    // Dolby has already spatialized, so the service holds this
                    // off for the duration of an Atmos track — see
                    // `PlaybackService.applySpatialAudioEnabled`. Said on the
                    // row because the switch stays where the listener left it,
                    // and a switch reading "on" over an effect that is not
                    // running is the same silent lie the equaliser screen used
                    // to tell.
                    subtitle = if (playingDolbyAtmos) {
                        stringResource(R.string.spatial_audio_atmos_subtitle)
                    } else {
                        stringResource(R.string.spatial_audio_subtitle)
                    },
                    trailing = {
                        ExpressiveSwitch(
                            checked = spatialAudio,
                            onCheckedChange = AppSettings::setSpatialAudio,
                        )
                    },
                    onClick = { AppSettings.setSpatialAudio(!spatialAudio) },
                )
            }
        }
        val replayGainTitle = stringResource(R.string.replaygain_title)
        row(replayGainTitle, "replaygain", "gain", "preamp", "clipping", "local", "album", "track", "volume") {
            ReplayGainSettingsControls(bitPerfectReady = bitPerfectReady)
        }
    }
    SearchableSettingsGroup(search, header = stringResource(R.string.settings_section_transitions), page = page, keepHeader = true, footer = stringResource(R.string.bit_perfect_bypassed_footer).takeIf { bitPerfectReady }) {
        // Automix decides its own length from each pair of tracks —
        // tempo, key, structure — so it replaces the manual slider rather
        // than needing it set to anything first.
        if (!smartFade) {
            val crossfadeTitle = stringResource(R.string.crossfade)
            row(crossfadeTitle, "fade", "gapless") {
                BypassedByBitPerfect(bitPerfectReady) {
                    SliderRow(
                        icon = SfIcons.Waves,
                        title = crossfadeTitle,
                        subtitle = stringResource(R.string.crossfade_subtitle),
                        value = if (crossfade == 0) stringResource(R.string.off) else "${crossfade}s",
                        sliderValue = crossfade.toFloat(),
                        onSliderValue = { AppSettings.setCrossfadeSeconds(it.roundToInt()) },
                        valueRange = 0f..12f,
                        steps = 11,
                    )
                }
            }
        }
        val automixTitle = stringResource(R.string.automix)
        val artTransitionTitle = stringResource(R.string.automix_art_transition)
        val miniArtTransitionTitle = stringResource(R.string.automix_mini_art_transition)
        row(
            automixTitle, "crossfade", "smart fade", "mix",
            artTransitionTitle.takeIf { smartFade }, miniArtTransitionTitle.takeIf { smartFade },
        ) {
            BypassedByBitPerfect(bitPerfectReady) {
                AutomixSettingsRow(title = automixTitle, on = smartFade)
                if (smartFade) {
                    val artwork by AppSettings.autoMixArtwork.collectAsStateWithLifecycle()
                    SettingsSubRow(
                        icon = SfIcons.Animation,
                        title = artTransitionTitle,
                        subtitle = stringResource(R.string.automix_art_transition_subtitle),
                        checked = artwork.artTransition,
                        onCheckedChange = AppSettings::setAutoMixArtTransition,
                        enabled = !bitPerfectReady,
                        subtitleEndPadding = 12.dp,
                    )
                    SettingsSubRow(
                        icon = SfIcons.Animation,
                        title = miniArtTransitionTitle,
                        subtitle = stringResource(R.string.automix_mini_art_transition_subtitle),
                        checked = artwork.miniPlayerTransition,
                        onCheckedChange = AppSettings::setAutoMixMiniPlayerTransition,
                        enabled = !bitPerfectReady,
                        titleMaxLines = 2,
                        subtitleEndPadding = 12.dp,
                    )
                }
            }
        }
        val automixPerformanceTitle = stringResource(R.string.automix_performance)
        row(automixPerformanceTitle, "cpu", "battery") {
            BypassedByBitPerfect(bitPerfectReady) {
                SettingsRow(
                    icon = SfIcons.Tune,
                    title = automixPerformanceTitle,
                    subtitle = stringResource(R.string.automix_performance_subtitle),
                    value = automixPerformance.localizedLabel(),
                    onClick = { onOpenChoice(SettingsChoiceKind.AUTOMIX_PERFORMANCE) },
                )
            }
        }
        val playbackFadeTitle = stringResource(R.string.playback_fade)
        row(playbackFadeTitle, "fade", "play", "pause", "skip", "next", "previous") {
            BypassedByBitPerfect(bitPerfectReady) {
                SliderRow(
                    icon = SfIcons.Waves,
                    title = playbackFadeTitle,
                    subtitle = stringResource(R.string.playback_fade_subtitle),
                    value = if (playbackFadeMs == 0) stringResource(R.string.off) else "${playbackFadeMs} ms",
                    sliderValue = (playbackFadeMs / 100).toFloat(),
                    onSliderValue = { AppSettings.setPlaybackFadeMs(it.roundToInt() * 100) },
                    valueRange = 0f..10f,
                    steps = 9,
                )
            }
        }
        val skipSilenceTitle = stringResource(R.string.skip_silence)
        row(skipSilenceTitle, "silence") {
            BypassedByBitPerfect(bitPerfectReady) {
                SettingsRow(
                    icon = SfIcons.VolumeOff,
                    title = skipSilenceTitle,
                    // Silence skipping is Media3's own processor, and
                    // `DefaultAudioSink.configure` appends that processor list
                    // only on its 16-bit branch — the float branch gets the
                    // format converter and nothing else. So on a float track
                    // this switch really does nothing, and the row says so
                    // rather than letting someone toggle it and wonder. The
                    // equaliser is unaffected: it runs upstream of that sink.
                    subtitle = if (outputStatus.actualEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                        stringResource(R.string.skip_silence_float_subtitle)
                    } else {
                        stringResource(R.string.skip_silence_subtitle)
                    },
                    trailing = {
                        ExpressiveSwitch(
                            checked = skipSilence,
                            onCheckedChange = AppSettings::setSkipSilence,
                        )
                    },
                    onClick = { AppSettings.setSkipSilence(!skipSilence) },
                )
            }
        }
    }
    SearchableSettingsGroup(search, header = stringResource(R.string.settings_section_queue), page = page, keepHeader = true) {
        val playResetsShuffleTitle = stringResource(R.string.play_resets_shuffle)
        row(playResetsShuffleTitle, "shuffle", "play", "album", "playlist", "order") {
            SettingsRow(
                icon = SfIcons.Tune,
                title = playResetsShuffleTitle,
                subtitle = stringResource(R.string.play_resets_shuffle_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = playResetsShuffle,
                        onCheckedChange = AppSettings::setPlayResetsShuffle,
                    )
                },
                onClick = { AppSettings.setPlayResetsShuffle(!playResetsShuffle) },
                titleMaxLines = 2,
            )
        }
        val continueNextAlbumTitle = stringResource(R.string.continue_next_album)
        row(continueNextAlbumTitle, "album", "next", "continue", "autoplay", "queue", "advance") {
            SettingsRow(
                icon = SfIcons.Album,
                title = continueNextAlbumTitle,
                subtitle = stringResource(R.string.continue_next_album_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = continueNextAlbum,
                        onCheckedChange = AppSettings::setContinueNextAlbum,
                    )
                },
                onClick = { AppSettings.setContinueNextAlbum(!continueNextAlbum) },
                titleMaxLines = 2,
            )
        }
        val sleepTimerFadeOutTitle = stringResource(R.string.sleep_timer_fade_out)
        row(sleepTimerFadeOutTitle, "sleep", "timer", "fade") {
            SettingsRow(
                icon = SfIcons.SleepTimer,
                title = sleepTimerFadeOutTitle,
                subtitle = stringResource(R.string.sleep_timer_fade_out_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = sleepTimerFadeOut,
                        onCheckedChange = AppSettings::setSleepTimerFadeOut,
                    )
                },
                onClick = { AppSettings.setSleepTimerFadeOut(!sleepTimerFadeOut) },
            )
        }
    }
}

/** The floating bar's optional tabs. Not restartable: it only collects rows, like [colourRows]. */
@NonRestartableComposable
@Composable
private fun SettingsGroupScope.barTabRows() {
    val playlists = stringResource(R.string.bar_tab_playlists)
    row(playlists, "playlists", "tab", "bar", "navigation", "bottom bar") {
        BarTabSettingsRow(playlists, SfIcons.PlaylistPlay, AppSettings.barPlaylistsTab, AppSettings::setBarPlaylistsTab)
    }
    val folders = stringResource(R.string.bar_tab_folders)
    row(folders, "folders", "tab", "bar", "navigation", "bottom bar") {
        BarTabSettingsRow(folders, SfIcons.Folder, AppSettings.barFoldersTab, AppSettings::setBarFoldersTab)
    }
}

/** Where the audio information stands, under its own switch; its state collected here, not in the page. */
@Composable
private fun AudioInfoUnderBarRow() {
    val on by AppSettings.audioInfoUnderBar.collectAsStateWithLifecycle()
    SettingsRow(
        icon = SfIcons.Tune,
        title = stringResource(R.string.audio_info_under_bar),
        subtitle = stringResource(R.string.audio_info_under_bar_subtitle),
        trailing = { ExpressiveSwitch(checked = on, onCheckedChange = AppSettings::setAudioInfoUnderBar) },
        onClick = { AppSettings.setAudioInfoUnderBar(!on) },
    )
}

/** One of the floating bar's optional tabs, as a switch; its state collected here, not in the page. */
@Composable
private fun BarTabSettingsRow(
    title: String,
    icon: ImageVector,
    setting: kotlinx.coroutines.flow.StateFlow<Boolean>,
    onSet: (Boolean) -> Unit,
) {
    val on by setting.collectAsStateWithLifecycle()
    SettingsRow(
        icon = icon,
        title = title,
        trailing = { ExpressiveSwitch(checked = on, onCheckedChange = onSet) },
        onClick = { onSet(!on) },
    )
}

/**
 * The app's own colours. Out here rather than written in place, so they add
 * nothing to the screen's body; not restartable, because it only collects rows
 * and has to run again whenever the group does.
 */
@NonRestartableComposable
@Composable
private fun SettingsGroupScope.colourRows() {
    val background = stringResource(R.string.app_background)
    row(background, "colourful", "colorful", "black", "white", "amoled", "oled", "surface") {
        BackgroundSettingsRow(background)
    }
    val accent = stringResource(R.string.accent_colour)
    row(accent, "colour", "color", "wallpaper", "material you", "dynamic", "black", "white") {
        AccentSettingsRow(accent)
    }
    val matchArt = stringResource(R.string.match_album_art)
    row(matchArt, "cover", "bottom bar", "navigation", "mini player", "menu", "colour", "color") {
        MatchAlbumArtSettingsRow(matchArt)
    }
    val fluid = stringResource(R.string.fluid_background)
    row(fluid, "diffuse", "lyrics", "background", "animated", "wallpaper", "add-on", "addon") {
        FluidBackgroundSettingsRow(fluid)
    }
}

/**
 * Automix's switch. What it runs on is an add-on, fetched the first time it is
 * turned on: the row says so beforehand, counts it down, and is on once it is
 * here. Switched off again on the way, it stops.
 */
@Composable
private fun AutomixSettingsRow(title: String, on: Boolean) {
    val pack by AutomixPack.state.collectAsStateWithLifecycle()
    val coming = pack as? AutomixPack.State.Downloading
    val missing = pack as? AutomixPack.State.Missing
    val toggle: () -> Unit = {
        if (on || coming != null) {
            AppSettings.setSmartFadeEnabled(false)
            AutomixPack.cancel()
        } else {
            AppSettings.setSmartFadeEnabled(true)
            AutomixPack.download()
        }
    }
    SettingsRow(
        icon = SfIcons.AutoAwesome,
        title = title,
        subtitle = when {
            on -> stringResource(R.string.automix_enabled_subtitle)
            coming != null ->
                stringResource(R.string.automix_addon_downloading, (coming.fraction * 100).roundToInt())
            missing?.problem == AutomixPack.Problem.DOWNLOAD -> stringResource(R.string.automix_addon_failed)
            missing?.problem == AutomixPack.Problem.SPACE ->
                stringResource(R.string.automix_addon_no_space, AutomixPack.neededMb)
            missing != null -> stringResource(R.string.automix_disabled_subtitle) + "\n" +
                stringResource(R.string.automix_addon_needed, AutomixPack.downloadMb)
            pack == AutomixPack.State.Unsupported -> stringResource(R.string.automix_addon_unsupported)
            else -> stringResource(R.string.automix_disabled_subtitle)
        },
        enabled = pack != AutomixPack.State.Unsupported,
        trailing = { ExpressiveSwitch(checked = on || coming != null, onCheckedChange = { if (pack != AutomixPack.State.Unsupported) toggle() }) },
        onClick = toggle,
    )
    if (!on && pack == AutomixPack.State.Ready && AutomixPack.installedMb > 0) {
        SettingsRow(
            icon = SfIcons.Trash,
            title = stringResource(R.string.automix_addon_remove),
            subtitle = stringResource(R.string.automix_addon_remove_subtitle, AutomixPack.installedMb),
            onClick = AutomixPack::remove,
        )
    }
}

@Composable
private fun BackgroundSettingsRow(title: String) {
    val background by AppSettings.appBackground.collectAsStateWithLifecycle()
    SettingsRow(
        icon = Icons.Rounded.Wallpaper,
        title = title,
        subtitle = stringResource(R.string.app_background_subtitle),
    )
    ExpressiveChoice(
        options = AppBackground.entries.map { option ->
            stringResource(
                when (option) {
                    AppBackground.COLOURFUL -> R.string.app_background_colourful
                    AppBackground.BLACK_AND_WHITE -> R.string.black_and_white
                },
            )
        },
        selectedIndex = background.ordinal,
        onSelect = { AppSettings.setAppBackground(AppBackground.entries[it]) },
        modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
    )
}

@Composable
private fun AccentSettingsRow(title: String) {
    val accent by AppSettings.appAccent.collectAsStateWithLifecycle()
    val options = AppAccent.entries.filter { it != AppAccent.WALLPAPER || AppSettings.hasWallpaperColours }
    SettingsRow(icon = Icons.Rounded.Palette, title = title)
    ExpressiveChoice(
        options = options.map { it.localizedLabel() },
        selectedIndex = options.indexOf(accent),
        onSelect = { AppSettings.setAppAccent(options[it]) },
        modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
    )
}

@Composable
private fun AppAccent.localizedLabel(): String = when (this) {
    AppAccent.WALLPAPER -> stringResource(R.string.accent_wallpaper)
    AppAccent.SHIFT -> "Shift"
    AppAccent.BLACK_AND_WHITE -> stringResource(R.string.black_and_white)
}

@Composable
private fun MatchAlbumArtSettingsRow(title: String) {
    val match by AppSettings.matchAlbumArt.collectAsStateWithLifecycle()
    val accent by AppSettings.appAccent.collectAsStateWithLifecycle()
    SettingsRow(
        icon = Icons.Rounded.ColorLens,
        title = title,
        subtitle = stringResource(
            if (accent == AppAccent.BLACK_AND_WHITE) {
                R.string.match_album_art_neutral
            } else {
                R.string.match_album_art_subtitle
            },
        ),
        trailing = { ExpressiveSwitch(checked = match, onCheckedChange = AppSettings::setMatchAlbumArt) },
        onClick = { AppSettings.setMatchAlbumArt(!match) },
    )
}

/** Diffuse behind the lyrics: a switch where it is installed, the way to it where it is not. */
@Composable
private fun FluidBackgroundSettingsRow(title: String) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val on by AppSettings.fluidBackground.collectAsStateWithLifecycle()
    val diffuse by DiffuseLink.state.collectAsStateWithLifecycle()
    // Again on every return: from installing it, most of all.
    LifecycleResumeEffect(context) {
        DiffuseLink.refresh(context)
        onPauseOrDispose { }
    }
    val ready = diffuse == DiffuseLink.State.READY
    SettingsRow(
        icon = Icons.Rounded.Waves,
        title = title,
        subtitle = stringResource(
            when (diffuse) {
                DiffuseLink.State.READY -> R.string.fluid_background_subtitle
                DiffuseLink.State.MISSING -> R.string.fluid_background_missing
                DiffuseLink.State.REFUSED -> R.string.fluid_background_update
            },
        ),
        trailing = if (ready) {
            { ExpressiveSwitch(checked = on, onCheckedChange = AppSettings::setFluidBackground) }
        } else {
            null
        },
        onClick = {
            if (ready) {
                AppSettings.setFluidBackground(!on)
            } else {
                runCatching { uriHandler.openUri(ProjectLinks.DIFFUSE_RELEASES) }
            }
        },
    )
}

@Composable
private fun KeepScreenOnSettingsRow(title: String) {
    val mode by AppSettings.keepScreenOn.collectAsStateWithLifecycle()
    SettingsRow(
        icon = Icons.Rounded.LightMode,
        title = title,
        subtitle = stringResource(R.string.keep_screen_on_subtitle),
    )
    SegmentedControl(
        options = KeepScreenOnMode.entries.map { it.localizedLabel() },
        selectedIndex = KeepScreenOnMode.entries.indexOf(mode),
        onSelect = { AppSettings.setKeepScreenOn(KeepScreenOnMode.entries[it]) },
        modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
    )
}

@Composable
private fun KeepScreenOnMode.localizedLabel(): String = stringResource(
    when (this) {
        KeepScreenOnMode.OFF -> R.string.keep_screen_on_off
        KeepScreenOnMode.NOW_PLAYING -> R.string.keep_screen_on_now_playing
        KeepScreenOnMode.ALWAYS -> R.string.keep_screen_on_always
    },
)

@Composable
private fun ThemeMode.localizedLabel(): String = stringResource(
    when (this) {
        ThemeMode.SYSTEM -> R.string.system
        ThemeMode.LIGHT -> R.string.light
        ThemeMode.DARK -> R.string.dark
    },
)

@Composable
private fun PlayerTheme.localizedLabel(): String = stringResource(
    when (this) {
        PlayerTheme.DEFAULT -> R.string.player_theme_default
        PlayerTheme.LEGACY -> R.string.player_theme_legacy
        PlayerTheme.SIMPLE -> R.string.player_theme_simple
    },
)

@Composable
private fun PlayerTheme.description(): String = stringResource(
    when (this) {
        PlayerTheme.DEFAULT -> R.string.player_theme_default_subtitle
        PlayerTheme.LEGACY -> R.string.player_theme_legacy_subtitle
        PlayerTheme.SIMPLE -> R.string.player_theme_simple_subtitle
    },
)

@Composable
private fun AppFont.localizedLabel(): String = stringResource(
    when (this) {
        AppFont.DEFAULT -> R.string.font_default
        AppFont.LEGACY -> R.string.font_legacy
    },
)

/** The typeface each [AppFont] sets, named under its label. */
@Composable
private fun AppFont.description(): String = stringResource(
    when (this) {
        AppFont.DEFAULT -> R.string.font_default_subtitle
        AppFont.LEGACY -> R.string.font_legacy_subtitle
    },
)

@Composable
private fun AutomixPerformanceMode.localizedLabel(): String = stringResource(
    when (this) {
        AutomixPerformanceMode.EFFICIENT -> R.string.automix_mode_efficient
        AutomixPerformanceMode.BALANCED -> R.string.automix_mode_balanced
        AutomixPerformanceMode.PERFORMANCE -> R.string.automix_mode_performance
    },
)

/**
 * Hands the device's own effect panel this app's audio session.
 *
 * Shared with [EqualizerScreen], which offers the same escape hatch a second
 * time next to the equaliser it might be an alternative to.
 */
internal fun openEqualizer(context: Context, sessionId: Int) {
    val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
        putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
        putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
        putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(context, context.getString(R.string.no_equalizer), Toast.LENGTH_SHORT).show()
    }
}

/** Above this, the cache limit slider's subtitle warns rather than reassures. */
private const val CACHE_WARNING_MB = 2048

/**
 * Where the cache limit slider's "Unlimited" stop sits: one 512MB step past
 * [AppSettings.MAX_CACHE_LIMIT_BYTES], so the fixed sizes keep their positions.
 */
private const val CACHE_UNLIMITED_STOP_MB = 10 * 1024 + 512

/** "512 MB", "2 GB", "2.5 GB" — whichever reads more naturally at that size. */
private fun formatCacheSize(mb: Int): String {
    if (mb < 1024) return "$mb MB"
    val gb = mb / 1024f
    return if (gb == gb.toInt().toFloat()) "${gb.toInt()} GB" else "%.1f GB".format(Locale.ROOT, gb)
}

/**
 * A setting the bit-perfect output bypasses, faded and closed to touch while
 * that output is ready. With the mode on but its DAC unplugged the setting
 * works, and looks it.
 *
 * Only the touches that would change something are taken, so the page still
 * scrolls when a swipe starts on one of these rows: the press and the
 * release (no ripple, no click, no switch flip) and a sideways drag (no
 * slider). A vertical drag is left alone, and the list's scrolling still
 * starts from a press that was taken, so it scrolls as from any other row.
 */
@Composable
private fun BypassedByBitPerfect(bypassed: Boolean, content: @Composable () -> Unit) {
    val alpha by animateFloatAsState(if (bypassed) 0.38f else 1f, label = "bypassed")
    // A Column, not a Box: a row can be several stacked pieces (a title row
    // and its control), and a Box would draw them over one another.
    Column(
        Modifier
            .alpha(alpha)
            .then(
                if (bypassed) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).consume()
                            var sideways: Boolean? = null
                            var travel = Offset.Zero
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { change ->
                                    when {
                                        change.changedToUpIgnoreConsumed() -> change.consume()
                                        change.positionChanged() -> {
                                            travel += change.positionChange()
                                            if (sideways == null && travel.getDistance() > viewConfiguration.touchSlop / 2) {
                                                sideways = abs(travel.x) > abs(travel.y)
                                            }
                                            if (sideways == true) change.consume()
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        content()
    }
}

// ---- Building blocks --------------------------------------------------------

internal val GroupShape = RoundedCornerShape(LIST_CARD_OUTER)
internal val GROUP_INSET = 16.dp
internal val ROW_INSET = 16.dp
internal val ICON_SIZE = 24.dp
internal val ICON_GAP = 16.dp

/** The disc behind the glyph of the few rows that are about something connected. */
private val ICON_DISC = 44.dp

/** Where a row's text starts. */
internal val TEXT_INSET = ROW_INSET + ICON_SIZE + ICON_GAP

/**
 * What is typed into the field under the Settings title, and whether anything
 * on the screen has answered to it.
 *
 * A blank query matches everything, so the screen with the field untouched is
 * the screen as it was before there was a field. Rows ask [matches] as they
 * are composed; the empty state at the foot of the list reads [anyMatch] after
 * every group has had its turn, which is why this is made fresh on each pass
 * rather than remembered.
 */
private class SettingsSearch(
    query: String,
    /** Drawing one category's page rather than the main one: its top bar names it. */
    val inPage: Boolean = false,
) {
    // Trimmed, because a trailing space is a typo rather than a search for
    // something ending in one — and on a phone keyboard it is one keystroke
    // away from every word typed.
    private val needle = query.trim()

    val isFiltering: Boolean get() = needle.isNotEmpty()

    var anyMatch = false
        private set

    fun matches(vararg keywords: String?): Boolean {
        val hit = needle.isEmpty() ||
            keywords.any { it?.contains(needle, ignoreCase = true) == true }
        if (hit) anyMatch = true
        return hit
    }
}

/**
 * Apple Music artist and album info, and the two animated-cover quality rows
 * under it. Kept out of [SettingsScreen] so its collectors and lambdas don't
 * count against that composable's register budget. Non-restartable, as
 * [SearchableSettingsGroup] explains: restarted alone it would add rows that
 * nothing redraws.
 */
@Composable
@NonRestartableComposable
private fun SettingsGroupScope.appleMusicRows(onOpenChoice: (SettingsChoiceKind) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val enabled by AppSettings.appleMusicInfo.collectAsStateWithLifecycle()
    val wifi by AppSettings.motionArtQualityWifi.collectAsStateWithLifecycle()
    val cellular by AppSettings.motionArtQualityCellular.collectAsStateWithLifecycle()
    val metered by AppSettings.meteredConnection.collectAsStateWithLifecycle()
    val toggle = { on: Boolean ->
        AppSettings.setAppleMusicInfo(on)
        if (!on) MotionArtPlayers.clear(context)
    }
    val infoTitle = stringResource(R.string.apple_music_info)
    row(infoTitle, "apple music", "biography", "artist", "album", "notes", "label", "top songs", "animated cover", "motion art") {
        SettingsRow(
            icon = SfIcons.Info,
            title = infoTitle,
            subtitle = stringResource(R.string.apple_music_info_subtitle),
            trailing = { ExpressiveSwitch(checked = enabled, onCheckedChange = toggle) },
            onClick = { toggle(!enabled) },
        )
    }
    if (!enabled) return
    val wifiTitle = stringResource(R.string.motion_art_wifi)
    row(wifiTitle, "animated cover", "motion art", "wi-fi", "video", divided = false) {
        SettingsRow(
            icon = SfIcons.Animation,
            title = wifiTitle,
            badge = stringResource(R.string.in_use).takeIf { metered == false },
            value = wifi.localizedLabel(),
            onClick = { onOpenChoice(SettingsChoiceKind.MOTION_ART_WIFI) },
        )
    }
    val cellularTitle = stringResource(R.string.motion_art_cellular)
    row(cellularTitle, "animated cover", "motion art", "mobile data", "cellular", divided = false) {
        SettingsRow(
            icon = SfIcons.SignalCellularAlt,
            title = cellularTitle,
            badge = stringResource(R.string.in_use).takeIf { metered != false },
            value = cellular.localizedLabel(),
            onClick = { onOpenChoice(SettingsChoiceKind.MOTION_ART_CELLULAR) },
        )
    }
}

@Composable
private fun MotionArtQuality.localizedLabel(): String = stringResource(
    when (this) {
        MotionArtQuality.OFF -> R.string.motion_art_quality_off
        MotionArtQuality.DATA_SAVER -> R.string.motion_art_quality_data_saver
        MotionArtQuality.AUTO -> R.string.motion_art_quality_auto
        MotionArtQuality.HIGH -> R.string.motion_art_quality_high
        MotionArtQuality.MAXIMUM -> R.string.motion_art_quality_maximum
    },
)

@Composable
private fun MotionArtQuality.detail(): String = when (this) {
    MotionArtQuality.OFF -> stringResource(R.string.motion_art_quality_off_detail)
    MotionArtQuality.DATA_SAVER -> stringResource(R.string.motion_art_quality_data_saver_detail, megabytesPerMinute)
    MotionArtQuality.AUTO -> stringResource(R.string.motion_art_quality_auto_detail, megabytesPerMinute)
    MotionArtQuality.HIGH -> stringResource(R.string.motion_art_quality_high_detail, megabytesPerMinute)
    MotionArtQuality.MAXIMUM -> stringResource(R.string.motion_art_quality_maximum_detail, megabytesPerMinute)
}

/** The animated-cover quality page, for Wi-Fi or for mobile data. */
@Composable
private fun MotionArtQualityChoice(wifi: Boolean, onChosen: () -> Unit) {
    val wifiQuality by AppSettings.motionArtQualityWifi.collectAsStateWithLifecycle()
    val cellularQuality by AppSettings.motionArtQualityCellular.collectAsStateWithLifecycle()
    ChoiceGroup(
        // Best first, as the audio quality pages list theirs.
        options = MotionArtQuality.entries.reversed(),
        selected = if (wifi) wifiQuality else cellularQuality,
        label = { it.localizedLabel() },
        detail = { it.detail() },
        footer = stringResource(R.string.motion_art_quality_footer),
    ) { quality ->
        if (wifi) AppSettings.setMotionArtQualityWifi(quality) else AppSettings.setMotionArtQualityCellular(quality)
        onChosen()
    }
}

/** Collects the rows of one group that survived the search. */
private class SettingsGroupScope(
    private val search: SettingsSearch,
    private val header: String?,
    /** The page a section of it belongs to, which every one of its rows answers to as well. */
    private val page: String? = null,
) {
    class Entry(val divided: Boolean, val content: @Composable () -> Unit)

    val entries = mutableListOf<Entry>()

    /**
     * One searchable setting. [keywords] is everything somebody might type
     * looking for it: its title at least, plus whatever its subtitle or the
     * controls under it say that the title doesn't — "dac", say, for the
     * bit-perfect output.
     *
     * [divided] is false for the rows drawn as part of the row above them
     * rather than as settings in their own right, so they keep hugging their
     * parent when both survive the filter.
     */
    fun row(
        vararg keywords: String?,
        divided: Boolean = true,
        content: @Composable () -> Unit,
    ) {
        // The header counts for every row beneath it: searching "playback"
        // should turn up the playback group entire, not nothing at all.
        if (search.matches(header, page, *keywords)) entries += Entry(divided, content)
    }
}

/**
 * A [SettingsGroup] whose rows are filtered by the search field, and which
 * takes itself off the screen when none of them are left. Gaps fall
 * between the rows that survived rather than around the gaps left by the ones
 * that didn't, so a filtered card is indistinguishable from a hand-written one.
 *
 * Inline so [content] is not a restartable lambda of its own. It only collects
 * rows into [SettingsGroupScope.entries], and drawing them happens here: as its
 * own recompose scope, a setting it reads — Automix hiding the crossfade
 * slider, say — re-ran it alone, filling a list nothing redrew, and the row
 * only came or went whenever something else recomposed the screen.
 */
@Composable
private inline fun SearchableSettingsGroup(
    search: SettingsSearch,
    header: String? = null,
    footer: String? = null,
    topSpacing: Dp = 26.dp,
    keepHeader: Boolean = false,
    /** For a section of a page: the page's own name, which its rows answer to in search too. */
    page: String? = null,
    content: @Composable SettingsGroupScope.() -> Unit,
) {
    val scope = SettingsGroupScope(search, header, page)
    scope.content()
    if (scope.entries.isEmpty()) return
    // A category's page is titled by its large heading; the header over its
    // first card would only say the same word again. The card takes the
    // header's place, straight under the heading, as on Account's page.
    val inPageHeader = !keepHeader && header != null && search.inPage
    SettingsGroup(
        header = header.takeUnless { inPageHeader },
        footer = footer,
        topSpacing = if (inPageHeader) 0.dp else topSpacing,
    ) {
        scope.entries.forEachIndexed { index, entry ->
            when {
                index > 0 && entry.divided -> CardGap()
                // An undivided row is drawn tight to the top because something
                // it belongs to is usually above it. Filtered down to itself it
                // has nothing to sit under, so it is given that room back.
                index == 0 && !entry.divided -> Spacer(Modifier.height(10.dp))
            }
            CompositionLocalProvider(LocalSubRowStandalone provides entry.divided) {
                entry.content()
            }
        }
    }
}

/**
 * The large heading a Settings page leads with, under the bar's own small one —
 * the main page's "Settings", and every page opened from it.
 */
@Composable
internal fun SettingsPageTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 14.dp),
    )
}

/**
 * One inset group of joined cards, with a header above and an optional
 * plain-language [footer] below. Every [CardGap] between its rows starts a new card.
 */
@Composable
internal fun SettingsGroup(
    header: String? = null,
    footer: String? = null,
    /** Room above the card, where there is no [header] to provide it. */
    topSpacing: Dp = 26.dp,
    content: @Composable () -> Unit,
) {
    val cards = remember { JoinedCards() }
    if (header != null) {
        Text(
            text = header,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(
                start = GROUP_INSET + 20.dp,
                end = GROUP_INSET + 20.dp,
                top = 26.dp,
                bottom = 10.dp,
            ),
        )
    } else {
        Spacer(Modifier.height(topSpacing))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GROUP_INSET)
            .joinedCards(cards, MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        CompositionLocalProvider(LocalJoinedCards provides cards, content = content)
    }
    if (footer != null) {
        Text(
            text = footer,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(
                start = GROUP_INSET + 20.dp,
                end = GROUP_INSET + 20.dp,
                top = 10.dp,
            ),
        )
    }
}

/**
 * The standard row: glyph, title, optional subtitle, and on the right either
 * [trailing] (a switch, say) or the current [value] followed by a chevron.
 *
 * [iconPainter] is for the handful of rows whose glyph is a drawable rather
 * than a Material icon — the Dolby double-D, which is a mark and not something
 * to approximate with the nearest speaker outline. Exactly one of it and [icon]
 * is expected; the painter wins where both are given.
 */
@Composable
internal fun SettingsRow(
    icon: ImageVector? = null,
    title: String,
    subtitle: String? = null,
    subtitleContent: (@Composable () -> Unit)? = null,
    value: String? = null,
    badge: String? = null,
    enabled: Boolean = true,
    iconPainter: Painter? = null,
    onClick: (() -> Unit)? = null,
    titleMaxLines: Int = 1,
    subtitleMaxLines: Int = 5,
    /** Puts the glyph on a disc: for what the app is connected to rather than how it behaves. */
    onDisc: Boolean = false,
    /** A dot before the subtitle: it is connected right now. */
    live: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val hasLeadingIcon = iconPainter != null || icon != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = 60.dp)
            .padding(horizontal = ROW_INSET, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onDisc && icon != null) {
            IconOnDisc(icon)
        } else if (iconPainter != null) {
            Icon(
                painter = iconPainter,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(ICON_SIZE),
            )
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(ICON_SIZE),
            )
        }
        if (hasLeadingIcon) {
            Spacer(Modifier.width(ICON_GAP))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    Badge(badge)
                }
            }
            if (subtitleContent != null) {
                subtitleContent()
            } else if (subtitle != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (live) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = subtitleMaxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        if (trailing != null) {
            trailing()
        } else if (value != null || onClick != null) {
            if (value != null) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // Measured before the title, so a long one must not take its room.
                    modifier = Modifier.widthIn(max = 140.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Chevron()
        }
    }
}

@Composable
private fun IconOnDisc(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(ICON_DISC)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(ICON_SIZE),
        )
    }
}

/**
 * Whether the [SettingsSubRow] being drawn is a row of its own, under a
 * gap or at the top of its card, rather than hanging off the row above.
 * Set per row by [SearchableSettingsGroup], which knows which rows are divided.
 */
private val LocalSubRowStandalone = staticCompositionLocalOf { false }

/**
 * A toggle that reads as part of the option above it rather than a setting
 * of its own: no icon, no card of its own, and pulled up close against its parent
 * instead of getting the same breathing room a full [SettingsRow] gets.
 *
 * Also drawn as a plain toggle row of its own, under a gap. There it gets
 * the same gap above its title as below it, or the title sits on its edge.
 */
@Composable
internal fun SettingsSubRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    badge: String? = null,
    subtitle: String? = null,
    enabled: Boolean = true,
    startInset: Dp = TEXT_INSET,
    indent: Dp = 0.dp,
    titleMaxLines: Int = 1,
    subtitleEndPadding: Dp = 0.dp,
    icon: ImageVector? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = 48.dp)
            .padding(
                start = (if (icon != null) ROW_INSET else startInset) + indent,
                end = ROW_INSET,
                top = if (LocalSubRowStandalone.current) 10.dp else 6.dp,
                bottom = 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(ICON_SIZE),
            )
            Spacer(Modifier.width(ICON_GAP))
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    Badge(badge)
                }
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    modifier = Modifier.padding(end = subtitleEndPadding),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        ExpressiveSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}

/** Marks the connection whose ceiling is actually in force right now. */
@Composable
internal fun Badge(text: String) {
    Text(
        text = text.uppercase(Locale.ROOT),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
internal fun Chevron() {
    Icon(
        SfIcons.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        modifier = Modifier.size(20.dp),
    )
}

/** A continuous setting: label and current value on one line, track beneath. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SliderRow(
    icon: ImageVector,
    title: String,
    value: String,
    sliderValue: Float,
    onSliderValue: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    subtitle: String? = null,
) {
    val colors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.primary,
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
    )
    Column(Modifier.padding(start = ROW_INSET, end = ROW_INSET, top = 12.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(ICON_SIZE),
            )
            Spacer(Modifier.width(ICON_GAP))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val sliderState = remember(steps, valueRange) {
            SliderState(value = sliderValue, steps = steps, trackRange = valueRange)
        }
        sliderState.value = sliderValue
        Slider(
            state = sliderState,
            onValueChange = onSliderValue,
            colors = colors,
            // Bare track: the step ticks and the end-stop dot are noise when the
            // value is already spelled out on the line above.
            track = { state ->
                SliderDefaults.Track(
                    sliderState = state,
                    colors = colors,
                    drawStopIndicator = null,
                    drawTick = { _, _ -> },
                )
            },
            modifier = Modifier.padding(start = ICON_SIZE + ICON_GAP),
        )
    }
}

/** Sign out: centered, accent-coloured, no glyph — the shape of a real one. */
@Composable
internal fun DestructiveRow(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * Sliding pill selector, for the handful of settings with two or three states —
 * and the Search tab's source switcher. See [PillSegmentedControl].
 */
@Composable
internal fun SegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    disabled: Set<Int> = emptySet(),
    onReselect: ((Int) -> Unit)? = null,
    scrollState: ScrollState = rememberScrollState(),
    trackColor: Color? = null,
    pillColor: Color? = null,
    trackModifier: Modifier = Modifier,
) {
    PillSegmentedControl(
        options = options,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        modifier = modifier,
        enabled = enabled,
        disabled = disabled,
        onReselect = onReselect,
        scrollState = scrollState,
        trackColor = trackColor,
        pillColor = pillColor,
        trackModifier = trackModifier,
    )
}

// ---- Pages ------------------------------------------------------------------

/**
 * The groups of Settings that are pages of their own, in the order the main
 * page lists them. Sources, Listen Together and the account aren't here: they
 * are what the app is connected to, and have a group of their own above.
 */
enum class SettingsCategory(@param:StringRes val title: Int) {
    AUDIO_QUALITY(R.string.audio_quality),
    PLAYBACK(R.string.playback),
    USB_DAC(R.string.usb_dac_settings),
    DOWNLOADS(R.string.downloads),
    APPEARANCE(R.string.appearance),
    PERFORMANCE(R.string.performance),
    LOCAL_MUSIC(R.string.local_music),
    STORAGE(R.string.storage),
    YOUR_DATA(R.string.your_data),
    MISCELLANEOUS(R.string.miscellaneous),
    DIAGNOSTICS(R.string.diagnostics),
    LANGUAGE(R.string.language),
    CREDITS(R.string.credits),
    ;

    val icon: ImageVector
        get() = when (this) {
            AUDIO_QUALITY -> SfIcons.Tune
            DOWNLOADS -> SfIcons.Download
            PLAYBACK -> SfIcons.PlayCircle
            USB_DAC -> SfIcons.Usb
            APPEARANCE -> SfIcons.Appearance
            PERFORMANCE -> SfIcons.Performance
            LOCAL_MUSIC -> SfIcons.LibraryMusic
            STORAGE -> SfIcons.Storage
            YOUR_DATA -> SfIcons.YourData
            MISCELLANEOUS -> SfIcons.Miscellaneous
            DIAGNOSTICS -> SfIcons.Miscellaneous
            LANGUAGE -> SfIcons.Language
            CREDITS -> SfIcons.Groups
        }
}

/** The settings whose options are a page of their own — see [SettingsChoicePage]. */
enum class SettingsChoiceKind(@param:StringRes val title: Int) {
    AUDIO_QUALITY_WIFI(R.string.on_wifi),
    AUDIO_QUALITY_CELLULAR(R.string.on_mobile_data),
    DOWNLOAD_QUALITY(R.string.download_quality),
    DOWNLOAD_SAVE_TO(R.string.download_save_to),
    DOWNLOAD_TEMPLATE(R.string.download_template_title),
    DOWNLOAD_PLAYLIST_TEMPLATE(R.string.download_playlist_template_title),
    AUTOMIX_PERFORMANCE(R.string.automix_performance),
    FONT(R.string.font),
    NOW_PLAYING_LAYOUT(R.string.now_playing_layout),
    DEFAULT_LAYOUT_SETTINGS(R.string.now_playing_layout),
    VINYL_LAYOUT_SETTINGS(R.string.now_playing_layout),
    POSTER_LAYOUT_SETTINGS(R.string.now_playing_layout),
    STAGE_LAYOUT_SETTINGS(R.string.now_playing_layout),
    VINYL_APPEARANCE(R.string.vinyl_appearance),
    LYRICS_STYLE(R.string.lyrics_style),
    LYRICS_APPEARANCE(R.string.wd_lyrics_appearance),
    MOTION_ART_WIFI(R.string.motion_art_wifi),
    MOTION_ART_CELLULAR(R.string.motion_art_cellular),
}

/** Every category with what it is set to now, and the watch where this build carries its app. */
@Composable
private fun SettingsCategoryList(
    prefs: SettingsPrefs,
    onOpen: (SettingsCategory) -> Unit,
    onWearOs: (() -> Unit)?,
) {
    for ((header, categories) in SETTINGS_HOME_GROUPS) {
        SettingsGroup(header = stringResource(header)) {
            categories.forEachIndexed { index, category ->
                if (index > 0) CardGap()
                SettingsRow(
                    icon = category.icon,
                    title = stringResource(category.title),
                    subtitle = categorySummary(category, prefs),
                    subtitleMaxLines = 1,
                    onClick = { onOpen(category) },
                )
            }
            if (onWearOs != null && SettingsCategory.DIAGNOSTICS in categories) {
                CardGap()
                WearOsSettingsRow(onClick = onWearOs)
            }
        }
    }
}

/**
 * The main page's groups after Your music, each a header and its categories in order.
 * Library is not here: it sits in Your music, under Sources (see [libraryRow]).
 */
internal val SETTINGS_HOME_GROUPS: List<Pair<Int, List<SettingsCategory>>> = listOf(
    R.string.settings_group_sound to listOf(
        SettingsCategory.AUDIO_QUALITY, SettingsCategory.PLAYBACK, SettingsCategory.USB_DAC,
    ),
    R.string.settings_group_look to listOf(SettingsCategory.APPEARANCE, SettingsCategory.LANGUAGE),
    R.string.settings_group_storage to listOf(
        SettingsCategory.DOWNLOADS, SettingsCategory.STORAGE, SettingsCategory.YOUR_DATA,
    ),
    R.string.settings_group_system to listOf(
        SettingsCategory.PERFORMANCE, SettingsCategory.MISCELLANEOUS, SettingsCategory.DIAGNOSTICS,
    ),
    R.string.settings_group_about to listOf(SettingsCategory.CREDITS),
)

/** Library's category, in Your music on the main page: a row like its neighbours there. Only collects a row. */
@NonRestartableComposable
@Composable
private fun SettingsGroupScope.libraryRow(prefs: SettingsPrefs, onOpen: (SettingsCategory) -> Unit) {
    val category = SettingsCategory.LOCAL_MUSIC
    val title = stringResource(category.title)
    row(title, "local", "folders", "scan", "library") {
        SettingsRow(
            icon = category.icon,
            title = title,
            subtitle = categorySummary(category, prefs),
            subtitleMaxLines = 1,
            onDisc = true,
            onClick = { onOpen(category) },
        )
    }
}

/** A category in one line: its settings as they stand, or the main things in it where none has a value worth reading. */
@Composable
private fun categorySummary(category: SettingsCategory, prefs: SettingsPrefs): String? = when (category) {
    SettingsCategory.AUDIO_QUALITY -> summaryOf(
        prefs.wifiQuality.localizedLabel(),
        prefs.cellularQuality.localizedLabel(),
    )
    SettingsCategory.PLAYBACK -> summaryOf(
        when {
            prefs.smartFade -> "Automix"
            prefs.crossfade > 0 -> "${stringResource(R.string.crossfade)} ${prefs.crossfade} s"
            else -> null
        },
        stringResource(R.string.equalizer),
    )
    SettingsCategory.USB_DAC -> stringResource(R.string.usb_dac_settings_summary)
    SettingsCategory.DOWNLOADS -> summaryOf(
        prefs.downloadQuality.localizedLabel(),
        if (prefs.wifiOnlyDownloads) stringResource(R.string.download_wifi_only) else null,
    )
    SettingsCategory.APPEARANCE -> {
        val accent by AppSettings.appAccent.collectAsStateWithLifecycle()
        summaryOf(prefs.theme.localizedLabel(), accent.localizedLabel())
    }
    SettingsCategory.PERFORMANCE -> summaryOf(
        stringResource(R.string.high_performance_mode),
        if (prefs.highPerformanceMode) "${prefs.performanceRefreshRate} Hz" else stringResource(R.string.off),
    )
    SettingsCategory.LOCAL_MUSIC -> localFoldersSummary(prefs.localMusicScanMode, prefs.localMusicFolders)
    SettingsCategory.STORAGE -> summaryOf(
        stringResource(R.string.song_cache_limit),
        if (prefs.cacheLimitBytes == AppSettings.UNLIMITED_CACHE_LIMIT_BYTES) {
            stringResource(R.string.song_cache_unlimited)
        } else {
            formatCacheSize((prefs.cacheLimitBytes / (1024 * 1024)).toInt())
        },
    )
    SettingsCategory.YOUR_DATA -> summaryOf(stringResource(R.string.replay), stringResource(R.string.drive_backup_title))
    SettingsCategory.MISCELLANEOUS -> summaryOf(
        stringResource(R.string.play_next_on_swipe),
        stringResource(R.string.stop_music_on_close),
    )
    SettingsCategory.DIAGNOSTICS -> stringResource(R.string.export_diagnostic_log)
    SettingsCategory.LANGUAGE -> {
        val selected = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
            ?: Locale.getDefault().toLanguageTag()
        stringResource(languageDisplayNameRes(selected))
    }
    SettingsCategory.CREDITS -> null
}

/** Joined by a middle dot, without blanks or the same word twice; null when nothing is left. */
internal fun summaryOf(vararg parts: String?): String? =
    parts.filterNot { it.isNullOrBlank() }.distinct().joinToString(" · ").ifEmpty { null }

/** The added sources by name, or what the page is for while there is none. */
@Composable
private fun sourcesSummary(): String {
    val configs by SourceRegistry.configs.collectAsStateWithLifecycle()
    return summaryOf(*configs.filter { it.enabled && it.isComplete }.map { it.displayName }.toTypedArray())
        ?: stringResource(R.string.sources_subtitle)
}

@Composable
private fun localFoldersSummary(
    mode: app.shift.player.data.settings.LocalMusicScanMode,
    folders: List<app.shift.player.data.settings.LocalScanFolder>,
): String = when (mode) {
    app.shift.player.data.settings.LocalMusicScanMode.NOT_CONFIGURED ->
        stringResource(R.string.local_not_scanned_yet)
    app.shift.player.data.settings.LocalMusicScanMode.ALL_FOLDERS ->
        stringResource(R.string.all_audio_folders)
    app.shift.player.data.settings.LocalMusicScanMode.SPECIFIC_FOLDERS -> when (folders.size) {
        0 -> stringResource(R.string.local_no_folders_selected)
        1 -> folders.first().label
        else -> stringResource(R.string.local_start_scan_folders, folders.size)
    }
}

/**
 * The main page's heading, with the search at its end. The field opens under it
 * on a tap and goes with Back or once it is closed, taking its query along.
 */
@Composable
private fun SettingsMainHeading(query: String, onQueryChange: (String) -> Unit) {
    var opened by rememberSaveable { mutableStateOf(false) }
    // Only a tap brings the keyboard up: not coming back to a search that was left open.
    var focusWanted by remember { mutableStateOf(false) }
    val open = opened || query.isNotEmpty()
    val focusRequester = remember { FocusRequester() }
    val close = {
        opened = false
        onQueryChange("")
    }
    BackHandler(enabled = open, onBack = close)
    Row(
        modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) { SettingsPageTitle(stringResource(R.string.settings)) }
        IconButton(
            onClick = {
                if (open) {
                    close()
                } else {
                    focusWanted = true
                    opened = true
                }
            },
        ) {
            Icon(
                imageVector = if (open) Icons.Rounded.Close else ShiftIcons.Search,
                contentDescription = stringResource(if (open) R.string.close_search else R.string.settings_search_hint),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    if (open) {
        SearchField(
            query = query,
            onQueryChange = {
                // Emptied by hand, it stays to be typed into again.
                opened = true
                onQueryChange(it)
            },
            onSubmit = {},
            focusRequester = focusRequester,
            placeholder = stringResource(R.string.settings_search_hint),
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
        )
        LaunchedEffect(Unit) {
            if (focusWanted) {
                focusWanted = false
                focusRequester.requestFocus()
            }
        }
    }
}

@Composable
private fun SettingsColophon(version: String, onOpenCredits: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val creditsLabel = stringResource(R.string.credits)
    val linkStyles = TextLinkStyles(
        style = SpanStyle(
            color = MaterialTheme.colorScheme.primary,
            textDecoration = TextDecoration.Underline,
        ),
    )
    val safeOpen: (LinkAnnotation) -> Unit = { link ->
        (link as? LinkAnnotation.Url)?.url?.let { url ->
            runCatching { uriHandler.openUri(url) }
        }
    }
    Text(
        text = buildAnnotatedString {
            val build = app.shift.player.BuildConfig.BUILD_NUMBER
            append("Shift $version${if (build.isEmpty()) "" else " (b$build)"}  ·  ")
            withLink(LinkAnnotation.Url(ProjectLinks.REPOSITORY, linkStyles, safeOpen)) { append("GitHub") }
            append("  ·  ")
            withLink(LinkAnnotation.Url(ProjectLinks.LICENSE, linkStyles, safeOpen)) { append("GPL-3.0") }
            append("  ·  ")
            withLink(LinkAnnotation.Clickable("credits", linkStyles) { onOpenCredits() }) { append(creditsLabel) }
        },
        style = MaterialTheme.typography.labelSmall.copy(lineHeight = 20.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = GROUP_INSET, end = GROUP_INSET, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun CreditsSearchGroup(search: SettingsSearch, onOpenSection: (SettingsCategory) -> Unit) {
    SearchableSettingsGroup(search) {
        val creditsTitle = stringResource(R.string.credits)
        row(creditsTitle, "license", "gpl", "open source", "notice", "attribution", "bitchord", "rechord", "mochy", "auris", "cider") {
            SettingsRow(
                icon = SfIcons.Groups,
                title = creditsTitle,
                onClick = { onOpenSection(SettingsCategory.CREDITS) },
            )
        }
    }
}

@Composable
private fun StorageSettingsSection(
    search: SettingsSearch,
    cacheLimitBytes: Long,
    showCacheFolder: Boolean,
    onRequestClearSongCache: () -> Unit,
) {
    val context = LocalContext.current
    val cacheUnlimited = cacheLimitBytes == AppSettings.UNLIMITED_CACHE_LIMIT_BYTES
    val cacheLimitMb = if (cacheUnlimited) CACHE_UNLIMITED_STOP_MB else (cacheLimitBytes / (1024 * 1024)).toInt()
    val unlimitedLabel = stringResource(R.string.song_cache_unlimited)
    val cacheLimitLabel = if (cacheUnlimited) unlimitedLabel else formatCacheSize(cacheLimitMb)
    SearchableSettingsGroup(search, header = stringResource(R.string.storage)) {
        val showCacheFolderTitle = stringResource(R.string.show_cache_folder)
        row(showCacheFolderTitle, "cache", "cached songs", "library", "folder") {
            SettingsRow(
                icon = SfIcons.Cached,
                title = showCacheFolderTitle,
                subtitle = stringResource(R.string.show_cache_folder_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = showCacheFolder,
                        onCheckedChange = AppSettings::setShowCacheFolder,
                    )
                },
                onClick = { AppSettings.setShowCacheFolder(!showCacheFolder) },
            )
        }
        val songCacheLimitTitle = stringResource(R.string.song_cache_limit)
        row(songCacheLimitTitle, "cache", "space", "unlimited") {
            SliderRow(
                icon = SfIcons.Storage,
                title = songCacheLimitTitle,
                subtitle = when {
                    cacheUnlimited -> stringResource(R.string.song_cache_unlimited_subtitle)
                    cacheLimitMb > CACHE_WARNING_MB ->
                        stringResource(R.string.song_cache_large_subtitle, cacheLimitLabel)
                    else -> stringResource(R.string.song_cache_limit_subtitle)
                },
                value = cacheLimitLabel,
                sliderValue = cacheLimitMb.toFloat(),
                onSliderValue = {
                    AppSettings.setAudioCacheLimitBytes(it.roundToInt().toLong() * 1024 * 1024)
                },
                valueRange = (AppSettings.DEFAULT_CACHE_LIMIT_BYTES / (1024 * 1024)).toFloat()..
                    CACHE_UNLIMITED_STOP_MB.toFloat(),
                steps = 19,
            )
        }
        val clearSongCacheTitle = stringResource(R.string.clear_song_cache)
        row(clearSongCacheTitle, "cache", "free space") {
            SettingsRow(
                icon = SfIcons.DeleteSweep,
                title = clearSongCacheTitle,
                subtitle = stringResource(R.string.clear_song_cache_subtitle),
                onClick = onRequestClearSongCache,
            )
        }
        val clearImageCacheTitle = stringResource(R.string.clear_image_cache)
        row(clearImageCacheTitle, "cache", "artwork", "free space") {
            SettingsRow(
                icon = SfIcons.DeleteSweep,
                title = clearImageCacheTitle,
                subtitle = stringResource(R.string.clear_image_cache_subtitle),
                onClick = {
                    val loader = SingletonImageLoader.get(context)
                    loader.memoryCache?.clear()
                    loader.diskCache?.clear()
                    Toast.makeText(context, context.getString(R.string.image_cache_cleared), Toast.LENGTH_SHORT).show()
                },
            )
        }
    }
}

/**
 * One of [SettingsChoiceKind]'s settings as a page: its options in a card,
 * the one in force ticked, and what the choice is about in the footer. A pick
 * is saved at once and [onChosen] then leaves the page, as the drawer this
 * replaces closed on one.
 */
@Composable
fun SettingsChoicePage(
    choice: SettingsChoiceKind,
    onChosen: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    currentArtwork: String? = null,
    windowWidth: Dp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp,
    windowHeight: Dp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp,
    onOpenChoice: (SettingsChoiceKind) -> Unit = {},
) {
    // The vinyl editor, and the skin picker in landscape, keep their preview on
    // screen and scroll their own options, so the page around them must not.
    val landscapeWindow = windowWidth > windowHeight && windowWidth >= 560.dp
    val fixedPage = choice == SettingsChoiceKind.VINYL_APPEARANCE || (
        landscapeWindow && choice in listOf(
            SettingsChoiceKind.NOW_PLAYING_LAYOUT,
            SettingsChoiceKind.DEFAULT_LAYOUT_SETTINGS,
            SettingsChoiceKind.VINYL_LAYOUT_SETTINGS,
            SettingsChoiceKind.POSTER_LAYOUT_SETTINGS,
            SettingsChoiceKind.STAGE_LAYOUT_SETTINGS,
        )
        )
    val pageScroll = rememberScrollState()
    // In landscape the tabs and mini player share one row, so a fixed page
    // reserves only that much instead of the scrolling pages' deeper clearance.
    val pagePadding = if (choice == SettingsChoiceKind.VINYL_APPEARANCE && !landscapeWindow) {
        val direction = LocalLayoutDirection.current
        PaddingValues(
            start = contentPadding.calculateStartPadding(direction),
            top = contentPadding.calculateTopPadding(),
            end = contentPadding.calculateEndPadding(direction),
            bottom = 0.dp,
        )
    } else if (fixedPage && landscapeWindow) {
        val direction = LocalLayoutDirection.current
        val oneRow = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 96.dp
        PaddingValues(
            start = contentPadding.calculateStartPadding(direction),
            top = contentPadding.calculateTopPadding(),
            end = contentPadding.calculateEndPadding(direction),
            bottom = minOf(contentPadding.calculateBottomPadding(), oneRow),
        )
    } else contentPadding
    Column(
        modifier
            .fillMaxWidth()
            .then(if (fixedPage) Modifier.fillMaxHeight() else Modifier.verticalScroll(pageScroll))
            .padding(pagePadding),
    ) {
        // A short fixed page gives its title's room to the preview.
        if (!fixedPage || windowHeight >= 480.dp) SettingsPageTitle(stringResource(choice.title))
        when (choice) {
            SettingsChoiceKind.AUDIO_QUALITY_WIFI, SettingsChoiceKind.AUDIO_QUALITY_CELLULAR -> {
                val wifi = choice == SettingsChoiceKind.AUDIO_QUALITY_WIFI
                val wifiQuality by AppSettings.audioQualityWifi.collectAsStateWithLifecycle()
                val cellularQuality by AppSettings.audioQualityCellular.collectAsStateWithLifecycle()
                ChoiceGroup(
                    // Best first — the option most people want shouldn't be last.
                    options = AudioQuality.entries.reversed(),
                    selected = if (wifi) wifiQuality else cellularQuality,
                    label = { it.localizedLabel() },
                    detail = { stringResource(R.string.quality_hourly, it.detail, it.hourly) },
                    footer = stringResource(
                        R.string.audio_quality_connection,
                        stringResource(if (wifi) R.string.wifi else R.string.mobile_data).lowercase(Locale.getDefault()),
                    ),
                ) { quality ->
                    // Writes the one ceiling being edited and nothing else: the
                    // ceiling in force is read per stream off the connection.
                    if (wifi) AppSettings.setAudioQualityWifi(quality) else AppSettings.setAudioQualityCellular(quality)
                    onChosen()
                }
            }

            // Priced per track rather than per hour, unlike the streaming
            // ceilings: a stream is paid for again on every replay, a download
            // once. Same list, different question.
            SettingsChoiceKind.DOWNLOAD_QUALITY -> {
                val selected by AppSettings.downloadQuality.collectAsStateWithLifecycle()
                ChoiceGroup(
                    options = DownloadQuality.entries.reversed(),
                    selected = selected,
                    label = { it.localizedLabel() },
                    detail = { stringResource(R.string.quality_per_track, it.detail, it.perTrack) },
                    footer = stringResource(R.string.download_quality_dialog_subtitle),
                ) { quality ->
                    AppSettings.setDownloadQuality(quality)
                    onChosen()
                }
            }

            SettingsChoiceKind.DOWNLOAD_SAVE_TO -> {
                DownloadSaveToChoicePage(onChosen = onChosen)
            }

            SettingsChoiceKind.DOWNLOAD_TEMPLATE -> {
                DownloadTemplateEditorPage(isPlaylist = false, onSaved = onChosen)
            }

            SettingsChoiceKind.DOWNLOAD_PLAYLIST_TEMPLATE -> {
                DownloadTemplateEditorPage(isPlaylist = true, onSaved = onChosen)
            }

            SettingsChoiceKind.AUTOMIX_PERFORMANCE -> {
                val selected by AppSettings.automixPerformanceMode.collectAsStateWithLifecycle()
                ChoiceGroup(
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
                    footer = stringResource(R.string.automix_performance_warning),
                ) { mode ->
                    AppSettings.setAutomixPerformanceMode(mode)
                    onChosen()
                }
            }

            SettingsChoiceKind.NOW_PLAYING_LAYOUT,
            SettingsChoiceKind.DEFAULT_LAYOUT_SETTINGS,
            SettingsChoiceKind.VINYL_LAYOUT_SETTINGS,
            SettingsChoiceKind.POSTER_LAYOUT_SETTINGS,
            SettingsChoiceKind.STAGE_LAYOUT_SETTINGS -> {
                val layout by AppSettings.nowPlayingLayout.collectAsStateWithLifecycle()
                var defaultHide by rememberSaveable { mutableStateOf(AppSettings.hideVolumeBar.value) }
                var vinylHide by rememberSaveable { mutableStateOf(AppSettings.hideVinylVolumeBar.value) }
                var posterHide by rememberSaveable { mutableStateOf(AppSettings.hidePosterVolumeBar.value) }
                var stageHide by rememberSaveable { mutableStateOf(AppSettings.hideStageVolumeBar.value) }
                var defaultAudioInfo by rememberSaveable { mutableStateOf(AppSettings.showDefaultAudioInfo.value) }
                var vinylAudioInfo by rememberSaveable { mutableStateOf(AppSettings.showVinylAudioInfo.value) }
                var posterAudioInfo by rememberSaveable { mutableStateOf(AppSettings.showPosterAudioInfo.value) }
                var stageAudioInfo by rememberSaveable { mutableStateOf(AppSettings.showStageAudioInfo.value) }
                var amoledBlack by rememberSaveable { mutableStateOf(AppSettings.playerAmoledBlack.value) }
                var fullBleed by rememberSaveable { mutableStateOf(AppSettings.fullBleedArtwork.value) }
                var theme by rememberSaveable { mutableStateOf(AppSettings.playerTheme.value) }
                val syncedLyrics by AppSettings.syncedLyrics.collectAsStateWithLifecycle()
                val posterVisualizer by AppSettings.posterVisualizer.collectAsStateWithLifecycle()
                val posterInteractiveLyrics by AppSettings.posterInteractiveLyrics.collectAsStateWithLifecycle()
                val vinylLandscapeFullDisc by AppSettings.vinylLandscapeFullDisc.collectAsStateWithLifecycle()
                val hideVolume: (NowPlayingLayout) -> Boolean = { skin ->
                    when (skin) {
                        NowPlayingLayout.DEFAULT -> defaultHide
                        NowPlayingLayout.VINYL -> vinylHide
                        NowPlayingLayout.POSTER -> posterHide
                        NowPlayingLayout.STAGE -> stageHide
                    }
                }
                val audioInfoFor: (NowPlayingLayout) -> Boolean = { skin ->
                    when (skin) {
                        NowPlayingLayout.DEFAULT -> defaultAudioInfo
                        NowPlayingLayout.VINYL -> vinylAudioInfo
                        NowPlayingLayout.POSTER -> posterAudioInfo
                        NowPlayingLayout.STAGE -> stageAudioInfo
                    }
                }
                NowPlayingLayoutPicker(
                    selected = layout,
                    initialPage = when (choice) {
                        SettingsChoiceKind.DEFAULT_LAYOUT_SETTINGS -> NowPlayingLayout.DEFAULT
                        SettingsChoiceKind.VINYL_LAYOUT_SETTINGS -> NowPlayingLayout.VINYL
                        SettingsChoiceKind.POSTER_LAYOUT_SETTINGS -> NowPlayingLayout.POSTER
                        SettingsChoiceKind.STAGE_LAYOUT_SETTINGS -> NowPlayingLayout.STAGE
                        else -> layout
                    },
                    onApply = {
                        AppSettings.applyNowPlayingLayoutSettings(
                            it,
                            defaultHide,
                            vinylHide,
                            posterHide,
                            fullBleed,
                            theme,
                            stageHideVolume = stageHide,
                            defaultAudioInfo = defaultAudioInfo,
                            vinylAudioInfo = vinylAudioInfo,
                            posterAudioInfo = posterAudioInfo,
                            stageAudioInfo = stageAudioInfo,
                            amoledBlack = amoledBlack,
                        )
                        onChosen()
                    },
                    onDismiss = onChosen,
                    modifier = if (fixedPage) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth(),
                    showTitle = false,
                    artwork = currentArtwork,
                    hideVolumeFor = hideVolume,
                    defaultArtworkFullBleed = fullBleed,
                    defaultPlayerTheme = theme,
                    availableHeight = windowHeight,
                    options = { skin ->
                        Column(Modifier.fillMaxWidth()) {
                            if (skin == NowPlayingLayout.VINYL) {
                                SettingsRow(
                                    icon = SfIcons.Appearance,
                                    title = stringResource(R.string.vinyl_appearance),
                                    trailing = { Chevron() },
                                    onClick = { onOpenChoice(SettingsChoiceKind.VINYL_APPEARANCE) },
                                )
                            }
                            val volumeHidden = hideVolume(skin)
                            val setVolumeHidden: (Boolean) -> Unit = { hidden ->
                                when (skin) {
                                    NowPlayingLayout.DEFAULT -> defaultHide = hidden
                                    NowPlayingLayout.VINYL -> vinylHide = hidden
                                    NowPlayingLayout.POSTER -> posterHide = hidden
                                    NowPlayingLayout.STAGE -> stageHide = hidden
                                }
                            }
                            SettingsRow(
                                icon = SfIcons.VolumeOff,
                                title = stringResource(R.string.hide_volume_bar),
                                trailing = { ExpressiveSwitch(checked = volumeHidden, onCheckedChange = setVolumeHidden) },
                                onClick = { setVolumeHidden(!volumeHidden) },
                            )
                            val audioInfoShown = audioInfoFor(skin)
                            val setAudioInfoShown: (Boolean) -> Unit = { shown ->
                                when (skin) {
                                    NowPlayingLayout.DEFAULT -> defaultAudioInfo = shown
                                    NowPlayingLayout.VINYL -> vinylAudioInfo = shown
                                    NowPlayingLayout.POSTER -> posterAudioInfo = shown
                                    NowPlayingLayout.STAGE -> stageAudioInfo = shown
                                }
                                AppSettings.setShowAudioInfo(skin, shown)
                            }
                            SettingsRow(
                                icon = SfIcons.GraphicEq,
                                title = stringResource(R.string.show_audio_info),
                                subtitle = stringResource(R.string.show_audio_info_subtitle),
                                trailing = { ExpressiveSwitch(checked = audioInfoShown, onCheckedChange = setAudioInfoShown) },
                                onClick = { setAudioInfoShown(!audioInfoShown) },
                            )
                            // Stage has it at its foot, with no bar's label to take the place of.
                            if (audioInfoShown && skin != NowPlayingLayout.STAGE) AudioInfoUnderBarRow()
                            SettingsRow(
                                icon = SfIcons.Appearance,
                                title = stringResource(R.string.player_amoled_black),
                                subtitle = stringResource(R.string.player_amoled_black_subtitle),
                                trailing = {
                                    ExpressiveSwitch(
                                        checked = amoledBlack,
                                        onCheckedChange = {
                                            amoledBlack = it
                                            AppSettings.setPlayerAmoledBlack(it)
                                        },
                                    )
                                },
                                onClick = {
                                    val next = !amoledBlack
                                    amoledBlack = next
                                    AppSettings.setPlayerAmoledBlack(next)
                                },
                            )
                            if (skin == NowPlayingLayout.STAGE) {
                                StageDiffuseOptionRow()
                            }
                            if (skin == NowPlayingLayout.VINYL) {
                                SettingsRow(
                                    icon = SfIcons.Album,
                                    title = stringResource(R.string.vinyl_landscape_full_disc),
                                    subtitle = stringResource(R.string.vinyl_landscape_full_disc_subtitle),
                                    trailing = { ExpressiveSwitch(checked = vinylLandscapeFullDisc, onCheckedChange = AppSettings::setVinylLandscapeFullDisc) },
                                    onClick = { AppSettings.setVinylLandscapeFullDisc(!vinylLandscapeFullDisc) },
                                )
                            }
                            if (skin == NowPlayingLayout.POSTER) {
                                SettingsRow(
                                    icon = SfIcons.GraphicEq,
                                    title = stringResource(R.string.poster_visualizer),
                                    subtitle = stringResource(R.string.poster_visualizer_subtitle),
                                    trailing = { ExpressiveSwitch(checked = posterVisualizer, onCheckedChange = AppSettings::setPosterVisualizer) },
                                    onClick = { AppSettings.setPosterVisualizer(!posterVisualizer) },
                                )
                                SettingsRow(
                                    icon = SfIcons.Notes,
                                    title = stringResource(R.string.synced_lyrics),
                                    subtitle = stringResource(R.string.poster_live_lyrics_subtitle),
                                    trailing = { ExpressiveSwitch(checked = syncedLyrics, onCheckedChange = AppSettings::setSyncedLyrics) },
                                    onClick = { AppSettings.setSyncedLyrics(!syncedLyrics) },
                                )
                                SettingsRow(
                                    icon = SfIcons.AutoAwesome,
                                    title = stringResource(R.string.poster_interactive_lyrics),
                                    subtitle = stringResource(R.string.poster_interactive_lyrics_subtitle),
                                    titleMaxLines = 2,
                                    trailing = { ExpressiveSwitch(checked = posterInteractiveLyrics, onCheckedChange = AppSettings::setPosterInteractiveLyrics) },
                                    onClick = { AppSettings.setPosterInteractiveLyrics(!posterInteractiveLyrics) },
                                )
                            }
                            if (skin == NowPlayingLayout.DEFAULT) {
                                if (fullBleedArtworkAvailable(windowWidth)) {
                                    SettingsRow(
                                        icon = SfIcons.Fullscreen,
                                        title = stringResource(R.string.full_screen_cover_art),
                                        subtitle = stringResource(R.string.full_screen_cover_art_subtitle),
                                        trailing = { ExpressiveSwitch(checked = fullBleed, onCheckedChange = { fullBleed = it }) },
                                        onClick = { fullBleed = !fullBleed },
                                    )
                                }
                                SettingsRow(
                                    icon = SfIcons.Gradient,
                                    title = stringResource(R.string.player_theme),
                                    subtitle = theme.description(),
                                )
                                SegmentedControl(
                                    options = PlayerTheme.entries.map { it.localizedLabel() },
                                    selectedIndex = theme.ordinal,
                                    onSelect = { theme = PlayerTheme.entries[it] },
                                    modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, top = 4.dp, bottom = 8.dp),
                                )
                            }
                        }
                    },
                )
            }
            SettingsChoiceKind.VINYL_APPEARANCE -> {
                val appearance by AppSettings.vinylAppearance.collectAsStateWithLifecycle()
                val bottomClearance = if (landscapeWindow) 0.dp else contentPadding.calculateBottomPadding()
                VinylAppearanceEditor(
                    appearance, AppSettings::setVinylAppearance, currentArtwork,
                    Modifier.fillMaxWidth().weight(1f).padding(horizontal = ROW_INSET),
                    availableHeight = windowHeight,
                    bottomContentPadding = bottomClearance,
                )
            }
            SettingsChoiceKind.LYRICS_STYLE -> {
                val style by AppSettings.lyricsStyle.collectAsStateWithLifecycle()
                LyricsStyleSample(style, Modifier.fillMaxWidth().padding(ROW_INSET))
                ChoiceGroup(
                    options = LyricsStyle.entries - LyricsStyle.DEFAULT,
                    selected = style,
                    label = { lyricsStyleLabel(it) },
                    footer = stringResource(R.string.lyrics_style_scope),
                    onSelect = AppSettings::setLyricsStyle,
                )
            }
            SettingsChoiceKind.LYRICS_APPEARANCE -> {
                LyricsAppearanceSettings()
            }
            SettingsChoiceKind.MOTION_ART_WIFI, SettingsChoiceKind.MOTION_ART_CELLULAR ->
                MotionArtQualityChoice(wifi = choice == SettingsChoiceKind.MOTION_ART_WIFI, onChosen = onChosen)
            SettingsChoiceKind.FONT -> {
                val selected by AppSettings.appFont.collectAsStateWithLifecycle()
                ChoiceGroup(
                    options = AppFont.entries,
                    selected = selected,
                    label = { it.localizedLabel() },
                    detail = { it.description() },
                    footer = stringResource(R.string.font_footer),
                ) { font ->
                    AppSettings.setAppFont(font)
                    onChosen()
                }
            }
        }
        if (!fixedPage) Spacer(Modifier.height(32.dp))
    }
}

/**
 * A card of options, one of them ticked: the body of every choice page. A
 * label and a dimmer line under it per option; [enabled] greys out the ones
 * this device can't take.
 */
@Composable
internal fun <T> ChoiceGroup(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    footer: String?,
    detail: (@Composable (T) -> String)? = null,
    enabled: (T) -> Boolean = { true },
    /** Set where the card is one of several on its page rather than the whole of it. */
    header: String? = null,
    onSelect: (T) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    // Every page it is the body of leads with its large heading — see
    // [SettingsPageTitle], whose own bottom padding is all the room it needs.
    SettingsGroup(header = header, footer = footer, topSpacing = 0.dp) {
        options.forEachIndexed { index, option ->
            if (index > 0) {
                CardGap()
            }
            val available = enabled(option)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = available) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(option)
                    }
                    .alpha(if (available) 1f else 0.45f)
                    .heightIn(min = 52.dp)
                    .padding(horizontal = ROW_INSET, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = label(option),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    detail?.let {
                        Text(
                            text = it(option),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (option == selected) {
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        SfIcons.Check,
                        contentDescription = stringResource(R.string.selected),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StageDiffuseOptionRow() {
    val enabled by AppSettings.stageDiffuseBackground.collectAsStateWithLifecycle()
    SettingsRow(
        icon = SfIcons.Gradient,
        title = stringResource(R.string.stage_diffuse_background),
        subtitle = stringResource(R.string.stage_diffuse_background_subtitle),
        trailing = {
            ExpressiveSwitch(
                checked = enabled,
                onCheckedChange = AppSettings::setStageDiffuseBackground,
            )
        },
        onClick = { AppSettings.setStageDiffuseBackground(!enabled) },
    )
}

/** Who sets the attached DAC's loudness on Direct USB. Its state is read here, not in the page. */
@Composable
private fun VolumeScalingSettingsRow(title: String) {
    val context = LocalContext.current
    val scaling by BitPerfectOutput.volumeScaling.collectAsStateWithLifecycle()
    val chosen = scaling ?: return
    SettingsRow(
        icon = SfIcons.VolumeUp,
        title = title,
        subtitle = stringResource(
            when (chosen) {
                VolumeScaling.NONE -> R.string.usb_volume_scaling_none_subtitle
                VolumeScaling.SYSTEM -> R.string.usb_volume_scaling_system_subtitle
                VolumeScaling.APP -> R.string.usb_volume_scaling_app_subtitle
            },
        ),
    )
    SegmentedControl(
        options = listOf(
            stringResource(R.string.usb_volume_scaling_none),
            stringResource(R.string.usb_volume_scaling_system),
            stringResource(R.string.usb_volume_scaling_app),
        ),
        selectedIndex = chosen.ordinal,
        onSelect = { BitPerfectOutput.chooseVolumeScaling(context, VolumeScaling.entries[it]) },
        modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
    )
    if (chosen == VolumeScaling.NONE) HardwareVolumeRow()
}

/**
 * The DAC's own volume in its own decibels, which is all that sets the loudness without scaling.
 * It shows what the DAC answered rather than what was asked for. Nothing for a DAC that has none,
 * and it can only be set while Direct USB holds the DAC.
 */
@Composable
private fun HardwareVolumeRow() {
    val known by BitPerfectOutput.usbHasHardwareVolume.collectAsStateWithLifecycle()
    val volume by BitPerfectOutput.hardwareVolume.collectAsStateWithLifecycle()
    val read by DacVolume.readDb.collectAsStateWithLifecycle()
    val title = stringResource(R.string.dac_volume_hardware)
    val open = volume?.takeIf { it.available && it.maxDb > it.minDb }
    val answered = read
    if (open == null || answered == null) {
        if (known) {
            SettingsRow(
                icon = SfIcons.VolumeUp,
                title = title,
                subtitle = stringResource(R.string.usb_volume_waiting),
            )
        }
        return
    }
    // Where the finger is, until the DAC has answered.
    var wanted by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(wanted, answered) {
        val asked = wanted ?: return@LaunchedEffect
        if (kotlin.math.abs(asked - answered) > maxOf(open.stepDb, 0.05)) delay(DAC_ANSWER_MS)
        wanted = null
    }
    val shown = wanted ?: answered
    val at = shown.coerceIn(open.minDb, open.maxDb)
    val press = dacPressDb(open.stepDb)
    val ask: (Double) -> Unit = { db ->
        val target = db.coerceIn(open.minDb, open.maxDb)
        wanted = target
        DacVolume.setDb(target)
    }
    SliderRow(
        icon = SfIcons.VolumeUp,
        title = title,
        subtitle = stringResource(R.string.dac_volume_own_range, dacNumber(open.minDb), dacNumber(open.maxDb)),
        value = signedDb(shown, open.stepDb),
        sliderValue = at.toFloat(),
        onSliderValue = { ask(snapDb(it.toDouble(), open.minDb, open.stepDb)) },
        valueRange = open.minDb.toFloat()..open.maxDb.toFloat(),
        steps = 0,
    )
    Row(
        modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FilledTonalIconButton(
            onClick = { ask(at - press) },
            enabled = at > open.minDb,
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.dac_volume_lower))
        }
        FilledTonalIconButton(
            onClick = { ask(at + press) },
            enabled = at < open.maxDb,
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.dac_volume_raise))
        }
    }
}

/** How long the row holds a level the DAC has not confirmed. */
private const val DAC_ANSWER_MS = 1_000L

/** `+3.0 dB`, `0.0 dB`, `\u221223.5 dB`, with a second decimal for a DAC whose steps need one; silence is `\u2212\u221e dB`. */
internal fun signedDb(db: Double, stepDb: Double): String {
    if (db == Double.NEGATIVE_INFINITY) return "\u2212\u221e dB"
    val tenths = stepDb * 10
    val decimals = if (stepDb < 0.1 || kotlin.math.abs(tenths - kotlin.math.round(tenths)) < 1e-6) 1 else 2
    val size = "%.${decimals}f".format(java.util.Locale.ROOT, kotlin.math.abs(db))
    val sign = when {
        size.all { it == '0' || it == '.' } -> ""
        db > 0 -> "+"
        else -> "\u2212"
    }
    return "$sign$size dB"
}

/** One press: the DAC's own step, or as many of them as make half a decibel where they are finer. */
internal fun dacPressDb(stepDb: Double): Double =
    if (stepDb <= 0.0) 0.5 else stepDb * kotlin.math.ceil(0.5 / stepDb - 1e-9).coerceAtLeast(1.0)

/** The step of the DAC nearest to [db], counted from its minimum. */
internal fun snapDb(db: Double, minDb: Double, stepDb: Double): Double =
    if (stepDb <= 0.0) db else minDb + kotlin.math.round((db - minDb) / stepDb) * stepDb

/** What the plugged-in USB DAC says it is; not on screen without one. It only tells, so nothing here is tapped. */
@Composable
@NonRestartableComposable
private fun ConnectedDacSection(search: SettingsSearch) {
    val attached = rememberUsbDacAttached()
    val known by ConnectedDac.info.collectAsStateWithLifecycle()
    val dac = known?.takeIf { attached } ?: return
    val title = stringResource(R.string.connected_dac)
    val rates = stringResource(R.string.dac_sample_rates) to dacRates(dac.sampleRatesHz)
    val depth = stringResource(R.string.dac_bit_depth) to dacDepths(dac.bitDepths)
    val volume = stringResource(R.string.dac_volume_control) to when (val own = dac.volume) {
        is DacVolumeInfo.Own -> if (own.minDb != null && own.maxDb != null) {
            stringResource(R.string.dac_volume_own_range, dacNumber(own.minDb), dacNumber(own.maxDb))
        } else {
            stringResource(R.string.dac_volume_own)
        }
        DacVolumeInfo.None -> stringResource(R.string.dac_volume_none)
        null -> null
    }
    val audioClass = stringResource(R.string.dac_audio_class) to dac.audioClass
    val usbId = stringResource(R.string.dac_usb_id) to dac.usbId
    SearchableSettingsGroup(search, header = title, keepHeader = true) {
        row(
            dac.name, dac.maker, rates.first, depth.first, volume.first, audioClass.first, usbId.first,
            "usb", "dac", "uac", "khz", "vendor", "hardware",
        ) {
            Column(Modifier.padding(bottom = 10.dp)) {
                SettingsRow(
                    icon = SfIcons.Usb,
                    title = dac.name,
                    subtitle = dac.maker?.takeUnless { dac.name.contains(it, ignoreCase = true) },
                    titleMaxLines = 2,
                )
                for ((label, value) in listOf(rates, depth, volume, audioClass, usbId)) {
                    if (value != null) DacFactRow(label, value)
                }
            }
        }
    }
    // The page's next card has no header of its own to stand off by.
    if (search.inPage) Spacer(Modifier.height(26.dp))
}

/** The value stands under its label: a DAC may name ten sample rates, and labels are long in some languages. */
@Composable
private fun DacFactRow(label: String, value: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .padding(start = TEXT_INSET, end = ROW_INSET, top = 5.dp, bottom = 5.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

/**
 * The option to light for the [saved] value; [default]'s for one that is no longer offered. Every
 * offered value lights its own, or a choice that was made looks as if it had not taken.
 */
internal fun <T> List<T>.shownIndex(saved: T, default: T): Int =
    indexOf(saved).takeIf { it >= 0 } ?: indexOf(default).coerceAtLeast(0)

/** `44.1, 48, 96 kHz`; null when the DAC has named none. */
internal fun dacRates(ratesHz: List<Int>): String? = ratesHz.takeIf { it.isNotEmpty() }
    ?.joinToString(", ", postfix = " kHz") { dacNumber(it / 1000.0) }

/** `16, 24, 32-bit`; null when none is known. */
internal fun dacDepths(bits: List<Int>): String? = bits.takeIf { it.isNotEmpty() }?.joinToString(", ", postfix = "-bit")

/** One decimal at most, and none for a whole number. */
internal fun dacNumber(value: Double): String =
    "%.1f".format(java.util.Locale.ROOT, value).removeSuffix(".0").let { if (it == "-0") "0" else it }

@Composable
private fun UsbDacSettingsSection(
    search: SettingsSearch,
    context: android.content.Context,
    bitPerfectMode: BitPerfectMode,
    bitPerfectStatus: BitPerfectOutput.Status,
    bitPerfectReady: Boolean,
    outputStatus: AudioOutputStatus.Snapshot,
    usbBitPerfectDriver: BitPerfectMode,
    dacVolume: app.shift.player.playback.audio.bitperfect.usb.UsbVolume.Snapshot?,
    usbHasHardwareVolume: Boolean,
    fixedVolumeDevice: BitPerfectOutput.FixedVolumeDevice?,
    softwareVolume: Float?,
    dacAttached: Boolean,
    reconnectOnRateChange: Boolean?,
    leadInChoice: Int?,
    convertForLimitedDac: Boolean,
    onConfirmResetDac: () -> Unit,
) {
    val bitPerfectEnabled = bitPerfectMode != BitPerfectMode.OFF
    val hasVerifiedUsbHardwareVolume = dacVolume != null || usbHasHardwareVolume
    val queueProfile by AppSettings.usbQueueProfile.collectAsStateWithLifecycle()
    val adaptiveQueue by AppSettings.usbAdaptiveQueue.collectAsStateWithLifecycle()
    val cancelOnFlush by AppSettings.usbCancelInFlightOnFlush.collectAsStateWithLifecycle()
    val padded24Bit by AppSettings.usbPadded24Bit.collectAsStateWithLifecycle()
    val extendedQuirks by AppSettings.usbExtendedQuirks.collectAsStateWithLifecycle()
    val allowUnverifiedClock by AppSettings.usbAllowUnverifiedClock.collectAsStateWithLifecycle()
    val safetyPlugEnabled by AppSettings.usbSafetyPlugEnabled.collectAsStateWithLifecycle()
    val safetyPlugCap by AppSettings.usbSafetyPlugCap.collectAsStateWithLifecycle()
    val hearingFadeEnabled by AppSettings.usbHearingFadeEnabled.collectAsStateWithLifecycle()
    val hearingFadeMinutes by AppSettings.usbHearingFadeMinutes.collectAsStateWithLifecycle()
    val hearingFadeFloor by AppSettings.usbHearingFadeFloor.collectAsStateWithLifecycle()
    val ignoreAudioFocus by AppSettings.usbIgnoreAudioFocus.collectAsStateWithLifecycle()

    SearchableSettingsGroup(
        search,
        header = stringResource(R.string.usb_dac_settings),
    ) {
        val bitPerfectTitle = stringResource(R.string.bit_perfect_output)
        row(bitPerfectTitle, "usb", "dac", "exclusive", "hi-res", "bitperfect", "uac2") {
            SettingsRow(
                icon = SfIcons.Usb,
                title = bitPerfectTitle,
                subtitle = bitPerfectSummary(
                    bitPerfectMode, bitPerfectStatus, softwareVolume != null, outputStatus.deviceName,
                ),
                trailing = {
                    ExpressiveSwitch(
                        checked = bitPerfectEnabled,
                        onCheckedChange = AppSettings::setBitPerfectEnabled,
                    )
                },
                onClick = { AppSettings.setBitPerfectEnabled(!bitPerfectEnabled) },
            )
        }
        // Also for a DAC with its own volume while Shift's is the one in use.
        val shiftVolume = bitPerfectMode == BitPerfectMode.USB_DIRECT && softwareVolume != null
        if ((fixedVolumeDevice != null || outputStatus.isUsb) && (!hasVerifiedUsbHardwareVolume || shiftVolume)) {
            val level = softwareVolume
            val title = stringResource(R.string.dac_volume)
            row(title, "volume", "usb", "dac", divided = false) {
                if (level != null) {
                    SliderRow(
                        icon = SfIcons.VolumeUp,
                        title = title,
                        subtitle = stringResource(
                            if (bitPerfectStatus.driver == BitPerfectDriver.USB_DIRECT.label) {
                                R.string.usb_volume_software_active
                            } else {
                                R.string.dac_volume_software
                            },
                        ),
                        value = "${(level * 100).toInt()}%",
                        sliderValue = level,
                        onSliderValue = { app.shift.player.playback.audio.bitperfect.DacVolume.set(it) },
                        valueRange = 0f..1f,
                        steps = 0,
                    )
                } else {
                    SettingsRow(
                        icon = SfIcons.VolumeUp,
                        title = title,
                        subtitle = stringResource(when {
                            bitPerfectStatus.driver == BitPerfectDriver.USB_DIRECT.label && bitPerfectStatus.active &&
                                bitPerfectStatus.selectedVolumeMode == UsbVolumeMode.FIXED -> R.string.usb_volume_fixed
                            bitPerfectStatus.active -> R.string.usb_volume_android
                            bitPerfectMode == BitPerfectMode.USB_DIRECT -> R.string.usb_volume_waiting
                            else -> R.string.usb_volume_android
                        }),
                    )
                }
            }
        }
        if (bitPerfectMode == BitPerfectMode.USB_DIRECT && fixedVolumeDevice != null) {
            val title = stringResource(R.string.usb_volume_scaling)
            row(title, stringResource(R.string.dac_volume_hardware), "volume", "usb", "dac", "uac", "scaling", "gain", "software", "hardware") {
                VolumeScalingSettingsRow(title)
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // One switch: Direct USB on, or the Android Audio Engine.
            val directUsbTitle = stringResource(R.string.usb_dac_driver_direct)
            row(
                directUsbTitle,
                stringResource(R.string.usb_dac_driver),
                stringResource(R.string.usb_dac_driver_android_14),
                "usb", "dac", "driver", "android", "direct", "exclusive",
            ) {
                val direct = usbBitPerfectDriver == BitPerfectMode.USB_DIRECT
                val choose: (Boolean) -> Unit = { on ->
                    BitPerfectOutput.chooseUsbDriver(context, if (on) BitPerfectMode.USB_DIRECT else BitPerfectMode.USB_ANDROID)
                }
                SettingsRow(
                    icon = SfIcons.Usb,
                    title = directUsbTitle,
                    subtitle = stringResource(
                        if (dacAttached) R.string.usb_dac_driver_subtitle else R.string.usb_dac_driver_default_subtitle,
                    ),
                    trailing = { ExpressiveSwitch(checked = direct, onCheckedChange = choose) },
                    onClick = { choose(!direct) },
                )
            }
        }
        // Not USB-only: the format Shift hands Android for any output, so on every version.
        val outputPrecisionTitle = stringResource(R.string.output_precision)
        row(outputPrecisionTitle, "precision", "pcm", "bit depth", "sample rate", "32-bit", "float", "output") {
            val outputPcmMode by AppSettings.outputPcmMode.collectAsStateWithLifecycle()
            BypassedByBitPerfect(bitPerfectReady) {
                SettingsRow(
                    icon = SfIcons.GraphicEq,
                    title = outputPrecisionTitle,
                    subtitle = when {
                        bitPerfectStatus.dacOutputVerified || bitPerfectStatus.exclusiveOutputVerified ||
                            bitPerfectStatus.androidMixerOutputVerified ->
                            "${bitPerfectStatus.outputBits}-bit PCM · " +
                                "${bitPerfectStatus.sampleRateHz / 1000.0} kHz · ${bitPerfectStatus.driver}"
                        !bitPerfectStatus.active && outputStatus.actualEncoding != null ->
                            listOfNotNull(
                                AudioOutputStatus.encodingLabel(outputStatus),
                                outputStatus.actualSampleRateHz?.let { "${it / 1000.0} kHz" },
                                outputStatus.deviceName,
                            ).joinToString(" · ")
                        else -> stringResource(R.string.output_precision_subtitle)
                    },
                )
                SegmentedControl(
                    options = OutputPcmMode.entries.map(OutputPcmMode::label),
                    selectedIndex = OutputPcmMode.entries.indexOf(outputPcmMode),
                    onSelect = { AppSettings.setOutputPcmMode(OutputPcmMode.entries[it]) },
                    modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
                )
            }
        }
        val reconnect = reconnectOnRateChange
        if (bitPerfectEnabled && bitPerfectMode == BitPerfectMode.USB_DIRECT && reconnect != null) {
            val rateSwitchTitle = stringResource(R.string.sample_rate_switching)
            row(rateSwitchTitle, "usb", "dac", "rate", "reconnect", "switching") {
                SettingsRow(
                    icon = SfIcons.Usb,
                    title = rateSwitchTitle,
                    subtitle = stringResource(R.string.sample_rate_switching_subtitle),
                )
                SegmentedControl(
                    options = listOf(
                        stringResource(R.string.sample_rate_keep_dac),
                        stringResource(R.string.sample_rate_reconnect),
                    ),
                    selectedIndex = if (reconnect) 1 else 0,
                    onSelect = { BitPerfectOutput.chooseRateSwitching(context, it == 1) },
                    modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
                )
            }
        }
        val leadIn = leadInChoice
        if (bitPerfectEnabled && leadIn != null) {
            val leadInTitle = stringResource(R.string.lead_in_silence)
            row(leadInTitle, "usb", "dac", "lead-in", "pop", "silence", "delay") {
                SettingsRow(
                    icon = SfIcons.Usb,
                    title = leadInTitle,
                    subtitle = stringResource(R.string.lead_in_silence_subtitle),
                )
                val offLabel = stringResource(R.string.off)
                SegmentedControl(
                    options = DacMemory.LEAD_IN_CHOICES_MS.map { millis ->
                        when {
                            millis == 0 -> offLabel
                            millis % 1_000 == 0 -> "${millis / 1_000} s"
                            else -> "%.1f s".format(millis / 1_000f)
                        }
                    },
                    selectedIndex = DacMemory.LEAD_IN_CHOICES_MS.indexOf(leadIn).coerceAtLeast(0),
                    onSelect = { BitPerfectOutput.chooseLeadIn(context, DacMemory.LEAD_IN_CHOICES_MS[it]) },
                    modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
                )
            }
        }
        if (bitPerfectEnabled && bitPerfectMode.isSupported) {
            val convertTitle = stringResource(R.string.convert_for_limited_dac)
            row(convertTitle, "usb", "dac", "convert", "resample") {
                SettingsRow(
                    icon = SfIcons.Tune,
                    title = convertTitle,
                    subtitle = stringResource(R.string.convert_for_limited_dac_subtitle),
                    trailing = {
                        ExpressiveSwitch(
                            checked = convertForLimitedDac,
                            onCheckedChange = AppSettings::setConvertForLimitedDac,
                        )
                    },
                    onClick = { AppSettings.setConvertForLimitedDac(!convertForLimitedDac) },
                )
            }
        }
        if (dacAttached) {
            val resetDacTitle = stringResource(R.string.reset_dac_settings)
            row(resetDacTitle, "usb", "dac", "volume", "reset") {
                SettingsRow(
                    icon = SfIcons.Usb,
                    title = resetDacTitle,
                    subtitle = stringResource(R.string.reset_dac_settings_subtitle),
                    onClick = onConfirmResetDac,
                    titleMaxLines = 2,
                )
            }
        }
    }

    if ((bitPerfectEnabled && bitPerfectMode == BitPerfectMode.USB_DIRECT) || search.isFiltering) SearchableSettingsGroup(
        search,
        header = stringResource(R.string.usb_safety_plug_section),
        footer = stringResource(R.string.usb_safety_plug_footer),
        keepHeader = true,
    ) {
        val safetyTitle = stringResource(R.string.usb_safety_plug_enabled)
        row(safetyTitle, "iem", "safety", "plug", "volume", "cap", "usb", "dac", "protect") {
            SettingsRow(
                icon = SfIcons.VolumeUp,
                title = safetyTitle,
                subtitle = stringResource(R.string.usb_safety_plug_enabled_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = safetyPlugEnabled,
                        onCheckedChange = AppSettings::setUsbSafetyPlugEnabled,
                    )
                },
                onClick = { AppSettings.setUsbSafetyPlugEnabled(!safetyPlugEnabled) },
            )
        }
        if (safetyPlugEnabled || search.isFiltering) {
            val capTitle = stringResource(R.string.usb_safety_plug_cap)
            val capPercent = (kotlin.math.round(safetyPlugCap * 100f)).toInt()
            row(capTitle, "iem", "safety", "cap", "startup", "volume", "percent") {
                SliderRow(
                    icon = SfIcons.Tune,
                    title = capTitle,
                    subtitle = stringResource(R.string.usb_safety_plug_cap_subtitle),
                    value = "$capPercent%",
                    sliderValue = safetyPlugCap,
                    onSliderValue = AppSettings::setUsbSafetyPlugCap,
                    valueRange = 0.10f..0.80f,
                    steps = 13,
                )
            }
        }
        val fadeTitle = stringResource(R.string.usb_hearing_fade_enabled)
        row(fadeTitle, "iem", "hearing", "fade", "lower", "fatigue", "timer", "volume") {
            SettingsRow(
                icon = SfIcons.Clock,
                title = fadeTitle,
                subtitle = stringResource(R.string.usb_hearing_fade_enabled_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = hearingFadeEnabled,
                        onCheckedChange = AppSettings::setUsbHearingFadeEnabled,
                    )
                },
                onClick = { AppSettings.setUsbHearingFadeEnabled(!hearingFadeEnabled) },
            )
        }
        if (hearingFadeEnabled || search.isFiltering) {
            val triggerTitle = stringResource(R.string.usb_hearing_fade_trigger)
            val minuteChoices = UsbHearingGuard.TRIGGER_MINUTES_CHOICES
            row(triggerTitle, "iem", "hearing", "minutes", "timer", "delay") {
                SettingsRow(
                    icon = SfIcons.Clock,
                    title = triggerTitle,
                )
                SegmentedControl(
                    options = minuteChoices.map { stringResource(R.string.usb_hearing_fade_minutes_value, it) },
                    selectedIndex = minuteChoices.shownIndex(hearingFadeMinutes, default = UsbHearingGuard.DEFAULT_TRIGGER_MINUTES),
                    onSelect = { AppSettings.setUsbHearingFadeMinutes(minuteChoices[it]) },
                    modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
                )
            }
            val floorTitle = stringResource(R.string.usb_hearing_fade_floor)
            val floorPercent = (kotlin.math.round(hearingFadeFloor * 100f)).toInt()
            row(floorTitle, "iem", "hearing", "floor", "minimum", "target", "volume") {
                SliderRow(
                    icon = SfIcons.Tune,
                    title = floorTitle,
                    value = "$floorPercent%",
                    sliderValue = hearingFadeFloor,
                    onSliderValue = AppSettings::setUsbHearingFadeFloor,
                    valueRange = 0.10f..0.50f,
                    steps = 7,
                )
            }
        }
        val ignoreFocusTitle = stringResource(R.string.usb_ignore_audio_focus)
        row(ignoreFocusTitle, "usb", "dac", "video", "focus", "audio focus", "pause", "speaker", "ignore") {
            SettingsRow(
                icon = SfIcons.VolumeOff,
                title = ignoreFocusTitle,
                subtitle = stringResource(R.string.usb_ignore_audio_focus_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = ignoreAudioFocus,
                        onCheckedChange = AppSettings::setUsbIgnoreAudioFocus,
                    )
                },
                onClick = { AppSettings.setUsbIgnoreAudioFocus(!ignoreAudioFocus) },
            )
        }
    }

    if ((bitPerfectEnabled && bitPerfectMode == BitPerfectMode.USB_DIRECT) || search.isFiltering) SearchableSettingsGroup(
        search,
        header = stringResource(R.string.usb_uac2_section),
        footer = stringResource(R.string.usb_uac2_footer),
        keepHeader = true,
    ) {
        val queueTitle = stringResource(R.string.usb_queue_profile)
        row(queueTitle, "uac2", "usb", "queue", "latency", "buffer", "cpu") {
            SettingsRow(
                icon = SfIcons.Tune,
                title = queueTitle,
                subtitle = stringResource(R.string.usb_queue_profile_subtitle),
            )
            val profiles = listOf("LOW_LATENCY", "BALANCED", "LOW_CPU")
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.usb_queue_low_latency),
                    stringResource(R.string.usb_queue_balanced),
                    stringResource(R.string.usb_queue_low_cpu),
                ),
                selectedIndex = profiles.shownIndex(queueProfile, default = "BALANCED"),
                onSelect = { AppSettings.setUsbQueueProfile(profiles[it]) },
                modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        val adaptiveTitle = stringResource(R.string.usb_adaptive_queue)
        row(adaptiveTitle, "uac2", "usb", "adaptive", "queue", "dropout") {
            SettingsRow(
                icon = SfIcons.GraphicEq,
                title = adaptiveTitle,
                subtitle = stringResource(R.string.usb_adaptive_queue_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = adaptiveQueue,
                        onCheckedChange = AppSettings::setUsbAdaptiveQueue,
                    )
                },
                onClick = { AppSettings.setUsbAdaptiveQueue(!adaptiveQueue) },
            )
        }
        val cancelTitle = stringResource(R.string.usb_cancel_on_flush)
        row(cancelTitle, "uac2", "usb", "flush", "seek", "cancel") {
            SettingsRow(
                icon = SfIcons.Usb,
                title = cancelTitle,
                subtitle = stringResource(R.string.usb_cancel_on_flush_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = cancelOnFlush,
                        onCheckedChange = AppSettings::setUsbCancelInFlightOnFlush,
                    )
                },
                onClick = { AppSettings.setUsbCancelInFlightOnFlush(!cancelOnFlush) },
            )
        }
        val paddedTitle = stringResource(R.string.usb_padded_24bit)
        row(paddedTitle, "uac2", "usb", "24-bit", "32-bit", "container", "subslot") {
            SettingsRow(
                icon = SfIcons.Tune,
                title = paddedTitle,
                subtitle = stringResource(R.string.usb_padded_24bit_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = padded24Bit,
                        onCheckedChange = AppSettings::setUsbPadded24Bit,
                    )
                },
                onClick = { AppSettings.setUsbPadded24Bit(!padded24Bit) },
            )
        }
        val quirksTitle = stringResource(R.string.usb_extended_quirks)
        row(quirksTitle, "uac2", "usb", "quirks", "compatibility", "dac") {
            SettingsRow(
                icon = SfIcons.Tune,
                title = quirksTitle,
                subtitle = stringResource(R.string.usb_extended_quirks_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = extendedQuirks,
                        onCheckedChange = AppSettings::setUsbExtendedQuirks,
                    )
                },
                onClick = { AppSettings.setUsbExtendedQuirks(!extendedQuirks) },
            )
        }
        val clockTitle = stringResource(R.string.usb_allow_unverified_clock)
        row(clockTitle, "uac2", "usb", "clock", "readback", "sample rate") {
            SettingsRow(
                icon = SfIcons.Clock,
                title = clockTitle,
                subtitle = stringResource(R.string.usb_allow_unverified_clock_subtitle),
                trailing = {
                    ExpressiveSwitch(
                        checked = allowUnverifiedClock,
                        onCheckedChange = AppSettings::setUsbAllowUnverifiedClock,
                    )
                },
                onClick = { AppSettings.setUsbAllowUnverifiedClock(!allowUnverifiedClock) },
            )
        }
    }
}
