package app.shift.player.ui.expressive

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import app.shift.player.R
import app.shift.player.data.settings.AppSettings
import app.shift.player.playback.QueueShuffle
import app.shift.player.playback.SleepTimer
import app.shift.player.ui.components.sleepTimerCountdown
import app.shift.player.ui.haptics.Haptic
import app.shift.player.ui.haptics.rememberHaptics

/** What the joined buttons at the top of the player's own song menu do. */
internal class PlayerQuickActions(
    val onCycleRepeat: () -> Unit,
    val onToggleShuffle: () -> Unit,
    /** The next transition, or null while Automix is off. */
    val onAutomixOverview: (() -> Unit)?,
    /** Listening in a party whose host holds the controls. */
    val locked: Boolean,
)

private enum class Quick { REPEAT, SHUFFLE, CONTINUE, AUTOMIX, SLEEP }

private class QuickButton(
    val which: Quick,
    val icon: ImageVector,
    val label: String,
    /** On or off, or null for one that only opens something. */
    val on: Boolean?,
    val lit: Boolean = on == true,
    /** What it is set to, shown in place of the name while there is something to say. */
    val state: String? = null,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * Repeat, shuffle, carry on with the next album, the next mix and the sleep
 * timer, joined in one row. One of them is drawn out wide with its name on it:
 * the last one touched, and before that the first one that is on. Whatever is on
 * is in the lighter colour.
 */
@Composable
internal fun PlayerQuickRow(actions: PlayerQuickActions, onSleepTimer: () -> Unit, modifier: Modifier = Modifier) {
    val repeat by AppSettings.repeatMode.collectAsStateWithLifecycle()
    val shuffle by QueueShuffle.enabled.collectAsStateWithLifecycle()
    val continues by AppSettings.continueNextAlbum.collectAsStateWithLifecycle()
    val sleepAt by SleepTimer.deadline.collectAsStateWithLifecycle()
    val sleepAfterTrack by SleepTimer.afterTrack.collectAsStateWithLifecycle()

    val buttons = buildList {
        add(
            QuickButton(
                which = Quick.REPEAT,
                icon = if (repeat == Player.REPEAT_MODE_ONE) MenuIcons.RepeatOne else MenuIcons.Repeat,
                label = stringResource(R.string.repeat),
                on = repeat != Player.REPEAT_MODE_OFF,
                enabled = !actions.locked,
                onClick = actions.onCycleRepeat,
            ),
        )
        add(
            QuickButton(
                which = Quick.SHUFFLE,
                icon = MenuIcons.Shuffle,
                label = stringResource(R.string.shuffle),
                on = shuffle,
                enabled = !actions.locked,
                onClick = actions.onToggleShuffle,
            ),
        )
        add(
            QuickButton(
                which = Quick.CONTINUE,
                icon = MenuIcons.Infinity,
                label = stringResource(R.string.continue_next_album_short),
                on = continues,
                enabled = !actions.locked,
                onClick = { AppSettings.setContinueNextAlbum(!continues) },
            ),
        )
        actions.onAutomixOverview?.let { open ->
            add(
                QuickButton(
                    which = Quick.AUTOMIX,
                    icon = MenuIcons.Waveform,
                    label = stringResource(R.string.mix_it),
                    on = null,
                    onClick = open,
                ),
            )
        }
        add(
            QuickButton(
                which = Quick.SLEEP,
                icon = MenuIcons.SleepTimer,
                label = stringResource(R.string.sleep_timer),
                state = sleepTimerCountdown() ?: stringResource(R.string.after_this_song).takeIf { sleepAfterTrack },
                on = null,
                lit = sleepAt != null || sleepAfterTrack,
                onClick = onSleepTimer,
            ),
        )
    }

    var touched by remember { mutableStateOf<Quick?>(null) }
    val firstOn = remember { buttons.firstOrNull { it.lit }?.which ?: Quick.CONTINUE }
    val wide = touched ?: firstOn

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val shared = maxWidth - GroupGap * (buttons.size - 1)
        val wideWidth = shared * ((1f + WIDER) / (buttons.size + WIDER))
        val labelRoom = (wideWidth - ICON - LABEL_GAP - BUTTON_PADDING * 2).coerceAtLeast(0.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(GroupGap)) {
            buttons.forEachIndexed { index, button ->
                QuickButtonView(
                    button = button,
                    wide = button.which == wide,
                    resting = rowCorners(index, buttons.size),
                    labelRoom = labelRoom,
                    onTouched = { touched = button.which },
                )
            }
        }
    }
}

/** How much more of the row the wide button takes than each of the others. */
private const val WIDER = 1.9f
private val QUICK_HEIGHT = 56.dp
private val ICON = 24.dp
private val LABEL_GAP = 8.dp
private val BUTTON_PADDING = 10.dp

@Composable
private fun RowScope.QuickButtonView(
    button: QuickButton,
    wide: Boolean,
    resting: Corners,
    labelRoom: Dp,
    onTouched: () -> Unit,
) {
    val colors = menuColors()
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val width by animateFloatAsState(
        targetValue = if (wide) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "quickWidth",
    )
    val lit by animateFloatAsState(
        targetValue = if (button.lit) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "quickLit",
    )
    // The spring passes both ends, and a corner or a share of the row can't.
    val round = width.coerceIn(0f, 1f)
    val corners = Corners(
        topStart = lerp(resting.topStart, GroupOuter, round),
        topEnd = lerp(resting.topEnd, GroupOuter, round),
        bottomEnd = lerp(resting.bottomEnd, GroupOuter, round),
        bottomStart = lerp(resting.bottomStart, GroupOuter, round),
    )
    Row(
        modifier = Modifier
            .weight((1f + WIDER * width).coerceAtLeast(0.5f))
            .height(QUICK_HEIGHT)
            .clip(pressShape(interaction, corners, pressed = 14.dp))
            .drawBehind {
                drawRect(lerp(colors.value.raised, colors.value.pill, lit))
            }
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                enabled = button.enabled,
                role = if (button.on != null) Role.Switch else Role.Button,
                onClick = {
                    haptics.play(
                        when (button.on) {
                            null -> Haptic.Tap
                            true -> Haptic.ToggleOff
                            false -> Haptic.ToggleOn
                        },
                    )
                    onTouched()
                    button.onClick()
                },
            )
            .semantics(mergeDescendants = true) {
                contentDescription = button.label
                button.state?.let { stateDescription = it }
                button.on?.let { toggleableState = ToggleableState(it) }
            }
            .alpha(if (button.enabled) 1f else 0.4f),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = rememberVectorPainter(button.icon),
            tint = { if (lit > 0.5f) colors.value.onPill else colors.value.content },
            contentDescription = null,
            modifier = Modifier.size(ICON),
        )
        if (round > 0f) {
            Text(
                text = button.state ?: button.label,
                color = { if (lit > 0.5f) colors.value.onPill else colors.value.content },
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    // Laid out at the size it ends at and uncovered as the button
                    // opens, so the name is never cut short on its way in.
                    .layout { measurable, _ ->
                        val text = measurable.measure(Constraints(maxWidth = labelRoom.roundToPx()))
                        val gap = LABEL_GAP.roundToPx()
                        layout(((text.width + gap) * round).toInt(), text.height) {
                            text.placeRelative((gap * round).toInt(), 0)
                        }
                    }
                    .graphicsLayer { alpha = round },
            )
        }
    }
}
