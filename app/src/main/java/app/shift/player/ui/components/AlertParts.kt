package app.shift.player.ui.components

import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.SideEffect
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import app.shift.player.ui.expressive.ExpressiveSwitch
import app.shift.player.ui.expressive.pressShape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.settings.AppSettings
import kotlinx.coroutines.launch

/**
 * The app's alerts, in Material 3 Expressive: a large-cornered card that rises
 * in on the theme's own spring, a left-aligned headline, and pill buttons at its
 * foot that square up under a finger, the main one filled. Every alert in this
 * package is built from these parts.
 */

/** Material's dialog corner. */
internal val DIALOG_CORNER = 28.dp
private val DIALOG_MIN_WIDTH = 280.dp
private val DIALOG_MAX_WIDTH = 560.dp

/** Room inside the card's edges. */
internal val DIALOG_PADDING = 24.dp

/** An alert's button: a pill this tall at rest, with these corners while it is held. */
private val ALERT_BUTTON_HEIGHT = 44.dp
private val ALERT_BUTTON_PRESSED = 12.dp

/** Joined rows: large corners round the group, small ones between rows. */
private val ROW_OUTER = 20.dp
private val ROW_INNER = 4.dp

/**
 * The dim and the card every alert sits in. Tapping the dim is [onDismiss].
 * [scrollable] false is for an alert that scrolls a list of its own inside,
 * which a scrolling card can't hold.
 */
@Composable
internal fun AlertScaffold(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    // Rises in: the dim fades up as the card scales out of a slightly smaller
    // version of itself on the theme's spatial spring, the one the rest of the
    // app moves on, so retuning that retunes this. A plain fade with "Reduce
    // animation".
    val rise = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val leave = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        shown.animateTo(1f, if (reduceAnimation) tween(120, easing = LinearEasing) else rise)
    }
    // Leaving plays the same in reverse, quicker, before the caller takes the
    // alert away. If the alert is still here afterwards (an action that keeps
    // it open), it comes back up rather than staying invisible.
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val exit: (() -> Unit) -> Unit = { action ->
        if (!closing) {
            closing = true
            scope.launch {
                shown.animateTo(0f, if (reduceAnimation) tween(100, easing = FastOutLinearInEasing) else leave)
                action()
                closing = false
                shown.animateTo(1f, tween(120))
            }
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind { drawRect(SCRIM_COLOR.copy(alpha = SCRIM_COLOR.alpha * shown.value.coerceIn(0f, 1f))) }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                enabled = !closing,
                onClick = { exit(onDismiss) },
            )
            .padding(horizontal = 24.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = DIALOG_MIN_WIDTH, max = DIALOG_MAX_WIDTH)
                .fillMaxWidth()
                .graphicsLayer {
                    val p = shown.value
                    alpha = p.coerceIn(0f, 1f)
                    if (!reduceAnimation) {
                        val scale = 0.9f + 0.1f * p
                        scaleX = scale
                        scaleY = scale
                    }
                    // Nothing on it answers while it goes: a second tap would run twice.
                }
                .clip(RoundedCornerShape(DIALOG_CORNER))
                .drawBehind { drawRect(color) }
                // Swallows the tap before it reaches the dim, so touching the
                // card itself never dismisses it.
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {},
                )
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .then(if (closing) Modifier.swallowAlertTouches() else Modifier),
        ) {
            CompositionLocalProvider(LocalAlertExit provides exit) { content() }
        }
    }
}

/**
 * [AlertScaffold] in a window of its own: for a page that asks something
 * itself, whose place on screen ends under the top bar and the mini player.
 * Back plays its way out as a tap on the dim does.
 */
@Composable
internal fun AlertWindow(
    onDismiss: () -> Unit,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        // The scaffold draws its own flat scrim; the platform's would double it.
        SideEffect { window?.setDimAmount(0f) }
        AlertScaffold(onDismiss = onDismiss, scrollable = scrollable) {
            BackHandler(onBack = rememberAlertClose(onDismiss))
            content()
        }
    }
}

/**
 * Plays the alert's way out, then runs the action: for a button that closes
 * it (Cancel, OK, a choice). Null outside an [AlertScaffold].
 */
internal val LocalAlertExit = staticCompositionLocalOf<((() -> Unit) -> Unit)?> { null }

/** [action] after the alert has animated away, or at once outside one. */
@Composable
internal fun rememberAlertClose(action: () -> Unit): () -> Unit {
    val exit = LocalAlertExit.current
    return { if (exit != null) exit(action) else action() }
}

private fun Modifier.swallowAlertTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}

/**
 * The headline and the line under it, left-aligned as Material's dialogs are.
 * [messageColor] is for a message that is a result: a test that worked or failed.
 */
@Composable
internal fun AlertHeader(
    title: String,
    message: String? = null,
    messageColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = DIALOG_PADDING, end = DIALOG_PADDING, top = DIALOG_PADDING, bottom = 16.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        if (!message.isNullOrBlank()) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = messageColor,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

/** What sits between the header and the buttons: a field, a list. Inset to the header's edges. */
@Composable
internal fun AlertBody(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = DIALOG_PADDING),
        content = content,
    )
}

/**
 * The buttons at the foot of an alert, at its end edge, the main one last.
 * They wrap onto a second line where the labels are long, rather than
 * squeezing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlertButtons(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = DIALOG_PADDING - 8.dp, top = 12.dp, bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

/**
 * One of an alert's buttons, a pill that squares up while it is held, as the
 * app's other buttons do: [emphasised] filled for the main action, the rest as
 * text. [destructive] is red, and never filled, so it reads as a warning rather
 * than as the thing to press. Goes inside [AlertButtons].
 */
@Composable
internal fun AlertAction(
    label: String,
    emphasised: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    destructive: Boolean = false,
    /** The button puts the alert away (Cancel, OK, Done): it animates out first. */
    closes: Boolean = false,
) {
    val exit = LocalAlertExit.current
    val press: () -> Unit = if (closes && exit != null) ({ exit(onClick) }) else onClick
    val text: @Composable () -> Unit = {
        Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
    val interaction = remember { MutableInteractionSource() }
    val shape = pressShape(interaction, resting = ALERT_BUTTON_HEIGHT / 2, pressed = ALERT_BUTTON_PRESSED)
    if (emphasised && !destructive) {
        Button(
            onClick = press,
            enabled = enabled,
            modifier = Modifier.heightIn(min = ALERT_BUTTON_HEIGHT),
            shape = shape,
            interactionSource = interaction,
        ) { text() }
    } else {
        TextButton(
            onClick = press,
            enabled = enabled,
            modifier = Modifier.heightIn(min = ALERT_BUTTON_HEIGHT),
            shape = shape,
            interactionSource = interaction,
            colors = if (destructive) {
                ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            } else {
                ButtonDefaults.textButtonColors()
            },
        ) { text() }
    }
}

/**
 * A row of a choice list in an alert: label, an optional line under it, and a
 * tick at the end when [checked]. Rows join into one rounded group: [first]
 * and [last] say which corners are the group's.
 */
@Composable
internal fun AlertChoiceRow(
    label: String,
    detail: String?,
    checked: Boolean,
    onClick: () -> Unit,
    first: Boolean,
    last: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    labelMaxLines: Int = 2,
) {
    val top: Dp = if (first) ROW_OUTER else ROW_INNER
    val bottom: Dp = if (last) ROW_OUTER else ROW_INNER
    val fill = MaterialTheme.colorScheme.surfaceContainerHighest
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = if (last) 0.dp else 2.dp)
            .clip(RoundedCornerShape(top, top, bottom, bottom))
            .drawBehind { drawRect(fill) }
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { selected = checked }
            .heightIn(min = 56.dp)
            .padding(start = if (leading != null) 4.dp else 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f),
                maxLines = labelMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (checked) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.selected),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/**
 * A setting inside an alert: label, an optional line under it, and a switch at
 * the end. The whole row toggles. Rows join into one rounded group like
 * [AlertChoiceRow]'s: [first] and [last] say which corners are the group's.
 */
@Composable
internal fun AlertSwitchRow(
    label: String,
    detail: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    first: Boolean,
    last: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    val top: Dp = if (first) ROW_OUTER else ROW_INNER
    val bottom: Dp = if (last) ROW_OUTER else ROW_INNER
    val fill = MaterialTheme.colorScheme.surfaceContainerHighest
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = if (last) 0.dp else 2.dp)
            .clip(RoundedCornerShape(top, top, bottom, bottom))
            .drawBehind { drawRect(fill) }
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        ExpressiveSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
