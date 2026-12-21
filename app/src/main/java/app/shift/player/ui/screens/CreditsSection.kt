package app.shift.player.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import app.shift.player.ui.expressive.CardGap
import app.shift.player.data.ProjectLinks

private data class CreditEntry(
    val title: String,
    val license: String?,
    val description: String,
    val url: String? = null,
)

private val FOUNDATION_CREDITS = listOf(
    CreditEntry(
        title = "BitChord",
        license = "GPL-3.0",
        description = "By Kushagra Singh (@kushagrasinghx) and contributors, including the Android TV module by Nithyanantha. The code foundation of this app.",
        url = "https://github.com/kushagrasinghx/BitChord",
    ),
    CreditEntry(
        title = "ReChord",
        license = "GPL-3.0",
        description = "By @dabestakoh and contributors. Modified from BitChord. Shift is a modified version of ReChord, changed in 2026 by @isaiahscape and contributors under GNU GPL-3.0.",
        url = "https://github.com/dabestakoh/ReChord",
    ),
    CreditEntry(
        title = "Upstream Contributors (MAINTAINERS)",
        license = null,
        description = "Full list of BitChord and ReChord maintainers and contributors.",
        url = ProjectLinks.MAINTAINERS,
    ),
    CreditEntry(
        title = "Support BitChord",
        license = null,
        description = "Consider starring or supporting the BitChord project.",
        url = "https://github.com/kushagrasinghx/BitChord#support",
    ),
    CreditEntry(
        title = "Support ReChord",
        license = null,
        description = "Buy @dabestakoh, the developer of ReChord, a coffee.",
        url = "https://buymeacoffee.com/dabestakoh",
    ),
)

private val INSPIRATION_CREDITS = listOf(
    CreditEntry(
        title = "Mochy Music",
        license = "GPL-3.0",
        description = "By @realidkroo. Original design inspiration for the Vinyl (black) and Poster Now Playing skin concepts, and the Mix it transition editor, adapted from its Mix It.",
        url = "https://github.com/realidkroo/Mochy-Music",
    ),
    CreditEntry(
        title = "Diffuse",
        license = null,
        description = "Fluid live wallpaper, originally created by JustZht. Where the Diffuse app is installed it draws the fluid lyrics background. The connection follows the one Flick (MIT, moss-apps) uses.",
        url = ProjectLinks.DIFFUSE_RELEASES,
    ),
    CreditEntry(
        title = "Flick",
        license = "MIT",
        description = "By @ultraelectronica and contributors. Design inspiration for the Home dashboard.",
        url = "https://github.com/moss-apps/Flick",
    ),
    CreditEntry(
        title = "Cider",
        license = null,
        description = "By the Cider Collective. UI design inspiration for the player bar and queue. Shift uses no Cider code or assets.",
        url = "https://cider.sh",
    ),
    CreditEntry(
        title = "Auris",
        license = "GPL-3.0",
        description = "By @OreoMuncher45. Behavioral inspiration and adapted utilities for the Audio Fidelity UI & score, skeleton loading, and startup optimization.",
        url = "https://github.com/OreoMuncher45/Auris",
    ),
)

private val ADAPTED_PROJECT_CREDITS = listOf(
    CreditEntry(
        title = "usbdac",
        license = "GPL-3.0-only",
        description = "By John Neerdael (@johnneerdael) and contributors. The Direct USB DAC engine behind Shift's bit-perfect USB playback, hardware volume and DSD; the reason USB DACs work properly in Shift.",
        url = "https://github.com/johnneerdael/usbdac",
    ),
    CreditEntry(
        title = "Mornye",
        license = "LGPL-3.0-only",
        description = "© 2026 zarzet. Bit-perfect USB DAC and exclusive AAudio output.",
        url = "https://github.com/mornyeapp/Mornye",
    ),
    CreditEntry(
        title = "Echo Music",
        license = "GPL-3.0",
        description = "Used in earlier versions. Liquid Glass integration and floating navigation bar.",
        url = "https://github.com/EchoMusicApp/Echo-Music",
    ),
    CreditEntry(
        title = "Kyant0/backdrop",
        license = "Apache-2.0",
        description = "© 2025 Kyant0. Backdrop engine behind the frosted menus in Now Playing.",
        url = "https://github.com/Kyant0/backdrop",
    ),
    CreditEntry(
        title = "compose-floating-tab-bar",
        license = "Apache-2.0 · MIT",
        description = "Used in earlier versions. By elyesmansour. Floating tab bar component (with GlassSelectionPill © 2025 Ahmed Gamil, MIT).",
        url = "https://github.com/elyesmansour/compose-floating-tab-bar",
    ),
    CreditEntry(
        title = "AutoMix",
        license = "AGPL-3.0 · §13",
        description = "© 2026 David Finnegan. LoopMix and smart transition audio analysis (combined under GPLv3 Section 13).",
        url = "https://github.com/heydavidf/automix",
    ),
    CreditEntry(
        title = "Orchard",
        license = "AGPL-3.0 · §13",
        description = "© 2026 SFG545. Track analysis and transition planning (combined under GPLv3 Section 13).",
        url = "https://github.com/SFG5453/Orchard",
    ),
    CreditEntry(
        title = "Convx",
        license = "GPL-3.0",
        description = "By cosmictaserdev-creator. iOS-style list overscroll.",
        url = "https://github.com/cosmictaserdev-creator/Convx",
    ),
)

private val NATIVE_AND_ASSET_CREDITS = listOf(
    CreditEntry(
        title = "Signalsmith Stretch",
        license = "MIT",
        description = "Audio time-stretching and pitch-shifting DSP by Signalsmith Audio.",
        url = "https://github.com/Signalsmith-Audio/signalsmith-stretch",
    ),
    CreditEntry(
        title = "Signalsmith Linear",
        license = "MIT",
        description = "Linear DSP and FFT utilities by Signalsmith Audio.",
        url = "https://github.com/Signalsmith-Audio/linear",
    ),
    CreditEntry(
        title = "Oboe",
        license = "Apache-2.0",
        description = "High-performance native Android audio library by Google.",
        url = "https://github.com/google/oboe",
    ),
    CreditEntry(
        title = "libusb",
        license = "LGPL-2.1+",
        description = "Userspace USB access for Direct USB DAC audio.",
        url = "https://github.com/libusb/libusb",
    ),
    CreditEntry(
        title = "DSD-Nexus / FFmpeg DST",
        license = "LGPL-2.1+",
        description = "DSD and DST lossless audio decoder.",
        url = "https://github.com/wichers/dsd-nexus",
    ),
    CreditEntry(
        title = "am-lyrics",
        license = null,
        description = "By binimum. Synced lyrics animation reference.",
        url = "https://github.com/binimum/am-lyrics",
    ),
    CreditEntry(
        title = "Vazirmatn Font",
        license = "SIL OFL 1.1",
        description = "Open-source typeface bundled for Persian and Arabic script support.",
        url = null,
    ),
)

private val LICENSE_AND_SOURCE_CREDITS = listOf(
    CreditEntry(
        title = "Shift Source Code",
        license = "GPL-3.0",
        description = "Complete Corresponding Source freely available on GitHub.",
        url = ProjectLinks.REPOSITORY,
    ),
    CreditEntry(
        title = "GNU General Public License v3.0",
        license = null,
        description = "Read the full GPL-3.0 license text.",
        url = ProjectLinks.LICENSE,
    ),
    CreditEntry(
        title = "Full NOTICE File",
        license = null,
        description = "Detailed third-party copyright and license notices.",
        url = ProjectLinks.NOTICE,
    ),
)

@Composable
internal fun CreditsSection() {
    val uriHandler = LocalUriHandler.current
    val safeOpen: (String) -> Unit = { url -> runCatching { uriHandler.openUri(url) } }

    CreditGroup(header = "Code foundation", entries = FOUNDATION_CREDITS, onOpenUrl = safeOpen, topSpacing = 0.dp)
    CreditGroup(header = "Design & feature inspirations", entries = INSPIRATION_CREDITS, onOpenUrl = safeOpen)
    CreditGroup(header = "Adapted open-source projects", entries = ADAPTED_PROJECT_CREDITS, onOpenUrl = safeOpen)
    CreditGroup(header = "Native audio, decoders & fonts", entries = NATIVE_AND_ASSET_CREDITS, onOpenUrl = safeOpen)
    CreditGroup(
        header = "License & source code",
        entries = LICENSE_AND_SOURCE_CREDITS,
        onOpenUrl = safeOpen,
        footer = "Shift is free software licensed under GNU GPL-3.0, provided \"as is\" without warranty of any kind. Not affiliated with YouTube, Google, Spotify, Apple, or Qobuz.",
    )
}

@Composable
private fun CreditGroup(
    header: String,
    entries: List<CreditEntry>,
    onOpenUrl: (String) -> Unit,
    footer: String? = null,
    topSpacing: androidx.compose.ui.unit.Dp = 26.dp,
) {
    SettingsGroup(header = header, footer = footer, topSpacing = topSpacing) {
        entries.forEachIndexed { index, entry ->
            if (index > 0) CardGap()
            val displayTitle = if (entry.license != null) "${entry.title} (${entry.license})" else entry.title
            SettingsRow(
                title = displayTitle,
                subtitle = entry.description,
                titleMaxLines = 2,
                onClick = entry.url?.let { url -> { onOpenUrl(url) } },
            )
        }
    }
}
