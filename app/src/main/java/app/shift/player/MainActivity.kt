package app.shift.player

import app.shift.player.ui.navigation.pageMotion
import app.shift.player.ui.navigation.LocalPageStage
import app.shift.player.ui.components.LocalCoverTaps
import app.shift.player.ui.screens.SettingsChoiceKind
import app.shift.player.ui.screens.SettingsChoiceAlert
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.outlined.SystemUpdate
import app.shift.player.data.listentogether.ServerConnectionState
import app.shift.player.ui.expressive.ExpressiveBars
import app.shift.player.ui.expressive.orCider
import app.shift.player.ui.expressive.MiniPlayerControls
import app.shift.player.ui.expressive.MiniQueueSheet
import app.shift.player.ui.expressive.PlayerQueueSheet
import app.shift.player.ui.haptics.Haptic
import app.shift.player.ui.haptics.rememberHaptics
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.shift.player.auth.DiscordLoginScreen
import app.shift.player.data.AppUpdateChecker
import app.shift.player.data.LocalMediaRepository
import app.shift.player.data.listentogether.JamInviteLink
import app.shift.player.data.listentogether.ListenTogether
import app.shift.player.data.listentogether.PartyTracks
import app.shift.player.data.listentogether.partyQueueIndexOf
import app.shift.player.data.NerdStats
import app.shift.player.data.TrackLog
import app.shift.player.data.model.BrowseType
import app.shift.player.data.model.HomeShelf
import app.shift.player.data.model.LikeStatus
import app.shift.player.data.model.PlaybackSourceType
import app.shift.player.data.model.ShelfItem
import app.shift.player.data.model.Song
import app.shift.player.data.model.UiState
import app.shift.player.data.model.UserPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import app.shift.player.data.model.durationMillis
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.DownloadSaveMode
import app.shift.player.data.settings.NowPlayingLayout
import app.shift.player.data.settings.ThemeMode
import app.shift.player.playback.audio.bitperfect.BitPerfectOutput
import app.shift.player.ui.components.DacVolumeHud
import app.shift.player.ui.components.DacVolumeKeys
import app.shift.player.ui.components.LocalPlayingBarsMotion
import app.shift.player.ui.components.handleDacVolumeKey
import app.shift.player.ui.components.VolumeHud
import app.shift.player.ui.navigation.AppDestination
import app.shift.player.ui.navigation.AppRoute
import app.shift.player.ui.navigation.rememberPageBack
import app.shift.player.ui.player.CiderNowPlaying
import app.shift.player.ui.player.PlayerBackGesture
import app.shift.player.ui.screens.EqualizerPresetPage
import app.shift.player.ui.screens.SettingsChoicePage
import app.shift.player.ui.screens.WearOsScreen
import app.shift.player.ui.screens.DriveBackupAlerts
import app.shift.player.ui.screens.DriveBackupAlertsHost
import app.shift.player.ui.screens.DriveBackupScreen
import app.shift.player.ui.screens.DriveDevicesScreen
import app.shift.player.ui.screens.AccountAndScrobblingScreen
import app.shift.player.ui.screens.DiscordDialog
import app.shift.player.ui.screens.DiscordDialogHost
import app.shift.player.ui.screens.CiderLinkAlert
import app.shift.player.ui.screens.CiderPairingAlert
import app.shift.player.ui.screens.CiderPlaylistScreen
import app.shift.player.ui.screens.CiderScreen
import app.shift.player.ui.screens.DiscordScreen
import app.shift.player.ui.screens.EqualizerScreen
import app.shift.player.ui.screens.HistoryScreen
import app.shift.player.ui.screens.libraryDeviceItems
import app.shift.player.ui.screens.downloadsItem
import app.shift.player.ui.screens.libraryLinks
import app.shift.player.ui.screens.libraryPlaylistItems
import app.shift.player.ui.screens.CACHE_FOLDER_BROWSE_ID
import app.shift.player.ui.screens.ListenTogetherScreen
import app.shift.player.ui.screens.PartyServerEditor
import app.shift.player.ui.screens.SignatureApiEditor
import app.shift.player.ui.screens.SettingsScreen
import app.shift.player.ui.screens.SettingsSearchBox
import app.shift.player.ui.screens.SourceEditorAlert
import app.shift.player.ui.screens.SourcesScreen
import app.shift.player.playback.AudioCache
import app.shift.player.playback.LinkRequest
import app.shift.player.playback.MusicLink
import app.shift.player.playback.PlayerDeepLink
import app.shift.player.playback.QueueCoordinator
import app.shift.player.playback.QueueCoordinator.asQueueEntry
import app.shift.player.playback.QueueShuffle
import app.shift.player.playback.QueueSource
import app.shift.player.playback.cast.CastController
import app.shift.player.data.model.QueueTier
import app.shift.player.playback.moveQueueEntryToUser
import app.shift.player.playback.jumpInQueue
import app.shift.player.playback.QueueScreenUndo
import app.shift.player.playback.removeQueueItemWithUndo
import app.shift.player.playback.removeQueueEntriesWithUndo
import app.shift.player.playback.clearUserQueueWithUndo
import app.shift.player.playback.undoQueueEdit
import app.shift.player.playback.playSongs
import app.shift.player.playback.BoundedQueuePlanner
import app.shift.player.playback.playBoundedContext
import app.shift.player.playback.toMediaItem
import app.shift.player.playback.toSong
import app.shift.player.playback.toggleShuffle
import app.shift.player.download.DownloadStore
import app.shift.player.download.Downloads
import app.shift.player.ui.components.BrowseActionsMenu
import app.shift.player.ui.components.BrowseTarget
import app.shift.player.ui.components.ConfirmationAlert
import app.shift.player.ui.components.DownloadManagerPage
import app.shift.player.ui.components.PlaylistPickerSheet
import app.shift.player.ui.components.QueuePlaylistPicker
import app.shift.player.ui.components.ReorderPlaylistPage
import app.shift.player.ui.components.LongPressOrigin
import app.shift.player.ui.components.MenuAnchor
import app.shift.player.ui.components.menuAnchor
import app.shift.player.ui.components.LyricsProviderMenuState
import app.shift.player.ui.components.SongActionsMenu
import app.shift.player.ui.expressive.ExpressiveMenuPopover
import app.shift.player.ui.expressive.PlayerQuickActions
import app.shift.player.ui.expressive.rememberCoverColors
import app.shift.player.ui.components.HeldContextMenu
import app.shift.player.ui.components.HeldItem
import app.shift.player.playback.rememberMediaController
import app.shift.player.playback.fromCider
import app.shift.player.playback.rememberShownPlayer
import app.shift.player.playback.setQueueDragActive
import app.shift.player.ui.LocalPages
import app.shift.player.ui.MainViewModel
import app.shift.player.ui.canDownload
import app.shift.player.ui.isUnavailable
import app.shift.player.ui.playableOrAll
import app.shift.player.ui.withFileUri
import app.shift.player.ui.SearchSource
import app.shift.player.ui.components.BottomFadeScrim
import app.shift.player.ui.components.FloatingBarsTapGuard
import app.shift.player.ui.components.BottomTab
import app.shift.player.ui.components.FLOATING_BAR_MAX_WIDTH
import app.shift.player.ui.components.FolderMenu
import app.shift.player.ui.components.FolderViews
import app.shift.player.ui.components.FrostedTopBar
import app.shift.player.ui.components.LibrarySortMenu
import app.shift.player.ui.components.SongSortMenu
import app.shift.player.data.sources.SourceConfig
import app.shift.player.data.sources.SourceRegistry
import app.shift.player.ui.components.CiderSongMenu
import app.shift.player.ui.components.ListenBrainzTokenAlert
import app.shift.player.ui.components.QueueActionNotice
import app.shift.player.ui.components.QueueActionNoticeHost
import app.shift.player.ui.components.devicePlaylistChoices
import app.shift.player.ui.screens.SegmentedControl
import app.shift.player.ui.components.SearchField
import app.shift.player.sharedui.resources.Res as SharedRes
import app.shift.player.sharedui.resources.search_servers_hint
import app.shift.player.sharedui.resources.search_library_hint
import app.shift.player.ui.components.TopBarDownloadButton
import app.shift.player.ui.components.topBarContentPadding
import app.shift.player.ui.components.topBarHeight
import app.shift.player.ui.components.AppLanguageDialog
import app.shift.player.ui.components.TranslationLanguageDialog
import app.shift.player.ui.components.LyricsSourcesDialog
import app.shift.player.data.lyrics.lyricsArtist
import app.shift.player.ui.components.ServerEditorHost
import app.shift.player.ui.components.UpdateAvailableDialog
import app.shift.player.ui.components.WebDavConflictAlert
import app.shift.player.ui.components.FieldConfig
import app.shift.player.ui.icons.ShiftIcons
import androidx.media3.common.Player
import app.shift.player.ui.player.NowPlayingLayoutPicker
import app.shift.player.ui.player.NowPlayingScreen
import app.shift.player.ui.player.rememberMiniAutoMixArtwork
import app.shift.player.ui.player.QueueBulkAction
import kotlinx.coroutines.CompletableDeferred
import app.shift.player.ui.mixit.MixItSheetHost
import app.shift.player.ui.mixit.MixItSheetRequest
import app.shift.player.ui.player.PlayerSheetMotion
import app.shift.player.ui.player.sheet.PlayerSheet
import app.shift.player.ui.player.sheet.PlayerSheetState
import app.shift.player.ui.player.sheet.PlayerSheetValue
import app.shift.player.ui.player.sheet.playerSheetScrimColor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import app.shift.player.ui.components.MiniPlayerPull
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionOnScreen
import app.shift.player.ui.player.LocalPlayerDock
import app.shift.player.ui.player.PlayerDock
import app.shift.player.ui.player.growFromMiniBar
import app.shift.player.ui.screens.DetailScreen
import app.shift.player.ui.screens.sortedForDetail
import app.shift.player.ui.screens.songSortForBrowseId
import app.shift.player.ui.screens.LocalFolder
import app.shift.player.ui.screens.LocalFolderState
import app.shift.player.ui.screens.HomeDashboard
import app.shift.player.ui.screens.HomeTopPicks
import app.shift.player.ui.screens.homeGreeting
import app.shift.player.ui.screens.LocalFolderTab
import app.shift.player.ui.screens.hubIcon
import app.shift.player.data.LocalGroups
import app.shift.player.data.OfflinePlaylists
import app.shift.player.data.picks.TopPicks
import app.shift.player.data.toGroup
import app.shift.player.data.settings.LibraryViewType
import app.shift.player.data.settings.LocalMusicSort
import app.shift.player.ui.screens.LibraryGridPage
import app.shift.player.ui.screens.LibraryScreen
import app.shift.player.ui.screens.SearchScreen
import app.shift.player.data.settings.SongSort
import app.shift.player.ui.onboarding.OnboardingScreen
import app.shift.player.ui.replay.ReplayScreen
import app.shift.player.ui.replay.ReplayShareSheet
import app.shift.player.ui.replay.rememberReplayState
import app.shift.player.ui.theme.ShiftTheme
import app.shift.player.ui.theme.PlayerTheme
import app.shift.player.ui.screens.rememberDetailChromePalette
import app.shift.player.ui.theme.SystemBarIcons
import app.shift.player.ui.utils.guardSheetFromContentTouches
import app.shift.player.ui.utils.rememberIosOverscrollFactory
import app.shift.player.ui.performance.resolvePerformanceRefreshRate
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import app.shift.player.ui.components.FloatingBarAutoHide
import app.shift.player.ui.components.drivesFloatingBar
import app.shift.player.ui.components.TopBarProfileButton
import app.shift.player.ui.screens.ProfileActions
import app.shift.player.ui.screens.ProfileSheet
import app.shift.player.ui.screens.SettingsCategory
import java.util.Locale

/** How much of an artist page's header scrolls away before the top fade begins. */
private const val TOP_FADE_START = 0.55f

/** How much of the header's height the fade takes to reach full strength. */
private const val TOP_FADE_RAMP = 0.3f

/** Duration of the smooth scroll-to-top animation in milliseconds. */
private const val SCROLL_TO_TOP_DURATION_MS = 550

/** Number of items above which we treat a list as "far" and do a bounded jump near the top. */
private const val FAR_LIST_THRESHOLD = 15

class MainActivity : AppCompatActivity() {

    override fun onStart() {
        super.onStart()
        app.shift.player.data.settings.AppTelemetry.pingIfDue(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        // Before the composition, so a cold launch from a widget's artwork has
        // the request already standing by the time ShiftApp first reads it.
        PlayerDeepLink.consume(intent)
        JamInviteLink.consume(intent)
        // Likewise for an audio file opened from another app — see [MusicLink].
        MusicLink.consume(intent)
        setContent {
            val theme by AppSettings.themeMode.collectAsStateWithLifecycle()
            val appFont by AppSettings.appFont.collectAsStateWithLifecycle()
            val highPerformance by AppSettings.highPerformanceMode.collectAsStateWithLifecycle()
            val performanceRefreshRate by AppSettings.performanceRefreshRate.collectAsStateWithLifecycle()
            val composeView = LocalView.current
            LaunchedEffect(highPerformance, performanceRefreshRate, composeView) {
                applyPerformanceMode(highPerformance, performanceRefreshRate, composeView)
            }
            val darkTheme = when (theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            ShiftTheme(darkTheme = darkTheme, font = appFont) {
                val windowBackground = MaterialTheme.colorScheme.background
                // The window's width, measured rather than asked for.
                //
                // `Configuration.screenWidthDp` is the wrong question here: in a
                // freeform or desktop window it can report the display rather
                // than the window it is actually in, and it lands a beat late
                // when that window is dragged. The layout downstream splits in
                // two on the strength of this number and sizes both halves from
                // it, so a stale one is a player pane sized for a window that no
                // longer exists and a page squeezed to a sliver to pay for it.
                // A measured constraint cannot be stale — it is the very width
                // the split is about to be laid out in.
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(windowBackground),
                ) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        ShiftApp(
                            darkTheme = darkTheme,
                            windowWidth = maxWidth,
                            windowHeight = maxHeight,
                        )
                    }
                }
            }
        }
    }

    /**
     * The volume keys move the DAC's own volume while direct USB output owns
     * it: Android's music stream no longer reaches that DAC, so the system
     * volume would change nothing anyone hears. Handled here rather than left
     * to the media session so the app's own HUD answers instead of Android's
     * remote-volume panel; in the background the session takes them. A sheet
     * in a window of its own asks the same through [DacVolumeKeys].
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        handleDacVolumeKey(event) || super.dispatchKeyEvent(event)

    /**
     * Requests a window refresh rate without forcing a display mode or
     * resolution. Android may still lower it for temperature, battery state or
     * hardware limits, which is why Settings describes this as a preference.
     */
    private fun applyPerformanceMode(enabled: Boolean, refreshRate: Int, composeView: View) {
        val supportedRefreshRate = composeView.display.resolvePerformanceRefreshRate(refreshRate)
        window.attributes = window.attributes.apply {
            preferredRefreshRate = if (enabled) supportedRefreshRate.toFloat() else 0f
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.setFrameRatePowerSavingsBalanced(!enabled)
            composeView.requestedFrameRate = if (enabled) {
                supportedRefreshRate.toFloat()
            } else {
                View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
            }
        }
    }

    /**
     * The other half of the relay. This activity is `singleTask`, so once it is
     * running a second tap on the widget does not rebuild anything — it arrives
     * here, and [onCreate] never runs again.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Replaces what getIntent() returns, so the extra this consumes is the
        // one that just arrived and not the one the task was started with.
        setIntent(intent)
        PlayerDeepLink.consume(intent)
        JamInviteLink.consume(intent)
        MusicLink.consume(intent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShiftApp(
    darkTheme: Boolean,
    /** The width of the window this is laid out in — see the call site. */
    windowWidth: Dp,
    /**
     * The window's height, measured the same way and for the same reason as
     * [windowWidth] — and needed alongside it for exactly one thing: telling
     * a portrait window apart from a landscape one. Width alone can't; a
     * big tablet's portrait width comfortably clears a phone's landscape
     * width, so the two-column player (see [landscapePlayerAvailable])
     * would fire in portrait too if it only ever asked about width.
     */
    windowHeight: Dp,
    viewModel: MainViewModel = viewModel(),
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val artworkScroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed != Offset.Zero) app.shift.player.data.LocalArtwork.notifyUserScrolling()
                return Offset.Zero
            }
        }
    }
    var selectedTab by rememberSaveable(stateSaver = TabSaver) { mutableStateOf(TAB_START) }
    LaunchedEffect(selectedTab) {
        if (isLibraryTab(selectedTab)) viewModel.refreshLocalLibraryIfConfigured()
        // Also when Search comes back on screen without being tapped, or its list never loads.
        if (selectedTab == TAB_SEARCH && viewModel.searchSource.value == SearchSource.LIBRARY) viewModel.loadLibrarySongs()
    }
    /**
     * Whether the player's sheet is up. The player is always a full-screen
     * take-over raised over the page, on every window size — the library
     * stays full-screen behind a mini player rather than losing a lane to a
     * permanent pane.
     */
    var showNowPlaying by remember { mutableStateOf(false) }
    val showPlayerLayoutsState = remember { mutableStateOf(false) }
    var showPlayerLayouts by showPlayerLayoutsState
    val playerOrientationOverrideState = remember { mutableIntStateOf(0) }
    var playerOrientationOverride by playerOrientationOverrideState
    val hostActivity = LocalContext.current as? android.app.Activity
    val nowPlayingLayout by AppSettings.nowPlayingLayout.collectAsStateWithLifecycle()
    // The DAC's own volume while direct USB output owns it; the full player
    // has its own bar for that, so the HUD stays out of its way.
    androidx.compose.runtime.SideEffect { VolumeHud.suppressed = showNowPlaying }
    // The playing bars in a list loop forever; nobody sees them with the app in
    // the background or Now Playing pulled up over the page.
    val appForeground = app.shift.player.ui.rememberIsForeground()
    val artworkMotion = appForeground && !showNowPlaying
    // Where the two ends of opening and closing the player meet: the mini
    // player's cover reports itself here, the sheet its offset, and the player
    // flies its artwork between them — see [PlayerDock].
    val playerDock = remember { PlayerDock() }
    // Who moves the player sheet when the app does rather than M3: a tap's
    // open, the pull up from the mini player, and every close — see
    // [PlayerSheetMotion].
    val playerSheetScope = rememberCoroutineScope()
    val playerSheetMotion = remember {
        PlayerSheetMotion(
            scope = playerSheetScope,
            dock = playerDock,
            shown = { showNowPlaying },
            setShown = { showNowPlaying = it },
        )
    }
    playerSheetMotion.windowInfo = LocalWindowInfo.current
    // Whether a portrait player fully up has the page covered. Derived, so the
    // page's draw below hears when that flips rather than on every frame of the
    // sheet's travel: read straight off the fraction, each of those frames
    // redrew the page's whole window behind the player.
    val coveredByPlayer by remember {
        derivedStateOf { showNowPlaying && playerDock.attached && playerDock.openFraction() >= 1f }
    }
    // "Reduce animation" keeps the player as it always was: M3's own slide up
    // and down, its own scrim and window animations, no pull from the mini
    // player and no artwork flying between the two. Everything below that
    // takes part in the docking asks for [activeDock] / this, never for the
    // dock or the motion directly.
    val reducePlayerMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val activeDock = playerDock.takeIf { !reducePlayerMotion }
    playerSheetMotion.flingVelocity = with(LocalDensity.current) { PLAYER_PULL_FLING_VELOCITY.toPx() }
    // How the app takes the player down, whatever for: a back press, or a page
    // opened from inside it. Set straight to false, the sheet left in one frame
    // on its window's own exit animation — the old fast drop, with a copy of the
    // artwork slipping down out of the mini player's cover after it.
    val dismissPlayer: () -> Unit = {
        if (reducePlayerMotion) showNowPlaying = false else playerSheetMotion.close()
    }
    // The far end of the relay from a widget's artwork. Cleared here rather than
    // where it was set, so the request is spent by being served — see
    // [PlayerDeepLink.handled]. The sheet itself is gated on there being a track,
    // so on a cold launch this simply arms it and it opens as the controller
    // connects.
    val openPlayerRequested by PlayerDeepLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(openPlayerRequested) {
        if (openPlayerRequested) {
            showNowPlaying = true
            PlayerDeepLink.handled()
        }
    }
    // Replay: the page (a route on the back stack — see [AppNavigator]) and the
    // share sheet over it.
    var showReplayShare by rememberSaveable { mutableStateOf(false) }
    // The Replay year story, opened from its button on Home and on the Replay
    // page. It is drawn from a calendar year rather than the page's period.
    var yearStoryOpen by rememberSaveable { mutableStateOf(false) }
    val pendingFixedVolumeApproval by BitPerfectOutput.fixedVolumeApprovalRequest.collectAsStateWithLifecycle()
    val chromeModals = remember { AppChromeModals() }
    with(chromeModals) {
    /** Holding a row anywhere but the player — the menu without the player's rows. */
    val openSongMenu: (Song) -> Unit = { song ->
        menuFromPlayer = false
        menuFromQueue = false
        songMenuOrigin = LongPressOrigin.consume()
        songMenuAnchor = MenuAnchor.consume()
        songActions = song
    }
    val importLocalPlaylist = app.shift.player.ui.screens.rememberLocalPlaylistImportLauncher()
    val exportLocalPlaylist = app.shift.player.ui.screens.rememberLocalPlaylistExportLauncher()
    /** An album or playlist: lifted when it was a hold, else hung off the ⋯ that was tapped. */
    val openBrowseMenu: (BrowseTarget) -> Unit = { target ->
        browseMenuOrigin = LongPressOrigin.consume()
        browseMenuAnchor = MenuAnchor.consume()
        browseRenameInSheet = false
        browseActions = target
    }
    val partyState by ListenTogether.state.collectAsStateWithLifecycle()
    // Set each time the search tab is tapped, which the search field in
    // the top bar takes as its signal to focus.
    var searchFocusRequested by remember { mutableStateOf(false) }
    val searchFieldFocus = remember { FocusRequester() }
    // The modal player owns light status glyphs and its own contrast scrim.
    // Every other surface follows the theme; Replay's page and stories remain
    // dark artwork either way. So is the welcome, drawn over all of it.
    val onboardingComplete by AppSettings.onboardingComplete.collectAsStateWithLifecycle()
    // Held through the slide away as well, so the glyphs don't turn dark over
    // the mesh while it is still on its way off the screen.
    val onboardingShown = remember { MutableTransitionState(!onboardingComplete) }
    onboardingShown.targetState = !onboardingComplete
    val onboardingVisible = onboardingShown.currentState || onboardingShown.targetState

    // ---- Navigation ----
    // One back stack for every page: the routes pushed over the tabs, and the
    // album / artist / playlist pages interleaved with them — see
    // [AppNavigator]. Whatever was opened last is what is on screen, and back
    // (the gesture or the bar's button alike) undoes exactly that.
    val navigator = viewModel.navigator
    var listenTogetherAfterPlayer by remember { mutableStateOf(false) }
    LaunchedEffect(listenTogetherAfterPlayer, showNowPlaying) {
        if (listenTogetherAfterPlayer && !showNowPlaying) {
            // Let the player window leave composition before the destination's fade starts.
            withFrameNanos { }
            navigator.pushAll(AppRoute.Settings, AppRoute.ListenTogether)
            listenTogetherAfterPlayer = false
        }
    }
    val detailStack by viewModel.detailStack.collectAsStateWithLifecycle()
    val topEntry = navigator.visibleEntry(detailStack.size)
    // An artist's open shelf is drawn by the artist page itself, so it is not a
    // route the page area switches to — only the shelf the page is showing.
    val artistShelfRoute = topEntry?.route as? AppRoute.ArtistShelf
    val visibleEntry = topEntry?.takeIf { artistShelfRoute == null }
    val detailActiveShelf = artistShelfRoute?.shelf
    /** The route on screen, or null when a release page or a tab is. */
    val route = visibleEntry?.route
    /**
     * The release page at the top of its stack, whether or not a route
     * covers it. Most things want [detail] — the one actually on screen.
     */
    val topDetail = detailStack.lastOrNull()
    /** The release page on screen, or null when a route or a tab is. */
    val detail = topDetail?.takeIf { visibleEntry == null }
    // The reorder list lives on its playlist's page; leaving that page by any
    // route — Back, a tab, another page over it — puts the list away with it.
    LaunchedEffect(detail?.browseId) {
        if (reorderTarget?.playlistId != detail?.browseId) reorderTarget = null
    }

    SystemBarIcons(
        dark = !darkTheme && !showNowPlaying && route != AppRoute.Replay && !yearStoryOpen &&
            !onboardingVisible,
    )

    // The top bar's icon is the quiet, always-there nudge; this is the
    // once-per-launch popup version of the same news. `updateDialogShown`
    // rides out configuration changes on rememberSaveable so a rotation
    // doesn't bring it back — only a fresh launch does.
    var updateDialogShown by rememberSaveable { mutableStateOf(false) }
    val updateAvailable by viewModel.updateAvailable.collectAsStateWithLifecycle()

    /**
     * The single gate both surfaces read, so the icon can't announce the update
     * a beat before the popup does — they're one piece of news, and staggering
     * them made the top bar look like it had caught something the app hadn't.
     */
    val updateNotice = updateAvailable

    LaunchedEffect(updateNotice) {
        if (updateNotice != null && !updateDialogShown) {
            updateDialogShown = true
            showUpdateDialog = true
        }
    }
    val query by viewModel.query.collectAsStateWithLifecycle()
    val searchSource by viewModel.searchSource.collectAsStateWithLifecycle()
    val incomingJamInvite by JamInviteLink.pending.collectAsStateWithLifecycle()
    var activeJamInviteCode by rememberSaveable { mutableStateOf<String?>(null) }
    var activeJamInviteServer by rememberSaveable { mutableStateOf<String?>(null) }

    // An invite is navigation and an action: reveal the Jam settings page,
    // and let that page join.
    LaunchedEffect(incomingJamInvite) {
        val invite = incomingJamInvite ?: return@LaunchedEffect
        if (invite.isP2p) {
            // Leave the P2P invite in JamInviteLink.pending so ListenTogetherScreen consumes it
            // without adding extra locals or collectors to ShiftApp.
            dismissPlayer()
            yearStoryOpen = false
            showReplayShare = false
            navigator.reset(AppRoute.Settings, AppRoute.ListenTogether)
            return@LaunchedEffect
        }
        activeJamInviteCode = invite.code
        activeJamInviteServer = invite.serverUrl
        dismissPlayer()
        yearStoryOpen = false
        showReplayShare = false
        navigator.reset(AppRoute.Settings, AppRoute.ListenTogether)
        JamInviteLink.handled()
    }
    LaunchedEffect(activeJamInviteCode) {
        if (activeJamInviteCode != null) {
            navigator.pushAll(AppRoute.Settings, AppRoute.ListenTogether)
        }
    }
    // The name the listener gave at the welcome or in Listen Together, which a
    // Replay card and the player's output label are signed with.
    val profileName = remember(route, onboardingComplete) { ListenTogether.nickname() }
    LaunchedEffect(viewModel) {
        app.shift.player.data.LocalLibraryIndex.changes(context).collect { change ->
            app.shift.player.data.LocalLibraryIndex.refreshIfConfigured(context, change.reason, change.uri)
        }
    }
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    // Local Music, Downloads and the other device folders draw as release
    // pages, but they have no artwork to wash the top inset in, so they keep
    // the plain bar; their top bar trades the overflow for a sort-and-view menu.
    //
    // A downloaded playlist's page is under `local:` too and is none of that: it
    // has a cover and a track list, so it takes the bar every other release page
    // takes — as does an album or artist opened out of a folder. Hence the
    // folder question rather than the prefix.
    val localRootPage by viewModel.localRootPage.collectAsStateWithLifecycle()
    // A library tab's own root page: Library's whole device, or one of its categories.
    val activeLocalPage = detail ?: viewModel.tabRootPage(selectedTab, localRootPage)?.takeIf { route == null }
    val isLocalDetail = activeLocalPage?.browseId.isDeviceFolder()
    val isLocalArtistDetail = detail != null && LocalGroups.isArtist(detail.browseId)
    // An album or playlist page: the one whose top bar carries its search,
    // sort and overflow controls.
    val isReleaseDetail = detail != null && !isLocalDetail && detail.type != BrowseType.ARTIST && !isLocalArtistDetail
    // Not keyed on the browse id and not remembered here: each page's choice
    // lives in AppSettings keyed by that page — Spotify-style, one playlist's
    // order never imposes itself on another, and every page keeps its own
    // across visits.
    val detailSongSorts by AppSettings.detailSongSorts.collectAsStateWithLifecycle()
    val songSort = topDetail?.browseId?.let { songSortForBrowseId(it, detailSongSorts) } ?: SongSort.DEFAULT
    // Whether the open release page's filter box is up. Held out here with the
    // sort control because the button that opens it sits in the top bar beside
    // it, and reset with the page so a filter never follows you to the next one.
    val searchScopeKey = topDetail?.browseId ?: tabRootId(selectedTab)
    var detailSearching by rememberSaveable(searchScopeKey) { mutableStateOf(false) }
    // A heart is this device's Liked playlist, which holds files. One rule for
    // every surface that draws one — the player and the track menu alike.
    val offlineLiked by OfflinePlaylists.liked.collectAsStateWithLifecycle()
    val offlinePlaylists by OfflinePlaylists.playlists.collectAsStateWithLifecycle()
    val offlinePlaylistGroups = remember(offlinePlaylists) { offlinePlaylists.map { it.toGroup() } }
    val likeStatusOf: (Song) -> LikeStatus = { song ->
        if (song.localUri?.let { it in offlineLiked } == true) LikeStatus.LIKE else LikeStatus.INDIFFERENT
    }

    // The Downloads page is a snapshot of the folder, taken when it was opened.
    // Saving a track or deleting one while it is on screen changes what belongs
    // on it — and now that the page groups by artist and album, a stale list is
    // stale counts and a missing row in three places rather than one. So it is
    // taken again whenever the record of what's on disk changes.
    val savedDownloads by Downloads.saved.collectAsStateWithLifecycle()
    val localMusicScanMode by AppSettings.localMusicScanMode.collectAsStateWithLifecycle()
    var pendingLocalScan by remember {
        mutableStateOf<Triple<app.shift.player.data.settings.LocalMusicScanMode, List<app.shift.player.data.settings.LocalScanFolder>, List<app.shift.player.data.settings.LocalScanFolder>>?>(null)
    }
    val webdavUrl by AppSettings.webdavUrl.collectAsStateWithLifecycle()
    // The releases those files were asked for as — read here rather than in the
    // page so the Downloads folder recomposes when one is added, the same way it
    // does when a file is.
    val savedCollections by Downloads.collections.collectAsStateWithLifecycle()
    // The playlists and albums among them, for Home's On Device
    // shelf. Read off both records: the collection record is what says a
    // release was downloaded whole, and what is on disk is what says it still
    // has anything left to open.
    val downloadedReleases = remember(savedCollections, savedDownloads) {
        Downloads.savedReleases()
    }
    // Playlists an earlier version imported live in a store of their own, and
    // sit on the same shelf as the device's.
    val localPlaylists by app.shift.player.data.spotify.LocalPlaylistStore.playlists.collectAsStateWithLifecycle()
    val playlistShelf = remember(offlinePlaylists, localPlaylists, context) {
        HomeShelf(
            title = context.getString(R.string.playlists),
            items = libraryPlaylistItems(context, offlinePlaylists, localPlaylists),
        )
    }
    // What a browse id is recorded under in Downloads.collections, when it names
    // a release downloaded whole — see BrowseTarget.downloadId. A downloaded
    // playlist's own page and its card both carry the id under the
    // `local:playlist:` prefix; a release still reachable by its real id (an
    // album's own page, a search hit) is looked up directly under that instead.
    val downloadIdFor: (String?) -> String? = { id ->
        id?.let { Downloads.recordIdOf(it) ?: it }?.takeIf { it in savedCollections }
    }
    LocalDetailSyncEffects(
        topDetail = topDetail,
        savedDownloads = savedDownloads,
        savedCollections = savedCollections,
        offlinePlaylists = offlinePlaylists,
        localPlaylists = localPlaylists,
        webdavUrl = webdavUrl,
        viewModel = viewModel,
    )
    val controller = rememberMediaController()
    // Cider's while it is the output picked, so everything that shows a player shows the same one.
    val player = rememberShownPlayer(controller)
    PlayerWindowEffects(
        showNowPlaying = showNowPlaying,
        hasCurrentSong = player.song != null,
        nowPlayingLayout = nowPlayingLayout,
        hostActivity = hostActivity,
        showPlayerLayouts = showPlayerLayoutsState,
        playerOrientationOverride = playerOrientationOverrideState,
    )
    val queueUndo by QueueScreenUndo.notice.collectAsStateWithLifecycle()
    // A resume in a party is performed on the instant the server schedules, not
    // when it was pressed, and nothing about the player moves in between — so
    // the transport spends that round trip drawn as though the tap never landed.
    // Folded into the buffering flag every play button already answers to, since
    // to a listener the two are the same fact: it is coming, wait.
    val awaitingPartyStart by ListenTogether.awaitingStart.collectAsStateWithLifecycle()
    val playPauseBusy by remember(player, awaitingPartyStart) {
        derivedStateOf { player.isLoading || awaitingPartyStart }
    }
    // Listening in a party whose host has taken the controls. Read once here
    // and handed to every surface, so the player, the mini player and the bars
    // bar can never disagree about whether this device may drive the music.
    val controlsLocked = partyState.controlsLocked
    var queueNotice by remember { mutableStateOf<QueueActionNotice?>(null) }
    var queueNoticeId by remember { mutableIntStateOf(0) }
    var queueUndoNotice by remember { mutableStateOf<QueueActionNotice?>(null) }
    LaunchedEffect(queueUndo) {
        queueUndoNotice = queueUndo?.let { notice ->
            queueNoticeId += 1
            QueueActionNotice(queueNoticeId, notice.message)
        }
    }
    val showQueueNotice: (String) -> Unit = { message ->
        queueNoticeId += 1
        queueNotice = QueueActionNotice(queueNoticeId, message)
    }
    LaunchedEffect(queueNotice?.id) {
        val shown = queueNotice ?: return@LaunchedEffect
        delay(3_000)
        if (queueNotice?.id == shown.id) queueNotice = null
    }
    // Why a control did nothing, on the same strip above the mini player that
    // already answers "added to queue". Reached from every surface that had a
    // control taken away — see [ListenTogether.State.controlsLocked].
    val showHostOnlyNotice: () -> Unit = { showQueueNotice(context.getString(R.string.listen_together_host_only_notice)) }

    /**
     * Whether the host has taken the music, and say so if they have.
     *
     * Every way the app starts or reorders playback funnels through one of the
     * lambdas below, and each asks this first. Checked here rather than left to
     * the player: the service refuses these actions anyway, but by then the tap
     * has already been half-applied — a queue swapped with nothing to play it,
     * or a resume of whatever the party was on — which is what a listener saw
     * as the music flickering on and off.
     */
    val refusedByHost: () -> Boolean = {
        val locked = ListenTogether.state.value.controlsLocked
        if (locked) showHostOnlyNotice()
        locked
    }

    /**
     * The one play/pause every surface presses.
     *
     * In a locked party this still works — it stops and starts *this* device
     * without touching the party, which is the whole of what a listener is
     * left with. The exception is a party that is itself paused: there is
     * nothing to join and nothing to hold out of, so the tap says why instead
     * of starting a second of audio that [PartySync] then has to stop.
     */
    val togglePlayPause: () -> Unit = {
        controller?.let { c ->
            val party = ListenTogether.state.value
            if (party.controlsLocked && !party.playback.isPlaying && !c.isPlaying) {
                showHostOnlyNotice()
            } else if (c.isPlaying) {
                c.pause()
            } else {
                c.play()
            }
        }
    }
    val shuffleEnabled by QueueShuffle.enabled.collectAsStateWithLifecycle()
    // Lyrics follow whatever is playing; duration lands a beat after the track.
    // Keyed on the lyric settings too, so turning a source on or off, reordering
    // them or changing the syllable preference applies to the track already
    // playing rather than only the next one.
    val syncedLyricsEnabled by AppSettings.syncedLyrics.collectAsStateWithLifecycle()
    val lyricsSources by AppSettings.lyricsSources.collectAsStateWithLifecycle()
    val lyricsSourceOrder by AppSettings.lyricsSourceOrder.collectAsStateWithLifecycle()
    LaunchedEffect(
        player.song?.videoId, player.song?.title, player.song?.lyricsArtist(), player.song?.albumName,
        player.durationMs, syncedLyricsEnabled, lyricsSources,
        lyricsSourceOrder,
    ) {
        player.song?.let {
            viewModel.loadLyrics(
                it.videoId,
                it.title,
                it.lyricsArtist(),
                // The player's own length, and the catalogue's where it has
                // none yet. Paused, ExoPlayer never finishes preparing the
                // track it was skipped to, so it reports no duration at all —
                // and a lookup that waits for one waits for ever, which left
                // the lyrics of a paused track loading until it was played.
                player.durationMs.takeIf { ms -> ms > 0L } ?: it.durationMillis(),
                it.albumName,
                it.localUri,
            )
        }
    }

    val pageLists = rememberPageLists()
    val currentListState = pageLists.forTab(selectedTab)

    val detailTitleDrop = with(LocalDensity.current) { DETAIL_TITLE_DROP.toPx() }
    val scrolled by remember(currentListState, selectedTab, route, detailTitleDrop) {
        derivedStateOf {
            val threshold = if (route == null && isLibraryTab(selectedTab)) detailTitleDrop else 24f
            currentListState.firstVisibleItemIndex > 0 ||
                currentListState.firstVisibleItemScrollOffset > threshold
        }
    }

    // A pushed album/artist/playlist page has a large header of its own — the
    // sleeve, or an artist's photo running edge to edge — which owns the title
    // until it is scrolled away, exactly as a tab's big heading does. The state
    // is hoisted because the bar lives beside that page rather than inside it,
    // and is rebuilt per page: pushing a second one must not inherit the
    // first's scroll offset.
    // As [detailListState], for Replay: its own large heading owns the title
    // until it is scrolled away, and the bar lives out here rather than on the
    // page. Rebuilt per opening so reopening starts at the top, but kept while
    // that opening is on the stack, so back from a page opened off it returns
    // to where it was.
    val replayEntryId = navigator.entries.lastOrNull { it.route == AppRoute.Replay }?.id
    val replayListState = remember(replayEntryId) { LazyListState() }
    val replayScrolled by remember(replayListState) {
        derivedStateOf {
            replayListState.firstVisibleItemIndex > 0 ||
                replayListState.firstVisibleItemScrollOffset > 24
        }
    }

    // AnimatedContent keeps the outgoing page composed during its fade. A
    // single state remembered from only the *current* detail id is therefore
    // handed to both the outgoing and incoming LazyColumns for that interval.
    // Compose lazy state is one-layout state: sharing it between those lists
    // can leave the incoming album attached to the disappearing artist/grid
    // layout and unable to consume scroll gestures. Keep one state per page
    // while it is on the navigation stack instead.
    val detailListStates = remember { mutableMapOf<String, LazyListState>() }
    val detailListState = topDetail?.browseId?.let { browseId ->
        detailListStates.getOrPut(browseId) { LazyListState() }
    } ?: remember { LazyListState() }
    // A device folder's tab and selection, kept the same way and for the same
    // reason: an album opened from the folder replaces its page until Back.
    LaunchedEffect(detailStack.map { it.browseId }) {
        val open = detailStack.mapTo(HashSet()) { it.browseId }
        // Every library tab's root, not only Library's: each keeps its own state under a page.
        ALL_TABS.mapNotNullTo(open, ::tabRootId)
        detailListStates.keys.retainAll(open)
        folderViews.states.keys.retainAll(open)
    }
    // Each pushed page's saved state (see the page switcher below), held while
    // the page is on the stack and dropped as it leaves it, so the next visit
    // to the same route starts fresh.
    val pageStates = rememberSaveableStateHolder()
    val pageKeysSeen = remember { mutableSetOf<String>() }
    val livePageKeys = navigator.entries.map { AppDestination.Route(it).key } +
        detailStack.map { AppDestination.Release(it.browseId).key }
    LaunchedEffect(livePageKeys) {
        val gone = pageKeysSeen.filter { it !in livePageKeys }
        gone.forEach(pageStates::removeState)
        pageKeysSeen.removeAll(gone.toSet())
    }
    val detailScrolled by remember(detailListState, detailTitleDrop) {
        derivedStateOf {
            detailListState.firstVisibleItemIndex > 0 ||
                detailListState.firstVisibleItemScrollOffset > detailTitleDrop
        }
    }

    // The bar's tabs are held, not rebuilt, in [rememberBarTabs] (see there for why). Library's
    // and Search's names are read where a queue is named after them rather than held here.
    val queueLabel = stringResource(R.string.queue)
    // The tabs the listener keeps in the bar; one switched off while open hands over to Home.
    // Its labels and the open tab's place are read off it, not held here: no register to spare.
    val tabs = rememberBarTabs(selectedTab) { selectedTab = TAB_START }

    val scope = rememberCoroutineScope()

    // Copies tracks to the WebDAV server, leaving the local files alone.
    // A clash suspends the batch on WebDavUploads.conflict until the dialog
    // above answers it, so this needs nothing more than the summary.
    fun uploadToWebDav(songs: List<Song>) {
        scope.launch {
            val summary = app.shift.player.data.webdav.WebDavUploads.upload(context, songs)
            if (summary.total > 0) {
                showQueueNotice(
                    context.getString(
                        R.string.webdav_upload_summary,
                        summary.uploaded,
                        summary.skipped,
                        summary.failed,
                    ),
                )
            }
            if (summary.uploaded > 0 &&
                topDetail?.browseId == app.shift.player.data.webdav.WebDavConfig.BROWSE_ID
            ) {
                viewModel.reloadLocalDetail(app.shift.player.data.webdav.WebDavConfig.BROWSE_ID)
            }
        }
    }

    fun playFrom(
        allSongs: List<Song>,
        allIndex: Int,
        source: QueueSource,
    ) {
        // A song kept from an online catalogue an earlier version had is listed
        // but can't be played; the rest of the list plays in its order.
        val saved = Downloads.saved.value.keys
        val tapped = allSongs.getOrNull(allIndex)
        if (tapped != null && isUnavailable(tapped, saved)) {
            showQueueNotice(context.getString(R.string.song_info_unavailable))
            return
        }
        val songs = allSongs.filterNot { isUnavailable(it, saved) }
        // Counted rather than searched for: the same song can be listed twice.
        val index = allSongs.take(allIndex.coerceAtLeast(0)).count { !isUnavailable(it, saved) }
            .coerceIn(0, (songs.size - 1).coerceAtLeast(0))
        scope.launch {
            if (refusedByHost()) return@launch
            val c = controller ?: return@launch
            val currentTimeline = player.ownQueue.takeIf { it.size == c.mediaItemCount }
                ?: (0 until c.mediaItemCount).map { c.getMediaItemAt(it).toSong() }
            val currentIndex = c.currentMediaItemIndex

            if (ListenTogether.state.value.inParty) {
                val selectedSong = songs.getOrNull(index) ?: return@launch
                val party = ListenTogether.state.value
                val partyQueue = party.queue.items
                val partyIndex = partyQueueIndexOf(party.queue, party.playback, party.playback.track?.videoId)
                val upcomingPartyTracks = if (partyIndex >= 0) {
                    partyQueue.drop(partyIndex + 1)
                } else {
                    emptyList()
                }
                val timeline = QueueCoordinator.buildPartyPlaybackQueue(
                    tappedSong = selectedSong,
                    source = source,
                    upcomingPartyTracks = upcomingPartyTracks,
                )
                c.playSongs(timeline, 0)
            } else {
                // A Cast session still owns the full queue on the phone so the
                // receiver can follow its existing queue semantics. The bounded
                // service path is local-player-only; the service repeats this
                // guard for commands that race a newly connected receiver.
                //
                // It is for a list too long to fit the window: a whole library in
                // the player is a whole library re-sent to every media controller
                // on each queue edit.
                val bounded = songs.size > BoundedQueuePlanner.MAX_PHYSICAL_CONTEXT
                if (bounded && !CastController.state.value.casting) {
                    c.playBoundedContext(songs, index, source, null)
                } else {
                    val result = QueueCoordinator.buildContextQueue(
                        currentTimeline = currentTimeline,
                        currentIndex = currentIndex,
                        newContextSongs = songs,
                        selectedIndex = index,
                        contextSource = source,
                    )
                    c.playSongs(result.timeline, result.startIndex)
                }
            }
            // Start playback in the mini-player; the user opens the full view by tapping it.
        }
    }
    // Kept for entry points whose rows already carry their origin (notably a
    // collection action fetched before this callback). The explicit wrappers
    // below are preferred because a track's album is not necessarily where it
    // was played from.
    val play: (List<Song>, Int) -> Unit = { songs, index ->
        val first = songs.getOrNull(index)
        val source = QueueSource(
            title = first?.playbackSource ?: first?.albumName ?: queueLabel,
            type = first?.playbackSourceType ?: PlaybackSourceType.QUEUE,
            id = first?.playbackSourceId,
        )
        playFrom(songs, index, source)
    }
    /**
     * A song picked on its own — off a chart or an addon search — plays by
     * itself rather than queueing the list it was shown in, whose rows are
     * alternatives to each other. Album, artist and playlist pages keep [play],
     * where the surrounding list *is* the thing the user asked for.
     */
    val playAlone: (Song, QueueSource) -> Unit = { song, source ->
        scope.launch {
            if (refusedByHost()) return@launch
            if (isUnavailable(song, Downloads.saved.value.keys)) {
                showQueueNotice(context.getString(R.string.song_info_unavailable))
                return@launch
            }
            val c = controller ?: return@launch
            val currentTimeline = player.ownQueue.takeIf { it.size == c.mediaItemCount }
                ?: (0 until c.mediaItemCount).map { c.getMediaItemAt(it).toSong() }
            val currentIndex = c.currentMediaItemIndex
            val oneOffQueue = QueueCoordinator.buildOneOffQueue(
                currentTimeline = currentTimeline,
                currentIndex = currentIndex,
                tappedSong = song,
                source = source,
            )
            c.playSongs(oneOffQueue, 0)
            // Starts in the mini-player; the user opens the full view by tapping it.
        }
    }

    val addToQueue: (Song) -> Unit = { song ->
        scope.launch {
            if (refusedByHost()) return@launch
            if (isUnavailable(song, Downloads.saved.value.keys)) {
                showQueueNotice(context.getString(R.string.song_info_unavailable))
                return@launch
            }
            // The end of what the user queued, not the end of the queue: a song
            // asked for by name outranks whatever AutoPlay lined up behind it.
            controller?.let {
                if (ListenTogether.state.value.inParty) {
                    val upcoming = (it.mediaItemCount - (it.currentMediaItemIndex + 1)).coerceAtLeast(0)
                    if (upcoming >= 25) {
                        showQueueNotice(context.getString(R.string.party_queue_full, 25))
                        return@launch
                    }
                }
                val current = it.currentMediaItem?.toSong()
                val timeline = player.ownQueue.takeIf { q -> q.size == it.mediaItemCount }
                    ?: (0 until it.mediaItemCount).map { idx -> it.getMediaItemAt(idx).toSong() }
                val at = QueueCoordinator.findUserQueueInsertionIndex(
                    timeline = timeline,
                    currentIndex = it.currentMediaItemIndex,
                    isNext = false,
                )
                val queued = song.copy(
                    radioName = current?.radioName,
                    playbackSource = current?.playbackSource ?: queueLabel,
                    playbackSourceType = current?.playbackSourceType ?: PlaybackSourceType.QUEUE,
                    playbackSourceId = current?.playbackSourceId,
                ).asQueueEntry(QueueTier.USER_QUEUE)
                it.addMediaItem(at, queued.toMediaItem())
                showQueueNotice(context.getString(R.string.song_added_to_queue))
            }
        }
    }
    val playNext: (Song) -> Unit = { song ->
        scope.launch {
            if (refusedByHost()) return@launch
            if (isUnavailable(song, Downloads.saved.value.keys)) {
                showQueueNotice(context.getString(R.string.song_info_unavailable))
                return@launch
            }
            controller?.let {
                if (ListenTogether.state.value.inParty) {
                    val upcoming = (it.mediaItemCount - (it.currentMediaItemIndex + 1)).coerceAtLeast(0)
                    if (upcoming >= 25) {
                        showQueueNotice(context.getString(R.string.party_queue_full, 25))
                        return@launch
                    }
                }
                val current = it.currentMediaItem?.toSong()
                val timeline = player.ownQueue.takeIf { q -> q.size == it.mediaItemCount }
                    ?: (0 until it.mediaItemCount).map { idx -> it.getMediaItemAt(idx).toSong() }
                val at = QueueCoordinator.findUserQueueInsertionIndex(
                    timeline = timeline,
                    currentIndex = it.currentMediaItemIndex,
                    isNext = true,
                )
                val queued = song.copy(
                    radioName = current?.radioName,
                    playbackSource = current?.playbackSource ?: queueLabel,
                    playbackSourceType = current?.playbackSourceType ?: PlaybackSourceType.QUEUE,
                    playbackSourceId = current?.playbackSourceId,
                ).asQueueEntry(QueueTier.USER_QUEUE)
                it.addMediaItem(at, queued.toMediaItem())
                showQueueNotice(context.getString(R.string.song_will_play_next))
            }
        }
    }
    val onSongSwipe: (Song) -> Unit = { song ->
        if (AppSettings.swipeToPlayNext.value) playNext(song) else addToQueue(song)
    }

    /**
     * Opens the page Local Music has for an artist or album known by name: a
     * chart row, a credit in the player. One that has none says so.
     */
    fun openLocalPage(name: String, subtitle: String?, type: BrowseType, artwork: String? = null) {
        val library = app.shift.player.data.LocalLibraryIndex.songs.value
        val id = if (type == BrowseType.ARTIST) LocalPages.artist(name, library) else LocalPages.album(name, library)
        if (id == null) {
            showQueueNotice(context.getString(R.string.couldnt_find, name))
            return
        }
        val credit = subtitle ?: context.getString(
            if (type == BrowseType.ARTIST) R.string.artist else R.string.album,
        )
        viewModel.openDetail(id, name, credit, artwork, type)
    }

    /**
     * A whole album, playlist or library list onto the queue in one go.
     *
     * [next] picks which of the two positions the single-track menu already
     * offers it lands in — straight after the current track, or behind
     * everything else the user queued but still ahead of AutoPlay (see
     * [addToQueue]). The list keeps its own running order either way: this
     * *adds* a release, it doesn't start one, so [QueueShuffle] has no say here.
     *
     * There is usually nothing on screen to show for it — the queue panel is
     * shut, the current track carries on — so the count is said out loud, the
     * same way a batch download is.
     */
    val queueSongs: (List<Song>, Boolean) -> Unit = { all, next ->
        val saved = Downloads.saved.value.keys
        val songs = all.filterNot { isUnavailable(it, saved) }
        if (songs.isNotEmpty()) {
            scope.launch {
                if (refusedByHost()) return@launch
                val c = controller
                if (c == null || c.mediaItemCount == 0) {
                    // Nothing to queue behind. "Add to queue" on a silent
                    // player can only mean start here — and adding without
                    // preparing would leave the list sitting in a player that
                    // never gets round to it.
                    play(songs, 0)
                } else {
                    val toAdd = if (ListenTogether.state.value.inParty) {
                        val upcoming = (c.mediaItemCount - (c.currentMediaItemIndex + 1)).coerceAtLeast(0)
                        val slotsLeft = (25 - upcoming).coerceAtLeast(0)
                        if (slotsLeft <= 0) {
                            showQueueNotice(context.getString(R.string.party_queue_full, 25))
                            return@launch
                        }
                        songs.take(slotsLeft)
                    } else {
                        songs
                    }
                    val timeline = player.ownQueue.takeIf { q -> q.size == c.mediaItemCount }
                        ?: (0 until c.mediaItemCount).map { idx -> c.getMediaItemAt(idx).toSong() }
                    val at = QueueCoordinator.findUserQueueInsertionIndex(
                        timeline = timeline,
                        currentIndex = c.currentMediaItemIndex,
                        isNext = next,
                    )
                    val current = c.currentMediaItem?.toSong()
                    c.addMediaItems(
                        at,
                        toAdd.map {
                            it.copy(
                                radioName = current?.radioName,
                                playbackSource = current?.playbackSource ?: queueLabel,
                                playbackSourceType = current?.playbackSourceType
                                    ?: PlaybackSourceType.QUEUE,
                                playbackSourceId = current?.playbackSourceId,
                            ).asQueueEntry(QueueTier.USER_QUEUE).toMediaItem()
                        },
                    )
                    val message = context.resources.getQuantityString(
                        if (next) R.plurals.songs_will_play_next else R.plurals.songs_added_to_queue,
                        toAdd.size,
                        toAdd.size,
                    )
                    showQueueNotice(message)
                }
            }
        }
    }
    val addSongsToQueue: (List<Song>) -> Unit = { songs -> queueSongs(songs, false) }
    val playSongsNext: (List<Song>) -> Unit = { songs -> queueSongs(songs, true) }

    // ---- Links from outside the app ----

    /**
     * An audio file opened from another app, or "play something" said to the
     * assistant — see [MusicLink].
     *
     * Keyed on the controller as well as the request, because such a
     * request is as often as not what cold-starts the app: the session it has to play into is
     * still connecting the first time this runs, and returning empty-handed
     * without spending the request is what lets the second run serve it.
     */
    val linkRequest by MusicLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(linkRequest, controller) {
        val request = linkRequest ?: return@LaunchedEffect
        // Nothing here can be served without somewhere to play it, and
        // half-serving a request would spend it.
        val session = controller ?: return@LaunchedEffect
        try {
            when (request) {
                is LinkRequest.Search -> {
                    val song = viewModel.playableFor(request.query)
                    if (song != null) {
                        playAlone(song, QueueSource(context.getString(R.string.search), PlaybackSourceType.SEARCH))
                    } else {
                        // "Play X" found nothing here, so the search it fell back
                        // to is a better answer than silence is.
                        dismissPlayer()
                        navigator.clear()
                        selectedTab = TAB_SEARCH
                    }
                }
                // "Play music", nothing named. The playback service restores its
                // bounded queue before the controller connects, so this resumes
                // both a live session and one recovered after process death.
                LinkRequest.Resume -> if (session.mediaItemCount > 0) session.play()
                // A file from a file manager. The read grant that came with the
                // intent lasts as long as this task; a persistable one, when the
                // sender offered it, keeps the track playable after a restart.
                is LinkRequest.LocalFile -> {
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            request.uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                    val song = LocalMediaRepository.songFromUri(context, request.uri)
                    playFrom(
                        listOf(song),
                        0,
                        QueueSource(context.getString(R.string.opened_file), PlaybackSourceType.SHARED_LINK, song.localUri),
                    )
                    showNowPlaying = true
                }
            }
            MusicLink.handled(request)
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            MusicLink.handled(request)
        }
    }

    // ---- Album / playlist menu ----

    /**
     * Holding an album or playlist card, wherever one is drawn.
     *
     * Artists are left out. An artist page is a selection of their work rather
     * than a running order, and "add Radiohead to the queue" has no answer that
     * isn't a guess — so holding an artist card does nothing, as it did before.
     */
    val onBrowseLongPress: (ShelfItem) -> Unit = { item ->
        val id = item.browseId
        val type = id?.let { viewModel.browseTypeOf(it) }
        if (id != null && type != BrowseType.ARTIST) {
            openBrowseMenu(
                BrowseTarget(
                    browseId = id,
                    title = item.title,
                    subtitle = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    type = type ?: BrowseType.OTHER,
                    downloadId = downloadIdFor(id),
                ),
            )
        }
    }

    /**
     * Hands [action] the target's whole track list.
     *
     * A card has no tracks behind it — its page was never opened — so the
     * listing is fetched first, all of it, and the menu that asked has already
     * closed by the time it lands. A release page's overflow passes the rows it
     * is already showing and this is immediate.
     *
     * Album rows arrive with no album name of their own, the same way they do on
     * the page (see `withAlbum` below), so the title is stamped on here too —
     * otherwise a track queued from an album card reaches the player and the
     * download folder with nothing to file it under.
     */
    val withBrowseSongs: (BrowseTarget, (List<Song>) -> Unit) -> Unit = { target, action ->
        val stamp: (List<Song>) -> Unit = { songs ->
            action(
                songs.map { song ->
                    song.copy(
                        albumName = if (target.type == BrowseType.ALBUM) {
                            song.albumName ?: target.title
                        } else {
                            song.albumName
                        },
                        playbackSource = target.title,
                        playbackSourceType = PlaybackSourceType.BROWSE,
                        playbackSourceId = target.browseId,
                    )
                },
            )
        }
        when {
            target.songs.isNotEmpty() -> stamp(target.songs)
            target.browseId == null ->
                Toast.makeText(context, context.getString(R.string.no_tracks_here), Toast.LENGTH_SHORT).show()
            else -> viewModel.collectSongs(target.browseId, target.thumbnailUrl) { result ->
                result.fold(
                    onSuccess = stamp,
                    onFailure = {
                        val message = it.message ?: context.getString(R.string.couldnt_load_tracks)
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
    }

    // ---- Downloads ----
    val startDownload = rememberDownloadStarter(
        context = context,
    )
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val pending = pendingLocalScan
        pendingLocalScan = null
        // The welcome waits on this answer before it leaves: asked for from there,
        // it would otherwise race the notification prompt that follows it.
        AppSettings.setOnboardingComplete()
        if (granted) {
            if (pending != null) {
                viewModel.startLocalScanFolders(pending.first, pending.second, pending.third)
            } else {
                viewModel.refreshLocalLibraryIfConfigured()
            }
            viewModel.reloadLocalDetail("local:all")
            viewModel.reloadLocalDetail("local:downloads")
            viewModel.loadLibrarySongs()
        } else {
            Toast.makeText(context, context.getString(R.string.storage_required_read), Toast.LENGTH_SHORT).show()
        }
    }
    val mediaPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val scanAllFolders: () -> Unit = {
        if (LocalMediaRepository.hasStoragePermission(context)) {
            viewModel.startLocalScanAll()
        } else {
            pendingLocalScan = Triple(
                app.shift.player.data.settings.LocalMusicScanMode.ALL_FOLDERS,
                AppSettings.localMusicFolders.value,
                AppSettings.localMusicExcludedFolders.value,
            )
            mediaPermissionLauncher.launch(mediaPermission)
        }
    }
    // The Search tab's Library source reads the Local Music folder; only ask
    // for storage permission if Local Music has already been configured.
    val onSearchSourceChange: (SearchSource) -> Unit = { source ->
        if (source == SearchSource.LIBRARY &&
            localMusicScanMode != app.shift.player.data.settings.LocalMusicScanMode.NOT_CONFIGURED &&
            !LocalMediaRepository.hasStoragePermission(context)
        ) {
            mediaPermissionLauncher.launch(mediaPermission)
        }
        viewModel.setSearchSource(source)
    }
    // Shared by the Home tab itself and by a shelf's "Show all" page, so a
    // card opens the same way from either.
    val onLibraryItemClick: (ShelfItem) -> Unit = { item ->
        item.browseId?.let { id ->
            val needsPerm = when (id) {
                "local:downloads" -> !LocalMediaRepository.hasStoragePermission(context)
                "local:all" -> localMusicScanMode != app.shift.player.data.settings.LocalMusicScanMode.NOT_CONFIGURED &&
                    !LocalMediaRepository.hasStoragePermission(context) &&
                    !(localMusicScanMode == app.shift.player.data.settings.LocalMusicScanMode.SPECIFIC_FOLDERS &&
                        AppSettings.localMusicFolders.value.any { it.isTreeUri })
                else -> false
            }
            if (needsPerm) {
                mediaPermissionLauncher.launch(mediaPermission)
            }
            // Opened from a shelf's "Show all" page, it stacks over the grid
            // exactly as one opened from the Home tab stacks over that, so
            // back from the release lands on the grid rather than skipping
            // past it.
            viewModel.openDetail(
                browseId = id,
                title = item.title,
                subtitle = item.subtitle,
                thumbnailUrl = item.thumbnailUrl,
            )
        }
    }
    // The Cached songs folder's download buttons. The song cache already holds
    // these tracks, so they are saved from its copy — no data spent, no
    // connection needed — rather than fetched afresh at the Download quality
    // setting. See [Downloads.preferCachedCopy]. The folder's own second line
    // ("Server · 4.2 MB") is the cache's, not the file's, and stays behind.
    // Tracks of a server that doesn't allow this account downloads are left where they are.
    val downloadFromCache: (List<Song>) -> Unit = { songs ->
        val cleaned = songs.filter(::canDownload)
            .map { it.copy(downloadFormat = null, localDateAddedSeconds = null) }
        if (cleaned.isEmpty()) {
            showQueueNotice(context.getString(R.string.song_info_unavailable))
        } else {
            Downloads.preferCachedCopy(cleaned.map { it.videoId })
            startDownload(cleaned)
        }
    }
    // Takes tracks out of the song cache — the folder's selection, or one
    // song's menu. The open folder re-reads itself off [AudioCache.contentsChanged].
    val removeFromCache: (List<Song>) -> Unit = { songs ->
        scope.launch {
            val removed = songs.sumOf { AudioCache.remove(it.videoId) }
            if (removed > 0) showQueueNotice(context.getString(R.string.removed_from_cache))
        }
    }
    /**
     * One track. A row can arrive with no duration while the player itself knows
     * exactly how long the same track runs once it has loaded. Backfilled from
     * there when it's the song on screen, so downloading it isn't handed a
     * duration of zero and silently skipped for lyrics — see [LyricsTag.forTrack].
     */
    val downloadSong: (Song) -> Unit = { song ->
        val withDuration = if (song.durationMillis() <= 0L &&
            player.song?.videoId == song.videoId && player.durationMs > 0L
        ) {
            song.copy(durationText = formatDurationText(player.durationMs))
        } else {
            song
        }
        startDownload(listOf(withDuration))
    }

    val performQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean = { songs, action ->
        try {
            when (action) {
                QueueBulkAction.PLAYLIST -> if (queuePlaylistSongs != null) false else {
                    val completion = CompletableDeferred<Boolean>()
                    queuePlaylistCompletion = completion
                    queuePlaylistSongs = songs
                    try {
                        completion.await()
                    } finally {
                        if (queuePlaylistCompletion === completion) {
                            queuePlaylistCompletion = null
                            queuePlaylistSongs = null
                        }
                    }
                }
                QueueBulkAction.DOWNLOAD -> {
                    val requested = songs.filter(::canDownload).distinctBy { it.videoId }
                    if (requested.isEmpty()) {
                        val message = if (songs.all { it.localUri != null }) R.string.already_downloaded
                            else R.string.song_info_unavailable
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    } else startDownload(requested)
                    true
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Toast.makeText(context, R.string.failed, Toast.LENGTH_SHORT).show()
            false
        }
    }

    // Content padding leaves room for the frosted bar above and the tab bar
    // (plus mini player) below, so nothing is ever trapped under them.
    //
    // The top is measured off the bar rather than guessed at: the bar is pinned
    // under the status bar inset, and that inset varies by device and by window,
    // so a fixed number only ever lines up on the one device it was picked on.
    // See [topBarContentPadding].
    val listPadding = PaddingValues(
        top = topBarContentPadding(),
        bottom = floatingBarsRoom(player.song != null),
    )

    // What colour the page currently under the bars is. The fades either end
    // of the screen are flat colour wherever their blur has least to say, so
    // handing them the theme's background puts a black band on a page that is
    // washed in an artwork's colour instead. Off a detail page this resolves
    // to the theme's background anyway, which is exactly right there.
    val detailPalette = rememberDetailChromePalette(topDetail)
    // One set of numbers for the page and the shared picture, so they cannot
    // disagree. Read while either is on screen. See [rememberReplayState].
    val replayOpen = route == AppRoute.Replay || showReplayShare
    val replayPageOpen = replayEntryId != null || showReplayShare
    val (replay, setReplayPeriod) = rememberReplayState(replayOpen, replayPageOpen)
    // The year Replay's button offers. Read only while something shows it.
    val replayYear = app.shift.player.ui.replay.year.rememberReplayYear(
        onHome = selectedTab == TAB_HOME,
        onReplayPage = replayPageOpen,
        storyOpen = yearStoryOpen,
    )
    val replayYearDescription = replayYear?.let {
        stringResource(R.string.replay_year_open, it.year.toString())
    }
    val replayYearBadge = remember(replayYear, replayYearDescription) {
        replayYear?.let { year ->
            app.shift.player.ui.screens.ReplayYearBadge(
                year = year.year,
                artworkUrl = year.data.summary.songs.firstOrNull()?.song?.thumbnailUrl,
                contentDescription = replayYearDescription.orEmpty(),
                onOpen = { yearStoryOpen = true },
            )
        }
    }
    // The story has its own soundtrack: whatever was playing stops for it, and
    // stays stopped after, rather than coming back in under the last card.
    LaunchedEffect(yearStoryOpen) { if (yearStoryOpen) controller?.pause() }

    // ---- The track in the player ----
    // Linked to the pages Local Music has for its album and artist, so the player
    // and its menu only offer the ones that open.
    val playerSong = rememberLinkedSong(player.song)
    // The three-dot menu snapshots the track into songActions when it's opened;
    // keep it in sync while it's showing this track.
    LaunchedEffect(playerSong) {
        if (playerSong != null && songActions?.videoId == playerSong.videoId) {
            songActions = playerSong
        }
    }

    // The player's whole parameter list, kept apart from the sheet that
    // mounts it so the sheet's own setup reads on its own.
    val nowPlaying: @Composable (Song) -> Unit = { song ->
        val playedBy = partyState
            .takeIf {
                it.inParty && it.playback.track?.let { track -> PartyTracks.isSame(song, track) } == true
            }
            ?.playback
            ?.let { playback ->
                playback.startedByName?.takeIf(String::isNotBlank)
                    ?: partyState.members.firstOrNull {
                        it.memberId == playback.startedBy
                    }?.displayName?.takeIf(String::isNotBlank)
            }
        if (song.fromCider) {
            CiderNowPlaying(
                song = song,
                player = player,
                viewModel = viewModel,
                layout = nowPlayingLayout,
                windowWidth = windowWidth,
                windowHeight = windowHeight,
                accountName = profileName.ifBlank { null },
                lyricsOffsetOpen = showLyricsOffset,
                onDismissLyricsOffset = { showLyricsOffset = false },
                onOpenLayoutPicker = { showPlayerLayouts = true },
                onToggleRotate = if (hostActivity != null) {
                    { playerOrientationOverride = if (windowWidth > windowHeight) -1 else 1 }
                } else null,
                onOpenMenu = {
                    menuFromQueue = false
                    menuFromPlayer = true
                    songMenuOrigin = null
                    songMenuAnchor = MenuAnchor.consume()
                    songActions = song
                },
                onOpenCider = {
                    dismissPlayer()
                    if (navigator.visibleRoute() != AppRoute.Cider) navigator.push(AppRoute.Cider)
                },
                onListenTogether = {
                    listenTogetherAfterPlayer = true
                    dismissPlayer()
                },
            )
        } else NowPlayingScreen(
            song = song,
            wantsPlayback = controller?.playWhenReady ?: player.isPlaying,
            layout = nowPlayingLayout,
            onOpenLayoutPicker = { showPlayerLayouts = true },
            onToggleRotate = if (hostActivity != null) {
                {
                    val currentlyLandscape = windowWidth > windowHeight
                    playerOrientationOverride = if (currentlyLandscape) -1 else 1
                }
            } else null,
            playedBy = playedBy,
            accountName = profileName.ifBlank { null },
            windowWidth = windowWidth,
            windowHeight = windowHeight,
            // Asked, not passed — see the parameter.
            menuOpen = { songActions != null && menuFromPlayer && songMenuOrigin == null },
            isPlaying = player.isPlaying,
            isLoading = playPauseBusy,
            position = player.position,
            durationMs = player.durationMs,
            onPlayPause = {
                togglePlayPause()
            },
            onNext = { controller?.seekToNextMediaItem() },
            onPrevious = { controller?.seekToPrevious() },
            onSwipePrevious = { controller?.seekToPreviousMediaItem() },
            previousRestarts = {
                controller?.let {
                    it.currentPosition > it.maxSeekToPreviousPosition || !it.hasPreviousMediaItem()
                } ?: true
            },
            currentPlaybackSong = { controller?.currentMediaItem?.toSong() },
            onBlockedControl = showHostOnlyNotice,
            onSeekFraction = { fraction ->
                controller?.let { player ->
                    // Read at the moment of the seek, not from the
                    // polled snapshot the screen draws with: a track
                    // change updates the current item before it updates
                    // the duration, so a fraction dropped seconds after
                    // a transition would otherwise be scaled by the
                    // previous song's length.
                    val duration = player.duration
                    if (duration > 0) {
                        player.seekTo(
                            (fraction * duration).toLong()
                                .coerceIn(0L, (duration - SEEK_END_GUARD_MS).coerceAtLeast(0L)),
                        )
                    }
                }
            },
            onSeek = { target ->
                controller?.let { player ->
                    // Clamped here rather than at each caller because
                    // not every caller can clamp. The scrubber's target
                    // is a fraction of the duration and cannot overrun,
                    // but a tapped lyric line seeks to a timestamp from
                    // whichever transcription matched on title, artist
                    // and duration — and a match against a slightly
                    // longer master puts every line late, so a tap near
                    // the end asks for a position past the end of this
                    // stream. Media3 answers that by clamping to the
                    // final millisecond, which ends the track and starts
                    // the next one: tapping the last line of a song
                    // skipped it.
                    val duration = player.duration
                    player.seekTo(
                        if (duration > 0) {
                            target.coerceIn(0L, (duration - SEEK_END_GUARD_MS).coerceAtLeast(0L))
                        } else {
                            target.coerceAtLeast(0L)
                        },
                    )
                }
            },
            queue = player.queue,
            queueIndex = player.queueIndex,
            hasPrevious = player.hasPrevious,
            hasNext = player.hasNext,
            repeatMode = player.repeatMode,
            shuffleEnabled = shuffleEnabled,
            likeStatus = likeStatusOf(song),
            onToggleLike = { OfflinePlaylists.toggleLike(song) },
            // The service owns both the queue and the Shuffle state. Keeping
            // the toggle on that side prevents the UI from changing the icon
            // before its asynchronous reorder command has actually landed.
            onToggleShuffle = { controller?.toggleShuffle() },
            onCycleRepeat = { controller?.cycleRepeat() },
            // The same jump the mini player's queue makes: see [jumpInQueue].
            onJumpTo = { index -> controller?.jumpInQueue(index, player.queue, scope) },
            onRemoveFromQueue = { index ->
                val queueSong = player.queue.getOrNull(index)
                val c = controller
                if (c != null && queueSong != null) scope.launch { c.removeQueueItemWithUndo(index, queueSong) }
            },
            onQueueSwipeToQueue = { index, queueSong -> controller?.moveQueueEntryToUser(index, queueSong) ?: false },
            onQueueBulkAction = performQueueBulkAction,
            onQueueRemoveEntries = { entries ->
                controller?.removeQueueEntriesWithUndo(entries)
                Unit
            },
            onQueueAddAllToPlaylist = { songs ->
                scope.launch { performQueueBulkAction(songs, QueueBulkAction.PLAYLIST) }
            },
            queueSelectTarget = queueSelectTarget,
            onConsumeQueueSelect = { queueSelectTarget = null },
            queueUndoNotice = { queueHaze ->
                QueueActionNoticeHost(
                    notice = queueUndoNotice,
                    hazeState = queueHaze,
                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)),
                    actionLabel = stringResource(R.string.queue_undo_action),
                    onAction = {
                        val token = queueUndo?.token
                        val c = controller
                        if (c != null && token != null) scope.launch { c.undoQueueEdit(token) }
                    },
                )
            },
            onMoveInQueue = { from, to -> controller?.moveMediaItem(from, to) },
            onQueueDragActiveChange = { active -> controller?.setQueueDragActive(active) },
            onQueueSongMenu = { timelineIndex, queueSong ->
                menuFromQueue = true
                menuQueueIndex = timelineIndex
                menuFromPlayer = true
                songMenuOrigin = LongPressOrigin.consume()
                songMenuAnchor = MenuAnchor.consume()
                songActions = queueSong
            },
            onOpenMenu = {
                menuFromQueue = false
                menuFromPlayer = true
                songMenuOrigin = null
                songMenuAnchor = MenuAnchor.consume()
                songActions = song
            },
            // Pushed over whatever page is under the player, so back from it
            // returns there.
            onOpenAlbum = { id ->
                dismissPlayer()
                viewModel.openDetail(
                    id,
                    song.albumName ?: song.title,
                    song.artist,
                    song.thumbnailUrl,
                    BrowseType.ALBUM,
                )
            },
            // By name, whoever of the credited artists was tapped. No artwork:
            // this track's cover isn't the artist's picture.
            onOpenArtist = { _, name ->
                dismissPlayer()
                openLocalPage(LocalPages.creditedAs(name, song.artist), null, BrowseType.ARTIST)
            },
            onOpenPlaybackSource = openSource@{
                val sourceType = song.playbackSourceType ?: PlaybackSourceType.QUEUE
                val sourceTitle = song.playbackSource
                    ?: song.albumName
                    ?: queueLabel
                val sourceId = song.playbackSourceId

                // A file opened from another app came from no page in this one.
                if (sourceType == PlaybackSourceType.SHARED_LINK) return@openSource

                // A context link is navigation, not another page stacked over
                // Now Playing. Clear the current route before restoring it.
                dismissPlayer()
                navigator.clear()

                when (sourceType) {
                    PlaybackSourceType.BROWSE -> {
                        val id = sourceId ?: return@openSource
                        detailSearching = false
                        if (id == "local:all") {
                            selectedTab = TAB_LOCAL
                        } else {
                            viewModel.openDetail(id, sourceTitle)
                        }
                    }
                    // Queued from a page an earlier version had.
                    PlaybackSourceType.HOME, PlaybackSourceType.EXPLORE -> selectedTab = TAB_LOCAL
                    PlaybackSourceType.SEARCH -> selectedTab = TAB_SEARCH
                    PlaybackSourceType.HISTORY -> {
                        navigator.push(AppRoute.History)
                        viewModel.loadHistory()
                    }
                    PlaybackSourceType.REPLAY -> {
                        navigator.push(AppRoute.Replay)
                    }
                    // Handled inside NowPlayingScreen by opening its queue.
                    PlaybackSourceType.QUEUE, PlaybackSourceType.SHARED_LINK -> Unit
                }
            },
            // The player can receive the next item one frame before the lyric request changes.
            lyrics = lyrics?.takeIf { it == viewModel.lyricsOf(song.videoId) },
            lyricsSource = viewModel.lyricsSource.collectAsStateWithLifecycle().value,
            lyricsProviderStates = viewModel.lyricsProviderStates.collectAsStateWithLifecycle().value,
            onSelectLyricsProvider = viewModel::selectLyricsProvider,
            lyricsUnavailable = viewModel.lyricsChecked.collectAsStateWithLifecycle().value && lyrics.isNullOrEmpty(),
            lyricsOffsetOpen = showLyricsOffset,
            onDismissLyricsOffset = { showLyricsOffset = false },
            onListenTogether = {
                listenTogetherAfterPlayer = true
                dismissPlayer()
            },
            onClearQueue = {
                // Keep what's playing and context/autoplay; drop user-queued tracks.
                controller?.let { c ->
                    scope.launch { c.clearUserQueueWithUndo() }
                }
            },
        )
    }

    // One step back, from anywhere: the page on top of the stack, then any tab
    // but the start one back to it. Only that one hands back to the system, which
    // is what actually closes or minimizes the app. The gesture and the bar's
    // back button both come here, so they can never disagree about what is on top.
    val canGoBack = navigator.entries.isNotEmpty() || detailStack.isNotEmpty() || selectedTab != TAB_START
    val goBack: () -> Unit = { if (!navigator.pop()) selectedTab = TAB_START }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Nothing of the page under a portrait player that is fully up:
            // that player is its own window, opaque from edge to edge, and
            // this one drawing on behind it — the page, the bar and the
            // blurs that sample it, a now-playing row's bars — is GPU time
            // taken from the player on every frame for nothing anyone can see.
            // The same test the player's own dim skips itself on. Composition
            // and layout carry on, so the page is current the moment the
            // player starts to come down and this draws again.
            .drawWithContent {
                if (!coveredByPlayer) drawContent()
            },
    ) {
        // A pushed page replaces the tab content but leaves the tab bar and
        // mini player in place.
        //
        // Back handlers answer newest-registered first, so the order below is
        // the order of precedence, lowest first: the page stack, then what is
        // drawn over a page, then the alerts drawn over everything. Each sheet
        // and dialog further down registers its own handler as it opens, and
        // so outranks all of these while it is up.
        val pages = rememberPageBack(
            navigator = navigator,
            details = detailStack,
            tab = selectedTab,
            startTab = TAB_START,
            enabled = canGoBack,
            still = reducePlayerMotion,
            onBack = goBack,
        )
        // Replay's stories and its share sheet are drawn over everything, and
        // unwind in the order they were opened. Only while there is a summary
        // to draw them from — otherwise back would spend a step closing
        // something that never appeared.
        val replayDrawable = replay.summary?.isEmpty == false
        BackHandler(enabled = replayDrawable && showReplayShare) { showReplayShare = false }
        BackHandler(enabled = showUpdateDialog) { showUpdateDialog = false }
        BackHandler(enabled = showListenBrainzLogin) { showListenBrainzLogin = false }
        BackHandler(enabled = discordDialog != null) { discordDialog = null }
        BackHandler(enabled = editingSource != null) { editingSource = null }
        BackHandler(enabled = editingPartyServer) { editingPartyServer = false }
        BackHandler(enabled = editingSignatureApi) { editingSignatureApi = false }

        // On a tablet the page and the player stand side by side rather than
        // one over the other: everything a phone stacks in a single column —
        // the feed, the frosted bars, the tab row — becomes the left half of
        // a row, and the player is the right. Off a tablet the row has the
        // one child it always had and changes nothing.
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val floatingBarsHeight = remember { mutableIntStateOf(0) }
                // Whatever is on top of the back stack — see [AppNavigator] and [rememberPageBack].
                pages.transition.AnimatedContent(
                    // A route's entry is copied when the release pages under it
                    // change, which is not a different page.
                    contentKey = { it.key },
                    transitionSpec = {
                        with(pages) { ownSpec() } ?: pageTransitionSpec(reducePlayerMotion, pages::layerOf)
                    },
                    modifier = Modifier.clipToBounds().nestedScroll(artworkScroll),
                ) { destination ->
                    // Every branch below reads `destination` rather than the
                    // stack that produced it. The two are the same thing only
                    // for the page being entered: the one on its way out is
                    // still composed, and asking it what is on top *now* has it
                    // redraw itself as its own replacement — which then fades
                    // out from under the identical copy fading in behind it.
                    val key = destination.key
                    val pageRoute = (destination as? AppDestination.Route)?.entry?.route
                    val live = when {
                        destination is AppDestination.Release ->
                            // Not only the top one: a back gesture shows the page under it.
                            detailStack.lastOrNull { it.browseId == destination.browseId }
                        // A library tab's root: the whole device, or one of its categories.
                        else -> (destination as? AppDestination.Tab)?.let { viewModel.tabRootPage(it.index, localRootPage) }
                    }
                    // Held for the same reason, one step further on: a popped
                    // page is off the stack before it has finished animating
                    // out, so `live` goes null under it and it would spend its
                    // exit drawing whatever is underneath instead of itself.
                    // Per slot, since each is remembered against its own key.
                    val held = remember(key) { mutableStateOf(live) }
                    if (live != null) held.value = live
                    val page = held.value
                    // This state belongs to this AnimatedContent slot, not to
                    // whichever detail happens to be at the top of the stack
                    // while the slot is fading out.
                    val pageDetailListState = (destination as? AppDestination.Tab)?.let { pageLists.rootList(it.index) }
                        ?: remember(key) {
                            detailListStates.getOrPut(key) { LazyListState() }
                        }
                    val pageContent: @Composable () -> Unit = {
                        if (pageRoute == AppRoute.History) {
                            HistoryScreen(
                                state = viewModel.history.collectAsStateWithLifecycle().value,
                                listState = pageLists.history,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                onSongClick = { songs, index ->
                                    playFrom(songs, index, QueueSource(context.getString(R.string.history), PlaybackSourceType.HISTORY))
                                },
                                onSongLongPress = openSongMenu,
                                onSongSwipe = onSongSwipe,
                                onRetry = viewModel::loadHistory,
                                contentPadding = listPadding,
                                floatingBarsHeightPx = { railBarsPx(windowWidth, windowHeight, floatingBarsHeight.intValue) },
                            )
                        } else if (pageRoute is AppRoute.LibraryShowAll) {
                            (if (pageRoute.playlists) playlistShelf else pageRoute.shelf).let { shelf ->
                                LibraryGridPage(
                                    shelf = shelf,
                                    gridState = pageLists.showAll,
                                    onItemClick = onLibraryItemClick,
                                    onItemLongPress = onBrowseLongPress,
                                    onNewPlaylist = if (pageRoute.playlists) ({ creatingOfflinePlaylist = true }) else null,
                                    newPlaylistNote = stringResource(R.string.saved_on_this_device),
                                    contentPadding = listPadding,
                                )
                            }
                        } else if (pageRoute == AppRoute.Replay) {
                            ReplayScreen(
                                state = replay,
                                holder = profileName,
                                onPeriodChange = setReplayPeriod,
                                year = replayYearBadge,
                                onPlaySong = { song ->
                                    playAlone(song.withFileUri(), QueueSource(context.getString(R.string.replay), PlaybackSourceType.REPLAY))
                                },
                                // Pushed over Replay, so back returns to it.
                                onOpenArtist = { name -> openLocalPage(name, null, BrowseType.ARTIST) },
                                onOpenAlbum = { title, artist, art ->
                                    openLocalPage(title, artist, BrowseType.ALBUM, art)
                                },
                                onShare = { showReplayShare = true },
                                contentPadding = listPadding,
                                listState = replayListState,
                            )
                        } else if (isSettingsOrIntegrationRoute(pageRoute)) {
                            SettingsAndIntegrationRoute(
                                pageRoute = pageRoute!!,
                                viewModel = viewModel,
                                chromeModals = chromeModals,
                                player = player,
                                windowWidth = windowWidth,
                                windowHeight = windowHeight,
                                activeJamInviteCode = activeJamInviteCode,
                                activeJamInviteServer = activeJamInviteServer,
                                onClearJamInvite = {
                                    activeJamInviteCode = null
                                    activeJamInviteServer = null
                                },
                                onOpenReplay = {
                                    navigator.push(AppRoute.Replay)
                                },
                                contentPadding = listPadding,
                            )
                        } else if (page != null) {
                            // Local Music, Downloads and the other device folders are
                            // this same release page: the header any playlist has, then
                            // Songs / Artists / Albums under it. An album or artist
                            // picked there opens as a page of its own — see LocalGroups.
                            val folder = if (page.browseId.isDeviceFolder()) {
                                val isDownloads = page.browseId == "local:downloads"
                                val isCache = page.browseId == CACHE_FOLDER_BROWSE_ID
                                val localCategory = LocalFolderTab.fromCategoryBrowseId(page.browseId)
                                val isDeviceHub = page.browseId == "local:all"
                                // The whole device: the Walkman Hub (`local:all`) and each
                                // pill-free category page (`local:cat:<TAB>`) under it.
                                val isDevice = isDeviceHub || localCategory != null
                                val folderSongs = (page.songs as? UiState.Success)?.data.orEmpty()
                                val downloadCollections = remember(folderSongs, savedCollections, isDownloads) {
                                    if (isDownloads) Downloads.collectionsAmong(folderSongs) else emptyList()
                                }
                                val folderTabs = localFolderTabsFor(isDeviceHub, localCategory)
                                val resolvedState = folderViews.states.getOrPut(page.browseId) {
                                    LocalFolderState().apply {
                                        val preferences = context.getSharedPreferences("local_music_view", 0)
                                        hiResOnly = preferences.getBoolean("hires:${page.browseId}", false)
                                        groupSorts = LocalFolderTab.entries.mapNotNull { group ->
                                            val saved = preferences.getString("sort:${page.browseId}:${group.name}", null)
                                            val migrated = if (saved == "DATE_MODIFIED") LocalMusicSort.DATE_ADDED
                                                else group.sortOptions.firstOrNull { it.name == saved }
                                            migrated?.let { group to it }
                                        }.toMap()
                                        viewTypes = LocalFolderTab.entries.mapNotNull { group ->
                                            val saved = preferences.getString("view:${page.browseId}:${group.name}", null)
                                            LibraryViewType.entries.firstOrNull { it.name == saved }?.let { group to it }
                                        }.toMap()
                                        // Where each category of the device library was left, so returning
                                        // does not drop a long list back to the top.
                                        if (isDevice) savedScrollByTab = LocalFolderTab.entries.mapNotNull { group ->
                                            preferences.getString("scroll:${page.browseId}:${group.name}", null)
                                                ?.split(':')
                                                ?.takeIf { it.size == 2 }
                                                ?.let { (index, offset) ->
                                                    val i = index.toIntOrNull()
                                                    val o = offset.toIntOrNull()
                                                    if (i != null && o != null && i >= 0) group to (i to o) else null
                                                }
                                        }.toMap()
                                        tab = localCategory ?: folderTabs.firstOrNull() ?: LocalFolderTab.SONGS
                                    }
                                }
                                LaunchedEffect(resolvedState, folderTabs) {
                                    if (folderTabs.isNotEmpty() && resolvedState.tab !in folderTabs) {
                                        resolvedState.tab = folderTabs.first()
                                    }
                                }
                                LocalFolder(
                                    state = resolvedState,
                                    sort = folderViews.sortOf(page.browseId),
                                    viewType = folderViews.viewTypeOf(page.browseId),
                                    collections = downloadCollections,
                                    selectable = isDownloads || isCache || isDevice,
                                    onOpenGroup = viewModel::openLocalGroup,
                                    onOpenCider = { navigator.push(AppRoute.CiderPlaylistPage(it)) },
                                    onOpenCategory = if (isDeviceHub) ({ tab, title ->
                                        if (tab != null) viewModel.openLocalCategory(tab, title)
                                        else onLibraryItemClick(downloadsItem(context))
                                    }) else null,
                                    onGroupLongPress = { group ->
                                        openBrowseMenu(
                                            BrowseTarget(
                                                browseId = group.browseId,
                                                title = group.title,
                                                subtitle = group.subtitle,
                                                thumbnailUrl = group.thumbnailUrl,
                                                type = group.type,
                                                songs = group.songs,
                                                downloadId = group.downloadId,
                                            ),
                                        )
                                    },
                                    onDelete = if (isDownloads) {
                                        { selected ->
                                            scope.launch {
                                                selected.forEach { song -> Downloads.delete(context, song.videoId) }
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                    onUpload = if (isDownloads &&
                                        app.shift.player.data.webdav.WebDavConfig.isConfigured(webdavUrl)
                                    ) {
                                        { selected -> uploadToWebDav(selected) }
                                    } else {
                                        null
                                    },
                                    onDownload = if (isCache) downloadFromCache else null,
                                    onRemoveFromCache = if (isCache) removeFromCache else null,
                                    tabs = folderTabs,
                                    playlists = if (isDevice) offlinePlaylistGroups else emptyList(),
                                    onCreatePlaylist = if (isDevice) ({ creatingOfflinePlaylist = true }) else null,
                                    onImportPlaylist = if (isDevice) importLocalPlaylist else null,
                                    onRefreshIndex = if (isDevice) viewModel::refreshLocalLibrary else null,
                                    isNotConfigured = isDevice &&
                                        localMusicScanMode == app.shift.player.data.settings.LocalMusicScanMode.NOT_CONFIGURED,
                                    onSearchAllFolders = if (isDevice) scanAllFolders else null,
                                    onSearchSpecificFolders = if (isDevice) ({
                                        showLocalFolderPicker = true
                                    }) else null,
                                    onCancelScan = if (isDevice) viewModel::cancelLocalScan else null,
                                    onManageFolders = if (isDevice) ({
                                        showLocalFolderPicker = true
                                    }) else null,
                                    onPlayNext = if (isDevice) ({ sel -> sel.asReversed().forEach(playNext) }) else null,
                                    onAddToQueue = if (isDevice) ({ sel -> sel.forEach(addToQueue) }) else null,
                                    onAddToPlaylist = if (isDevice) ({ sel -> offlinePlaylistTarget = sel }) else null,
                                    onFavoriteSelected = if (isDevice) ({ sel ->
                                        sel.forEach { s -> if (!OfflinePlaylists.isLiked(s)) OfflinePlaylists.toggleLike(s) }
                                    }) else null,
                                    onShuffleSelected = if (isDevice) ({ sel ->
                                        if (sel.isNotEmpty()) {
                                            // As the Shuffle button: shuffle goes on first, so the
                                            // queue is built shuffled and the button reads on.
                                            QueueShuffle.enableForNextQueue()
                                            playFrom(
                                                sel,
                                                sel.indices.random(),
                                                QueueSource(page.title, PlaybackSourceType.BROWSE, page.browseId),
                                            )
                                        }
                                    }) else null,
                                    onShareSelected = if (isDevice) ({ sel ->
                                        app.shift.player.ui.components.shareLocalSongs(context, sel)
                                    }) else null,
                                    onRemoveFromLibrary = if (isDevice) ({ sel ->
                                        app.shift.player.data.LocalLibraryIndex.hideSongs(sel)
                                        showQueueNotice(context.getString(R.string.local_removed_from_library))
                                    }) else null,
                                    onDeleteFromDevice = if (isDevice) ({ sel ->
                                        app.shift.player.ui.screens.LocalMusicDialogRequests.deleteDeviceTargets.value = sel
                                    }) else null,
                                )
                            } else {
                                null
                            }
                            // An album page's rows carry no album name of their own — the
                            // release is billed once, in the header the rows hang under — so
                            // the page title is stamped on as they leave for the download
                            // queue or the track menu. Without it every track saved from an
                            // album arrives in the Downloads folder with nothing to group it
                            // under, and its Albums tab stays empty however much is in it.
                            val withAlbum: (Song) -> Song = { song ->
                                if (page.type == BrowseType.ALBUM) {
                                    song.copy(albumName = song.albumName ?: page.title)
                                } else {
                                    song
                                }
                            }
                            fun playDetailSongs(songs: List<Song>, index: Int) {
                                if (songs.isEmpty()) return
                                playFrom(
                                    if (page.type == BrowseType.ALBUM) songs.map(withAlbum) else songs,
                                    index.coerceIn(songs.indices),
                                    QueueSource(page.title, PlaybackSourceType.BROWSE, page.browseId),
                                )
                            }
                            // This page's songs being rearranged, drawn in place of its list.
                            val reordering = reorderTarget?.takeIf { it.playlistId == page.browseId }
                            DetailScreen(
                                page = page,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                listState = pageDetailListState,
                                activeShelf = detailActiveShelf,
                                onActiveShelfChange = { shelf ->
                                    if (shelf != null) navigator.push(AppRoute.ArtistShelf(page.browseId, shelf))
                                    else navigator.pop()
                                },
                                onSongClick = ::playDetailSongs,
                                onSongLongPress = { openSongMenu(withAlbum(it)) },
                                onSongSwipe = { onSongSwipe(withAlbum(it)) },
                                onPlay = { songs ->
                                    if (songs.isNotEmpty()) {
                                        // Play is the release in order, so a shuffle left on
                                        // from the last queue goes off before this one is built.
                                        QueueShuffle.disableForNextQueue()
                                        playDetailSongs(songs.playableOrAll(), 0)
                                    }
                                },
                                onShuffle = { songs ->
                                    if (songs.isNotEmpty()) {
                                        // Shuffle goes on first so the queue is built shuffled
                                        // as it is set — the random pick here only decides
                                        // which track leads it.
                                        QueueShuffle.enableForNextQueue()
                                        val playable = songs.playableOrAll()
                                        playDetailSongs(playable, playable.indices.random())
                                    }
                                },
                                // Only the page on its way in answers to the bar's
                                // search button; one fading out keeps its list whole.
                                searching = detailSearching && page.browseId == activeLocalPage?.browseId,
                                onSearchingChange = { detailSearching = it },
                                onArtistClick = { id, name ->
                                    viewModel.openDetail(id, name, context.getString(R.string.artist), null, BrowseType.ARTIST)
                                },
                                // AnimatedContent keeps the exiting release composed after Back.
                                // Resolve each page's own preference, not the new top page's.
                                songSort = songSortForBrowseId(page.browseId, detailSongSorts),
                                folder = folder,
                                contentPadding = listPadding,
                                floatingBarsHeightPx = { railBarsPx(windowWidth, windowHeight, floatingBarsHeight.intValue) },
                                onOpenLocalGroup = { group ->
                                    if (group.songs.isEmpty()) {
                                        viewModel.openDetail(
                                            browseId = group.browseId,
                                            title = group.title,
                                            subtitle = group.subtitle,
                                            thumbnailUrl = group.thumbnailUrl,
                                            type = group.type,
                                        )
                                    } else {
                                        viewModel.openLocalGroup(group)
                                    }
                                },
                                onLocalGroupLongPress = { group ->
                                    openBrowseMenu(
                                        BrowseTarget(
                                            browseId = group.browseId,
                                            title = group.title,
                                            subtitle = group.subtitle,
                                            thumbnailUrl = group.thumbnailUrl,
                                            type = group.type,
                                            songs = group.songs,
                                            downloadId = group.downloadId,
                                        ),
                                    )
                                },
                                reorder = if (reordering != null) {
                                    { palette ->
                                        DetailReorderContent(
                                            reordering = reordering,
                                            reorderEntries = reorderEntries,
                                            reorderSaving = reorderSaving,
                                            palette = palette,
                                            bottomPadding = listPadding.calculateBottomPadding(),
                                            onSetSaving = { reorderSaving = it },
                                            onClearIfSame = { if (reorderTarget == reordering) reorderTarget = null },
                                            onClose = { reorderTarget = null },
                                            onNotice = showQueueNotice,
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                        } else when ((destination as? AppDestination.Tab)?.index ?: selectedTab) {
                            TAB_SEARCH -> SearchScreen(
                                query = query,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                listState = pageLists.search,
                                scrollResetTrigger = viewModel.searchScrollReset.collectAsStateWithLifecycle().value,
                                searchingServers = searchSource == SearchSource.SERVERS,
                                results = (if (searchSource == SearchSource.SERVERS) viewModel.serverResults else viewModel.libraryResults)
                                    .collectAsStateWithLifecycle().value,
                                onSongClick = { songs, index ->
                                    if (searchSource == SearchSource.SERVERS) {
                                        // Hits are alternatives to each other, not a running
                                        // order — play the one tapped.
                                        songs.getOrNull(index)?.let { song ->
                                            playAlone(
                                                song,
                                                QueueSource(
                                                    context.getString(R.string.search_source_servers),
                                                    PlaybackSourceType.SEARCH,
                                                    "addons:search",
                                                ),
                                            )
                                        }
                                    } else {
                                        // Typing alone already lists these, so the tap is
                                        // what says the search was worth keeping.
                                        viewModel.submitSearch()
                                        // The same queue opening the Local Music folder and
                                        // tapping the row there would give.
                                        playFrom(
                                            songs,
                                            index,
                                            QueueSource(context.getString(R.string.local_music), PlaybackSourceType.BROWSE, "local:all"),
                                        )
                                    }
                                },
                                onSongLongPress = openSongMenu,
                                onSongSwipe = onSongSwipe,
                                history = viewModel.searchHistory.collectAsStateWithLifecycle().value,
                                onHistoryClick = viewModel::searchFor,
                                onHistoryRemove = viewModel::removeSearch,
                                onHistoryClear = viewModel::clearSearchHistory,
                                contentPadding = listPadding,
                                // Snug under the bar rather than a page's breathing
                                // gap below it: the field is in the bar (see the bar's
                                // accessory), and a gap reads as a break.
                                topPadding = topBarHeight() + 4.dp,
                                // The settings page's own two-state selector, so the
                                // app has one look for "pick one of these".
                                sourceSwitcher = {
                                    SegmentedControl(
                                        options = listOf(
                                            stringResource(R.string.library),
                                            stringResource(R.string.search_source_servers),
                                        ),
                                        selectedIndex = searchSource.ordinal,
                                        onSelect = { index -> onSearchSourceChange(SearchSource.entries[index]) },
                                    )
                                },
                            )
                            else -> LibraryScreen(
                                title = homeGreeting(),
                                dashboard = {
                                    HomeDashboard(
                                        viewModel = viewModel,
                                        onOpenLibrary = { selectedTab = TAB_LOCAL },
                                    )
                                },
                                listState = pageLists.home,
                                onShelfItemClick = onLibraryItemClick,
                                onShelfItemLongPress = onBrowseLongPress,
                                onNewPlaylist = { creatingOfflinePlaylist = true },
                                newPlaylistNote = stringResource(R.string.saved_on_this_device),
                                onShowAll = { shelf ->
                                    navigator.push(AppRoute.LibraryShowAll(shelf, playlists = shelf == playlistShelf))
                                },
                                picks = { HomeTopPicks(viewModel, year = replayYearBadge) },
                                contentPadding = listPadding,
                                links = libraryLinks(),
                                playlists = playlistShelf,
                                deviceItems = libraryDeviceItems(downloadedReleases),
                            )
                        }
                    }
                    // A pushed page keeps its saved state — a scroll position,
                    // a search typed into Settings — for as long as it is on
                    // the stack, so coming back to it finds it as it was left.
                    // Tabs stay warm inside [AppDestination.Tabs].
                    //
                    // The playing bars hold still with the player up, the app in
                    // the background, or this page on its way out: each frame of
                    // them redraws the page, for nobody.
                    PageDestinationSlot(
                        pages = pages,
                        shown = transition,
                        artworkMotion = artworkMotion,
                        destination = destination,
                        pageRoute = pageRoute,
                        key = key,
                        pageKeysSeen = pageKeysSeen,
                        pageStates = pageStates,
                        pageContent = pageContent,
                    )
                }

                // The top-bar footprint is transparent on every page so the
                // shared app-level gradient is continuous; its controls float
                // as separate circles on it.
                val isDetailVisible = detail != null &&
                    (detail.type == BrowseType.ALBUM ||
                        detail.type == BrowseType.PLAYLIST ||
                        detail.type == BrowseType.ARTIST ||
                        isLocalArtistDetail) &&
                    !isLocalDetail
                val chromePageColor = if (isDetailVisible) {
                    if (isLocalArtistDetail) detailPalette.wash else detailPalette.background
                } else {
                    MaterialTheme.colorScheme.background
                }
                // What passes up under the status bar and the controls fades to the
                // page colour: the bottom floor's own fade turned upside down, so
                // both edges share its curve.
                // On an artist page the photograph and logo run up under the status
                // bar, and either across them would only muddy them. It comes in as
                // the page scrolls past that header, when content starts passing
                // under the bar and needs the cover.
                val artistListState = detail
                    ?.takeIf { isDetailVisible && (it.type == BrowseType.ARTIST || isLocalArtistDetail) }
                    ?.let { detailListStates.getOrPut(it.browseId) { LazyListState() } }
                val topFadeAlpha by remember(artistListState) {
                    derivedStateOf {
                        val list = artistListState ?: return@derivedStateOf 1f
                        if (list.firstVisibleItemIndex > 0) return@derivedStateOf 1f
                        val header = list.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == 0 }?.size?.toFloat()
                            ?: return@derivedStateOf 0f
                        ((list.firstVisibleItemScrollOffset - header * TOP_FADE_START) /
                            (header * TOP_FADE_RAMP)).coerceIn(0f, 1f)
                    }
                }
                BottomFadeScrim(
                    pageColor = chromePageColor,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .rotate(180f)
                        .graphicsLayer { alpha = topFadeAlpha },
                )

                if (reorderTarget == null) FrostedTopBar(
                    title = when (route) {
                        AppRoute.Downloads -> stringResource(R.string.downloads)
                        AppRoute.Discord -> "Discord"
                        AppRoute.Cider -> "Cider"
                        is AppRoute.CiderPlaylistPage -> route.playlist.name
                        AppRoute.History -> stringResource(R.string.history)
                        is AppRoute.LibraryShowAll -> route.shelf.title
                        is AppRoute.ArtistShelf -> route.shelf.title
                        AppRoute.AccountScrobbling -> stringResource(R.string.account_scrobbling)
                        AppRoute.Sources -> stringResource(R.string.sources)
                        AppRoute.ListenTogether -> stringResource(R.string.listen_together)
                        AppRoute.WearOs -> stringResource(R.string.wear_os_page_title)
                        AppRoute.DriveBackup -> stringResource(R.string.drive_backup_title)
                        AppRoute.DriveDevices -> stringResource(R.string.drive_devices_title)
                        AppRoute.Equalizer -> stringResource(R.string.equalizer)
                        AppRoute.Settings -> stringResource(R.string.settings)
                        is AppRoute.SettingsSection -> stringResource(route.category.title)
                        is AppRoute.SettingsChoice -> stringResource(route.choice.title)
                        AppRoute.EqualizerPresets -> stringResource(R.string.equalizer_preset)
                        AppRoute.Replay -> stringResource(R.string.replay)
                        null -> when {
                            detail != null && detailActiveShelf != null -> detailActiveShelf?.title.orEmpty()
                            detail != null -> detail.title
                            else -> tabs.labelOf(selectedTab)
                        }
                    },
                    // Every page uses separated floating
                    // circles over the shared gradient — no full-width pane.
                    transparentBackdrop = true,
                    artworkPageChrome = true,
                    trailingTitle = if (detail != null && detailActiveShelf != null) detail.title else null,
                    // Search has no large in-list header to hand the title back to —
                    // the field takes that space — so its bar title is always up.
                    scrolled = {
                        when {
                            // The page leads with its own large "Replay", so the bar
                            // stays out of the way until that has been scrolled off.
                            route == AppRoute.Replay -> replayScrolled
                            route != null -> true
                            detail != null && detailActiveShelf != null -> true
                            detail != null -> detailScrolled
                            else -> scrolled || selectedTab == TAB_SEARCH
                        }
                    },
                    // The same step the back gesture takes — see [goBack] —
                    // offered on anything pushed over a tab.
                    onBack = when {
                        route != null || detail != null -> goBack
                        else -> null
                    },
                    modifier = Modifier.align(Alignment.TopCenter),
                    // Only on the Search tab itself, not on anything pushed over it.
                    accessory = if (
                        selectedTab == TAB_SEARCH && route == null && detail == null
                    ) {
                        {
                            // The search field lives up here in the bar, beside the
                            // settings button, so it answers the nav bar's Search tap
                            // itself: focus and keyboard, the way the page used to.
                            val keyboard = LocalSoftwareKeyboardController.current
                            LaunchedEffect(searchFocusRequested) {
                                if (searchFocusRequested) {
                                    searchFieldFocus.requestFocus()
                                    keyboard?.show()
                                    searchFocusRequested = false
                                }
                            }
                            SearchField(
                                query = query,
                                onQueryChange = viewModel::onQueryChange,
                                onSubmit = viewModel::submitSearch,
                                focusRequester = searchFieldFocus,
                                placeholder = org.jetbrains.compose.resources.stringResource(
                                    if (searchSource == SearchSource.LIBRARY) {
                                        SharedRes.string.search_library_hint
                                    } else {
                                        SharedRes.string.search_servers_hint
                                    },
                                ),
                            )
                        }
                    } else null,
                    actions = {
                        // This is intentionally scoped to Listen together: the
                        // round-trip time is meaningful while coordinating a
                        // party, but would be noise in the rest of the app.
                        if (route == AppRoute.ListenTogether) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            ) {
                                when (val state = ListenTogether.serverConnectionState.collectAsStateWithLifecycle().value) {
                                    is ServerConnectionState.CustomFallback -> {
                                        Icon(
                                            Icons.Rounded.CloudOff,
                                            contentDescription = stringResource(R.string.listen_together_top_bar_fallback, stringResource(R.string.listen_together_ping, state.latencyMs)),
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = stringResource(R.string.listen_together_ping, state.latencyMs),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.error,
                                            maxLines = 1,
                                        )
                                    }
                                    is ServerConnectionState.CustomOnline -> {
                                        Text(
                                            text = stringResource(R.string.listen_together_ping, state.latencyMs),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                        )
                                    }
                                    is ServerConnectionState.DefaultOnline -> {
                                        Text(
                                            text = stringResource(R.string.listen_together_ping, state.latencyMs),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                        )
                                    }
                                    ServerConnectionState.Checking -> {
                                        Text(
                                            text = stringResource(R.string.listen_together_server_checking),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                    ServerConnectionState.Offline -> {
                                        Text(
                                            text = stringResource(R.string.listen_together_server_offline_dash),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.error,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                        // Only worth surfacing where there's room for it and it won't
                        // be mistaken for a per-page action — Home, at rest.
                        if (route == null && detail == null && selectedTab == TAB_HOME) {
                            updateNotice?.let { update ->
                                IconButton(onClick = { showUpdateDialog = true }) {
                                    Icon(
                                        // The phone with a down arrow that Android's own
                                        // Software updates row uses, so it reads as an update.
                                        Icons.Outlined.SystemUpdate,
                                        contentDescription = stringResource(R.string.update_available, update.version),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                        if (route == AppRoute.Settings) SettingsBarActions(chromeModals)
                        // None on the pages opened from Settings, which are read
                        // and left again by the back button.
                        if (!(route != null && AppRoute.Settings in navigator)) {
                            // Only on Home itself: a history is a record of what
                            // was played, which reads as that tab's business rather
                            // than every tab's.
                            if (route == null && detail == null && selectedTab == TAB_HOME) {
                                IconButton(
                                    onClick = {
                                        navigator.push(AppRoute.History)
                                        viewModel.loadHistory()
                                    },
                                ) {
                                    Icon(
                                        Icons.Rounded.History,
                                        contentDescription = stringResource(R.string.listening_history),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                            // Only on a Library "Show all" grid — the same control the Downloads
                            // folder offers (see `LocalSearchField`), adapted to
                            // the one thing a playlist or album card carries: a
                            // title.
                            if (route is AppRoute.LibraryShowAll) {
                                IconButton(
                                    modifier = Modifier.menuAnchor(),
                                    onClick = { librarySortMenuOpen = true },
                                ) {
                                    Icon(
                                        Icons.Rounded.Sort,
                                        contentDescription = stringResource(R.string.sort_library),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                            // Sort, only on an album or playlist page or a device
                            // folder — an artist page has no single track list to
                            // reorder. A folder's opens its own menu: its sort
                            // orders, and list or grid for its tabs.
                            //
                            // Search and the overflow flank it, as the share and
                            // "…" pair do on Apple Music's album page: the header
                            // below is left with just the sleeve, the title and
                            // Shuffle / Play / Add.
                            if ((isReleaseDetail || isLocalDetail || isLocalArtistDetail) && activeLocalPage != null) {
                                val releaseSongs = (activeLocalPage.songs as? UiState.Success)?.data.orEmpty()
                                if (releaseSongs.isNotEmpty()) {
                                    IconButton(onClick = { detailSearching = !detailSearching }) {
                                        Icon(
                                            if (detailSearching) Icons.Rounded.Close else ShiftIcons.Search,
                                            contentDescription = stringResource(
                                                if (detailSearching) R.string.close_search else R.string.search_this_list,
                                            ),
                                            tint = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                                // An artist page has search alone.
                                if (!isLocalArtistDetail) {
                                    IconButton(
                                        modifier = Modifier.menuAnchor(),
                                        onClick = { if (isLocalDetail) folderMenuOpen = true else songSortMenuOpen = true },
                                    ) {
                                        Icon(
                                            Icons.Rounded.Sort,
                                            contentDescription = stringResource(
                                                if (isLocalDetail) R.string.sort_music else R.string.sort_songs,
                                            ),
                                            tint = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                                if (isReleaseDetail && detail != null && releaseSongs.isNotEmpty()) {
                                    // The page's own tracks, in the order the page
                                    // shows them, so the sheet has them already and
                                    // Play, Shuffle and Open are the buttons beside
                                    // the one that opened it rather than rows on it.
                                    // Download lives in the sheet too — and the
                                    // tracks arrive stamped with the album they came
                                    // off, which is what the download record groups
                                    // them under.
                                    IconButton(
                                        modifier = Modifier.menuAnchor(),
                                        onClick = {
                                            openBrowseMenu(BrowseTarget(
                                                browseId = detail.browseId,
                                                title = detail.title,
                                                subtitle = detail.subtitle,
                                                thumbnailUrl = detail.thumbnailUrl,
                                                type = detail.type,
                                                songs = releaseSongs.sortedForDetail(songSort).map { song ->
                                                    if (detail.type == BrowseType.ALBUM) {
                                                        song.copy(albumName = song.albumName ?: detail.title)
                                                    } else {
                                                        song
                                                    }
                                                },
                                                fromCard = false,
                                                downloadId = downloadIdFor(detail.browseId),
                                            ))
                                        },
                                    ) {
                                        Icon(
                                            Icons.Rounded.MoreHoriz,
                                            contentDescription = stringResource(R.string.more),
                                            tint = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                            // Only there while
                            // there is a batch to report on — see
                            // [TopBarDownloadButton], which decides that for
                            // itself rather than being told. Not on the page it
                            // opens, where it would only lead back to itself.
                            if (route != AppRoute.Downloads) {
                                TopBarDownloadButton(onClick = { navigator.push(AppRoute.Downloads) })
                            }
                            // Not on a release page, whose pill already carries
                            // three of its own controls.
                            // The listener's picture: opens the profile sheet, the way
                            // into Settings, history, Replay and About.
                            if (!isReleaseDetail) {
                                TopBarProfileButton(onClick = { profileOpen = true })
                            }
                        }
                    },
                )

                // Drawn before the bars so they lie on top of it.
                BottomFadeScrim(
                    withMiniPlayer = player.song != null,
                    sideBySide = landscapeChrome(windowWidth, windowHeight),
                    // Not the wash: by the foot of the screen the page has finished
                    // easing out of it and into this, so this is what is actually
                    // under the tab bar.
                    pageColor = chromePageColor,
                    // Full width in landscape too: capped, its fade stopped in two
                    // straight edges beside the bars. Only the tap guard is capped.
                    modifier = Modifier.align(Alignment.BottomCenter),
                )

                // Whichever bar is drawing reports its height here, for the
                // guard to read at layout — never in composition, see the guard.
                FloatingBarsTapGuard(
                    barsHeight = { floatingBarsHeight.intValue },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = bottomScrimMaxWidth(windowWidth, windowHeight)),
                )

                // One tab handler, whichever bar is drawing it.
                // A tab is a fresh start: everything pushed over the old one —
                // routes and release pages alike — goes with it.
                val onTabSelected: (Int) -> Unit = { barIndex ->
                    val tabId = tabs.order.getOrNull(barIndex)
                    if (tabId != null) {
                        navigator.clear()
                        detailSearching = false
                        selectedTab = tabId

                        // Every search tab tap resets the field, focuses it, and opens
                        // the keyboard through the field's focus request.
                        if (tabId == TAB_SEARCH) {
                            viewModel.openSearch()
                            searchFocusRequested = true
                        }
                    }
                }

                val haptics = rememberHaptics()
                val scrollScope = rememberCoroutineScope()
                var scrollJob by remember { mutableStateOf<Job?>(null) }
                /** Scroll the current tab's list back to top when the active tab is tapped (excludes Search). */
                val onActiveTabTap: () -> Unit = fun() {
                    // Capture overlay state at tap time, before any navigation handler clears it.
                    if (route != null || detail != null) return
                    if (selectedTab == TAB_SEARCH) return
                    haptics.play(Haptic.Select)
                    // Asked for by the bar itself: it waits from here.
                    FloatingBarAutoHide.show()
                    scrollJob?.cancel()
                    scrollJob = scrollScope.launch {
                        currentListState.scrollToTopEased()
                    }
                }

                val miniArtwork = if (nowPlayingLayout == NowPlayingLayout.DEFAULT) {
                    rememberMiniAutoMixArtwork(player.song, player.queue, player.queueIndex, dock = activeDock)
                } else {
                    null
                }
                val sideBySideChrome = landscapeChrome(windowWidth, windowHeight) && player.song != null
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(app.shift.player.ui.components.horizontalSafeInsets)
                        // Capped and centred rather than run to the page's edges
                        // — see [FLOATING_BAR_MAX_WIDTH]. On wide, short landscape
                        // screens (e.g. car head-units), widen the cap so tabs and
                        // mini-player sit side-by-side in one compact row.
                        .widthIn(max = chromeMaxWidth(sideBySideChrome, windowWidth))
                        .fillMaxWidth()
                        .onSizeChanged { floatingBarsHeight.intValue = it.height },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Isolated {
                        // The mini player's queue: over the page and its fades,
                        // under the bars, and across the whole window from here.
                        // Called in this scope, which already holds all it is
                        // given, so the app's root is no larger for it.
                        MiniQueueSheet(player = player, controller = controller.takeUnless { player.song.fromCider }, controlsLocked = controlsLocked)
                        QueueActionNoticeHost(queueNotice)
                        ExpressiveBars(
                            tabs = tabs.tabs,
                            selectedIndex = tabs.indexOf(selectedTab),
                            onTabSelected = onTabSelected,
                            onActiveTabTap = onActiveTabTap,
                            mini = MiniPlayerControls(
                                song = player.song,
                                isPlaying = player.isPlaying,
                                isLoading = playPauseBusy,
                                position = player.position,
                                durationMs = player.durationMs,
                                onPlayPause = { togglePlayPause() },
                                onNext = { controller?.seekToNextMediaItem() },
                                onPrevious = { controller?.seekToPrevious() },
                                onExpand = if (reducePlayerMotion) {
                                    { showNowPlaying = true }
                                } else {
                                    playerSheetMotion::open
                                },
                                locked = controlsLocked,
                                onBlocked = showHostOnlyNotice,
                                dock = activeDock,
                                pull = playerSheetMotion.takeIf { !reducePlayerMotion },
                                active = !showNowPlaying,
                                autoMixArtwork = miniArtwork,
                                // A heart is this device's Liked playlist, which holds files.
                                onToggleLike = player.song?.takeIf { it.localUri != null }
                                    ?.let { playing ->
                                        {
                                            OfflinePlaylists.toggleLike(playing)
                                            Unit
                                        }
                                    },
                            ).orCider(),
                            sideBySide = sideBySideChrome,
                            // Settings and what it opens are left by going back.
                            showTabs = !(route != null && AppRoute.Settings in navigator),
                        )
                    }
                }
            }

        }

        val playerRaised = showNowPlaying && playerSong != null

        // ---- Long-press track actions ----
        // One body for every frame the track menu comes in: the panel hung off
        // a ⋮ or the player's ⋯, and the one a held row lifts into. Every
        // callback below is the same in each; only the frame differs.
        val songMenuBody: @Composable (Song) -> Unit = { song ->
            // Set by whoever opened it — see [menuFromPlayer]. It cannot be
            // read off the player's own visibility any more, because on a
            // tablet the player is visible whatever the menu was opened from.
            val fromPlayer = menuFromPlayer
            val fromQueue = menuFromQueue
            // Navigating has to take the player down with the sheet, or the
            // page it opens lands behind a still-covering player.
            // The track's cover stands in for an album's, but never for an
            // artist's picture — that page loads its own.
            val openPage: (String, String, String, BrowseType) -> Unit = { id, title, sub, type ->
                songActions = null
                dismissPlayer()
                val art = song.thumbnailUrl.takeUnless { type == BrowseType.ARTIST }
                viewModel.openDetail(id, title, sub, art, type)
            }
            // Asked of the cache's index off the main thread as the menu opens,
            // so "Remove from cache" is only offered for a track it holds.
            // Re-asked when the cache changes, which is what drops the row
            // once the track has gone.
            val automixOn by AppSettings.smartFadeEnabled.collectAsStateWithLifecycle()
            val cacheVersion by AudioCache.contentsChanged.collectAsStateWithLifecycle()
            val activeLyricsSource by viewModel.lyricsSource.collectAsStateWithLifecycle()
            val activeLyricsProviderStates by viewModel.lyricsProviderStates.collectAsStateWithLifecycle()
            val inCache by produceState(false, song.videoId, cacheVersion) {
                value = song.localUri == null &&
                    withContext(Dispatchers.IO) { AudioCache.holds(song.videoId) }
            }
            SongActionsMenu(
                song = song,
                fromQueue = fromQueue,
                onSelectSongs = if (fromQueue && !controlsLocked) {
                    {
                        val index = menuQueueIndex
                        songActions = null
                        queueSelectTarget = index to song
                    }
                } else null,
                likeStatus = likeStatusOf(song),
                onPlayNext = { playNext(song); songActions = null },
                onAddToQueue = { addToQueue(song); songActions = null },
                // Stays open: the row it replaces itself with is the
                // progress, and closing the sheet would hide the only
                // answer to "did that work?".
                // From the Cached songs folder, the cache's own copy is the
                // download — the same as the row's download button there.
                onDownload = if (canDownload(song)) {
                    {
                        if (!fromPlayer && detail?.browseId == CACHE_FOLDER_BROWSE_ID) {
                            downloadFromCache(listOf(song))
                        } else {
                            downloadSong(song)
                        }
                    }
                } else {
                    null
                },
                // The other direction: a device file going up to the
                // server. Closed first, unlike a download — progress and
                // the summary notice live outside the sheet.
                onUploadToWebDav =
                    if (app.shift.player.data.webdav.WebDavConfig.isConfigured(webdavUrl) &&
                        app.shift.player.data.webdav.WebDavUploads.isUploadable(song)
                    ) {
                        {
                            songActions = null
                            uploadToWebDav(listOf(song))
                        }
                    } else {
                        null
                    },
                // The sheet stays up for a rating: it shows the new state
                // in place, and people often thumb a song and then queue it.
                onToggleLike = { OfflinePlaylists.toggleLike(song) },
                // Added from the menu's own page; the notice waits for it to close.
                onPlaylistNotice = { message ->
                    songActions = null
                    showQueueNotice(message)
                },
                onRemoveFromPlaylist = detail?.browseId
                    ?.takeIf { !fromPlayer && song.localUri != null && OfflinePlaylists.isOfflinePlaylist(it) }
                    ?.let { id ->
                        {
                            songActions = null
                            OfflinePlaylists.remove(id, song)
                        }
                    } ?: detail?.browseId
                    ?.takeIf { id -> !fromPlayer && localPlaylists.any { it.browseId == id } }
                    ?.let { id ->
                        {
                            songActions = null
                            app.shift.player.data.spotify.LocalPlaylistStore.removeSong(id, song)
                            viewModel.reloadLocalDetail(id)
                        }
                    },
                onRemoveFromCache = if (inCache) {
                    {
                        songActions = null
                        removeFromCache(listOf(song))
                    }
                } else {
                    null
                },
                onRemoveFromLibrary = if (song.localUri != null && (song.videoId.startsWith("content://") || song.videoId.startsWith("file://"))) {
                    {
                        songActions = null
                        app.shift.player.data.LocalLibraryIndex.hideSongs(listOf(song))
                        showQueueNotice(context.getString(R.string.local_removed_from_library))
                    }
                } else {
                    null
                },
                onEditTags = if (song.localUri != null) {
                    {
                        songActions = null
                        app.shift.player.ui.screens.LocalMusicDialogRequests.editTagsTarget.value = song
                    }
                } else {
                    null
                },
                onChangeArtwork = if (song.localUri != null) {
                    {
                        songActions = null
                        app.shift.player.ui.screens.LocalMusicDialogRequests.openSongArtwork(song)
                    }
                } else {
                    null
                },
                onOpenFolder = if (song.isLocalDeviceFile() && song.localPath != null) {
                    {
                        songActions = null
                        dismissPlayer()
                        openLocalFolderFor(viewModel, song)
                    }
                } else {
                    null
                },
                onDeleteFromDevice = if (song.localUri != null && (song.videoId.startsWith("content://") || song.videoId.startsWith("file://"))) {
                    {
                        songActions = null
                        app.shift.player.ui.screens.LocalMusicDialogRequests.deleteDeviceTargets.value = listOf(song)
                    }
                } else {
                    null
                },
                onOpenAlbum = { id ->
                    openPage(
                        id,
                        song.albumName ?: song.title,
                        song.artist,
                        BrowseType.ALBUM,
                    )
                },
                onOpenArtist = { id ->
                    openPage(id, song.artist, context.getString(R.string.artist), BrowseType.ARTIST)
                },
                quick = if (fromPlayer && !fromQueue) {
                    PlayerQuickActions(
                        onCycleRepeat = { controller?.cycleRepeat() },
                        onToggleShuffle = { controller?.toggleShuffle() },
                        // The Mix it sheet is mounted once below and is where Mix it is edited,
                        // so the menu only has to close and ask for it.
                        onAutomixOverview = if (automixOn) {
                            {
                                songActions = null
                                MixItSheetRequest.open = true
                            }
                        } else {
                            null
                        },
                        locked = controlsLocked,
                    )
                } else {
                    null
                },
                onNowPlayingLayout = if (fromPlayer) {
                    { songActions = null; showPlayerLayouts = true }
                } else null,
                onCopyLog = if (fromPlayer && !fromQueue) {
                    {
                        songActions = null
                        scope.launch {
                            val text = TrackLog.forTrack(song, NerdStats.current.value)
                            clipboard.setText(AnnotatedString(text))
                            // The line count, not just "copied": it is the
                            // one thing the system's own paste confirmation
                            // doesn't say, and an empty log is a real
                            // outcome worth seeing rather than a silent one.
                            Toast.makeText(
                                context,
                                context.resources.getQuantityString(
                                    R.plurals.log_copied_line_count,
                                    text.lineSequence().count(),
                                    text.lineSequence().count(),
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                } else {
                    null
                },
                onLyricsOffset = if (fromPlayer && !fromQueue) {
                    {
                        songActions = null
                        showLyricsOffset = true
                    }
                } else {
                    null
                },
                lyricsProvider = if (fromPlayer && !fromQueue) {
                    LyricsProviderMenuState(
                        currentSource = activeLyricsSource,
                        states = activeLyricsProviderStates,
                        onSelect = viewModel::selectLyricsProvider,
                    )
                } else {
                    null
                },
            )
        }
        // ---- Now Playing ----
        if (playerRaised) {
            // What rememberModalBottomSheetState builds, but able to start open,
            // and with every hide routed through [playerSheetMotion] — a drag
            // released low, a back press, a tap on the scrim. Refused here and
            // carried out there, on a curve slow enough to watch the artwork
            // fly home on, rather than on the sheet's own.
            val sheetDensity = LocalDensity.current
            val confirmSheetValue: (PlayerSheetValue) -> Boolean = { value ->
                // Read when asked, not when the sheet was made: the setting
                // can change while the player is up.
                if (value == PlayerSheetValue.Hidden && !reducePlayerMotion) {
                    playerSheetMotion.close()
                    false
                } else {
                    true
                }
            }
            val nowPlayingSheetState = rememberSaveable(
                saver = PlayerSheetState.saver(sheetDensity, confirmSheetValue),
            ) {
                PlayerSheetState(
                    density = sheetDensity,
                    // Already open when the app is the one raising it: its
                    // content is held down, and slid up, by the motion.
                    initialValue = if (playerSheetMotion.holding) PlayerSheetValue.Expanded else PlayerSheetValue.Hidden,
                    confirmValueChange = confirmSheetValue,
                )
            }
            DisposableEffect(nowPlayingSheetState) {
                playerSheetMotion.sheet = nowPlayingSheetState
                playerDock.sheetOffset = playerSheetMotion::position
                onDispose {
                    playerDock.sheetOffset = null
                    playerSheetMotion.onSheetGone()
                }
            }
            if (showPlayerLayouts) {
                PlayerDialog(onDismissRequest = { showPlayerLayouts = false }) {
                    val dialogMaxWidth = if (windowWidth > windowHeight) 740.dp else 460.dp
                    val dialogMaxHeight = (windowHeight - 24.dp).coerceAtLeast(240.dp)
                    Surface(
                        modifier = Modifier
                            .windowInsetsPadding(app.shift.player.ui.components.horizontalSafeInsets)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .widthIn(max = dialogMaxWidth)
                            .heightIn(max = dialogMaxHeight),
                        shape = MaterialTheme.shapes.extraLarge,
                    ) {
                        NowPlayingLayoutPicker(
                            selected = nowPlayingLayout,
                            onApply = {
                                AppSettings.setNowPlayingLayout(it)
                                showPlayerLayouts = false
                            },
                            onDismiss = { showPlayerLayouts = false },
                            artwork = player.song?.thumbnailUrl,
                            availableHeight = dialogMaxHeight,
                        )
                    }
                }
            }
            PlayerSheet(
                onDismissRequest = { showNowPlaying = false },
                state = nowPlayingSheetState,
                // None of the sheet's: it follows the sheet's own animation, which is
                // no longer what moves the player. The player draws its own,
                // off where the player actually is — see the content below.
                scrimColor = if (reducePlayerMotion) playerSheetScrimColor else Color.Transparent,
                // The player fills the screen and paints its own background to
                // the very top, so the sheet's default 28.dp top corners would
                // only cut two notches out of the artwork behind the status bar.
                // Square, and not clipped along its top — see [PlayerSheetShape].
                shape = PlayerSheetShape,
                containerColor = Color.Transparent,
                // Back is the app's to carry out, like every other close — see
                // the handler below. Left to the sheet, a back press is the one close
                // that never asks `confirmValueChange`: the sheet hides itself
                // straight away on its own curve, then the window leaves on its
                // exit animation with the artwork still drawn in it.
                dismissOnBack = reducePlayerMotion,
            ) {
                // With the sheet's own back off, the dialog's dispatcher ends here.
                // Composed ahead of the player, so the player's own handlers —
                // the lyrics and the queue putting themselves away first — are
                // newer and are asked before this one.
                PlayerBackGesture(playerSheetMotion, enabled = !reducePlayerMotion)
                // Keeps a sheet still "settling" after a lyrics or queue
                // scroll from taking the next touch meant for that list.
                // See [PlayerSheetMotion.attachWindow].
                val sheetWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
                // The player's window holds focus while it is up, so the volume
                // keys reach it rather than the activity.
                DacVolumeKeys()
                DisposableEffect(sheetWindow, reducePlayerMotion) {
                    if (!reducePlayerMotion) playerSheetMotion.attachWindow(sheetWindow)
                    // PlayerSheet owns a separate dialog Window: the
                    // Activity's enableEdgeToEdge() does not configure it.
                    // Let the player's existing full-bleed artwork mesh paint
                    // directly behind the navigation gesture indicator.
                    // The controls keep their navigationBarsPadding() above it.
                    @Suppress("DEPRECATION")
                    val previousNavColor = sheetWindow?.navigationBarColor
                    val previousNavContrast = if (Build.VERSION.SDK_INT >= 29) {
                        sheetWindow?.isNavigationBarContrastEnforced
                    } else null
                    val controller = sheetWindow?.let {
                        WindowCompat.getInsetsController(it, it.decorView)
                    }
                    val previousLightNav = controller?.isAppearanceLightNavigationBars
                    sheetWindow?.let { window ->
                        WindowCompat.setDecorFitsSystemWindows(window, false)
                        @Suppress("DEPRECATION")
                        window.navigationBarColor = android.graphics.Color.TRANSPARENT
                        if (Build.VERSION.SDK_INT >= 29) {
                            window.isNavigationBarContrastEnforced = false
                        }
                        // The artwork behind the indicator is dark; keep the
                        // system gesture pill / three-button icons readable.
                        controller?.isAppearanceLightNavigationBars = false
                    }
                    onDispose {
                        // Never change the Activity or other sheets: restore
                        // this dialog's original system-bar appearance.
                        sheetWindow?.let { window ->
                            if (previousNavColor != null) {
                                @Suppress("DEPRECATION")
                                window.navigationBarColor = previousNavColor
                            }
                            if (Build.VERSION.SDK_INT >= 29 && previousNavContrast != null) {
                                window.isNavigationBarContrastEnforced = previousNavContrast
                            }
                            if (previousLightNav != null) {
                                controller?.isAppearanceLightNavigationBars = previousLightNav
                            }
                        }
                    }
                }
                Box(
                    Modifier
                        // Where the app is holding the player, if it is — see
                        // [PlayerSheetMotion.contentOffsetPx]. Placement only.
                        .offset { IntOffset(0, playerSheetMotion.contentOffsetPx()) }
                        // The dim behind the player, from the window's top to
                        // its bottom whatever the player's offset, and as deep
                        // as the player is open.
                        .drawBehind {
                            val open = playerDock.openFraction()
                            // Not at all under a portrait player that is fully up:
                            // its own background is opaque, and a full-screen
                            // blend behind it is paid on every frame the window
                            // draws for nothing anyone can see.
                            if (!reducePlayerMotion && open > 0f && !(open >= 1f && playerDock.attached)) {
                                val top = playerSheetMotion.position().takeUnless { it.isNaN() } ?: 0f
                                drawRect(
                                    color = Color.Black.copy(alpha = PLAYER_SCRIM_ALPHA * open),
                                    topLeft = Offset(0f, -top.toInt().toFloat()),
                                    size = Size(size.width, size.height),
                                )
                            }
                        }
                        .guardSheetFromContentTouches(nowPlayingSheetState, nowPlayingSheetState::requireOffset)
                        .onPlayerSheetLaidOut(playerDock, playerSheetMotion)
                        .growFromMiniBar(activeDock),
                ) {
                    CompositionLocalProvider(
                        LocalPlayerDock provides activeDock,
                        // The player's lists keep their rubber band. Everywhere else a
                        // list ends the way Android's do, in a slight stretch.
                        LocalOverscrollFactory provides rememberIosOverscrollFactory(),
                    ) {
                        nowPlaying(playerSong)
                    }
                    Isolated {
                        PlayerQueueSheet(player = player, controller = controller.takeUnless { player.song.fromCider }, controlsLocked = controlsLocked)
                    }
                    ExpressiveMenuPopover(
                        item = songActions?.takeIf { songMenuOrigin == null && menuFromPlayer },
                        anchor = songMenuAnchor,
                        onDismiss = { songActions = null },
                        colors = { song -> rememberCoverColors(song) },
                    ) { song ->
                        if (song.fromCider) CiderMenu(song, viewModel, chromeModals, showPlayerLayoutsState, dismissPlayer)
                        else songMenuBody(song)
                    }
                    HeldContextMenu(
                        item = songActions?.takeIf { menuFromPlayer },
                        held = songMenuOrigin,
                        inPlayerSheet = true,
                        colors = { song -> rememberCoverColors(song) },
                        preview = if (menuFromQueue) {
                            { song -> app.shift.player.ui.player.QueueSongPreview(song) }
                        } else null,
                        onDismiss = { songActions = null },
                        onPreviewClick = { song ->
                            if (song.albumName != null) {
                                songActions = null
                                dismissPlayer()
                                openLocalPage(song.albumName.orEmpty(), song.artist, BrowseType.ALBUM, song.thumbnailUrl)
                            }
                        },
                    ) { song ->
                        songMenuBody(song)
                    }
                }
            }
        }

        // ---- Share the Replay ----
        if (showReplayShare) {
            replay.summary?.takeUnless { it.isEmpty }?.let { summary ->
                ModalBottomSheet(
                    onDismissRequest = { showReplayShare = false },
                    // Straight to full height. The sheet is a picture and two
                    // buttons, and half-open it showed the picture with both
                    // buttons below the fold — a sheet whose only two controls
                    // need a drag to reach.
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    containerColor = MaterialTheme.colorScheme.background,
                ) {
                    ReplayShareSheet(
                        summary = summary,
                        holder = profileName,
                        memberSince = replay.memberSince,
                        onDismiss = { showReplayShare = false },
                    )
                }
            }
        }

        // ---- Replay year story ----
        // Mounted out here rather than inside the pane above, because a story
        // covers the window: on a tablet the page is only the left half of the
        // row, and a story laid out inside it would run alongside the player
        // instead of over it.
        app.shift.player.ui.replay.year.ReplayYearHost(
            year = replayYear,
            open = yearStoryOpen,
            onClose = { yearStoryOpen = false },
        )

        // ---- Track menu ----
        // In a recompose scope of its own: whether a menu is up is read in
        // here, and read in the app's own body it recomposed all of the app
        // on the frame the menu starts to grow — the stutter at the start of
        // its spring, blur or no blur.
        Isolated {
            // Drawn over everything, tab bar and mini player included, and kept
            // composed through its own exit — so it is not gated on songActions.
            HeldContextMenu(
                item = songActions?.takeUnless { menuFromPlayer && playerRaised },
                held = songMenuOrigin,
                colors = { song -> rememberCoverColors(song) },
                onDismiss = { songActions = null },
                preview = if (menuFromQueue) {
                    { song -> app.shift.player.ui.player.QueueSongPreview(song) }
                } else null,
                // Tapping the lifted track opens its album, as Apple Music's does.
                onPreviewClick = { song ->
                    if (song.albumName != null) {
                        songActions = null
                        dismissPlayer()
                        openLocalPage(song.albumName.orEmpty(), song.artist, BrowseType.ALBUM, song.thumbnailUrl)
                    }
                },
            ) { song ->
                songMenuBody(song)
            }
            // A tap on a ⋮ — or on the player's ⋯ while the player is part of the
            // page, as on a tablet — hangs the same menu off that button. While the
            // player is a sheet the sheet draws its own (above), in its own window,
            // to sit over the player.
            // A player menu goes with the player: left up, it would carry on here,
            // over the page.
            LaunchedEffect(playerRaised) {
                if (!playerRaised && menuFromPlayer) songActions = null
            }
            ExpressiveMenuPopover(
                item = songActions?.takeIf { songMenuOrigin == null && !(menuFromPlayer && playerRaised) },
                anchor = songMenuAnchor,
                onDismiss = { songActions = null },
                colors = { song -> rememberCoverColors(song) },
            ) { song ->
                songMenuBody(song)
            }
            // A closed menu forgets where it was held and what it hung off, so
            // whatever opens it next starts from nothing.
            LaunchedEffect(songActions == null) {
                if (songActions == null) {
                    songMenuOrigin = null
                    songMenuAnchor = null
                    menuFromQueue = false
                    menuQueueIndex = -1
                }
            }
        }

        queuePlaylistSongs?.let { targets ->
            val completion = queuePlaylistCompletion
            val finish: (Boolean) -> Unit = { completed ->
                completion?.complete(completed)
                if (queuePlaylistCompletion === completion) queuePlaylistSongs = null
            }
            key(completion) {
                // Opened from the player's queue, and drawn as the player is.
                PlayerTheme {
                    QueuePlaylistPicker(
                        songs = targets,
                        onNotice = { message -> Toast.makeText(context, message, Toast.LENGTH_LONG).show() },
                        onComplete = { finish(true) },
                        onDismiss = { finish(false) },
                    )
                }
            }
        }

        // ---- Add to playlist / new playlist ----
        // One sheet for both, because they are one decision: the list of
        // playlists with a way to make another. `creatingOfflinePlaylist` opens
        // it straight onto the form, which is what a "New playlist" tile means.
        if (offlinePlaylistTarget.isNotEmpty() || creatingOfflinePlaylist) {
            val targets = offlinePlaylistTarget
            PlayerThemeIf(playerRaised) {
                PlaylistPickerSheet(
                    playlists = devicePlaylistChoices(),
                    song = targets.singleOrNull(),
                    songs = if (targets.size > 1) targets else emptyList(),
                    startCreating = targets.isEmpty(),
                    onDismiss = {
                        offlinePlaylistTarget = emptyList()
                        creatingOfflinePlaylist = false
                    },
                    onAdd = { picked ->
                        if (targets.isNotEmpty()) {
                            val result = OfflinePlaylists.add(picked.mapTo(HashSet()) { it.playlistId }, targets)
                            showQueueNotice(
                                when {
                                    result.added > 1 -> context.resources.getQuantityString(
                                        R.plurals.added_to_playlists_notice, result.added, result.added,
                                    )
                                    result.added == 1 -> context.getString(R.string.song_added_to_playlist)
                                    result.alreadyThere > 0 -> context.getString(R.string.song_already_in_playlist)
                                    else -> context.getString(R.string.failed)
                                },
                            )
                        }
                    },
                    onCreate = { title ->
                        OfflinePlaylists.create(title, targets)
                        if (targets.isNotEmpty()) showQueueNotice(context.getString(R.string.song_added_to_playlist))
                    },
                )
            }
        }

        // ---- Album / playlist actions ----
        // Opened by holding a card on any tab, or from the release page's own
        // overflow. What a track's long-press menu is to one song, this is to
        // the whole release — the queue rows above all.
        // One body for every frame alike — see songMenuBody.
        val browseMenuBody: @Composable (BrowseTarget) -> Unit = { target ->
            // Every row here closes the menu first: the tracks may still have to
            // be fetched, and leaving the sheet up over a request nothing on it
            // reports on reads as a tap that didn't land.
            val act: ((List<Song>) -> Unit) -> () -> Unit = { action ->
                {
                    browseActions = null
                    withBrowseSongs(target, action)
                }
            }
            val pinnedPlaylists by AppSettings.pinnedPlaylists.collectAsStateWithLifecycle()
            // Only what sits on Home's Playlists shelf can lead it.
            val pinnableId = target.browseId?.takeIf { id -> playlistShelf.items.any { it.browseId == id } }
            // One of the offline player's own playlists, which are the user's
            // to rename and delete — all but Liked, which is the app's.
            val offlineEditable = OfflinePlaylists.get(target.browseId)?.takeUnless { it.isLiked }
            // One an earlier version imported is the user's to rename and delete as well.
            val importEditable = localPlaylists.firstOrNull { it.browseId == target.browseId }
            BrowseActionsMenu(
                target = target.copy(
                    playlist = offlineEditable?.let {
                        UserPlaylist(playlistId = it.id, title = it.title, subtitle = "", thumbnailUrl = null)
                    } ?: importEditable?.let {
                        UserPlaylist(playlistId = it.id, title = it.title, subtitle = "", thumbnailUrl = null)
                    },
                ),
                onRenameInSheet = {
                    browseRenameInSheet = true
                    browseMenuOrigin = null
                },
                startRenaming = browseRenameInSheet,
                onPlayNext = act(playSongsNext),
                onAddToQueue = act(addSongsToQueue),
                onPlay = act { songs ->
                    QueueShuffle.disableForNextQueue()
                    play(songs.playableOrAll(), 0)
                }.takeIf { target.fromCard },
                onShuffle = act { songs ->
                    // As on a release page: shuffle goes on before the queue
                    // is built, so it is built shuffled rather than played
                    // out of order.
                    QueueShuffle.enableForNextQueue()
                    val playable = songs.playableOrAll()
                    play(playable, playable.indices.random())
                }.takeIf { target.fromCard },
                onAddToPlaylists = if (target.type == BrowseType.ALBUM) {
                    act { songs -> offlinePlaylistTarget = songs.filter { it.localUri != null } }
                } else {
                    null
                },
                onOpen = target.browseId
                    ?.takeIf { target.fromCard }
                    ?.let { id ->
                        {
                            browseActions = null
                            viewModel.openDetail(
                                browseId = id,
                                title = target.title,
                                subtitle = target.subtitle,
                                thumbnailUrl = target.thumbnailUrl,
                                type = target.type,
                            )
                        }
                    },
                isPinned = pinnableId != null && pinnableId in pinnedPlaylists,
                onTogglePin = pinnableId?.let { id ->
                    {
                        val nowPinned = AppSettings.togglePinnedPlaylist(id)
                        if (!nowPinned && id !in pinnedPlaylists) {
                            Toast.makeText(
                                context,
                                context.getString(
                                    R.string.pinned_playlist_limit,
                                    AppSettings.MAX_PINNED_PLAYLISTS,
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        browseActions = null
                    }
                },
                onRename = offlineEditable?.let { p ->
                    { name: String ->
                        browseActions = null
                        OfflinePlaylists.rename(p.browseId, name)
                        viewModel.retitleDetail(p.browseId, name.trim())
                    }
                } ?: importEditable?.let { p ->
                    { name: String ->
                        browseActions = null
                        app.shift.player.data.spotify.LocalPlaylistStore.renamePlaylist(p.browseId, name.trim())
                        viewModel.retitleDetail(p.browseId, name.trim())
                    }
                },
                onReorder = localReorderTarget(target, importEditable)?.let { (localPlaylist, songs) ->
                    {
                        browseActions = null
                        if (detail?.browseId != localPlaylist.playlistId) {
                            viewModel.openDetail(
                                browseId = localPlaylist.playlistId,
                                title = localPlaylist.title,
                                subtitle = "",
                                thumbnailUrl = target.thumbnailUrl,
                                type = BrowseType.PLAYLIST,
                            )
                        }
                        detailSearching = false
                        reorderTarget = localPlaylist
                        reorderEntries = songs
                        reorderSaving = false
                    }
                },
                onExportPlaylist = OfflinePlaylists.get(target.browseId)?.takeIf { it.songs.isNotEmpty() }?.let { offline ->
                    {
                        browseActions = null
                        exportLocalPlaylist(offline.browseId, offline.title, offline.songs)
                    }
                },
                onChangeAlbumArt = target.browseId?.takeIf { LocalGroups.isAlbum(it) }?.let { albumBrowseId ->
                    {
                        val songs = target.songs.ifEmpty {
                            val folderSongs = app.shift.player.data.LocalLibraryIndex.songs.value
                            LocalGroups.songsOf(albumBrowseId, folderSongs)
                        }
                        browseActions = null
                        app.shift.player.ui.screens.LocalMusicDialogRequests.openAlbumArtwork(
                            title = target.title,
                            songs = songs,
                            currentCoverUrl = target.thumbnailUrl,
                        )
                    }
                },
                onChangeCover = OfflinePlaylists.get(target.browseId)?.takeIf { !it.isLiked }?.let { offline ->
                    {
                        browseActions = null
                        app.shift.player.ui.screens.LocalMusicDialogRequests.playlistCoverTarget.value = offline.browseId
                    }
                },
                onResetCover = OfflinePlaylists.get(target.browseId)?.takeIf { !it.isLiked && it.customCoverUrl() != null }?.let { offline ->
                    {
                        browseActions = null
                        scope.launch {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                OfflinePlaylists.setCustomCover(context, offline.browseId, null)
                            }
                            viewModel.updateOfflinePlaylistCoverInOpenPages(offline.browseId, null)
                            showQueueNotice(context.getString(R.string.artwork_reset_done))
                        }
                    }
                },
                onExcludeFolder = LocalGroups.directoryPathOf(target.browseId)?.let { dirPath ->
                    {
                        browseActions = null
                        AppSettings.addLocalMusicExcludedFolder(
                            app.shift.player.data.settings.LocalScanFolder(
                                id = dirPath,
                                isTreeUri = false,
                                label = target.title,
                                includeSubfolders = true,
                            ),
                        )
                        if (detail?.browseId == target.browseId) viewModel.closeDetail()
                        showQueueNotice(context.getString(R.string.local_folder_excluded, target.title))
                    }
                },
                onDelete = offlineEditable?.let { p ->
                    {
                        browseActions = null
                        // Its page has nothing left to show; take it away too.
                        if (detail?.browseId == p.browseId) viewModel.closeDetail()
                        OfflinePlaylists.delete(p.browseId)
                    }
                } ?: importEditable?.let { p ->
                    {
                        browseActions = null
                        if (detail?.browseId == p.browseId) viewModel.closeDetail()
                        app.shift.player.data.spotify.LocalPlaylistStore.deletePlaylist(p.browseId)
                    }
                },
                onDeleteDownload = target.downloadId?.let { id ->
                    {
                        browseActions = null
                        scope.launch { Downloads.deleteCollection(context, id) }
                    }
                },
            )
        }
        // In a recompose scope of its own, as the track menu's is.
        Isolated {
            // Rename is a text field and a keyboard, which have no place on a menu
            // floating over the page: the menu hands it on, and the form comes up
            // here on a sheet of its own.
            browseActions?.takeIf { browseRenameInSheet }?.let { target ->
                ModalBottomSheet(
                    onDismissRequest = { browseActions = null },
                    containerColor = MaterialTheme.colorScheme.background,
                ) {
                    browseMenuBody(target)
                }
            }
            HeldContextMenu(
                item = browseActions,
                held = browseMenuOrigin,
                colors = { target -> rememberCoverColors(target.thumbnailUrl) },
                onDismiss = { browseActions = null },
                // Tapping the lifted card opens it, as a tap on it in the list
                // would have. Not for a Local Music grouping, which has no page.
                onPreviewClick = { target ->
                    target.browseId?.let { id ->
                        browseActions = null
                        viewModel.openDetail(
                            browseId = id,
                            title = target.title,
                            subtitle = target.subtitle,
                            thumbnailUrl = target.thumbnailUrl,
                            type = target.type,
                        )
                    }
                },
            ) { target ->
                browseMenuBody(target)
            }
            // A tap on a ⋯ — the release page's own — hangs the menu off it.
            ExpressiveMenuPopover(
                item = browseActions?.takeIf { browseMenuOrigin == null && !browseRenameInSheet },
                anchor = browseMenuAnchor,
                onDismiss = { browseActions = null },
                colors = { target -> rememberCoverColors(target.thumbnailUrl) },
            ) { target ->
                browseMenuBody(target)
            }
            LaunchedEffect(browseActions == null) {
                if (browseActions == null) {
                    browseMenuOrigin = null
                    browseMenuAnchor = null
                    browseRenameInSheet = false
                }
            }
        }

        // ---- Welcome (once) ----
        // There from the first frame, so no way in; on the way out it drops
        // like a dismissed sheet onto the app it was standing in front of.
        AnimatedVisibility(
            visibleState = onboardingShown,
            enter = EnterTransition.None,
            exit = slideOutVertically(
                tween<IntOffset>(durationMillis = 560, easing = OnboardingDismissEasing),
            ) { it },
        ) {
            OnboardingScreen(
                libraryReady = localMusicScanMode != app.shift.player.data.settings.LocalMusicScanMode.NOT_CONFIGURED,
                initialName = remember { ListenTogether.nickname() },
                onNameChosen = ListenTogether::setNickname,
                onScanAllFolders = {
                    scanAllFolders()
                    // Otherwise the storage question ends it — see [mediaPermissionLauncher].
                    if (LocalMediaRepository.hasStoragePermission(context)) AppSettings.setOnboardingComplete()
                },
                onPickFolders = {
                    AppSettings.setOnboardingComplete()
                    showLocalFolderPicker = true
                },
                onAddServer = {
                    AppSettings.setOnboardingComplete()
                    navigator.pushAll(AppRoute.Settings, AppRoute.Sources)
                },
                onFinish = AppSettings::setOnboardingComplete,
            )
        }

        // ---- Mix it (from the player menu) ----
        MixItSheetHost()

        // ---- Profile sheet (from the top bar's picture) ----
        ProfileSheetHost(
            modals = chromeModals,
            viewModel = viewModel,
            onOpenReplay = {
                navigator.push(AppRoute.Replay)
            },
        )

        // ---- Update available (once per launch; held until the welcome is done) ----
        if (showUpdateDialog && onboardingComplete) {
            updateNotice?.let { update ->
                UpdateAvailableDialog(
                    version = update.version,
                    notes = update.notes,
                    // A download in progress keeps running behind the closed
                    // sheet — only the sheet itself goes away. The top bar's
                    // update icon reopens it onto whatever state it reached.
                    onDismiss = { showUpdateDialog = false },
                    onDownload = {
                        if (update.apkUrl != null) {
                            scope.launch { AppUpdateChecker.downloadApk(context) }
                        } else {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl)))
                            showUpdateDialog = false
                        }
                    },
                    onCancelDownload = {
                        AppUpdateChecker.cancelDownload()
                    },
                    onInstall = {
                        val ready = AppUpdateChecker.download.value as? AppUpdateChecker.DownloadState.Ready
                        ready?.let { AppUpdateChecker.installApk(context, it.file) }
                    },
                    onOpenReleasePage = {
                        AppUpdateChecker.resetDownload()
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl)))
                        showUpdateDialog = false
                    },
                )
            }
        }

        if (showLyricsSources) {
            BackHandler { showLyricsSources = false }
            LyricsSourcesDialog(
                onDismiss = { showLyricsSources = false },
            )
        }

        TopBarMenus(
            modals = chromeModals,
            page = detail,
            songSort = songSort,
            folder = activeLocalPage?.browseId,
            viewModel = viewModel,
            onImportPlaylist = importLocalPlaylist,
            onSortApplied = {
                val activeList = (if (detail == null) pageLists.rootList(selectedTab) else null) ?: detailListState
                activeList.requestScrollToItem(0)
            },
        )

        app.shift.player.ui.screens.LocalMusicEffectsAndDialogs(
            viewModel = viewModel,
            topDetailBrowseId = activeLocalPage?.browseId,
            showFolderPicker = showLocalFolderPicker,
            showClearConfirm = showClearLocalConfirm,
            onDismissFolderPicker = { showLocalFolderPicker = false },
            onDismissClearConfirm = { showClearLocalConfirm = false },
            onRequestStorageForScan = { mode, folders, excluded ->
                pendingLocalScan = Triple(mode, folders, excluded)
                mediaPermissionLauncher.launch(mediaPermission)
            },
            onSongsDeleted = { deleted ->
                val c = controller ?: return@LocalMusicEffectsAndDialogs
                val ids = deleted.flatMap { listOfNotNull(it.videoId, it.localUri) }.toSet()
                for (i in (c.mediaItemCount - 1) downTo 0) {
                    if (c.getMediaItemAt(i).mediaId in ids) c.removeMediaItem(i)
                }
            },
            onNotice = showQueueNotice,
        )

        if (showAppLanguage) {
            BackHandler { showAppLanguage = false }
            AppLanguageDialog(
                onDismiss = { showAppLanguage = false },
            )
        }

        if (showTranslationLanguage) {
            BackHandler { showTranslationLanguage = false }
            TranslationLanguageDialog(
                onDismiss = { showTranslationLanguage = false },
            )
        }

        if (showListenBrainzLogin) {
            var tokenInput by remember { mutableStateOf(AppSettings.listenBrainzToken.value) }
            ListenBrainzTokenAlert(
                tokenInput = tokenInput,
                onTokenInputChange = { tokenInput = it },
                onSave = {
                    AppSettings.setListenBrainzToken(tokenInput.trim())
                    showListenBrainzLogin = false
                },
                onDismiss = { showListenBrainzLogin = false },
            )
        }

        PageAlerts(chromeModals)

        if (showWebDavEditor) {
            BackHandler { showWebDavEditor = false }
            ServerEditorHost(
                title = stringResource(R.string.webdav),
                description = stringResource(R.string.webdav_description),
                fields = listOf(
                    FieldConfig(
                        initial = AppSettings.webdavUrl.value,
                        placeholder = stringResource(R.string.webdav_server_url_hint),
                        keyboardType = KeyboardType.Uri,
                    ),
                    FieldConfig(
                        initial = AppSettings.webdavUsername.value,
                        placeholder = stringResource(R.string.username),
                    ),
                    FieldConfig(
                        initial = AppSettings.webdavPassword.value,
                        placeholder = stringResource(R.string.password),
                        keyboardType = KeyboardType.Password,
                        isPassword = true,
                    ),
                ),
                canSubmit = { it[0].isNotBlank() },
                testFailedRes = R.string.webdav_test_failed,
                onTest = { (url, username, password) ->
                    app.shift.player.data.webdav.WebDavRepository.testConnection(
                        url.trim(),
                        username.trim(),
                        password,
                    )
                },
                onSave = { (url, username, password) ->
                    AppSettings.setWebDavUrl(url.trim())
                    AppSettings.setWebDavUsername(username.trim())
                    AppSettings.setWebDavPassword(password)
                    showWebDavEditor = false
                },
                onDismiss = { showWebDavEditor = false },
            )
        }

        if (showSmbEditor) {
            BackHandler { showSmbEditor = false }
            ServerEditorHost(
                title = stringResource(R.string.smb),
                description = stringResource(R.string.smb_description),
                fields = listOf(
                    FieldConfig(
                        initial = AppSettings.smbHost.value,
                        placeholder = stringResource(R.string.smb_server_hint),
                        keyboardType = KeyboardType.Uri,
                    ),
                    FieldConfig(
                        initial = AppSettings.smbShare.value,
                        placeholder = stringResource(R.string.smb_share_hint),
                    ),
                    FieldConfig(
                        initial = AppSettings.smbBasePath.value,
                        placeholder = stringResource(R.string.smb_folder_hint),
                    ),
                    FieldConfig(
                        initial = AppSettings.smbUsername.value,
                        placeholder = stringResource(R.string.username),
                    ),
                    FieldConfig(
                        initial = AppSettings.smbPassword.value,
                        placeholder = stringResource(R.string.password),
                        keyboardType = KeyboardType.Password,
                        isPassword = true,
                    ),
                ),
                canSubmit = { it[0].isNotBlank() && it[1].isNotBlank() },
                testFailedRes = R.string.smb_test_failed,
                onTest = { (host, share, folder, username, password) ->
                    app.shift.player.data.smb.SmbRepository.testConnection(
                        host.trim(),
                        share.trim(),
                        folder.trim(),
                        username.trim(),
                        password,
                    )
                },
                onSave = { (host, share, folder, username, password) ->
                    AppSettings.setSmbHost(host.trim())
                    AppSettings.setSmbShare(share.trim())
                    AppSettings.setSmbBasePath(folder.trim())
                    AppSettings.setSmbUsername(username.trim())
                    AppSettings.setSmbPassword(password)
                    showSmbEditor = false
                },
                onDismiss = { showSmbEditor = false },
            )
        }

        // A clash mid-upload, answered here so the scrim covers the tab bar
        // and mini player like every other alert. Backing out is a skip —
        // leaving the batch suspended on a dismissed dialog would hang the
        // upload with no way to reach the question again.
        val uploadConflict by app.shift.player.data.webdav.WebDavUploads.conflict.collectAsStateWithLifecycle()
        uploadConflict?.let { req ->
            var applyToAll by remember(req) { mutableStateOf(false) }
            val answer: (app.shift.player.data.webdav.WebDavUploads.Choice) -> Unit = { choice ->
                req.answer.complete(
                    app.shift.player.data.webdav.WebDavUploads.Resolution(choice, applyToAll),
                )
            }
            BackHandler { answer(app.shift.player.data.webdav.WebDavUploads.Choice.SKIP) }
            WebDavConflictAlert(
                fileName = req.fileName,
                showApplyToAll = req.remaining > 0,
                applyToAll = applyToAll,
                onApplyToAllChange = { applyToAll = it },
                onOverwrite = { answer(app.shift.player.data.webdav.WebDavUploads.Choice.OVERWRITE) },
                onKeepBoth = { answer(app.shift.player.data.webdav.WebDavUploads.Choice.KEEP_BOTH) },
                onSkip = { answer(app.shift.player.data.webdav.WebDavUploads.Choice.SKIP) },
                onDismiss = { answer(app.shift.player.data.webdav.WebDavUploads.Choice.SKIP) },
            )
        }

        // ---- Discord sign-in (full screen WebView) ----
        if (showDiscordLogin) {
            BackHandler { showDiscordLogin = false }
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { showDiscordLogin = false }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.close),
                                tint = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                        Text(
                            "Sign in to Discord",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    DiscordLoginScreen(
                        onTokenCaptured = { token ->
                            AppSettings.setDiscordToken(token)
                            showDiscordLogin = false
                        },
                    )
                }
            }
        }

        discordDialog?.let { which ->
            DiscordDialogHost(
                which = which,
                onDismiss = { discordDialog = null },
            )
        }

        // At the root with the source editor, and for the same two reasons: it
        // is a haze card that has to sample the backdrop it is *not* inside,
        // and a full-window scrim that has to be full-window.
        if (editingPartyServer) {
            PartyServerEditor(
                onDismiss = { editingPartyServer = false },
            )
        }

        if (editingSignatureApi) {
            SignatureApiEditor(
                onDismiss = { editingSignatureApi = false },
            )
        }

        editingSource?.let { config ->
            SourceEditorAlert(
                config = config,
                onDismiss = { editingSource = null },
                onSaved = { editingSource = null },
                onDelete = {
                    SourceRegistry.remove(config.id)
                    editingSource = null
                },
                scope = scope,
            )
        }

        DriveBackupAlertsHost(
            alerts = driveAlerts,
            // Back to the backup page, where the bar shows the restore running.
            onRestoreStarted = { if (navigator.visibleRoute() == AppRoute.DriveDevices) navigator.pop() },
        )

        if (pendingFixedVolumeApproval != null) {
            ConfirmationAlert(
                title = stringResource(R.string.usb_allow_fixed_volume_confirm_title),
                description = buildString {
                    pendingFixedVolumeApproval?.label?.let { append("$it: ") }
                    append(stringResource(R.string.usb_allow_fixed_volume_confirm_message))
                    append(" This approval is saved only for the connected DAC.")
                },
                confirmLabel = stringResource(R.string.enable),
                onConfirm = { BitPerfectOutput.approveFixedVolume(context) },
                onDismiss = { BitPerfectOutput.dismissFixedVolumeApproval() },
            )
        }

        // Over the page and its frosted bars, under nothing but the alerts.
        DacVolumeHud()


    }
    }
}

/**
 * Mounts the profile sheet while it is wanted, and brings it back when the
 * listener comes back from a page it grew into. Kept out of [ShiftApp], which
 * is at its register budget.
 */
@Composable
private fun ProfileSheetHost(
    modals: AppChromeModals,
    viewModel: MainViewModel,
    onOpenReplay: () -> Unit,
) {
    val navigator = viewModel.navigator
    val pending = modals.profileReturn
    if (pending != null) {
        LaunchedEffect(pending) {
            val (opened, below) = pending
            snapshotFlow { navigator.entries.any { it.id == opened } }.first { !it }
            modals.profileReturn = null
            // Only straight back to where the sheet was, not when the stack was
            // cleared for another tab or page.
            if (navigator.entries.lastOrNull()?.id == below) modals.profileOpen = true
        }
    }
    if (!modals.profileOpen) return
    val actions = remember(modals, viewModel, onOpenReplay) {
        // What was on top before the page is pushed, then the page's own entry.
        // The first entry pushed, so back through all of them (Credits, then
        // Settings) is what brings the sheet back.
        val pushed: (() -> Unit) -> Unit = { push ->
            val before = navigator.entries.size
            val below = navigator.entries.lastOrNull()?.id
            push()
            navigator.entries.getOrNull(before)?.id?.let { modals.profileReturn = it to below }
        }
        ProfileActions(
            openSettings = { pushed { navigator.push(AppRoute.Settings) } },
            openHistory = {
                pushed { navigator.push(AppRoute.History) }
                viewModel.loadHistory()
            },
            openReplay = { pushed(onOpenReplay) },
            openCredits = {
                pushed { navigator.pushAll(AppRoute.Settings, AppRoute.SettingsSection(SettingsCategory.CREDITS)) }
            },
            openUpdate = {
                modals.profileOpen = false
                modals.showUpdateDialog = true
            },
        )
    }
    ProfileSheet(onDismiss = { modals.profileOpen = false }, actions = actions)
}

/**
 * What is open over the pages, and where it was opened from. Here and not in
 * [ShiftApp], where every value takes a register for the whole of it: what that
 * function holds and what it hands the pages in one go have to fit in 240.
 */
private class AppChromeModals {
    var editingPartyServer by mutableStateOf(false)
    var editingSignatureApi by mutableStateOf(false)
    var librarySortMenuOpen by mutableStateOf(false)
    var songSortMenuOpen by mutableStateOf(false)
    var folderMenuOpen by mutableStateOf(false)
    var showLocalFolderPicker by mutableStateOf(false)
    var showClearLocalConfirm by mutableStateOf(false)
    var creatingOfflinePlaylist by mutableStateOf(false)

    /** The profile sheet, opened from the top bar's picture. */
    var profileOpen by mutableStateOf(false)

    /**
     * The update dialog: once per launch on its own, or from the top bar's icon
     * or the profile sheet's updater row. Here rather than a local of
     * [ShiftApp], which is at its register budget.
     */
    var showUpdateDialog by mutableStateOf(false)

    /**
     * The page the profile sheet grew into, and the one under it: back from that
     * page, to that one, brings the sheet back up. Null when it was opened any other way.
     */
    var profileReturn by mutableStateOf<Pair<Long, Long?>?>(null)

    /** How each device folder is sorted and laid out: the page and the top bar's menu both read it. */
    val folderViews = FolderViews()

    /** The search on Settings' main page while that page is up: the page draws its field, the top bar its button. */
    var settingsSearch by mutableStateOf<SettingsSearchBox?>(null)

    /** The setting being picked in a pop-up. */
    var settingsChoice by mutableStateOf<SettingsChoiceKind?>(null)
    var showLyricsSources by mutableStateOf(false)
    var showAppLanguage by mutableStateOf(false)
    var showTranslationLanguage by mutableStateOf(false)
    var showListenBrainzLogin by mutableStateOf(false)
    var showCiderLink by mutableStateOf(false)
    var showCiderPairing by mutableStateOf(false)
    var showWebDavEditor by mutableStateOf(false)
    var showSmbEditor by mutableStateOf(false)
    var showDiscordLogin by mutableStateOf(false)
    var discordDialog by mutableStateOf<DiscordDialog?>(null)
    var songActions by mutableStateOf<Song?>(null)

    /**
     * Whether the track menu that is up was opened from the player.
     *
     * Its copy of the menu carries rows nothing else offers — a sleep timer,
     * the track log, share — and until now "opened from the player" and "the
     * player is on screen" were the same sentence, because the player was a
     * sheet and nothing else could be up behind it. On a tablet the player is
     * never *the* thing on screen: it is always beside whatever is, so the
     * question has to be answered by whoever opened the menu.
     */
    var menuFromPlayer by mutableStateOf(false)

    /** Whether the track menu was opened from a row in the player's queue. */
    var menuFromQueue by mutableStateOf(false)

    /** Timeline index of the queue row that opened the menu, for "Select songs". */
    var menuQueueIndex by mutableIntStateOf(-1)

    /** Pending queue multi-select entry requested from the queue song menu. */
    var queueSelectTarget by mutableStateOf<Pair<Int, Song>?>(null)

    /**
     * The row or card that was held to open the track menu, or null when it
     * was opened any other way. Non-null lifts that item into
     * [HeldContextMenu]; null hangs the menu off [songMenuAnchor] instead —
     * which is what the ⋮ on the very same row opens.
     */
    var songMenuOrigin by mutableStateOf<HeldItem?>(null)

    /** The ⋮ or ⋯ the track menu was opened from, for [ExpressiveMenuPopover] to hang off. */
    var songMenuAnchor by mutableStateOf<Rect?>(null)
    var queuePlaylistSongs by mutableStateOf<List<Song>?>(null)
    var queuePlaylistCompletion by mutableStateOf<CompletableDeferred<Boolean>?>(null)

    /**
     * The playlist picker: the tracks it is adding. Apart from [songActions] so the
     * menu can close behind it: the picker is the next step, not a second sheet.
     */
    var offlinePlaylistTarget by mutableStateOf<List<Song>>(emptyList())

    /**
     * The album or playlist the collection menu is open on, or null when it is
     * shut. One slot for every surface that can open it, as only one can be held
     * at a time.
     */
    var browseActions by mutableStateOf<BrowseTarget?>(null)

    /** The card held to open [browseActions] — see [songMenuOrigin]. */
    var browseMenuOrigin by mutableStateOf<HeldItem?>(null)

    /** The ⋯ [browseActions] was opened from — see [songMenuAnchor]. */
    var browseMenuAnchor by mutableStateOf<Rect?>(null)

    /** Rename asked for from the menu, which hands it on to a sheet holding only the form. */
    var browseRenameInSheet by mutableStateOf(false)

    /** The playlist being rearranged, or null when the reorder page is shut. */
    var reorderTarget by mutableStateOf<UserPlaylist?>(null)

    /** Its songs when that page opened. */
    var reorderEntries by mutableStateOf<List<Song>>(emptyList())
    var reorderSaving by mutableStateOf(false)

    var showLyricsOffset by mutableStateOf(false)
    var editingSource by mutableStateOf<SourceConfig?>(null)
    val driveAlerts = DriveBackupAlerts()
}

/** Where each page that is not a release page has been scrolled to. */
@androidx.compose.runtime.Stable
private class PageLists(
    val home: LazyListState,
    val library: LazyListState,
    val history: LazyListState,
    val search: LazyListState,
    val showAll: androidx.compose.foundation.lazy.grid.LazyGridState,
    val playlists: LazyListState,
    val folders: LazyListState,
) {
    /** A library tab's own root list — each keeps its own place — or null for Home and Search. */
    fun rootList(tab: Int): LazyListState? = when (tab) {
        TAB_LOCAL -> library
        TAB_PLAYLISTS -> playlists
        TAB_FOLDERS -> folders
        else -> null
    }

    /** The list a tab scrolls: its root's, Home's, or Search's. */
    fun forTab(tab: Int): LazyListState = if (tab == TAB_HOME) home else rootList(tab) ?: search
}

@Composable
private fun rememberPageLists(): PageLists {
    val home = rememberLazyListState()
    val library = rememberLazyListState()
    val history = rememberLazyListState()
    val search = rememberLazyListState()
    val showAll = rememberLazyGridState()
    val playlists = rememberLazyListState()
    val folders = rememberLazyListState()
    return remember(home, library, history, search, showAll, playlists, folders) {
        PageLists(home, library, history, search, showAll, playlists, folders)
    }
}

/**
 * The menus behind the top bar's sort button. Kept composed while closed, as a
 * menu goes back into its button on its way out, and apart from [ShiftApp],
 * which has no register to spare for them.
 */
@Composable
private fun TopBarMenus(
    modals: AppChromeModals,
    page: app.shift.player.data.model.DetailPage?,
    songSort: SongSort,
    folder: String?,
    viewModel: MainViewModel,
    onImportPlaylist: () -> Unit,
    onSortApplied: () -> Unit,
) {
    LibrarySortMenu(
        open = modals.librarySortMenuOpen,
        onDismiss = { modals.librarySortMenuOpen = false },
    )
    SongSortMenu(
        page = page?.takeIf { modals.songSortMenuOpen },
        selected = songSort,
        onSelect = { id, option, dismiss ->
            AppSettings.setDetailSongSort(id, option)
            if (dismiss) modals.songSortMenuOpen = false
        },
        onDismiss = { modals.songSortMenuOpen = false },
    )
    FolderMenu(
        folder = folder?.takeIf { modals.folderMenuOpen && it.isDeviceFolder() },
        views = modals.folderViews,
        viewModel = viewModel,
        onOpenFolderPicker = { modals.showLocalFolderPicker = true },
        onOpenClearConfirm = { modals.showClearLocalConfirm = true },
        onCreatePlaylist = { modals.creatingOfflinePlaylist = true },
        onImportPlaylist = onImportPlaylist,
        onSortApplied = onSortApplied,
        onDismiss = { modals.folderMenuOpen = false },
    )
}

/** The top bar's pill on Settings: its search, and the listener's picture as on Home. */
@Composable
private fun SettingsBarActions(modals: AppChromeModals) {
    val search = modals.settingsSearch
    val open = search?.open == true
    IconButton(onClick = { search?.toggle() }) {
        Icon(
            imageVector = if (open) Icons.Rounded.Close else ShiftIcons.Search,
            contentDescription = stringResource(if (open) R.string.close_search else R.string.settings_search_hint),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
    TopBarProfileButton(onClick = { modals.profileOpen = true })
}

/** The player's ⋯ menu while it is Cider's. */
@Composable
private fun CiderMenu(
    song: Song,
    viewModel: MainViewModel,
    modals: AppChromeModals,
    showPlayerLayouts: androidx.compose.runtime.MutableState<Boolean>,
    dismissPlayer: () -> Unit,
) {
    val source by viewModel.lyricsSource.collectAsStateWithLifecycle()
    val states by viewModel.lyricsProviderStates.collectAsStateWithLifecycle()
    val navigator = viewModel.navigator
    CiderSongMenu(
        song = song,
        lyricsProvider = LyricsProviderMenuState(source, states, viewModel::selectLyricsProvider),
        onLyricsOffset = {
            modals.songActions = null
            modals.showLyricsOffset = true
        },
        onNowPlayingLayout = {
            modals.songActions = null
            showPlayerLayouts.value = true
        },
        onOpenCider = {
            modals.songActions = null
            dismissPlayer()
            if (navigator.visibleRoute() != AppRoute.Cider) navigator.push(AppRoute.Cider)
        },
        onDismiss = { modals.songActions = null },
    )
}

/** Apart from [ShiftApp], which has no register to spare for them. */
@Composable
private fun PageAlerts(modals: AppChromeModals) {
    modals.settingsChoice?.let { SettingsChoiceAlert(it, onDismiss = { modals.settingsChoice = null }) }
    if (modals.showCiderLink) CiderLinkAlert(onDismiss = { modals.showCiderLink = false })
    if (modals.showCiderPairing) CiderPairingAlert(onDismiss = { modals.showCiderPairing = false })
}

private fun isSettingsOrIntegrationRoute(route: AppRoute?): Boolean = when (route) {
    AppRoute.Discord,
    AppRoute.Cider,
    is AppRoute.CiderPlaylistPage,
    AppRoute.AccountScrobbling,
    AppRoute.Sources,
    AppRoute.Downloads,
    AppRoute.WearOs,
    AppRoute.DriveBackup,
    AppRoute.DriveDevices,
    AppRoute.ListenTogether,
    AppRoute.Equalizer,
    AppRoute.EqualizerPresets,
    AppRoute.Settings,
    is AppRoute.SettingsChoice,
    is AppRoute.SettingsSection,
    -> true
    else -> false
}

@Composable
private fun SettingsAndIntegrationRoute(
    pageRoute: AppRoute,
    viewModel: MainViewModel,
    chromeModals: AppChromeModals,
    player: app.shift.player.playback.PlayerReads,
    windowWidth: Dp,
    windowHeight: Dp,
    activeJamInviteCode: String?,
    activeJamInviteServer: String?,
    onClearJamInvite: () -> Unit,
    onOpenReplay: () -> Unit,
    contentPadding: PaddingValues,
) {
    val navigator = viewModel.navigator
    val openChoice: (SettingsChoiceKind) -> Unit = {
        if (it.inPopUp) chromeModals.settingsChoice = it else navigator.push(AppRoute.SettingsChoice(it))
    }
    with(chromeModals) {
        when (pageRoute) {
            AppRoute.Discord -> DiscordScreen(
                song = player.song?.takeUnless { it.fromCider },
                positionMs = player.position.positionMs,
                durationMs = player.durationMs,
                onOpenLogin = { showDiscordLogin = true },
                onOpenDialog = { discordDialog = it },
                contentPadding = contentPadding,
            )
            AppRoute.AccountScrobbling -> AccountAndScrobblingScreen(
                onOpenListenBrainzLogin = { showListenBrainzLogin = true },
                onOpenDiscord = { navigator.push(AppRoute.Discord) },
                onOpenCider = { navigator.push(AppRoute.Cider) },
                contentPadding = contentPadding,
            )
            AppRoute.Cider -> CiderScreen(
                onEditLink = { showCiderLink = true },
                onPair = { showCiderPairing = true },
                contentPadding = contentPadding,
            )
            is AppRoute.CiderPlaylistPage -> CiderPlaylistScreen(
                playlist = pageRoute.playlist,
                currentSong = player.song,
                isPlaying = player.isPlaying,
                contentPadding = contentPadding,
            )
            AppRoute.Sources -> SourcesScreen(
                contentPadding = contentPadding,
                onEditSource = { editingSource = it },
                onEditWebDav = { showWebDavEditor = true },
                onEditSmb = { showSmbEditor = true },
            )
            AppRoute.Downloads -> DownloadManagerPage(
                onCleared = { navigator.pop() },
                contentPadding = contentPadding,
            )
            AppRoute.WearOs -> WearOsScreen(contentPadding = contentPadding)
            AppRoute.DriveBackup -> DriveBackupScreen(
                contentPadding = contentPadding,
                onOpenDevices = { navigator.push(AppRoute.DriveDevices) },
                onConfirmDisconnect = { driveAlerts.disconnect = true },
                onConfirmRemove = { driveAlerts.remove = it },
                onRename = { driveAlerts.renaming = it },
            )
            AppRoute.DriveDevices -> DriveDevicesScreen(
                contentPadding = contentPadding,
                onConfirmRestore = { driveAlerts.restore = it },
                onDone = { navigator.pop() },
            )
            AppRoute.ListenTogether -> ListenTogetherScreen(
                inviteCode = activeJamInviteCode,
                inviteServer = activeJamInviteServer,
                onInviteHandled = onClearJamInvite,
                contentPadding = contentPadding,
                onEditServer = { editingPartyServer = true },
            )
            AppRoute.Equalizer -> EqualizerScreen(
                contentPadding = contentPadding,
                onOpenPresets = { navigator.push(AppRoute.EqualizerPresets) },
            )
            AppRoute.EqualizerPresets -> EqualizerPresetPage(
                onChosen = { navigator.pop() },
                contentPadding = contentPadding,
            )
            is AppRoute.SettingsChoice -> SettingsChoicePage(
                choice = pageRoute.choice,
                windowWidth = windowWidth,
                windowHeight = windowHeight,
                onChosen = { navigator.pop() },
                contentPadding = contentPadding,
                currentArtwork = app.shift.player.ui.components.rememberRemoteArtworkUrl(player.song),
                onOpenChoice = openChoice,
            )
            AppRoute.Settings, is AppRoute.SettingsSection -> SettingsScreen(
                section = (pageRoute as? AppRoute.SettingsSection)?.category,
                onOpenSection = { navigator.push(AppRoute.SettingsSection(it)) },
                onOpenChoice = openChoice,
                windowWidth = windowWidth,
                onAccountScrobbling = { navigator.push(AppRoute.AccountScrobbling) },
                onEqualizer = { navigator.push(AppRoute.Equalizer) },
                onOpenReplay = onOpenReplay,
                onDriveBackup = { navigator.push(AppRoute.DriveBackup) },
                onLyricsSources = { showLyricsSources = true },
                onTranslationLanguage = { showTranslationLanguage = true },
                onSources = { navigator.push(AppRoute.Sources) },
                onListenTogether = { navigator.push(AppRoute.ListenTogether) },
                onWearOs = { navigator.push(AppRoute.WearOs) },
                onAppLanguage = { showAppLanguage = true },
                onEditSignatureApi = { editingSignatureApi = true },
                contentPadding = contentPadding,
                onSearchBox = { settingsSearch = it },
            )
            else -> Unit
        }
    }
}


/** UIKit's sheet curve: leaves at once, settles long — a sheet let go of, not pushed. */
private val OnboardingDismissEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

private fun tween(durationMillis: Int) =
    androidx.compose.animation.core.tween<Float>(durationMillis)

/**
 * Whether this page id is one of the device folders — `local:downloads`,
 * `local:all` and the rest, the pages with Songs / Artists / Albums tabs.
 *
 * Asked rather than `startsWith("local:")` because that prefix covers unlike
 * pages: a folder, one downloaded playlist, and an album or artist grouped out
 * of a folder — the last two plain track listings that want the same chrome
 * every other release page gets. See [Downloads.PLAYLIST_PREFIX] and
 * [LocalGroups.PREFIX] for why they share a namespace at all.
 */
private fun String?.isDeviceFolder(): Boolean =
    this != null && startsWith("local:") &&
        !startsWith(Downloads.PLAYLIST_PREFIX) && !startsWith(LocalGroups.PREFIX) &&
        !startsWith(OfflinePlaylists.PREFIX) && !TopPicks.isPick(this)

/** `M:SS`/`H:MM:SS`, the same shape [String?.durationMillis] parses back. */
private fun formatDurationText(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(Locale.ROOT, minutes, seconds)
}

/**
 * How far short of the end a seek is allowed to land.
 *
 * Seeking to the final millisecond is indistinguishable from the track running
 * out, so it starts the next song — which is not what anyone dragging to the end
 * of the bar, or tapping the last line of a lyric, is asking for. A second back
 * from the end plays the outro instead.
 */
private const val SEEK_END_GUARD_MS = 1_000L

/**
 * How far a detail page scrolls before its title moves up into the bar.
 *
 * Roughly the height of the sleeve and the credit stacked above the Play pair,
 * so the two titles hand over as the header one leaves rather than sitting on
 * screen together. The bar cross-fades over 220ms, which absorbs the difference
 * between that estimate and a particular page's real header.
 */
private val DETAIL_TITLE_DROP = 320.dp

/**
 * How fast, a second, a mini-player pull has to be moving when the finger
 * lifts to decide open or closed on its own, wherever it got to — see
 * [MiniPlayerPull]. A flick is a whole gesture; only a slow pull is judged by
 * the distance it covered.
 */
private val PLAYER_PULL_FLING_VELOCITY = 400.dp

/** M3's own scrim strength, which the player's dim stands in for. */
private const val PLAYER_SCRIM_ALPHA = 0.32f

/**
 * [content] in a recompose scope of its own, so state read inside it
 * recomposes it alone rather than everything it is written in.
 */
@Composable
private fun Isolated(content: @Composable () -> Unit) = content()

/** A dialog opened from Now Playing, in the player's own look. */
@Composable
private fun PlayerDialog(onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        PlayerTheme(content)
    }
}

/**
 * What a list leaves free at its end for the floating bars: their own height,
 * which large text adds to, the phone's navigation bar under them, and some air.
 */
@Composable
private fun floatingBarsRoom(hasSong: Boolean): Dp {
    val extraText = (LocalDensity.current.fontScale - 1f).coerceAtLeast(0f)
    val bars = if (hasSong) 160.dp + 58.dp * extraText else 76.dp + 14.dp * extraText
    val below = app.shift.player.ui.components.floatingBarInsets.asPaddingValues().calculateBottomPadding()
    return maxOf(bars + below + 20.dp, if (hasSong) 210.dp else 140.dp)
}

/** Keeps what is opened over the player in the player's look, for as long as it is open. */
@Composable
private fun PlayerThemeIf(overPlayer: Boolean, content: @Composable () -> Unit) {
    val fromPlayer = remember { overPlayer }
    if (fromPlayer) PlayerTheme(content) else content()
}

/**
 * Tells the [dock] how tall the player is and where it would stand fully open,
 * which is where it is now less the offset that put it there. Measured once for
 * each height, and whenever it is standing still: asked on every frame of the
 * travel, rounding would move it by a pixel.
 */
private fun Modifier.onPlayerSheetLaidOut(dock: PlayerDock, motion: PlayerSheetMotion): Modifier =
    onGloballyPositioned { coordinates ->
        val at = motion.position()
        val height = coordinates.size.height.toFloat()
        if (at.isNaN() || (motion.laidOut && dock.sheetHeight == height && at != 0f)) return@onGloballyPositioned
        dock.sheetHeight = height
        dock.sheetOrigin = coordinates.positionOnScreen() - Offset(0f, at.toInt().toFloat())
        motion.laidOut = true
    }

/** Off, the whole queue, this song: Now Playing's button and the song menu's. */
private fun Player.cycleRepeat() {
    val next = when (repeatMode) {
        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
        else -> Player.REPEAT_MODE_OFF
    }
    // Persist the new repeat mode so it survives app restarts.
    AppSettings.setRepeatMode(next)
    repeatMode = next
}

/**
 * The player sheet's shape: square, as [RectangleShape] was, but reaching a
 * whole sheet's height above the sheet's top edge.
 *
 * The sheet's Surface clips its content to this shape, and on the way down to
 * the mini player the artwork travels ahead of the sheet carrying it — up
 * above the sheet's top edge, where a plain rectangle cut it off mid-air,
 * leaving only its lower part to arrive in the bar. Nothing else is drawn
 * outside the sheet (its background is transparent and it casts no shadow),
 * so at rest this is the rectangle it replaces.
 */
private object PlayerSheetShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect(0f, -size.height, size.width, size.height))
}

// Numbered from one: an earlier version's Home was zero, and a tab saved by it
// must not come back as a different one.
internal const val TAB_HOME = 1
internal const val TAB_LOCAL = 2
internal const val TAB_SEARCH = 3
internal const val TAB_PLAYLISTS = 4
internal const val TAB_FOLDERS = 5

/** Where the app opens, and where Back ends up before it leaves. */
internal const val TAB_START = TAB_HOME

/** Every tab the bar can show, in its order; which of them it does is [tabOrder]. */
internal val ALL_TABS = listOf(TAB_HOME, TAB_LOCAL, TAB_PLAYLISTS, TAB_FOLDERS, TAB_SEARCH)

/** The tabs in the bar, with Playlists and Folders as the listener keeps them. */
internal fun tabOrder(playlists: Boolean, folders: Boolean): List<Int> =
    ALL_TABS.filter { tab ->
        when (tab) {
            TAB_PLAYLISTS -> playlists
            TAB_FOLDERS -> folders
            else -> true
        }
    }

/** A tab showing the device library: Library itself, or one of its categories as a tab. */
internal fun isLibraryTab(tab: Int): Boolean = tab == TAB_LOCAL || tab == TAB_PLAYLISTS || tab == TAB_FOLDERS

/** The library category a tab shows, or null for one that is not a category. */
internal fun tabCategory(tab: Int): LocalFolderTab? = when (tab) {
    TAB_PLAYLISTS -> LocalFolderTab.PLAYLISTS
    TAB_FOLDERS -> LocalFolderTab.FOLDERS
    else -> null
}

/** The browse id of a library tab's root page, or null for Home and Search. */
internal fun tabRootId(tab: Int): String? =
    if (tab == TAB_LOCAL) "local:all" else tabCategory(tab)?.categoryBrowseId()

/** A library tab's root page, from Library's own [root]; null for Home and Search. */
private fun MainViewModel.tabRootPage(tab: Int, root: app.shift.player.data.model.DetailPage) =
    if (tab == TAB_LOCAL) root else tabCategory(tab)?.let { categoryRoot(it, root) }

/** [saved], or the start tab when it names one that is gone. */
internal fun tabOrStart(saved: Int): Int = if (saved in ALL_TABS) saved else TAB_START

private val TabSaver = Saver<Int, Int>(save = { it }, restore = ::tabOrStart)

/** The bar's tabs: their ids, in order, and how each is drawn. */
@Immutable
private class BarTabs(val order: List<Int>, val tabs: List<BottomTab>) {
    /** [tab]'s place in the bar; Home's while it is not there (a moment, as it is switched off). */
    fun indexOf(tab: Int): Int = order.indexOf(tab).coerceAtLeast(0)

    fun labelOf(tab: Int): String = tabs[indexOf(tab)].label
}

/**
 * Held, not rebuilt: `listOf` hands back a new instance on every pass, and a List is not a
 * type the compiler can call stable, so the bar would compare it by identity, never match,
 * and recompose on every frame of a scroll. Keyed on the labels so a locale change rebuilds it.
 *
 * The bar's tabs as the listener keeps them, collected here rather than in [ShiftApp],
 * which has no register to spare. A tab switched off while it is the one open would
 * leave nothing lit in the bar, so [onHidden] moves away from it.
 */
@Composable
private fun rememberBarTabs(
    selectedTab: Int,
    onHidden: () -> Unit,
): BarTabs {
    val homeLabel = stringResource(R.string.home)
    val localMusicLabel = stringResource(R.string.local_music)
    val searchLabel = stringResource(R.string.search)
    val playlistsOn by AppSettings.barPlaylistsTab.collectAsStateWithLifecycle()
    val foldersOn by AppSettings.barFoldersTab.collectAsStateWithLifecycle()
    val playlistsLabel = stringResource(R.string.playlists)
    val foldersLabel = stringResource(R.string.folders)
    val bar = remember(playlistsOn, foldersOn, homeLabel, localMusicLabel, searchLabel, playlistsLabel, foldersLabel) {
        val order = tabOrder(playlistsOn, foldersOn)
        BarTabs(
            order,
            order.map { tab ->
                when (tab) {
                    TAB_HOME -> BottomTab(homeLabel, ShiftIcons.Home)
                    TAB_LOCAL -> BottomTab(localMusicLabel, ShiftIcons.TabLibrary)
                    TAB_PLAYLISTS -> BottomTab(playlistsLabel, ShiftIcons.TabPlaylists)
                    TAB_FOLDERS -> BottomTab(foldersLabel, LocalFolderTab.FOLDERS.hubIcon())
                    else -> BottomTab(searchLabel, ShiftIcons.TabSearch, standsOut = true)
                }
            },
        )
    }
    val hidden by rememberUpdatedState(onHidden)
    LaunchedEffect(bar.order, selectedTab) { if (selectedTab !in bar.order) hidden() }
    return bar
}

@Composable
private fun localFolderTabsFor(
    isDeviceHub: Boolean,
    localCategory: LocalFolderTab?,
): List<LocalFolderTab> {
    if (localCategory != null) return listOf(localCategory)
    if (!isDeviceHub) return LocalFolderTab.BASIC
    val layout by AppSettings.localMusicLayout.collectAsStateWithLifecycle()
    if (layout == app.shift.player.data.settings.LocalMusicLayout.HUB) return emptyList()
    val hidden by AppSettings.localHubHiddenCategories.collectAsStateWithLifecycle()
    return remember(hidden) {
        LocalFolderTab.DEVICE.filter { it.name !in hidden }.ifEmpty { listOf(LocalFolderTab.SONGS) }
    }
}

/**
 * Smoothly scroll a LazyList back to the top with eased deceleration.
 *
 * For near lists (≤ FAR_LIST_THRESHOLD items above), animates the full estimated distance then
 * finishes at exactly index 0. For far lists, does a bounded jump near the top first, then
 * animates the remaining short distance — avoiding long-distance scroll inconsistencies.
 */
private suspend fun LazyListState.scrollToTopEased() {
    val firstIndex = this.firstVisibleItemIndex
    val scrollOffset = this.firstVisibleItemScrollOffset
    if (firstIndex == 0 && scrollOffset == 0) return // already at top

    val visibleItems = this.layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) return // empty list guard

    val avgHeight: Float = visibleItems.sumOf { it.size }.toFloat() / visibleItems.size
    val estimatedDistance: Float = avgHeight * firstIndex + scrollOffset

    if (firstIndex > FAR_LIST_THRESHOLD) {
        // Far list: jump to a bounded index near the top, then animate the remainder.
        val targetIndex = firstIndex - FAR_LIST_THRESHOLD.coerceAtMost(firstIndex)
        this.scrollToItem(targetIndex)
        kotlinx.coroutines.delay(16L) // layout settle after scrollToItem
        val remainingOffset: Float = this.firstVisibleItemScrollOffset.toFloat() +
            visibleItems.getOrNull(0)?.size?.toFloat().orZero()
        if (remainingOffset > 0) {
            this.animateScrollBy(
                value = -remainingOffset,
                animationSpec = tween(SCROLL_TO_TOP_DURATION_MS, easing = FastOutSlowInEasing),
            )
        }
    } else {
        // Near distance: animate the full estimated distance.
        if (estimatedDistance > 0) {
            this.animateScrollBy(
                value = -estimatedDistance,
                animationSpec = tween(SCROLL_TO_TOP_DURATION_MS, easing = FastOutSlowInEasing),
            )
        }
    }
    // Finish at exactly index 0 with a short settling scroll.
    if (this.firstVisibleItemIndex != 0 || this.firstVisibleItemScrollOffset != 0) {
        this.animateScrollToItem(0)
    }
}

/** Safely converts a nullable Float to non-null, defaulting to 0f for null. */
private fun Float?.orZero(): Float = this ?: 0f


/** Landscape windows (DAP, car head units, phones) put the menu and Now Playing side by side. */
private fun landscapeChrome(width: Dp, height: Dp): Boolean = width >= 560.dp && width > height

/** Bar row width, leaving free edge strips for the A–Z rail when side by side. */
private fun chromeMaxWidth(sideBySide: Boolean, width: Dp): Dp =
    if (sideBySide) 880.dp.coerceAtMost(width - 96.dp) else FLOATING_BAR_MAX_WIDTH

/** Caps the bottom fade scrim and tap guard to the bar row in landscape so the A–Z rail stays un-faded and tappable. */
private fun bottomScrimMaxWidth(width: Dp, height: Dp): Dp =
    if (landscapeChrome(width, height)) 880.dp.coerceAtMost(width - 96.dp) else Dp.Unspecified

/** -1 signals landscape side-by-side mode so the A–Z rail aligns level with the bottom edge of the Now Playing pill. */
private fun railBarsPx(width: Dp, height: Dp, measured: Int): Int =
    if (landscapeChrome(width, height)) -1 else measured

@Composable
private fun DetailReorderContent(
    reordering: UserPlaylist,
    reorderEntries: List<Song>,
    reorderSaving: Boolean,
    palette: app.shift.player.ui.theme.ArtworkPalette,
    bottomPadding: Dp,
    onSetSaving: (Boolean) -> Unit,
    onClearIfSame: () -> Unit,
    onClose: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    ReorderPlaylistPage(
        playlist = reordering,
        entries = reorderEntries,
        saving = reorderSaving,
        palette = palette,
        contentPadding = PaddingValues(bottom = bottomPadding),
        onClose = onClose,
        onSave = { original, reordered ->
            onSetSaving(true)
            scope.launch {
                val saved = withContext(Dispatchers.Default) {
                    if (OfflinePlaylists.isOfflinePlaylist(reordering.playlistId)) {
                        OfflinePlaylists.reorder(reordering.playlistId, reordered, originalSnapshot = original)
                    } else {
                        app.shift.player.data.spotify.LocalPlaylistStore.reorder(
                            id = reordering.playlistId,
                            reordered = reordered,
                            originalSnapshot = original,
                        )
                    }
                }
                onSetSaving(false)
                onNotice(
                    context.getString(
                        if (saved) R.string.playlist_reordered else R.string.reorder_failed,
                    ),
                )
                if (saved) onClearIfSame()
            }
        },
    )
}

private fun localReorderTarget(
    target: BrowseTarget,
    importEditable: app.shift.player.data.spotify.LocalPlaylist?,
): Pair<UserPlaylist, List<Song>>? {
    val offline = OfflinePlaylists.get(target.browseId)?.takeIf { it.songs.size > 1 }
    if (offline != null) {
        return UserPlaylist(
            playlistId = offline.browseId,
            title = offline.title,
            subtitle = "",
            thumbnailUrl = target.thumbnailUrl,
        ) to offline.songs
    }
    val imported = importEditable?.takeIf { it.songs.size > 1 } ?: return null
    return UserPlaylist(
        playlistId = imported.browseId,
        title = imported.title,
        subtitle = "",
        thumbnailUrl = target.thumbnailUrl,
    ) to imported.songs
}

@Composable
private fun LocalDetailSyncEffects(
    topDetail: app.shift.player.data.model.DetailPage?,
    savedDownloads: Map<String, String>,
    savedCollections: Map<String, *>,
    offlinePlaylists: List<app.shift.player.data.OfflinePlaylist>,
    localPlaylists: List<app.shift.player.data.spotify.LocalPlaylist>,
    webdavUrl: String,
    viewModel: MainViewModel,
) {
    val smbHost by AppSettings.smbHost.collectAsStateWithLifecycle()
    val openImportedPlaylist = topDetail?.browseId?.let { id ->
        localPlaylists.firstOrNull { it.browseId == id }
    }
    LaunchedEffect(savedDownloads, savedCollections, topDetail?.browseId) {
        val openPage = topDetail ?: return@LaunchedEffect
        val open = openPage.browseId
        val folder = LocalGroups.folderOf(open) ?: open
        if (openPage.songs !is UiState.Loading &&
            (folder == "local:downloads" || folder == CACHE_FOLDER_BROWSE_ID || Downloads.recordIdOf(open) != null ||
                app.shift.player.data.spotify.LocalPlaylistStore.getPlaylist(open) != null)
        ) {
            viewModel.reloadLocalDetail(open)
        }
    }
    // An offline playlist's page is the store's, and follows it: a track
    // removed from its menu, or a like from the player, leaves no stale row.
    LaunchedEffect(topDetail?.browseId, offlinePlaylists) {
        val openPage = topDetail ?: return@LaunchedEffect
        if (openPage.songs !is UiState.Loading && OfflinePlaylists.isOfflinePlaylist(openPage.browseId)) {
            viewModel.reloadLocalDetail(openPage.browseId)
        }
    }
    LaunchedEffect(openImportedPlaylist) {
        val openPage = topDetail ?: return@LaunchedEffect
        if (openPage.songs !is UiState.Loading && openImportedPlaylist != null) {
            viewModel.reloadLocalDetail(openPage.browseId)
        }
    }
    LaunchedEffect(webdavUrl) {
        if (topDetail?.browseId == app.shift.player.data.webdav.WebDavConfig.BROWSE_ID) {
            viewModel.reloadLocalDetail(app.shift.player.data.webdav.WebDavConfig.BROWSE_ID)
        }
    }
    LaunchedEffect(smbHost) {
        if (topDetail?.browseId == app.shift.player.data.smb.SmbConfig.BROWSE_ID) {
            viewModel.reloadLocalDetail(app.shift.player.data.smb.SmbConfig.BROWSE_ID)
        }
    }
}

private fun Song.isLocalDeviceFile(): Boolean =
    localUri != null && (videoId.startsWith("content://") || videoId.startsWith("file://"))

/**
 * [song] with its album linked to the page Local Music has for it, or not linked
 * at all: an id from anywhere else opens nothing.
 */
@Composable
private fun rememberLinkedSong(song: Song?): Song? {
    val library by app.shift.player.data.LocalLibraryIndex.songs.collectAsStateWithLifecycle()
    return remember(song, library) {
        song?.copy(
            albumId = if (song.isLocalDeviceFile()) {
                song.albumName?.takeIf { it.isNotBlank() }?.let { LocalGroups.albumPageId(LocalPages.LIBRARY, it) }
            } else {
                LocalPages.album(song.albumName, library)
            },
        )
    }
}

private fun openLocalFolderFor(viewModel: MainViewModel, song: Song) {
    val dir = LocalGroups.directoryOf(song) ?: return
    val title = dir.substringAfterLast('/').ifEmpty { dir }
    // Open by directory browseId so MainViewModel computes recursive songs off the UI thread.
    viewModel.openDetail(
        browseId = LocalGroups.directoryPageId("local:all", dir),
        title = title,
        subtitle = "",
        thumbnailUrl = null,
        type = BrowseType.PLAYLIST,
    )
}

@Composable
private fun rememberDownloadStarter(
    context: android.content.Context,
): (List<Song>) -> Unit {
    var downloadPending by remember { mutableStateOf<List<Song>>(emptyList()) }
    val notifyPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* Refusing costs the progress notification, not the download. */ }
    val storagePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val songs = downloadPending
        downloadPending = emptyList()
        when {
            songs.isEmpty() -> Unit
            granted -> Downloads.enqueueBatch(context, songs, null)
            else -> Toast
                .makeText(context, context.getString(R.string.storage_required_save), Toast.LENGTH_SHORT)
                .show()
        }
    }
    return remember(context) {
        { requested ->
            val songs = app.shift.player.download.DownloadPathTemplate.prepareForDownload(
                requested,
                Downloads.savedCopies.value,
                null,
            )
            val blocked = songs.isNotEmpty() && !AppSettings.downloadsAllowedNow &&
                songs.none { Downloads.servableFromCache(it.videoId) }
            if (songs.isNotEmpty() && !blocked) {
                val needsStorage = AppSettings.downloadSaveMode.value == DownloadSaveMode.MUSIC &&
                    DownloadStore.needsLegacyPermission() &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    ) != PackageManager.PERMISSION_GRANTED

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }

                if (needsStorage) {
                    downloadPending = songs
                    storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    Downloads.enqueueBatch(context, songs, null)
                }
            }
            when {
                blocked -> Toast.makeText(
                    context,
                    context.getString(R.string.wifi_only_download_refusal),
                    Toast.LENGTH_LONG,
                ).show()
                requested.size > 1 -> {
                    val message = if (songs.isEmpty()) {
                        context.getString(R.string.already_downloaded)
                    } else {
                        context.resources.getQuantityString(
                            R.plurals.downloading_song_count,
                            songs.size,
                            songs.size,
                        )
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

@Composable
private fun PageDestinationSlot(
    pages: app.shift.player.ui.navigation.PageBack,
    shown: androidx.compose.animation.core.Transition<EnterExitState>,
    artworkMotion: Boolean,
    destination: AppDestination,
    pageRoute: AppRoute?,
    key: String,
    pageKeysSeen: MutableSet<String>,
    pageStates: androidx.compose.runtime.saveable.SaveableStateHolder,
    pageContent: @Composable () -> Unit,
) {
    val barsMotion = artworkMotion && shown.targetState == EnterExitState.Visible
    val stage = pages.stageOf(destination, shown)
    // Album, Artist, Playlist, and Local Detail pages paint their own colored
    // backdrops/hero art edge-to-edge and keep their foreground content safely
    // inside `horizontalSafeInsets`. All other pages share `windowBackground`
    // edge-to-edge and stay padded strictly clear of landscape cutouts/nav bars.
    val managesOwnHorizontalInsets = destination is AppDestination.Release ||
        (destination as? AppDestination.Tab)?.index?.let(::isLibraryTab) == true
    // A page arrives with the navigation bar up, for as long as the bar stays
    // anywhere, and its scrolling is what brings the bar back: see
    // [FloatingBarAutoHide]. Up again too whenever this page becomes the one on
    // show: uncovered by the page or the player over it, or the app coming back.
    LaunchedEffect(key, barsMotion) { if (barsMotion) FloatingBarAutoHide.show() }
    CompositionLocalProvider(
        LocalPlayingBarsMotion provides barsMotion,
        LocalCoverTaps provides pages.taps,
        LocalPageStage provides stage,
    ) {
        if (destination is AppDestination.Tab) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pageMotion(stage)
                    .drivesFloatingBar()
                    .background(MaterialTheme.colorScheme.background)
                    .then(
                        if (managesOwnHorizontalInsets) Modifier
                        else Modifier.windowInsetsPadding(app.shift.player.ui.components.horizontalSafeInsets),
                    ),
            ) {
                pageContent()
            }
        } else if (pageRoute is AppRoute.LibraryShowAll) {
            pageKeysSeen += key
            Box(
                Modifier
                    .fillMaxSize()
                    .pageMotion(stage)
                    .drivesFloatingBar()
                    .background(MaterialTheme.colorScheme.background)
                    .windowInsetsPadding(app.shift.player.ui.components.horizontalSafeInsets),
            ) {
                pageStates.SaveableStateProvider(key, pageContent)
            }
        } else {
            pageKeysSeen += key
            Box(
                Modifier
                    .fillMaxSize()
                    .pageMotion(stage)
                    .drivesFloatingBar()
                    .background(MaterialTheme.colorScheme.background)
                    .then(
                        if (managesOwnHorizontalInsets) Modifier
                        else Modifier.windowInsetsPadding(app.shift.player.ui.components.horizontalSafeInsets),
                    ),
            ) {
                pageStates.SaveableStateProvider(key, pageContent)
            }
        }
    }
}

/** The springs a page arrives on: the expressive scheme's, with its slight overshoot. */
private val PageMotion = MotionScheme.expressive()

/** How far across its own width a page travels, and how far the one under it gives way. */
private const val PAGE_TRAVEL = 10
private const val PAGE_GIVE = 30

/**
 * Pages change places with a short slide and a fade. Only the page on top is
 * faded, over the other one standing whole beneath it: half the cost of a
 * crossfade, and no dim moment half way. Tabs go the way they lie in the bar; a
 * page that is opened comes in over the one it was opened from, and going back
 * takes it off again the way it came.
 *
 * "Reduce animation" makes it a cut.
 */
private fun AnimatedContentTransitionScope<AppDestination>.pageTransitionSpec(
    reduceAnimation: Boolean,
    layerOf: (AppDestination) -> Float,
): ContentTransform {
    val initial = initialState
    val target = targetState
    val layer = layerOf(target)
    if (reduceAnimation) {
        return ContentTransform(EnterTransition.None, ExitTransition.None, targetContentZIndex = layer)
    }
    val slide = PageMotion.defaultSpatialSpec<IntOffset>()
    val fade = PageMotion.defaultEffectsSpec<Float>()
    // Down to a page that lies lower, the first tab from another one included: the one on top goes.
    if (layer < layerOf(initial)) {
        return ContentTransform(
            targetContentEnter = slideInHorizontally(slide) { -it / PAGE_GIVE },
            initialContentExit = slideOutHorizontally(slide) { it / PAGE_TRAVEL } + fadeOut(fade),
            targetContentZIndex = layer,
        )
    }
    val backwards = initial is AppDestination.Tab && target is AppDestination.Tab &&
        ALL_TABS.indexOf(target.index) < ALL_TABS.indexOf(initial.index)
    val from = if (backwards) -1 else 1
    return ContentTransform(
        targetContentEnter = slideInHorizontally(slide) { from * it / PAGE_TRAVEL } + fadeIn(fade),
        initialContentExit = slideOutHorizontally(slide) { -from * it / PAGE_GIVE } +
            ExitTransition.KeepUntilTransitionsFinished,
        // As deep as it lies: a page under two others stays under both while they leave.
        targetContentZIndex = layer,
    )
}

@Composable
private fun PlayerWindowEffects(
    showNowPlaying: Boolean,
    hasCurrentSong: Boolean,
    nowPlayingLayout: NowPlayingLayout,
    hostActivity: android.app.Activity?,
    showPlayerLayouts: androidx.compose.runtime.MutableState<Boolean>,
    playerOrientationOverride: androidx.compose.runtime.MutableIntState,
) {
    LaunchedEffect(showNowPlaying, nowPlayingLayout, playerOrientationOverride.intValue) {
        if (!showNowPlaying) {
            showPlayerLayouts.value = false
            playerOrientationOverride.intValue = 0
        }
        val active = showNowPlaying && nowPlayingLayout != NowPlayingLayout.DEFAULT
        hostActivity?.requestedOrientation = when {
            !active || playerOrientationOverride.intValue == 0 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            playerOrientationOverride.intValue > 0 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }
    val keepScreenOn by AppSettings.keepScreenOn.collectAsStateWithLifecycle()
    val keepAwake = when (keepScreenOn) {
        app.shift.player.data.settings.KeepScreenOnMode.OFF -> false
        app.shift.player.data.settings.KeepScreenOnMode.NOW_PLAYING -> showNowPlaying && hasCurrentSong
        app.shift.player.data.settings.KeepScreenOnMode.ALWAYS -> true
    }
    DisposableEffect(hostActivity, keepAwake) {
        val window = hostActivity?.window
        if (keepAwake) {
            window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    NotificationPermissionEffect()
}

@Composable
private fun NotificationPermissionEffect() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val onboardingComplete by AppSettings.onboardingComplete.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(onboardingComplete) {
        if (!onboardingComplete) return@LaunchedEffect
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        ) return@LaunchedEffect
        val prefs = context.getSharedPreferences("shift_permission_prompts", Context.MODE_PRIVATE)
        if (prefs.getBoolean("post_notifications_asked", false)) return@LaunchedEffect
        prefs.edit().putBoolean("post_notifications_asked", true).apply()
        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
