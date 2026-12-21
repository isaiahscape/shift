package app.shift.player.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.BuildConfig
import app.shift.player.R
import app.shift.player.data.AppUpdateChecker
import app.shift.player.data.AppUpdateChecker.UpdateStatus
import app.shift.player.data.ProfilePhoto
import app.shift.player.data.ProjectLinks
import app.shift.player.data.WhatsNew
import app.shift.player.data.listentogether.ListenTogether
import app.shift.player.data.settings.AppSettings
import app.shift.player.ui.components.ProfileAvatar
import app.shift.player.ui.components.ProfileNameChanges
import app.shift.player.ui.components.rememberProfileName
import app.shift.player.ui.expressive.CardGap
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * What the profile sheet's rows lead to outside it. A holder so the host passes
 * one value rather than a lambda per row.
 */
@Stable
internal class ProfileActions(
    val openSettings: () -> Unit,
    val openHistory: () -> Unit,
    val openReplay: () -> Unit,
    val openCredits: () -> Unit,
    /** The update dialog: download, verify and install, as from the top bar's icon. */
    val openUpdate: () -> Unit,
)

private enum class ProfilePage { Main, Edit, About }

/**
 * The profile sheet, opened from the listener's picture at the right of the top
 * bar: who they are, the way into Settings, history and Replay, About Shift and
 * the updater. Half height at first; a drag or a scroll upward takes it to the
 * full height.
 *
 * Settings, history and Replay open under it at once, and the sheet slides
 * down off them.
 * About and the profile editor are pages inside the sheet. What's new is a
 * second sheet over this one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileSheet(onDismiss: () -> Unit, actions: ProfileActions) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val scope = rememberCoroutineScope()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf(ProfilePage.Main) }
    var whatsNewOpen by rememberSaveable { mutableStateOf(false) }
    val contentAlpha = remember { Animatable(1f) }
    // Once only: a second tap while the sheet grows into a page opens nothing twice.
    var leaving by remember { mutableStateOf(false) }

    // The page opens at once under the sheet, and the sheet slides down off
    // it on its own spring: no pause on an empty sheet while it waits.
    val growInto: (() -> Unit) -> Unit = { open ->
        if (!leaving) {
            leaving = true
            open()
            scope.launch {
                if (reduceAnimation) {
                    contentAlpha.animateTo(0f, tween(120, easing = LinearEasing))
                } else {
                    runCatching { sheetState.hide() }
                }
            }.invokeOnCompletion { onDismiss() }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        BackHandler(enabled = page != ProfilePage.Main) { page = ProfilePage.Main }
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
                )
                .graphicsLayer { alpha = contentAlpha.value }
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
        ) {
            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    if (reduceAnimation) {
                        fadeIn(tween(120)) togetherWith fadeOut(tween(120)) using SizeTransform(clip = false) { _, _ -> snap() }
                    } else {
                        fadeIn(tween(220, 90)) togetherWith fadeOut(tween(90)) using
                            SizeTransform(clip = false) { _, _ -> spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow) }
                    }
                },
                label = "profilePage",
            ) { shown ->
                when (shown) {
                    ProfilePage.Main -> ProfileMainPage(
                        onEdit = { page = ProfilePage.Edit },
                        onSettings = { growInto(actions.openSettings) },
                        onHistory = { growInto(actions.openHistory) },
                        onReplay = { growInto(actions.openReplay) },
                        onAbout = { page = ProfilePage.About },
                        onWhatsNew = { whatsNewOpen = true },
                        onUpdate = actions.openUpdate,
                    )
                    ProfilePage.Edit -> EditProfilePage(onBack = { page = ProfilePage.Main })
                    ProfilePage.About -> AboutShiftPage(
                        onBack = { page = ProfilePage.Main },
                        onWhatsNew = { whatsNewOpen = true },
                        onUpdate = actions.openUpdate,
                        onCredits = { growInto(actions.openCredits) },
                    )
                }
            }
        }
    }

    if (whatsNewOpen) {
        WhatsNewSheet(onDismiss = { whatsNewOpen = false })
    }
}

@Composable
private fun ProfileMainPage(
    onEdit: () -> Unit,
    onSettings: () -> Unit,
    onHistory: () -> Unit,
    onReplay: () -> Unit,
    onAbout: () -> Unit,
    onWhatsNew: () -> Unit,
    onUpdate: () -> Unit,
) {
    val name = rememberProfileName()
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProfileAvatar(name = name, size = 56.dp, modifier = Modifier.clickable(onClick = onEdit))
            Spacer(Modifier.width(16.dp))
            Text(
                text = name.ifBlank { stringResource(R.string.profile) },
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            IconButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.edit_profile))
            }
        }
        SettingsGroup(topSpacing = 18.dp) {
            SettingsRow(icon = Icons.Rounded.Settings, title = stringResource(R.string.settings), onClick = onSettings)
            CardGap()
            SettingsRow(icon = Icons.Rounded.History, title = stringResource(R.string.listening_history), onClick = onHistory)
            CardGap()
            SettingsRow(icon = Icons.Rounded.AutoAwesome, title = stringResource(R.string.replay), onClick = onReplay)
            CardGap()
            SettingsRow(icon = Icons.Rounded.Info, title = stringResource(R.string.about_shift), onClick = onAbout)
            CardGap()
            SettingsRow(icon = Icons.Rounded.NewReleases, title = stringResource(R.string.whats_new), onClick = onWhatsNew)
        }
        SettingsGroup(topSpacing = 12.dp) {
            UpdaterRow(onUpdate)
        }
    }
}

/**
 * The updater, as one row: up to date, checking (with a shimmer sweeping
 * across), an update to take, or a check that failed. A tap checks again, or
 * opens the update dialog once there is one.
 */
@Composable
private fun UpdaterRow(onUpdate: () -> Unit) {
    val status by AppUpdateChecker.status.collectAsStateWithLifecycle()
    val available by AppUpdateChecker.available.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val shown = when {
        status is UpdateStatus.Available -> status
        available != null && status !is UpdateStatus.Checking -> UpdateStatus.Available(available!!)
        else -> status
    }
    val title = when (shown) {
        UpdateStatus.Checking -> stringResource(R.string.checking_for_updates)
        is UpdateStatus.Available -> stringResource(R.string.update_available_version, shown.info.version)
        UpdateStatus.Failed -> stringResource(R.string.update_check_failed)
        UpdateStatus.UpToDate, UpdateStatus.Idle -> stringResource(R.string.shift_up_to_date)
    }
    Box(Modifier.fillMaxWidth().shimmer(active = shown == UpdateStatus.Checking)) {
        SettingsRow(
            // Android's own Software updates icon, as in the top bar.
            icon = Icons.Outlined.SystemUpdate,
            title = title,
            subtitle = AppUpdateChecker.preferredAbi(),
            enabled = shown != UpdateStatus.Checking,
            onClick = {
                if (shown is UpdateStatus.Available) onUpdate() else scope.launch { AppUpdateChecker.check() }
            },
        )
    }
}

/** A band of light sweeping across, left to right, while [active]. Nothing when "Reduce animation" is on. */
@Composable
private fun Modifier.shimmer(active: Boolean): Modifier {
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    // Always composed, so the row keeps the same shape of state whether it shimmers or not.
    val sweep by rememberInfiniteTransition(label = "updaterShimmer").animateFloat(
        initialValue = -0.4f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
        label = "updaterShimmerSweep",
    )
    val light = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    if (!active || reduceAnimation) return this
    return drawWithCache {
        onDrawWithContent {
            drawContent()
            val x = size.width * sweep
            val band = size.width * 0.35f
            drawRect(
                Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, light, Color.Transparent),
                    startX = x - band,
                    endX = x + band,
                ),
            )
        }
    }
}

/** ← and a title, at the top of a page inside the sheet. */
@Composable
private fun SheetPageHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
    }
}

@Composable
private fun EditProfilePage(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photo by ProfilePhoto.photo.collectAsStateWithLifecycle()
    val saved = rememberProfileName()
    var name by rememberSaveable { mutableStateOf(saved) }
    val failed = stringResource(R.string.profile_photo_failed)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                if (!ProfilePhoto.set(context, uri)) Toast.makeText(context, failed, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val choose: () -> Unit = {
        runCatching {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }.onFailure { Toast.makeText(context, failed, Toast.LENGTH_SHORT).show() }
    }

    // The sheet keeps itself above the keyboard and the navigation bar.
    Column(Modifier.fillMaxWidth()) {
        SheetPageHeader(stringResource(R.string.edit_profile), onBack)
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box {
                ProfileAvatar(name = name, size = 96.dp, modifier = Modifier.clickable(onClick = choose))
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.PhotoCamera,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        SettingsGroup(topSpacing = 16.dp) {
            SettingsRow(icon = Icons.Rounded.PhotoCamera, title = stringResource(R.string.choose_photo), onClick = choose)
            if (photo != null) {
                CardGap()
                SettingsRow(
                    icon = Icons.Rounded.Delete,
                    title = stringResource(R.string.remove_photo),
                    onClick = { scope.launch { ProfilePhoto.remove(context) } },
                )
            }
        }
        SettingsGroup(header = stringResource(R.string.edit_name)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        ListenTogether.setNickname(name)
                        ProfileNameChanges.changed()
                        onBack()
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Button(
            onClick = {
                ListenTogether.setNickname(name)
                ProfileNameChanges.changed()
                onBack()
            },
            enabled = name.trim() != saved.trim(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp)
                .heightIn(min = 52.dp),
        ) {
            Text(stringResource(R.string.save), maxLines = 1, softWrap = false)
        }
    }
}

/**
 * About Shift, inside the sheet: the icon, the version, the updater and the
 * links, each group folding away under its title.
 */
@Composable
private fun AboutShiftPage(
    onBack: () -> Unit,
    onWhatsNew: () -> Unit,
    onUpdate: () -> Unit,
    onCredits: () -> Unit,
) {
    val context = LocalContext.current
    val open: (String) -> Unit = { url ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
    Column(Modifier.fillMaxWidth()) {
        SheetPageHeader(stringResource(R.string.about_shift), onBack)
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center,
            ) {
                // The launcher icon's two layers, as the home screen stacks them.
                Image(
                    painter = painterResource(R.drawable.ic_launcher_background),
                    contentDescription = null,
                    modifier = Modifier.size(88.dp),
                )
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    modifier = Modifier.size(88.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Shift",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (BuildConfig.FLAVOR.contains("dev", ignoreCase = true)) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.flavor_dev),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
            }
            Text(
                text = BuildConfig.BUILD_NUMBER.takeIf { it.isNotEmpty() }
                    ?.let { stringResource(R.string.version_and_build, BuildConfig.VERSION_NAME, it) }
                    ?: stringResource(R.string.version_only, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        FoldingGroup(title = stringResource(R.string.updates)) {
            UpdaterRow(onUpdate)
            CardGap()
            SettingsRow(icon = Icons.Rounded.NewReleases, title = stringResource(R.string.whats_new), onClick = onWhatsNew)
        }
        FoldingGroup(title = stringResource(R.string.links)) {
            SettingsRow(
                icon = Icons.Rounded.Code,
                title = "GitHub",
                onClick = { open(ProjectLinks.REPOSITORY) },
                trailing = { OpenOutside() },
            )
            CardGap()
            SettingsRow(
                icon = Icons.Rounded.Gavel,
                title = stringResource(R.string.licence),
                onClick = { open(ProjectLinks.LICENSE) },
                trailing = { OpenOutside() },
            )
            CardGap()
            SettingsRow(icon = Icons.Rounded.Groups, title = stringResource(R.string.credits), onClick = onCredits)
        }
        Text(
            text = stringResource(R.string.about_licence_line),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 20.dp),
        )
    }
}

@Composable
private fun OpenOutside() {
    Icon(
        Icons.AutoMirrored.Rounded.OpenInNew,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
    )
}

/** A titled group of rows that folds away when its title is tapped. Open to start with. */
@Composable
private fun FoldingGroup(title: String, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(true) }
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 0f else -90f, label = "foldingGroupChevron")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { open = !open }
            .padding(start = 36.dp, end = 28.dp, top = 22.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        Icon(
            Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.rotate(turn),
        )
    }
    AnimatedVisibility(visible = open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Column { SettingsGroup(topSpacing = 0.dp, content = content) }
    }
}

/**
 * What's new, in a second sheet over the profile one: the release's headline,
 * its version and date, the summary, a card of its features, and chips for the
 * releases before it. "Got it" closes only this sheet.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun WhatsNewSheet(onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var attempt by remember { mutableStateOf(0) }
    val state by produceState<WhatsNewState>(initialValue = WhatsNewState.Loading, attempt) {
        value = WhatsNewState.Loading
        value = WhatsNew.load()?.let { WhatsNewState.Loaded(it) } ?: WhatsNewState.Failed
    }
    var chosen by rememberSaveable { mutableStateOf(0) }
    val close: () -> Unit = {
        scope.launch { runCatching { sheetState.hide() } }.invokeOnCompletion { onDismiss() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.whats_new),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            when (val current = state) {
                WhatsNewState.Loading -> Box(
                    Modifier.fillMaxWidth().heightIn(min = 160.dp),
                    contentAlignment = Alignment.Center,
                ) { DelayedSpinner() }
                WhatsNewState.Failed -> {
                    Text(
                        text = stringResource(R.string.release_notes_unavailable),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    // Wraps onto a second line where the two labels are long.
                    FlowRow(Modifier.padding(top = 8.dp)) {
                        TextButton(onClick = { attempt++ }) {
                            Text(stringResource(R.string.try_again), maxLines = 1, softWrap = false)
                        }
                        TextButton(onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ProjectLinks.RELEASES))) }
                        }) { Text(stringResource(R.string.view_on_github), maxLines = 1, softWrap = false) }
                    }
                }
                is WhatsNewState.Loaded -> {
                    val list = current.releases
                    val release = list.getOrElse(chosen) { list.first() }
                    ReleaseBody(release)
                    if (list.size > 1) {
                        Text(
                            text = stringResource(R.string.earlier_updates),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
                        )
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            list.forEachIndexed { index, entry ->
                                val selected = index == chosen
                                Text(
                                    text = "v${entry.version}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.secondaryContainer
                                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        )
                                        .clickable { chosen = index }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
            Button(
                onClick = close,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp)
                    .heightIn(min = 52.dp),
            ) {
                Text(stringResource(R.string.got_it), maxLines = 1, softWrap = false)
            }
        }
    }
}

private sealed interface WhatsNewState {
    data object Loading : WhatsNewState
    data object Failed : WhatsNewState
    data class Loaded(val releases: List<WhatsNew.Release>) : WhatsNewState
}

/** Material's morphing spinner, only once loading has taken more than 150 ms. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DelayedSpinner() {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(150)
        shown = true
    }
    if (shown) LoadingIndicator()
}

@Composable
private fun ReleaseBody(release: WhatsNew.Release) {
    val notes = release.notes
    Text(
        text = release.headline ?: "Shift v${release.version}",
        style = MaterialTheme.typography.headlineSmallEmphasized,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = 10.dp),
    )
    Text(
        text = listOfNotNull("Shift v${release.version}", release.date?.let(::formatReleaseDate)).joinToString(" · "),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp),
    )
    if (notes == null) {
        // Not in our release-notes format: the body as written.
        release.body?.let {
            Text(
                text = app.shift.player.data.releases.ReleaseNotesParser.stripMarkdown(it),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        return
    }
    // Under the title, only what the title does not already say.
    app.shift.player.data.releases.ReleaseNotesParser.summaryBelow(release.headline, notes.summary)?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
    if (notes.features.isNotEmpty()) {
        Column(
            Modifier
                .padding(top = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(vertical = 8.dp),
        ) {
            notes.features.forEach { feature -> FeatureRow(feature) }
        }
    }
    if (notes.fixes.isNotEmpty()) {
        Text(
            text = stringResource(R.string.also_in_this_update),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 20.dp, bottom = 6.dp),
        )
        notes.fixes.forEach { fix ->
            Text(
                text = "•  $fix",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun FeatureRow(feature: app.shift.player.data.releases.ReleaseFeature) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                featureIcon(app.shift.player.data.releases.FeatureArea.of(feature)),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            if (feature.title.isNotBlank()) {
                Text(
                    text = feature.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = feature.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            feature.whereToFind?.let {
                Text(
                    text = stringResource(R.string.where_to_find_it, it),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** "2026-12-01" in the phone's own date style; as written if it can't be read. */
private fun formatReleaseDate(iso: String): String = runCatching {
    val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(iso) ?: return iso
    DateFormat.getDateInstance(DateFormat.MEDIUM).format(parsed)
}.getOrDefault(iso)

/**
 * The filled icon a What's new entry is shown with: the part of the app it is
 * about, as [FeatureArea][app.shift.player.data.releases.FeatureArea] reads it
 * from the notes. Filled, on the row's tonal circle, as Material 3 Expressive
 * draws a selected or featured item.
 */
private fun featureIcon(area: app.shift.player.data.releases.FeatureArea): ImageVector = when (area) {
    app.shift.player.data.releases.FeatureArea.WHATS_NEW -> Icons.Filled.NewReleases
    app.shift.player.data.releases.FeatureArea.MENU -> Icons.Filled.MoreVert
    app.shift.player.data.releases.FeatureArea.PROFILE -> Icons.Filled.AccountCircle
    app.shift.player.data.releases.FeatureArea.SERVERS -> Icons.Filled.Dns
    app.shift.player.data.releases.FeatureArea.LISTEN_TOGETHER -> Icons.Filled.Groups
    app.shift.player.data.releases.FeatureArea.LYRICS -> Icons.Filled.Subtitles
    app.shift.player.data.releases.FeatureArea.AUDIO_OUTPUT -> Icons.Filled.Usb
    app.shift.player.data.releases.FeatureArea.CAR -> Icons.Filled.DirectionsCar
    app.shift.player.data.releases.FeatureArea.WATCH -> Icons.Filled.Watch
    app.shift.player.data.releases.FeatureArea.TV -> Icons.Filled.Tv
    app.shift.player.data.releases.FeatureArea.DOWNLOADS -> Icons.Filled.Download
    app.shift.player.data.releases.FeatureArea.SEARCH -> Icons.Filled.Search
    app.shift.player.data.releases.FeatureArea.REPLAY -> Icons.AutoMirrored.Filled.TrendingUp
    app.shift.player.data.releases.FeatureArea.SORT -> Icons.AutoMirrored.Filled.Sort
    app.shift.player.data.releases.FeatureArea.GESTURES -> Icons.Filled.Gesture
    app.shift.player.data.releases.FeatureArea.APPEARANCE -> Icons.Filled.Palette
    app.shift.player.data.releases.FeatureArea.SOUND -> Icons.Filled.GraphicEq
    app.shift.player.data.releases.FeatureArea.PLAYER -> Icons.Filled.PlayCircleFilled
    app.shift.player.data.releases.FeatureArea.HOME -> Icons.Filled.Home
    app.shift.player.data.releases.FeatureArea.LIBRARY -> Icons.Filled.LibraryMusic
    app.shift.player.data.releases.FeatureArea.SETTINGS -> Icons.Filled.Settings
    app.shift.player.data.releases.FeatureArea.OTHER -> Icons.Filled.AutoAwesome
}
