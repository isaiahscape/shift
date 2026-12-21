package app.shift.player.ui.screens

import app.shift.player.ui.expressive.CardGap
import app.shift.player.ui.components.LIST_CARD_INNER
import app.shift.player.ui.expressive.LocalJoinedCards
import app.shift.player.ui.icons.SfIcons
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileDownloadOff
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import app.shift.player.ui.expressive.ExpressiveSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.smb.SmbRepository
import app.shift.player.data.webdav.WebDavRepository
import app.shift.player.data.settings.AudioQuality
import app.shift.player.data.sources.SourceConfig
import app.shift.player.data.sources.SourceHealth
import app.shift.player.data.sources.SourceKind
import app.shift.player.data.sources.SourceRegistry
import app.shift.player.data.sources.server.MediaServerTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Where the app is allowed to get audio from.
 *
 * The Jellyfin and Plex servers a user signed in to, tried in the order they put them in, and the file
 * servers that hold their own library. Nothing on this screen downloads code,
 * and nothing on it can teach the app a new way to behave after it has shipped
 * — a server answers questions with JSON, and this app is the only thing here
 * running anything.
 */
@Composable
fun SourcesScreen(
    contentPadding: PaddingValues,
    /**
     * Asks the activity to open the editor for a source — or for a new one,
     * when handed a config the registry does not have yet.
     *
     * Raised rather than drawn here, and not as a style preference: this screen
     * sits inside the subtree carrying `hazeSource`, so a frosted card drawn
     * from within it is part of the very layer it samples and comes out with no
     * background at all. Hosting it at the activity — where every other alert
     * in this app already lives — is also what lets the scrim cover the tab bar
     * and the mini player.
     */
    onEditSource: (SourceConfig) -> Unit,
    /**
     * Asks the activity to open the WebDAV editor — raised for the same
     * reason as [onEditSource]: the frosted alert cannot be drawn from inside
     * this subtree.
     */
    onEditWebDav: () -> Unit,
    /** As [onEditWebDav], for the SMB share editor. */
    onEditSmb: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val configs by SourceRegistry.configs.collectAsStateWithLifecycle()
    val wifiQuality by AppSettings.audioQualityWifi.collectAsStateWithLifecycle()
    val cellularQuality by AppSettings.audioQualityCellular.collectAsStateWithLifecycle()
    val metered by AppSettings.meteredConnection.collectAsStateWithLifecycle()
    val webdavUrl by AppSettings.webdavUrl.collectAsStateWithLifecycle()
    val webdavUsername by AppSettings.webdavUsername.collectAsStateWithLifecycle()
    val webdavPassword by AppSettings.webdavPassword.collectAsStateWithLifecycle()
    val smbHost by AppSettings.smbHost.collectAsStateWithLifecycle()
    val smbShare by AppSettings.smbShare.collectAsStateWithLifecycle()
    val smbUsername by AppSettings.smbUsername.collectAsStateWithLifecycle()
    val smbPassword by AppSettings.smbPassword.collectAsStateWithLifecycle()

    /** Last known reachability per source, filled in as the probes come back. */
    val health = remember { mutableStateMapOf<String, SourceHealth>() }

    // Every signed-in server is probed, so each row gets a reachability line:
    // the only feedback that an address or a sign-in is any good.
    val probeKey = configs.filter { it.kind.needsServer }
        .joinToString {
            // A new sign-in to the same account changes only the session, so its hash is part of the key.
            "${it.id}@${it.baseUrl}@${MediaServerTokens.session(it.id)?.token.hashCode()}"
        }
    LaunchedEffect(probeKey) {
        configs.filter { it.kind.needsServer && it.isComplete }.forEach { config ->
            val source = SourceRegistry.instance(config.id) ?: return@forEach
            health[config.id] = withContext(Dispatchers.IO) {
                runCatching { source.health() }
                    .getOrElse { SourceHealth.Unreachable(it.message ?: "Failed") }
            }
        }
    }

    // The ceiling in force *right now*: it depends on which connection is up.
    val ceiling = if (metered == true) cellularQuality else wifiQuality

    /** Whether the ceiling in force right now would cap a lossless stream anyway. */
    val cappedByQuality = ceiling != AudioQuality.LOSSLESS

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        SettingsPageTitle(stringResource(R.string.source))

        SettingsGroup(
            header = stringResource(R.string.sources_order_header),
            footer = buildString {
                append(stringResource(R.string.sources_order_footer))
                if (cappedByQuality) {
                    append("\n\n")
                    append(stringResource(R.string.sources_quality_capped))
                }
            },
        ) {
            ReorderableSources(
                sources = configs,
                onReorder = { SourceRegistry.reorder(it.map(SourceConfig::id)) },
                row = { position, config, handle ->
                    SourceRow(
                        position = position,
                        config = config,
                        health = health[config.id],
                        onClick = { onEditSource(config) },
                        onToggle = { enabled -> SourceRegistry.setEnabled(config.id, enabled) },
                        handle = handle,
                    )
                },
            )

            AddSourceRow(
                onClick = { onEditSource(SourceConfig(kind = SourceKind.JELLYFIN)) },
                title = stringResource(R.string.add_jellyfin),
                detail = stringResource(R.string.add_jellyfin_detail),
            )
            CardGap()
            AddSourceRow(
                onClick = { onEditSource(SourceConfig(kind = SourceKind.PLEX)) },
                title = stringResource(R.string.add_plex),
                detail = stringResource(R.string.add_plex_detail),
            )
        }

        // A personal library rather than a catalogue in the order above: it
        // holds the listener's own files instead of answering for a title,
        // so it takes no part in the ranking and gets its own group. The
        // editor is raised to the activity like every other alert.
        RemoteLibrarySection(
            icon = SfIcons.Cloud,
            title = stringResource(R.string.webdav),
            description = stringResource(R.string.webdav_description),
            subtitle = if (webdavUrl.isBlank()) {
                stringResource(R.string.webdav_not_configured)
            } else if (webdavUsername.isNotBlank()) {
                "$webdavUrl · $webdavUsername"
            } else {
                webdavUrl
            },
            listSubtitle = stringResource(R.string.webdav_subtitle),
            disconnectTitle = stringResource(R.string.webdav_disconnect),
            configured = webdavUrl.isNotBlank(),
            testFailedRes = R.string.webdav_test_failed,
            onEdit = onEditWebDav,
            onTest = {
                WebDavRepository.testConnection(webdavUrl, webdavUsername, webdavPassword)
            },
            onDisconnect = { AppSettings.clearWebDav() },
        )

        // A personal library on a file share, filed next to the WebDAV one
        // for the same reason: it holds the listener's own files instead of
        // answering for a title, so it takes no part in the ranking above.
        RemoteLibrarySection(
            icon = SfIcons.Storage,
            title = stringResource(R.string.smb),
            description = stringResource(R.string.smb_description),
            subtitle = if (smbHost.isBlank() || smbShare.isBlank()) {
                stringResource(R.string.smb_not_configured)
            } else if (smbUsername.isNotBlank()) {
                "$smbHost · $smbShare · $smbUsername"
            } else {
                "$smbHost · $smbShare"
            },
            listSubtitle = stringResource(R.string.smb_subtitle),
            disconnectTitle = stringResource(R.string.smb_disconnect),
            configured = smbHost.isNotBlank() && smbShare.isNotBlank(),
            testFailedRes = R.string.smb_test_failed,
            onEdit = onEditSmb,
            onTest = {
                SmbRepository.testConnection(
                    smbHost,
                    smbShare,
                    AppSettings.smbBasePath.value,
                    smbUsername,
                    smbPassword,
                )
            },
            onDisconnect = { AppSettings.clearSmb() },
        )

        Spacer(Modifier.height(32.dp))
    }

}


/**
 * A personal library section: the server row, plus test and disconnect rows
 * once something is configured. Shared by WebDAV and SMB, which differ only
 * in what "configured" means and which repository answers the test — the
 * test state lives here rather than in the screen, so each section tracks
 * its own result.
 */
@Composable
private fun RemoteLibrarySection(
    icon: ImageVector,
    title: String,
    description: String,
    subtitle: String,
    listSubtitle: String,
    disconnectTitle: String,
    configured: Boolean,
    testFailedRes: Int,
    onEdit: () -> Unit,
    onTest: suspend () -> Result<Unit>,
    onDisconnect: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    SettingsGroup(header = title, footer = description) {
        SettingsRow(icon = icon, title = title, subtitle = subtitle, onClick = onEdit)
        if (configured) {
            CardGap()
            SettingsRow(
                icon = SfIcons.Dns,
                title = if (testing) {
                    stringResource(R.string.testing)
                } else {
                    testResult ?: stringResource(R.string.test)
                },
                subtitle = listSubtitle,
                onClick = {
                    if (testing) return@SettingsRow
                    testing = true
                    testResult = null
                    scope.launch {
                        onTest().fold(
                            onSuccess = {
                                testResult = context.getString(R.string.connected)
                            },
                            onFailure = {
                                testResult = context.getString(
                                    testFailedRes,
                                    it.message ?: context.getString(R.string.failed),
                                )
                            },
                        )
                        testing = false
                    }
                },
            )
            CardGap()
            SettingsRow(
                icon = SfIcons.DeleteSweep,
                title = disconnectTitle,
                onClick = {
                    onDisconnect()
                    testResult = null
                },
            )
        }
    }
}

/**
 * The server rows, draggable by their handles to set which is asked first.
 *
 * The mechanics are [LyricsSourcesDialog][app.shift.player.ui.components.LyricsSourcesDialog]'s,
 * because that list solved the same problem first and its notes are worth
 * reading: the gesture keeps only how far the finger has travelled and which
 * slot it started on, and both where the row is drawn and which slot it
 * occupies are derived from those two numbers, so they cannot drift apart
 * however many swaps happen along the way.
 *
 * Two things differ here. The list is on a vertically scrolling screen rather
 * than in a dialog, which is why the drag lives on the handle alone —
 * [detectDragGestures] there consumes the vertical drag before the scroll
 * container sees it, while a drag anywhere on the row would make the list
 * impossible to scroll past. And the order is only written back when the
 * gesture ends: [SourceRegistry.reorder] persists to encrypted prefs and
 * rebuilds the source instances, which is not work to do on every frame of a
 * drag.
 *
 * No handle is drawn for a single server. There is nothing to reorder, and a
 * grip that cannot move anything is a control that lies.
 */
@Composable
private fun ReorderableSources(
    sources: List<SourceConfig>,
    onReorder: (List<SourceConfig>) -> Unit,
    row: @Composable (Int, SourceConfig, (@Composable () -> Unit)?) -> Unit,
) {
    if (sources.isEmpty()) return
    if (sources.size == 1) {
        row(1, sources.first(), null)
        // The same trailing rule the reorderable rows below emit, so the row
        // that follows this block is separated whichever branch drew it.
        CardGap()
        return
    }

    var liveOrder by remember(sources) { mutableStateOf(sources) }
    var dragged by remember { mutableStateOf<String?>(null) }

    /** Distance the finger has covered since this gesture began, in pixels. */
    var totalDrag by remember { mutableFloatStateOf(0f) }

    /** Which slot of [liveOrder] it began on. */
    var startIndex by remember { mutableIntStateOf(0) }

    // Each row's height — the row plus its trailing gap, measured off the
    // wrapper holding both — by config id. Per row rather than one shared pitch,
    // because a row's status line wraps to as many lines as its message needs,
    // so a server with an error stands taller than its neighbours. Frozen for
    // the duration of a gesture so a relayout mid-drag cannot move the
    // boundaries the drag is being measured against underneath it.
    val heights = remember { mutableStateMapOf<String, Float>() }
    var lockedHeights by remember { mutableStateOf<Map<String, Float>>(emptyMap()) }

    /** How far the dragged row's slot has moved since the gesture began: the heights of the rows it has passed. */
    var slotShift by remember { mutableFloatStateOf(0f) }

    val cards = LocalJoinedCards.current
    SideEffect { cards?.lifted = dragged != null }
    DisposableEffect(cards) { onDispose { cards?.lifted = false } }

    liveOrder.forEachIndexed { index, config ->
        // Keyed on the config's id so this composable — gesture and all —
        // follows that server from slot to slot. Matched by position instead,
        // the first swap would change the key under the finger, restart the
        // `pointerInput` coroutine mid-gesture, and stall the drag one swap
        // after it started.
        key(config.id) {
            val isDragging = config.id == dragged
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(if (isDragging) 1f else 0f)
                    .onSizeChanged { heights[config.id] = it.height.toFloat() },
            ) {
                // The row alone is carried, with a card of its own under it: the
                // gap after it belongs to the slot and stays there.
                Column(
                    modifier = Modifier.graphicsLayer {
                        // Read in the draw phase, so a drag moves the row
                        // without recomposing the list at all. The row sits
                        // wherever the finger has carried it from where it was
                        // picked up, less whatever the swaps have already moved
                        // its slot — so a swap relocates the slot and shortens
                        // this by exactly as much, and the row does not budge.
                        translationY = if (isDragging) totalDrag - slotShift else 0f
                    }.then(
                        if (isDragging) {
                            Modifier
                                .clip(RoundedCornerShape(LIST_CARD_INNER))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        } else {
                            Modifier
                        },
                    ),
                ) {
                    row(index + 1, config) {
                        Icon(
                            imageVector = SfIcons.DragHandle,
                            contentDescription = stringResource(R.string.drag_to_reorder),
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                            modifier = Modifier
                                .size(20.dp)
                                // A constant key on purpose: the row is pinned by
                                // [key] above, so nothing about a reorder should
                                // restart this coroutine.
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = {
                                            dragged = config.id
                                            totalDrag = 0f
                                            slotShift = 0f
                                            startIndex = liveOrder.indexOfFirst { it.id == config.id }
                                            lockedHeights = heights.toMap()
                                        },
                                        onDrag = { change, delta ->
                                            change.consume()
                                            val height = { id: String -> lockedHeights[id] ?: 0f }
                                            var at = liveOrder.indexOfFirst { it.id == config.id }
                                            if (at < 0 || lockedHeights.isEmpty()) return@detectDragGestures

                                            // Held past either end the row stops
                                            // there under the finger, rather than
                                            // running off the list and having to be
                                            // dragged all the way back. The ends are
                                            // the rows above and below the slot it
                                            // started in, taken from the current
                                            // order with the swaps undone.
                                            val others = liveOrder.filterNot { it.id == config.id }
                                            totalDrag = (totalDrag + delta.y).coerceIn(
                                                -others.take(startIndex).sumOf { height(it.id).toDouble() }.toFloat(),
                                                others.drop(startIndex).sumOf { height(it.id).toDouble() }.toFloat(),
                                            )

                                            // A loop, not an `if`: one pointer event
                                            // can cover several rows when the finger
                                            // is quick, and settling one row per
                                            // event would leave the list trailing.
                                            // A swap with a neighbour moves the slot
                                            // by that neighbour's height, so the
                                            // threshold is a share of the row being
                                            // passed, whatever height either row is.
                                            while (true) {
                                                val offset = totalDrag - slotShift
                                                val below = liveOrder.getOrNull(at + 1)?.let { height(it.id) }
                                                val above = liveOrder.getOrNull(at - 1)?.let { height(it.id) }
                                                if (below != null && below > 0f && offset > below * SWAP_THRESHOLD) {
                                                    liveOrder = liveOrder.toMutableList()
                                                        .apply { add(at + 1, removeAt(at)) }
                                                    slotShift += below
                                                    at++
                                                } else if (above != null && above > 0f && offset < -above * SWAP_THRESHOLD) {
                                                    liveOrder = liveOrder.toMutableList()
                                                        .apply { add(at - 1, removeAt(at)) }
                                                    slotShift -= above
                                                    at--
                                                } else {
                                                    break
                                                }
                                            }
                                        },
                                        onDragEnd = {
                                            dragged = null
                                            totalDrag = 0f
                                            slotShift = 0f
                                            onReorder(liveOrder)
                                        },
                                        onDragCancel = {
                                            dragged = null
                                            totalDrag = 0f
                                            slotShift = 0f
                                            liveOrder = sources
                                        },
                                    )
                                },
                        )
                    }
                }
                // After the row, not before it, so every wrapper is exactly one
                // row plus one gap — the height the drag measures it by.
                // With the gap leading, the first wrapper would be short by it.
                CardGap()
            }
        }
    }
}

/**
 * How far past a neighbour the finger has to carry a row before the two trade
 * places, as a share of the height of the row being passed.
 *
 * Deliberately more than half, for the reason spelled out in
 * [LyricsSourcesDialog][app.shift.player.ui.components.LyricsSourcesDialog]:
 * at exactly half, a row that has just swapped lands precisely on the boundary
 * of swapping back, so the shake in any real finger flips it back and forth for
 * as long as it is held near a crossing.
 */
private const val SWAP_THRESHOLD = 0.6f

/**
 * The one row on this screen that adds something rather than describing
 * something.
 *
 * Deliberately at the bottom of the same group as the sources rather than off
 * in a section of its own: what it adds goes to the *top* of that list, and a
 * row sitting under the numbered ones is the clearest way to say "and you can
 * put another one in here".
 */
@Composable
private fun AddSourceRow(onClick: () -> Unit, title: String, detail: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(horizontal = ROW_INSET, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Aligned with the numbers above it rather than with their icons, so
        // the plus reads as belonging to the same column the list is indexed by.
        Spacer(Modifier.width(24.dp))
        Icon(
            imageVector = SfIcons.Add,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(ICON_SIZE),
        )
        Spacer(Modifier.width(ICON_GAP))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
    }
}


@Composable
private fun SourceRow(
    position: Int,
    config: SourceConfig,
    health: SourceHealth?,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    /**
     * The drag grip, for a row whose position is the user's to set. Passed in
     * rather than drawn here because the gesture belongs to the list that knows
     * the other rows — see [ReorderableSources].
     */
    handle: (@Composable () -> Unit)? = null,
) {
    // Dimmed while off: it is not in the walk.
    val dimmed = !config.enabled
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(horizontal = ROW_INSET, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$position",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .width(18.dp)
                .alpha(if (dimmed) 0.4f else 1f),
        )
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = SfIcons.Extension,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .size(ICON_SIZE)
                .alpha(if (dimmed) 0.4f else 1f),
        )
        Spacer(Modifier.width(ICON_GAP))
        Column(
            Modifier
                .weight(1f)
                .alpha(if (dimmed) 0.4f else 1f),
        ) {
            Text(
                text = config.displayName,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = config.statusLine(health),
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    // Only a rejection is coloured, and only when it is what
                    // the line actually says. A server that is merely down
                    // will be up again without anyone doing anything, and
                    // painting that red trains people to ignore the colour by
                    // the time it means something.
                    health is SourceHealth.Rejected -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                // No line limit: an error is only useful read in full, so the
                // row grows to fit it. [ReorderableSources] measures each row's
                // own height, so a tall row still drags correctly.
            )
            // The server's own download policy, on a line of its own and both
            // ways round, so whether downloads come from it is answered here
            // rather than found out from where a downloaded file came from.
            // Read off the stored manifest, so it holds while the server is
            // down too.
            if (config.isComplete) {
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (config.allowDownloads) {
                            SfIcons.Download
                        } else {
                            SfIcons.FileDownloadOff
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(
                            if (config.allowDownloads) R.string.source_downloads_on else R.string.source_downloads_off,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        ExpressiveSwitch(
            checked = config.enabled,
            onCheckedChange = onToggle,
        )
        // Outside the dimming above, and last in the row. A source switched off
        // still has a position worth setting for when it is switched back on,
        // so the grip stays at full strength on a row that is otherwise faded.
        if (handle != null) {
            Spacer(Modifier.width(4.dp))
            handle()
        }
    }
}

/** The second line of a row: what this source is, or what is wrong with it. */
@Composable
private fun SourceConfig.statusLine(health: SourceHealth?): String = when {
    !isComplete -> stringResource(R.string.source_setup_required)
    // Downloads are a line of their own under this one — see [SourceRow].
    health is SourceHealth.Ok -> listOfNotNull(
        health.detail,
        kind.labels.take(3).joinToString(" · "),
    ).joinToString(" · ")
    health is SourceHealth.Rejected -> health.reason
    health is SourceHealth.Unreachable -> stringResource(R.string.source_unreachable, health.reason)
    kind.needsServer -> stringResource(R.string.checking)
    else -> kind.labels.take(3).joinToString(" · ")
}

/**
 * Add or edit a source: each kind of server signs in through its own editor.
 */
@Composable
internal fun SourceEditorAlert(
    config: SourceConfig,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onDelete: () -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    when (config.kind) {
        SourceKind.PLEX -> PlexServerEditor(config, onDismiss, onSaved, onDelete, scope)
        SourceKind.JELLYFIN -> MediaServerEditor(config, onDismiss, onSaved, onDelete, scope)
    }
}
