package app.shift.player.ui.components

import app.shift.player.R

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** The ListenBrainz token, in the app's alert: a headline, a field, Cancel and Save. */
@Composable
fun ListenBrainzTokenAlert(
    tokenInput: String,
    onTokenInputChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertScaffold(onDismiss = onDismiss) {
        AlertHeader(
            title = stringResource(R.string.listenbrainz_token),
            message = stringResource(R.string.listenbrainz_token_description),
        )
        AlertBody {
            PillTextField(
                value = tokenInput,
                onValueChange = onTokenInputChange,
                placeholder = stringResource(R.string.api_token),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave() }),
            )
        }
        AlertButtons {
            AlertAction(label = stringResource(R.string.cancel), emphasised = false, onClick = onDismiss, closes = true)
            AlertAction(label = stringResource(R.string.save), emphasised = true, onClick = onSave)
        }
    }
}

/**
 * Manual token entry, for when the in-app login can't run — a WebView an OEM
 * has broken, or a token lifted from a desktop client.
 *
 * [error] carries back what the verification attempt said, because a token that
 * was mistyped or has expired is indistinguishable from one that works until
 * Discord is asked about it.
 */
@Composable
fun DiscordTokenAlert(
    tokenInput: String,
    onTokenInputChange: (String) -> Unit,
    error: String?,
    loading: Boolean,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertScaffold(onDismiss = onDismiss) {
        AlertHeader(
            title = stringResource(R.string.discord_token),
            message = error ?: stringResource(R.string.discord_token_description),
            messageColor = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AlertBody {
            PillTextField(
                value = tokenInput,
                onValueChange = onTokenInputChange,
                placeholder = stringResource(R.string.token),
                enabled = !loading,
                isPassword = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (tokenInput.isNotBlank()) onSave() }),
            )
        }
        AlertButtons {
            AlertAction(
                label = stringResource(R.string.cancel),
                emphasised = false,
                onClick = onDismiss,
                enabled = !loading,
                closes = true,
            )
            AlertAction(
                label = if (loading) stringResource(R.string.checking) else stringResource(R.string.save),
                emphasised = true,
                onClick = onSave,
                enabled = !loading && tokenInput.isNotBlank(),
            )
        }
    }
}

/**
 * One free-text presence field — an activity name, a button label.
 *
 * [message] is where the caller explains the field, including which `{...}`
 * variables it accepts, since that is the only place a user would find out.
 */
@Composable
fun TextValueAlert(
    title: String,
    message: String,
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    /** False greys Save out — for a field that isn't worth saving empty. */
    saveEnabled: Boolean = true,
    /** A third action beside Save and Cancel, for a value that can be cleared. */
    onRemove: (() -> Unit)? = null,
) {
    AlertScaffold(onDismiss = onDismiss) {
        AlertHeader(title = title, message = message)
        AlertBody {
            PillTextField(
                value = value,
                onValueChange = onValueChange,
                placeholder = placeholder,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave() }),
            )
        }
        AlertButtons {
            if (onRemove != null) {
                AlertAction(label = stringResource(R.string.remove), emphasised = false, destructive = true, onClick = onRemove, closes = true)
            }
            AlertAction(label = stringResource(R.string.cancel), emphasised = false, onClick = onDismiss, closes = true)
            AlertAction(label = stringResource(R.string.save), emphasised = true, onClick = onSave, enabled = saveEnabled)
        }
    }
}

/**
 * One field of a server editor: the value, its change handler, the hint, and
 * how the keyboard behaves on it. The last field always gets Done-to-save
 * while the rest advance with Next, which is what every editor below already
 * did by hand.
 */
data class EditorField(
    val value: String,
    val onChange: (String) -> Unit,
    val placeholder: String,
    val keyboardType: KeyboardType = KeyboardType.Text,
    val isPassword: Boolean = false,
)

/**
 * The shape every server editor in this app shares: a headline, the last test
 * result in place of the description, the fields, then Cancel, Test and Save —
 * plus an optional red Remove for an entry that can also be removed.
 */
@Composable
fun ServerEditorAlert(
    title: String,
    description: String,
    fields: List<EditorField>,
    /** What the last test said, or null before one has been run. */
    status: String?,
    statusIsGood: Boolean,
    testing: Boolean,
    /** Whether there is enough typed in to be worth testing or saving. */
    canSubmit: Boolean,
    onTest: () -> Unit,
    onSave: () -> Unit,
    removeLabel: String? = null,
    /** Offered only when there is something stored to remove. */
    onRemove: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    /** Settings drawn under the fields, such as a media server's switches. */
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    AlertScaffold(onDismiss = { if (!testing) onDismiss() }) {
        AlertHeader(
            title = title,
            message = status ?: description,
            messageColor = when {
                status == null -> MaterialTheme.colorScheme.onSurfaceVariant
                statusIsGood -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.error
            },
        )
        AlertBody {
            fields.forEachIndexed { index, field ->
                if (index > 0) Spacer(Modifier.height(8.dp))
                PillTextField(
                    value = field.value,
                    onValueChange = field.onChange,
                    placeholder = field.placeholder,
                    enabled = !testing,
                    isPassword = field.isPassword,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = field.keyboardType,
                        imeAction = if (index == fields.lastIndex) ImeAction.Done else ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (canSubmit && !testing) onSave() },
                    ),
                )
            }
            if (extra != null) {
                Spacer(Modifier.height(12.dp))
                extra()
            }
        }
        // Test sits beside Save: an address is worth checking before it is
        // stored. The row wraps where four labels don't fit on one line.
        AlertButtons {
            if (onRemove != null && removeLabel != null) {
                AlertAction(
                    label = removeLabel,
                    emphasised = false,
                    destructive = true,
                    onClick = onRemove,
                    enabled = !testing,
                    closes = true,
                )
            }
            AlertAction(
                label = stringResource(R.string.cancel),
                emphasised = false,
                onClick = onDismiss,
                enabled = !testing,
                closes = true,
            )
            AlertAction(
                label = if (testing) stringResource(R.string.testing) else stringResource(R.string.test),
                emphasised = false,
                onClick = onTest,
                enabled = canSubmit && !testing,
            )
            AlertAction(
                label = stringResource(R.string.save),
                emphasised = true,
                onClick = onSave,
                enabled = canSubmit && !testing,
            )
        }
    }
}

/**
 * One field of a hosted server editor: the saved value it opens with, the
 * hint, and how the keyboard behaves on it.
 */
data class FieldConfig(
    val initial: String,
    val placeholder: String,
    val keyboardType: KeyboardType = KeyboardType.Text,
    val isPassword: Boolean = false,
)

/**
 * A server editor that owns its own state: field values, the last test
 * result and the testing flag. The caller hands over fixed field configs
 * plus what test and save mean for those values, and gets back the same
 * frosted card as [ServerEditorAlert] — without the dozen remembered states
 * each host otherwise repeats.
 *
 * The configs are fixed per call site, so remembering once per opening is
 * sound; the host leaves composition on dismiss, which is when the next
 * opening starts over from the saved values.
 */
@Composable
fun ServerEditorHost(
    title: String,
    description: String,
    fields: List<FieldConfig>,
    canSubmit: (List<String>) -> Boolean,
    testFailedRes: Int,
    onTest: suspend (List<String>) -> Result<Unit>,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val states = remember { fields.map { mutableStateOf(it.initial) } }
    var status by remember { mutableStateOf<String?>(null) }
    var statusIsGood by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    val values = states.map { it.value }
    ServerEditorAlert(
        title = title,
        description = description,
        fields = fields.mapIndexed { index, field ->
            EditorField(
                value = states[index].value,
                onChange = { states[index].value = it; status = null },
                placeholder = field.placeholder,
                keyboardType = field.keyboardType,
                isPassword = field.isPassword,
            )
        },
        status = status,
        statusIsGood = statusIsGood,
        testing = testing,
        canSubmit = canSubmit(values),
        onTest = {
            testing = true
            status = null
            scope.launch {
                onTest(values).fold(
                    onSuccess = {
                        status = context.getString(R.string.connected)
                        statusIsGood = true
                    },
                    onFailure = {
                        status = context.getString(
                            testFailedRes,
                            it.message ?: context.getString(R.string.failed),
                        )
                        statusIsGood = false
                    },
                )
                testing = false
            }
        },
        onSave = { onSave(values) },
        onDismiss = onDismiss,
    )
}

/**
 * Edit one address: the Listen Together server, the signature service.
 *
 * The same frosted card every other alert in this app uses, rather than the
 * Material `AlertDialog` this replaced. That one put a filled `OutlinedTextField`
 * and a row of cramped text buttons in the middle of a screen where nothing
 * else looks like that, and it read as a stock widget dropped into somebody
 * else's design.
 *
 * [status] is the one thing here that no other alert in the file needs:
 * testing an address has *three* outcomes rather than the usual two, and "it
 * answered, but not with something this app can use" is the one worth reading
 * — so a result replaces the description in place, coloured by [statusIsGood].
 */
@Composable
fun AddressEditorAlert(
    title: String,
    description: String,
    urlValue: String,
    onUrlChange: (String) -> Unit,
    urlPlaceholder: String,
    /** What the last test said, or null before one has been run. */
    status: String?,
    statusIsGood: Boolean,
    testing: Boolean,
    /** Whether there is enough typed in to be worth testing or saving. */
    canSubmit: Boolean,
    onTest: () -> Unit,
    onSave: () -> Unit,
    /** Offered only for a source already stored — there is nothing to remove otherwise. */
    onRemove: (() -> Unit)?,
    /**
     * What [onRemove] is called, for the callers that are not removing a source.
     *
     * The party server's address wears this same card — one field, an address
     * to test, four stacked actions — and "Remove source" would be the one line
     * on it still talking about addons.
     */
    removeLabel: String? = null,
    onDismiss: () -> Unit,
) {
    ServerEditorAlert(
        title = title,
        description = description,
        fields = listOf(
            EditorField(
                value = urlValue,
                onChange = onUrlChange,
                placeholder = urlPlaceholder,
                keyboardType = KeyboardType.Uri,
            ),
        ),
        status = status,
        statusIsGood = statusIsGood,
        testing = testing,
        canSubmit = canSubmit,
        onTest = onTest,
        onSave = onSave,
        removeLabel = removeLabel ?: stringResource(R.string.remove_source),
        onRemove = onRemove,
        onDismiss = onDismiss,
    )
}

/**
 * A name clash mid-upload: the server already holds a file under the name a
 * track would land as.
 *
 * Three stacked outcomes rather than a yes/no — overwriting destroys the
 * server copy, so the non-destructive answer leads as the emphasised action.
 * [showApplyToAll] is only true mid-batch, where one answer can carry every
 * clash still queued behind this one.
 */
@Composable
fun WebDavConflictAlert(
    fileName: String,
    showApplyToAll: Boolean,
    applyToAll: Boolean,
    onApplyToAllChange: (Boolean) -> Unit,
    onOverwrite: () -> Unit,
    onKeepBoth: () -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertScaffold(onDismiss = onDismiss) {
        AlertHeader(
            title = stringResource(R.string.webdav_conflict_title, fileName),
            message = stringResource(R.string.webdav_conflict_message),
        )
        if (showApplyToAll) {
            AlertBody {
                AlertChoiceRow(
                    label = stringResource(R.string.webdav_apply_to_all),
                    detail = null,
                    checked = applyToAll,
                    onClick = { onApplyToAllChange(!applyToAll) },
                    first = true,
                    last = true,
                )
            }
        }
        // Keeping both leads, as the main action: overwriting destroys the server copy.
        AlertButtons {
            AlertAction(label = stringResource(R.string.webdav_skip), emphasised = false, onClick = onSkip, closes = true)
            AlertAction(label = stringResource(R.string.webdav_overwrite), emphasised = false, destructive = true, onClick = onOverwrite, closes = true)
            AlertAction(label = stringResource(R.string.webdav_keep_both), emphasised = true, onClick = onKeepBoth, closes = true)
        }
    }
}

/** A two-action confirmation, in the same alert as the rest of the app's. */
@Composable
fun ConfirmationAlert(
    title: String,
    description: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertScaffold(onDismiss = onDismiss) {
        AlertHeader(title = title, message = description)
        AlertButtons {
            AlertAction(label = stringResource(R.string.cancel), emphasised = false, onClick = onDismiss, closes = true)
            AlertAction(label = confirmLabel, emphasised = true, onClick = onConfirm, closes = true)
        }
    }
}

/**
 * [ConfirmationAlert] with nothing to confirm: a title, an explanation and
 * one OK. For telling the listener why something didn't happen, in the same
 * frosted shell as the rest, rather than in a system dialog that looks like
 * it belongs to another app.
 */
@Composable
fun InfoAlert(
    title: String,
    description: String,
    onDismiss: () -> Unit,
    /**
     * Opens the alert in a window of its own, above every other window.
     *
     * Needed whenever what prompted it can be on screen in another window: the
     * full player and the track menu are both bottom-sheet dialogs, and an
     * alert drawn in the activity's window opens *behind* them — found only
     * once the player was closed, long after the tap it was answering.
     */
    inOwnWindow: Boolean = false,
) {
    if (inOwnWindow) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            // The scaffold draws its own flat scrim; the platform's would double it.
            SideEffect { window?.setDimAmount(0f) }
            InfoAlertFrame(title, description, onDismiss)
        }
    } else {
        InfoAlertFrame(title, description, onDismiss)
    }
}

@Composable
private fun InfoAlertFrame(
    title: String,
    description: String,
    onDismiss: () -> Unit,
) {
    AlertScaffold(onDismiss = onDismiss) {
        AlertHeader(title = title, message = description)
        AlertButtons {
            AlertAction(label = stringResource(android.R.string.ok), emphasised = true, onClick = onDismiss, closes = true)
        }
    }
}

/**
 * Single-select list on joined rows, ticked like [LyricsSourcesDialog].
 *
 * Picking commits immediately and closes, so there is no Save action to reach
 * for; Cancel is the only one, and it's the dismiss.
 */
@Composable
fun <T> ChoiceAlert(
    title: String,
    message: String?,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    detail: (T) -> String? = { null },
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertScaffold(onDismiss = onDismiss) {
        AlertHeader(title = title, message = message)
        val exit = LocalAlertExit.current
        AlertBody {
            options.forEachIndexed { index, option ->
                AlertChoiceRow(
                    label = label(option),
                    detail = detail(option),
                    checked = option == selected,
                    // The tick moves, then the alert goes.
                    onClick = { if (exit != null) exit { onSelect(option) } else onSelect(option) },
                    first = index == 0,
                    last = index == options.lastIndex,
                )
            }
        }
        AlertButtons {
            AlertAction(label = stringResource(R.string.cancel), emphasised = false, onClick = onDismiss, closes = true)
        }
    }
}
