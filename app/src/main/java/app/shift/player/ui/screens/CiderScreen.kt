package app.shift.player.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.cider.CiderPairing
import app.shift.player.data.cider.CiderProblem
import app.shift.player.data.cider.CiderRemote
import app.shift.player.data.cider.CiderState
import app.shift.player.data.cider.ciderLinkUrl
import app.shift.player.data.cider.ciderPcUrl
import app.shift.player.data.settings.AppSettings
import app.shift.player.playback.PlayerDeepLink
import app.shift.player.ui.components.AlertAction
import app.shift.player.ui.components.AlertBody
import app.shift.player.ui.components.AlertButtons
import app.shift.player.ui.components.AlertHeader
import app.shift.player.ui.components.AlertScaffold
import app.shift.player.ui.components.PillTextField
import app.shift.player.ui.components.TextValueAlert
import app.shift.player.ui.components.rememberCodeScanner
import app.shift.player.ui.expressive.CardGap
import app.shift.player.ui.icons.SfIcons
import app.shift.player.ui.player.PlayerPlatform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** How Shift is connected to Cider, the desktop player. What it is playing is shown in Now Playing. */
@Composable
fun CiderScreen(
    onEditLink: () -> Unit,
    onPair: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val link by AppSettings.ciderLink.collectAsStateWithLifecycle()
    val pc by AppSettings.ciderPc.collectAsStateWithLifecycle()
    val output by PlayerPlatform.host.remoteOutput.collectAsStateWithLifecycle()
    val connected = CiderRemote.isConnected(link, pc)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        SettingsPageTitle("Cider")
        if (connected) {
            SettingsGroup(topSpacing = 0.dp) {
                SettingsRow(
                    icon = SfIcons.PlayCircle,
                    title = stringResource(R.string.cider_open_player),
                    // Not in a party: its music would stop for everybody.
                    enabled = output.available || output.active,
                    onClick = {
                        PlayerPlatform.host.selectRemoteOutput()
                        PlayerDeepLink.request()
                    },
                )
            }
        }
        SettingsGroup(
            footer = stringResource(R.string.cider_footer),
            topSpacing = if (connected) 26.dp else 0.dp,
        ) {
            SettingsRow(
                icon = SfIcons.MusicNote,
                title = stringResource(if (link.isEmpty()) R.string.cider_add_link else R.string.cider_edit_link),
                subtitle = stringResource(R.string.cider_link_subtitle),
                onClick = onEditLink,
            )
            CardGap()
            SettingsRow(
                icon = SfIcons.Tune,
                title = stringResource(R.string.cider_control),
                subtitle = if (pc == null) stringResource(R.string.cider_control_subtitle) else ciderPcStatus(),
                onClick = onPair,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** How the paired computer is doing, in the words of its row. */
@Composable
private fun ciderPcStatus(): String {
    val state by CiderRemote.state.collectAsStateWithLifecycle()
    val problem = (state as? CiderState.Failed)?.problem ?: state.pcProblem
    return stringResource(
        when (problem) {
            CiderProblem.NotPaired -> R.string.cider_pair_again
            CiderProblem.NotAllowed -> R.string.cider_scan_again
            CiderProblem.Unreachable -> R.string.cider_pc_away
            else -> if (state == CiderState.Loading) R.string.cast_device_connecting else R.string.connected
        },
    )
}

/** Where the public link is pasted, changed or removed. */
@Composable
fun CiderLinkAlert(onDismiss: () -> Unit) {
    BackHandler(onBack = onDismiss)
    val saved = AppSettings.ciderLink.value
    var input by remember { mutableStateOf(saved) }
    val url = ciderLinkUrl(input)
    TextValueAlert(
        title = "Cider",
        message = stringResource(
            if (input.isNotBlank() && url == null) R.string.cider_link_invalid else R.string.cider_link_message,
        ),
        placeholder = stringResource(R.string.cider_link_placeholder),
        value = input,
        onValueChange = { input = it },
        onSave = {
            if (url != null) {
                AppSettings.setCiderLink(url.toString())
                onDismiss()
            }
        },
        onDismiss = onDismiss,
        saveEnabled = url != null,
        onRemove = if (saved.isEmpty()) null else {
            {
                AppSettings.setCiderLink("")
                onDismiss()
            }
        },
    )
}

/** Where Shift is paired with, or parted from, the Cider on a computer. */
@Composable
fun CiderPairingAlert(onDismiss: () -> Unit) {
    BackHandler(onBack = onDismiss)
    val scope = rememberCoroutineScope()
    val scanner = rememberCodeScanner()
    val saved = AppSettings.ciderPc.value
    var address by remember { mutableStateOf(saved?.address.orEmpty()) }
    // What is being waited for, or what went wrong, in words.
    var waiting by remember { mutableStateOf<Int?>(null) }
    var failure by remember { mutableStateOf<Int?>(null) }
    val url = ciderPcUrl(address)
    val wrong = address.isNotBlank() && url == null
    // Leaving the alert cancels it, and with it the request to Cider.
    val attempt: (Int, suspend () -> CiderPairing?) -> Unit = { message, pair ->
        if (waiting == null) {
            failure = null
            waiting = message
            scope.launch {
                when (val result = pair()) {
                    is CiderPairing.Paired -> {
                        AppSettings.setCiderPc(result.pc)
                        onDismiss()
                    }
                    is CiderPairing.Failed -> failure = result.reason.message
                    null -> Unit
                }
                waiting = null
            }
        }
    }
    val pair: () -> Unit = {
        if (url != null) attempt(R.string.cider_pair_waiting) { CiderRemote.pair(url) }
    }
    AlertScaffold(onDismiss = onDismiss) {
        AlertHeader(
            title = stringResource(R.string.cider_control),
            message = stringResource(
                waiting ?: if (wrong) R.string.cider_address_invalid else failure ?: R.string.cider_pair_message,
            ),
            messageColor = if (waiting == null && (wrong || failure != null)) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        AlertBody {
            PillTextField(
                value = address,
                onValueChange = {
                    address = it
                    failure = null
                },
                placeholder = "192.168.1.20",
                enabled = waiting == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { pair() }),
            )
        }
        AlertButtons {
            if (saved != null) {
                AlertAction(
                    label = stringResource(R.string.remove),
                    emphasised = false,
                    destructive = true,
                    enabled = waiting == null,
                    onClick = {
                        AppSettings.setCiderPc(null)
                        onDismiss()
                    },
                    closes = true,
                )
            }
            AlertAction(label = stringResource(R.string.cancel), emphasised = false, onClick = onDismiss, closes = true)
            if (scanner != null) {
                AlertAction(
                    label = stringResource(R.string.cider_scan),
                    emphasised = address.isBlank(),
                    enabled = waiting == null,
                    onClick = {
                        attempt(R.string.cast_device_connecting) {
                            try {
                                scanner.scan()?.let { code ->
                                    CiderRemote.pairFromCode(code) { waiting = R.string.cider_pair_waiting }
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                failure = R.string.cider_scan_failed
                                null
                            }
                        }
                    },
                )
            }
            if (scanner == null || address.isNotBlank()) {
                AlertAction(
                    label = stringResource(R.string.cider_pair),
                    emphasised = true,
                    enabled = url != null && waiting == null,
                    onClick = pair,
                )
            }
        }
    }
}

private val CiderPairing.Reason.message: Int
    get() = when (this) {
        CiderPairing.Reason.Unreachable -> R.string.cider_pair_unreachable
        CiderPairing.Reason.NotApproved -> R.string.cider_pair_denied
        CiderPairing.Reason.Busy -> R.string.cider_pair_busy
        CiderPairing.Reason.WrongCode -> R.string.cider_wrong_code
    }
