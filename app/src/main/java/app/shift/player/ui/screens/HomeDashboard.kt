package app.shift.player.ui.screens

import app.shift.player.ui.expressive.ExpressiveSwitch
import androidx.compose.foundation.selection.toggleable
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.LocalLibraryIndex
import app.shift.player.data.OfflinePlaylist
import app.shift.player.data.OfflinePlaylists
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.BitPerfectMode
import app.shift.player.data.settings.LocalMusicScanMode
import app.shift.player.data.spotify.LocalPlaylistStore
import app.shift.player.playback.AudioOutputStatus
import app.shift.player.playback.audio.bitperfect.BitPerfectOutput
import app.shift.player.playback.audio.bitperfect.DacVolume
import app.shift.player.playback.audio.bitperfect.MixerTransport
import app.shift.player.playback.audio.bitperfect.usb.ConnectedDac
import app.shift.player.playback.audio.bitperfect.usb.UsbDirectDevices
import app.shift.player.ui.MainViewModel
import app.shift.player.ui.components.LIST_CARD_OUTER
import app.shift.player.ui.components.PAGE_GUTTER
import app.shift.player.ui.expressive.GroupInner
import app.shift.player.ui.expressive.GroupOuter
import app.shift.player.ui.expressive.pressShape
import app.shift.player.ui.icons.SfIcons
import app.shift.player.ui.icons.ShiftIcons
import app.shift.player.ui.navigation.AppRoute
import java.time.LocalTime

/** The greeting for an [hour] of the day, 0 to 23. */
@StringRes
internal fun greetingFor(hour: Int): Int = when (hour) {
    in 5..11 -> R.string.greeting_morning
    in 12..17 -> R.string.greeting_afternoon
    else -> R.string.greeting_evening
}

/** Home's heading. The clock is looked at again whenever the app comes back on screen. */
@Composable
internal fun homeGreeting(): String {
    var hour by remember { mutableIntStateOf(LocalTime.now().hour) }
    LifecycleResumeEffect(Unit) {
        hour = LocalTime.now().hour
        onPauseOrDispose { }
    }
    return stringResource(greetingFor(hour))
}

internal data class HomeCounts(val tracks: Int, val liked: Int, val playlists: Int)

/** Liked is a playlist in the store, and has a count of its own here. */
internal fun homeCounts(tracks: Int, playlists: List<OfflinePlaylist>, imported: Int) = HomeCounts(
    tracks = tracks,
    liked = playlists.filter { it.isLiked }.sumOf { it.songs.size },
    playlists = playlists.count { !it.isLiked } + imported,
)

private val SHORTCUTS = listOf(
    LocalFolderTab.ALBUMS,
    LocalFolderTab.ARTISTS,
    LocalFolderTab.FOLDERS,
    LocalFolderTab.GENRES,
    LocalFolderTab.RECENTLY_ADDED,
    LocalFolderTab.RECENTLY_PLAYED,
    LocalFolderTab.SONGS,
)

/** The library's categories Home leads to, without the ones the listener hid there. */
internal fun homeShortcuts(hidden: Set<String>): List<LocalFolderTab> = SHORTCUTS.filter { it.name !in hidden }

/**
 * Whether a USB DAC is plugged in, as of now: it is told when one comes or goes.
 * Android's own list leaves out a DAC Shift drives itself, so the USB devices
 * are asked as well. Headphones in a socket are no USB DAC and don't count.
 */
@Composable
internal fun rememberUsbDacAttached(): Boolean {
    val context = LocalContext.current.applicationContext
    var attached by remember { mutableStateOf(usbDacAttached(context)) }
    DisposableEffect(context) {
        val look = {
            attached = usbDacAttached(context)
            ConnectedDac.refresh(context)
        }
        val devices = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = look()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = look()
        }
        val plugs = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = look()
        }
        val audio = context.getSystemService(AudioManager::class.java)
        audio?.registerAudioDeviceCallback(devices, Handler(Looper.getMainLooper()))
        val filter = IntentFilter(UsbManager.ACTION_USB_DEVICE_ATTACHED).apply {
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        // EXPORTED only names what the system's own broadcasts need; both are protected ones.
        ContextCompat.registerReceiver(context, plugs, filter, ContextCompat.RECEIVER_EXPORTED)
        look()
        onDispose {
            audio?.unregisterAudioDeviceCallback(devices)
            runCatching { context.unregisterReceiver(plugs) }
        }
    }
    return attached
}

private fun usbDacAttached(context: Context): Boolean =
    UsbDirectDevices.manager(context)?.let(UsbDirectDevices::audioDevice) != null ||
        context.getSystemService(AudioManager::class.java)?.let(MixerTransport::usbDevice) != null

private val PILL_GAP = 8.dp
private val CARD_PADDING = 16.dp

/**
 * The head of Home, under its greeting: what is in the library, the ways into
 * it and the DAC.
 *
 * Everything it shows it collects itself, so none of it recomposes the app
 * around it.
 */
@Composable
internal fun HomeDashboard(
    viewModel: MainViewModel,
    onOpenLibrary: () -> Unit,
) {
    val bitPerfectMode by AppSettings.bitPerfectMode.collectAsStateWithLifecycle()
    val dacAttached = rememberUsbDacAttached()
    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        LibraryCounts()
        ShortcutRow(onOpen = viewModel::openLocalCategory, onOpenLibrary = onOpenLibrary)
        AnimatedVisibility(visible = dacAttached) {
            DacCard(
                mode = bitPerfectMode,
                onOpenSettings = {
                    viewModel.navigator.pushAll(
                        AppRoute.Settings,
                        AppRoute.SettingsSection(SettingsCategory.USB_DAC),
                    )
                },
                modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 16.dp).fillMaxWidth(),
            )
        }
    }
}

/** "16 tracks · 3 liked songs · 2 playlists". */
@Composable
private fun LibraryCounts() {
    val songs by LocalLibraryIndex.songs.collectAsStateWithLifecycle()
    val playlists by OfflinePlaylists.playlists.collectAsStateWithLifecycle()
    val imported by LocalPlaylistStore.playlists.collectAsStateWithLifecycle()
    val counts = remember(songs, playlists, imported) { homeCounts(songs.size, playlists, imported.size) }
    val parts = listOfNotNull(
        // None is also what it says until the saved index has been read, so it isn't said.
        if (counts.tracks > 0) pluralStringResource(R.plurals.track_count_plural, counts.tracks, counts.tracks) else null,
        pluralStringResource(R.plurals.liked_count, counts.liked, counts.liked),
        pluralStringResource(R.plurals.playlist_count_plural, counts.playlists, counts.playlists),
    )
    Text(
        text = parts.joinToString(" · "),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = PAGE_GUTTER),
    )
}

/**
 * The ways into the library. Before it was ever scanned there is one, to
 * Library itself, where that is set up.
 */
@Composable
private fun ShortcutRow(onOpen: (LocalFolderTab, String) -> Unit, onOpenLibrary: () -> Unit) {
    val hidden by AppSettings.localHubSwitchedOff.collectAsStateWithLifecycle()
    val scanMode by AppSettings.localMusicScanMode.collectAsStateWithLifecycle()
    val shortcuts = remember(hidden) { homeShortcuts(hidden) }
    val scanned = scanMode != LocalMusicScanMode.NOT_CONFIGURED
    if (scanned && shortcuts.isEmpty()) return
    LazyRow(
        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(PILL_GAP),
        modifier = Modifier.padding(top = 16.dp),
    ) {
        if (scanned) {
            items(shortcuts, key = { it.name }) { tab ->
                val label = tab.label()
                ShortcutPill(tab.hubIcon(), label) { onOpen(tab, label) }
            }
        } else {
            item(key = "library") {
                ShortcutPill(ShiftIcons.TabLibrary, stringResource(R.string.local_music), onOpenLibrary)
            }
        }
    }
}

internal fun LocalFolderTab.hubIcon(): ImageVector =
    ALL_LOCAL_HUB_CATEGORIES.firstOrNull { it.tab == this }?.icon ?: Icons.Rounded.MusicNote

@Composable
private fun ShortcutPill(icon: ImageVector, label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .heightIn(min = 52.dp)
            .clip(pressShape(interaction, resting = GroupOuter, pressed = GroupInner * 2))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(start = 16.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** What the DAC is doing and whether Shift plays straight to it, folded away until it is asked for. */
@Composable
private fun DacCard(mode: BitPerfectMode, onOpenSettings: () -> Unit, modifier: Modifier) {
    val status by BitPerfectOutput.status.collectAsStateWithLifecycle()
    val output by AudioOutputStatus.current.collectAsStateWithLifecycle()
    val softwareVolume by DacVolume.softwareLevel.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "dacArrow",
    )
    val dac by ConnectedDac.info.collectAsStateWithLifecycle()
    val dacName = dac?.name ?: status.deviceName.takeIf { status.active } ?: output.deviceName.takeIf { output.isUsb }
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(LIST_CARD_OUTER))
            .background(scheme.surfaceContainerHigh)
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics {
                    if (expanded) {
                        collapse { expanded = false; true }
                    } else {
                        expand { expanded = true; true }
                    }
                }
                .padding(horizontal = CARD_PADDING, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(SfIcons.Usb, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(14.dp))
            Text(
                text = dacName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.home_usb_dac),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp).graphicsLayer { rotationZ = turn },
            )
        }
        if (expanded) {
            Text(
                text = bitPerfectSummary(mode, status, softwareVolume != null, output.deviceName),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = CARD_PADDING),
            )
            DirectUsbSwitch(on = mode == BitPerfectMode.USB_DIRECT)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable(role = Role.Button, onClick = onOpenSettings)
                    .padding(horizontal = CARD_PADDING),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.settings),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = scheme.primary,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = ShiftIcons.ChevronRight,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun DirectUsbSwitch(on: Boolean) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(
                value = on,
                role = Role.Switch,
                onValueChange = { BitPerfectOutput.setDirectUsb(context, it) },
            )
            .padding(horizontal = CARD_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.usb_dac_driver_direct),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        ExpressiveSwitch(checked = on, onCheckedChange = null)
    }
}
