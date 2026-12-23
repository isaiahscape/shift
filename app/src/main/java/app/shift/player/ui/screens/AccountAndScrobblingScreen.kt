package app.shift.player.ui.screens

import app.shift.player.ui.expressive.CardGap
import app.shift.player.ui.icons.SfIcons
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.GraphicEq
import app.shift.player.ui.expressive.ExpressiveSwitch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.settings.AppSettings

@Composable
fun AccountAndScrobblingScreen(
    onOpenListenBrainzLogin: () -> Unit,
    onOpenDiscord: () -> Unit,
    onOpenCider: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val listenBrainzEnabled by AppSettings.listenBrainzEnabled.collectAsStateWithLifecycle()
    val listenBrainzToken by AppSettings.listenBrainzToken.collectAsStateWithLifecycle()
    val listenBrainzPrimaryArtistOnly by AppSettings.listenBrainzPrimaryArtistOnly.collectAsStateWithLifecycle()
    val ciderLink by AppSettings.ciderLink.collectAsStateWithLifecycle()
    val ciderPc by AppSettings.ciderPc.collectAsStateWithLifecycle()
    val discordToken by AppSettings.discordToken.collectAsStateWithLifecycle()
    val discordUsername by AppSettings.discordUsername.collectAsStateWithLifecycle()
    val discordRpcEnabled by AppSettings.discordRpcEnabled.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        SettingsPageTitle(stringResource(R.string.account_integrations))

        SettingsGroup(
            header = stringResource(R.string.rich_presence),
            footer = stringResource(R.string.rich_presence_footer),
            topSpacing = 0.dp,
        ) {
            SettingsRow(
                icon = ImageVector.vectorResource(R.drawable.ic_discord),
                title = "Discord",
                subtitle = when {
                    discordToken.isEmpty() -> stringResource(R.string.tap_to_connect)
                    !discordRpcEnabled -> stringResource(R.string.connected_presence_off)
                    discordUsername.isNotEmpty() -> stringResource(R.string.sharing_as, discordUsername)
                    else -> stringResource(R.string.sharing_listens)
                },
                onClick = onOpenDiscord,
            )
        }

        SettingsGroup(
            header = stringResource(R.string.scrobbling),
            footer = stringResource(R.string.scrobbling_footer),
        ) {
            SettingsRow(
                icon = SfIcons.Cloud,
                title = "ListenBrainz",
                subtitle = if (listenBrainzEnabled && listenBrainzToken.isNotBlank()) {
                    stringResource(R.string.connected)
                } else {
                    stringResource(R.string.enter_token_to_enable)
                },
                trailing = {
                    ExpressiveSwitch(
                        checked = listenBrainzEnabled && listenBrainzToken.isNotBlank(),
                        onCheckedChange = { checked ->
                            if (checked && listenBrainzToken.isBlank()) {
                                onOpenListenBrainzLogin()
                            } else {
                                AppSettings.setListenBrainzEnabled(checked)
                            }
                        },
                    )
                },
                onClick = onOpenListenBrainzLogin,
            )
            if (listenBrainzEnabled && listenBrainzToken.isNotBlank()) {
                CardGap()
                SettingsRow(
                    icon = SfIcons.GraphicEq,
                    title = stringResource(R.string.scrobble_primary_artist_only),
                    subtitle = stringResource(R.string.scrobble_primary_artist_only_subtitle),
                    trailing = {
                        ExpressiveSwitch(
                            checked = listenBrainzPrimaryArtistOnly,
                            onCheckedChange = AppSettings::setListenBrainzPrimaryArtistOnly,
                        )
                    },
                    onClick = { AppSettings.setListenBrainzPrimaryArtistOnly(!listenBrainzPrimaryArtistOnly) },
                )
            }
        }

        SettingsGroup(footer = stringResource(R.string.cider_footer)) {
            SettingsRow(
                icon = SfIcons.MusicNote,
                title = "Cider",
                subtitle = stringResource(if (ciderLink.isEmpty() && ciderPc == null) R.string.tap_to_connect else R.string.connected),
                onClick = onOpenCider,
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}

