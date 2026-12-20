package app.shift.player.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.OfflinePlaylists
import app.shift.player.data.lyrics.LyricsSource
import app.shift.player.data.model.ROW_ART_PX
import app.shift.player.data.model.Song
import app.shift.player.data.model.UserPlaylist
import app.shift.player.data.model.artworkAt
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.sources.SourceRegistry
import app.shift.player.sharedui.resources.Res as SharedRes
import app.shift.player.sharedui.resources.choose_lyrics_provider
import app.shift.player.sharedui.resources.lyrics_provider_api_key_required
import app.shift.player.sharedui.resources.lyrics_provider_current
import app.shift.player.sharedui.resources.lyrics_provider_fetching
import app.shift.player.sharedui.resources.lyrics_provider_found
import app.shift.player.sharedui.resources.lyrics_provider_not_fetched
import app.shift.player.sharedui.resources.lyrics_provider_not_found
import app.shift.player.sharedui.resources.lyrics_provider_unavailable
import app.shift.player.ui.LyricsProviderState
import org.jetbrains.compose.resources.stringResource as sharedStringResource
import app.shift.player.ui.expressive.MenuGroup
import app.shift.player.ui.expressive.MenuIcons
import app.shift.player.ui.expressive.MenuInfoRow
import app.shift.player.ui.expressive.MenuPageHeader
import app.shift.player.ui.expressive.MenuRoundButton
import app.shift.player.ui.expressive.MenuRow
import app.shift.player.ui.expressive.MenuSectionLabel
import app.shift.player.ui.expressive.menuColors
import app.shift.player.ui.expressive.pressShape
import app.shift.player.ui.graphics.rememberCompactArtworkRequest
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The pages the song menu swaps its rows for, inside the same card. */
internal enum class SongMenuPage { Rows, SongInfo, LyricsProvider, AddToPlaylist, SleepTimer, CustomSleepTimer }

/**
 * Manual lyrics provider chooser anchored inside the player's 3-dot menu card,
 * matching [SongInfoPage]'s page header, grouping, and back navigation.
 */
@Composable
internal fun LyricsProviderPage(
    currentSource: LyricsSource?,
    states: Map<LyricsSource, LyricsProviderState>,
    onSelect: (LyricsSource) -> Unit,
    onBack: () -> Unit,
) {
    val savedOrder by AppSettings.lyricsSourceOrder.collectAsStateWithLifecycle()
    val sources = remember(savedOrder) { LyricsSource.ordered(savedOrder) }
    var requestedSource by remember { mutableStateOf<LyricsSource?>(null) }
    LaunchedEffect(currentSource, requestedSource) {
        if (requestedSource != null && currentSource == requestedSource) onBack()
    }

    Column(Modifier.fillMaxWidth()) {
        MenuPageHeader(
            title = sharedStringResource(SharedRes.string.choose_lyrics_provider),
            subtitle = currentSource?.label,
            onBack = onBack,
        )
        MenuGroup {
            sources.forEach { source ->
                val state = states[source] ?: LyricsProviderState.NOT_FETCHED
                val current = source == currentSource
                val enabled = !current && state != LyricsProviderState.API_KEY_REQUIRED
                val status = when {
                    current -> sharedStringResource(SharedRes.string.lyrics_provider_current)
                    state == LyricsProviderState.FOUND -> sharedStringResource(SharedRes.string.lyrics_provider_found)
                    state == LyricsProviderState.API_KEY_REQUIRED -> sharedStringResource(SharedRes.string.lyrics_provider_api_key_required)
                    state == LyricsProviderState.UNAVAILABLE -> sharedStringResource(SharedRes.string.lyrics_provider_unavailable)
                    state == LyricsProviderState.NOT_FOUND -> sharedStringResource(SharedRes.string.lyrics_provider_not_found)
                    state == LyricsProviderState.FETCHING -> sharedStringResource(SharedRes.string.lyrics_provider_fetching)
                    else -> sharedStringResource(SharedRes.string.lyrics_provider_not_fetched)
                }
                val icon = when {
                    state == LyricsProviderState.FETCHING -> MenuIcons.Waiting
                    current || state == LyricsProviderState.FOUND -> MenuIcons.Check
                    state == LyricsProviderState.NOT_FOUND ||
                        state == LyricsProviderState.UNAVAILABLE ||
                        state == LyricsProviderState.API_KEY_REQUIRED -> MenuIcons.Close
                    else -> Icons.Rounded.Search
                }
                MenuRow(
                    label = source.label,
                    description = status,
                    icon = icon,
                    enabled = enabled,
                    onClick = {
                        val wasFound = state == LyricsProviderState.FOUND
                        requestedSource = source
                        onSelect(source)
                        if (wasFound) onBack()
                    },
                )
            }
        }
    }
}

/** Where back goes from [page]: one level up, the rows at the top. */
internal fun SongMenuPage.parent(): SongMenuPage = when (this) {
    SongMenuPage.CustomSleepTimer -> SongMenuPage.SleepTimer
    else -> SongMenuPage.Rows
}

/**
 * What is known about a track, laid out the way a credits page is: TRACK, FILE
 * and SOURCE, each fact on its own row. A file is read for more than its row
 * holds (bitrate, size, tags) off the main thread; anything else shows what the
 * row itself says.
 */
@Composable
internal fun SongInfoPage(song: Song, onBack: () -> Unit) {
    val context = LocalContext.current
    var current by remember(song) { mutableStateOf(song) }
    var editingTags by remember { mutableStateOf(false) }
    val isFile = current.localUri != null
    val details by produceState(initialValue = initialDetails(current), current) {
        if (isFile) value = withContext(Dispatchers.IO) { runCatching { loadLocalSongDetails(context, current) }.getOrDefault(value) }
    }
    if (editingTags) {
        LocalTagEditorDialog(
            song = current,
            onSaved = { updated -> current = updated },
            onDismiss = { editingTags = false },
        )
    }

    Column(Modifier.fillMaxWidth()) {
        MenuPageHeader(
            title = stringResource(R.string.song_info),
            subtitle = listOf(details.title, details.artist).filter { it.isNotBlank() }.joinToString(" · "),
            onBack = onBack,
        )

        MenuSectionLabel(stringResource(R.string.song_info_section_track))
        MenuGroup {
            MenuInfoRow(Icons.Rounded.Title, details.title, stringResource(R.string.song_info_title))
            details.artist.takeIf { it.isNotBlank() }?.let {
                MenuInfoRow(Icons.Rounded.Person, it, stringResource(R.string.song_info_artist))
            }
            details.album?.takeIf { it.isNotBlank() }?.let {
                MenuInfoRow(Icons.Rounded.Album, it, stringResource(R.string.song_info_album))
            }
            details.albumArtist?.takeIf { it.isNotBlank() && it != details.artist }?.let {
                MenuInfoRow(Icons.Rounded.Person, it, stringResource(R.string.local_info_album_artist))
            }
            details.year?.let { MenuInfoRow(Icons.Rounded.CalendarMonth, it, stringResource(R.string.local_info_year)) }
            details.genre?.takeIf { it.isNotBlank() }?.let {
                MenuInfoRow(Icons.Rounded.GraphicEq, it, stringResource(R.string.local_info_genre))
            }
        }

        val audio = listOfNotNull(
            details.format,
            details.sampleRateHz?.let(::formatSampleRate),
            details.bitsPerSample?.let { "$it-bit" },
            details.channels?.let(::formatChannels),
        ).joinToString(" · ")
        MenuSectionLabel(stringResource(R.string.local_info_section_file))
        MenuGroup {
            MenuInfoRow(
                Icons.Rounded.Timer,
                details.durationText ?: stringResource(R.string.song_info_unavailable),
                stringResource(R.string.local_info_duration),
            )
            if (audio.isNotBlank()) {
                MenuInfoRow(Icons.Rounded.GraphicEq, audio, stringResource(R.string.local_info_section_audio))
            }
            details.bitrateKbps?.let {
                MenuInfoRow(Icons.Rounded.Speed, "$it kbps", stringResource(R.string.local_info_bitrate))
            }
            details.fileSizeBytes?.let {
                MenuInfoRow(Icons.Rounded.SdStorage, formatFileSize(it), stringResource(R.string.local_info_size))
            }
        }

        MenuSectionLabel(stringResource(R.string.song_info_section_source))
        MenuGroup {
            MenuInfoRow(Icons.Rounded.Cloud, sourceName(current), stringResource(R.string.song_info_section_source))
            val path = (details.fullPath ?: current.localUri)?.let(::withoutUserInfo)
            if (isFile && !path.isNullOrBlank()) {
                MenuInfoRow(
                    icon = Icons.Rounded.Folder,
                    value = path,
                    label = stringResource(R.string.local_info_copy_path),
                    onClick = { copyPath(context, path) },
                )
            }
        }

        if (isFile) {
            MenuGroup(Modifier.padding(top = 10.dp)) {
                MenuRow(stringResource(R.string.local_share_files), MenuIcons.Share, { shareLocalSongs(context, listOf(current)) })
                MenuRow(stringResource(R.string.local_edit_tags), MenuIcons.Edit, { editingTags = true })
            }
        }
    }
}

/** Where a track comes from, in the words the Sources page uses. */
@Composable
private fun sourceName(song: Song): String = when {
    song.videoId.startsWith("smb:") -> stringResource(R.string.smb)
    song.videoId.startsWith("webdav:") -> stringResource(R.string.webdav)
    else -> SourceRegistry.parseTrackKey(song.videoId)
        ?.let { (configId, _) -> SourceRegistry.config(configId) }
        ?.let { config ->
            stringResource(R.string.source_server_named, config.kind.label, config.displayName)
        }
        ?: if (song.localUri != null) stringResource(R.string.source_this_device) else stringResource(R.string.song_info_unavailable)
}

/** A server address with any user name or password taken out before it is shown or copied. */
private fun withoutUserInfo(path: String): String = path.replace(Regex("^([a-zA-Z][a-zA-Z0-9+.-]*://)[^/@]*@"), "$1")

private fun copyPath(context: Context, path: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    runCatching { cm.setPrimaryClip(ClipData.newPlainText("path", path)) }
    Toast.makeText(context, R.string.local_info_path_copied, Toast.LENGTH_SHORT).show()
}

/**
 * This device's playlists, ticked rather than picked as in the playlist sheet,
 * in the menu's own card: the cover and name of the song at the top, "Add (n)"
 * once something is ticked, and a new playlist named in place. [onNotice] gets
 * what happened, for the host to say once the menu has closed.
 */
@Composable
internal fun AddToPlaylistPage(song: Song, onBack: () -> Unit, onNotice: (String) -> Unit) {
    val context = LocalContext.current
    val playlists = devicePlaylistChoices()
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var creating by remember { mutableStateOf(false) }
    // Once only: a second tap while the menu closes adds nothing twice.
    var done by remember { mutableStateOf(false) }

    val add: () -> Unit = {
        if (!done && selected.isNotEmpty()) {
            done = true
            val result = OfflinePlaylists.add(selected, listOf(song))
            onNotice(
                when {
                    result.added > 1 -> context.resources.getQuantityString(R.plurals.added_to_playlists_notice, result.added, result.added)
                    result.added == 1 -> context.getString(R.string.song_added_to_playlist)
                    result.alreadyThere > 0 -> context.getString(R.string.song_already_in_playlist)
                    else -> context.getString(R.string.failed)
                },
            )
        }
    }

    Column(Modifier.fillMaxWidth()) {
        AddToPlaylistHeader(song, selected.size, onBack, add)
        MenuGroup {
            if (creating) {
                NewPlaylistField(
                    onCreate = { name ->
                        if (!done) {
                            done = true
                            OfflinePlaylists.create(name.trim(), listOf(song))
                            onNotice(context.getString(R.string.song_added_to_playlist))
                        }
                    },
                )
            } else {
                MenuRow(stringResource(R.string.new_playlist), MenuIcons.AddToPlaylist, { creating = true })
            }
        }
        if (playlists.isEmpty()) {
            Text(
                text = stringResource(R.string.no_playlists_yet),
                color = menuColors().value.contentDim,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 18.dp),
            )
        } else {
            MenuGroup(Modifier.padding(top = 10.dp)) {
                playlists.forEach { playlist ->
                    val ticked = playlist.playlistId in selected
                    MenuPlaylistRow(playlist, ticked) {
                        selected = if (ticked) selected - playlist.playlistId else selected + playlist.playlistId
                    }
                }
            }
        }
    }
}

@Composable
private fun AddToPlaylistHeader(song: Song, ticked: Int, onBack: () -> Unit, onAdd: () -> Unit) {
    val colors = menuColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MenuRoundButton(MenuIcons.Back, stringResource(R.string.back), onBack)
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .drawBehind { drawRect(colors.value.raised) },
        ) {
            AsyncImage(
                model = rememberCompactArtworkRequest(rememberRemoteArtworkUrl(song), ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.add_to_playlist),
                color = colors.value.content,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOf(song.title, song.artist).filter { it.isNotBlank() }.joinToString(" · "),
                color = colors.value.contentDim,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (ticked > 0) {
            Spacer(Modifier.width(8.dp))
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clip(pressShape(interaction, resting = 20.dp, pressed = 12.dp))
                    .drawBehind { drawRect(colors.value.pill) }
                    .clickable(interactionSource = interaction, indication = ripple(), role = Role.Button, onClick = onAdd)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.add_count, ticked),
                    color = colors.value.onPill,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun MenuPlaylistRow(playlist: UserPlaylist, selected: Boolean, onClick: () -> Unit) {
    val colors = menuColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(app.shift.player.ui.expressive.GroupInner))
            .drawBehind { drawRect(colors.value.raised) }
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = rememberCompactArtworkRequest(playlist.thumbnailUrl.artworkAt(ROW_ART_PX), ROW_ART_PX),
            contentDescription = null,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.value.container),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = playlist.title,
                color = colors.value.content,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (playlist.subtitle.isNotBlank()) {
                Text(
                    text = playlist.subtitle,
                    color = colors.value.contentDim,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Icon(
            painter = rememberVectorPainter(if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked),
            tint = { if (selected) colors.value.progress else colors.value.contentDim },
            contentDescription = null,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** The new playlist's name, typed in place of the row that asked for it. */
@Composable
private fun NewPlaylistField(onCreate: (String) -> Unit) {
    val colors = menuColors()
    var name by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val submit = {
        if (name.isNotBlank()) {
            focusManager.clearFocus()
            onCreate(name)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(app.shift.player.ui.expressive.GroupInner))
            .drawBehind { drawRect(colors.value.raised) }
            .heightIn(min = 58.dp)
            .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (name.isEmpty()) {
                Text(
                    text = stringResource(R.string.playlist_name),
                    color = colors.value.contentDim,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            BasicTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.value.content),
                cursorBrush = SolidColor(colors.value.progress),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
        }
        Spacer(Modifier.width(8.dp))
        val enabled = name.isNotBlank()
        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clip(CircleShape)
                .drawBehind { drawRect(if (enabled) colors.value.pill else colors.value.container) }
                .clickable(enabled = enabled, role = Role.Button, onClick = submit)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.create_playlist),
                color = if (enabled) colors.value.onPill else colors.value.contentDim,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
