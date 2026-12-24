<div align="center">
  <img src="docs/banner.png" alt="Shift" width="880" />
  <p>
    <a href="https://github.com/isaiahscape/shift/releases"><img src="https://img.shields.io/github/v/release/isaiahscape/shift?style=flat-square&color=E11D2E" alt="Latest Release" /></a>
    <a href="https://github.com/isaiahscape/shift/releases/tag/preview"><img src="https://img.shields.io/badge/Preview-Rolling%20APK-374151?style=flat-square" alt="Preview APK" /></a>
    <a href="https://t.me/thescapeofficial"><img src="https://img.shields.io/badge/Telegram-Channel-26A5E4?style=flat-square&logo=telegram&logoColor=white" alt="Telegram Channel" /></a>
    <a href="https://t.me/thescapecommunity"><img src="https://img.shields.io/badge/Telegram-Community-26A5E4?style=flat-square&logo=telegram&logoColor=white" alt="Telegram Community" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-F43F5E?style=flat-square" alt="License GPL-3.0" /></a>
    <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-1F2937?style=flat-square" alt="Android 8.0+" />
  </p>
  <p>
    <a href="#cider-connect">Cider Connect</a> · <a href="#features">Features</a> · <a href="#screenshots">Screenshots</a> · <a href="#download">Download</a> · <a href="#community">Community</a> · <a href="#build-from-source">Build</a> · <a href="#credits">Credits</a> · <a href="#license">License</a>
  </p>
</div>

<p align="center">
  <strong>Drop the needle, shift the mood.</strong><br />
  An open-source, bit-perfect Android music player for your own library and self-hosted servers.<br />
  Now with <a href="#cider-connect"><strong>Cider Connect</strong></a>: the music on your computer, from the phone in your hand.
</p>

## What Shift Is

Shift plays **your own music**: local files on your phone or DAP, SMB and WebDAV shares, and your own **Jellyfin** and **Plex** servers.

- No built-in online music catalogue and no streaming-service login (Plex sign-in is used only to discover your own servers).
- **Cider Connect** shows and controls the [Cider](https://cider.sh) app on your computer. That music plays on the computer, never through Shift.
- Optional, read-only artist and album metadata and animated covers are fetched without sign-in or tokens — never used for playback, search, or downloads — and can be turned off with one switch.
- Free and open-source under **GPL-3.0**, with no ads, no paywalls, and local backups that also restore exports from ReChord and BitChord.

## Cider Connect

Listen with [Cider](https://cider.sh), the desktop Apple Music client? Pick it as an output in Shift, and Now Playing becomes its remote.

- **In Now Playing** — Cider's song, cover, progress, and lyrics in the player layout you already use, and in the mini player. Your own queue waits where you left it.
- **Full control** — Play, pause, skip, seek, volume, shuffle, and repeat, plus Cider's queue: jump ahead, reorder, or remove songs.
- **Your Cider playlists** — Listed beside Shift's own in **Library → Playlists**. Tap a song and it plays on your computer.
- **Love it, or suggest less** — Rate the song or add it to your Apple Music library from the **⋯** menu.
- **Away from home** — Add your Cider public link to see what's playing from anywhere (display only).

**Set it up** (phone and computer on the same network):

1. In Cider, open **Settings → Connections → Legacy pairing** and create a LAN code.
2. In Shift, open **Settings → Account & integrations → Cider → Control Cider**, then scan the code or enter your computer's address.
3. In **Now Playing → Audio output**, choose **Cider**.

<sub>Shift talks straight to Cider over your home network, with no Shift account or server in between. The pairing is stored encrypted on your device and left out of backups. Cider's songs stay out of Shift's queue, history, and scrobbles. Shift is not affiliated with Cider.</sub>

## Screenshots

<table width="100%">
  <tr><th align="center" width="33%">Vinyl</th><th align="center" width="33%">Poster</th><th align="center" width="33%">Stage</th></tr>
  <tr>
    <td align="center"><img src="docs/screenshots/Screenshot%203.png" alt="Now Playing Vinyl layout" width="220" /></td>
    <td align="center"><img src="docs/screenshots/Screenshot%204.png" alt="Now Playing Poster layout with interactive lyrics" width="220" /></td>
    <td align="center"><img src="docs/screenshots/Screenshot%201.png" alt="Now Playing Stage layout" width="220" /></td>
  </tr>
</table>

<sub>Vinyl (black) and Poster inspired by <a href="https://github.com/realidkroo/Mochy-Music">Mochy Music</a>, whose Mix It editor Mix it is adapted from; Stage inspired by <a href="https://github.com/mornyeapp/Mornye">Mornye</a>. See <a href="CREDITS.md">CREDITS.md</a> for full attributions.</sub>

<details>
<summary><strong>More screenshots</strong></summary>

<table width="100%">
  <tr><th align="center" width="25%">Default</th><th align="center" width="25%">Lyrics</th><th align="center" width="25%">Home</th><th align="center" width="25%">Library</th></tr>
  <tr>
    <td align="center"><img src="docs/screenshots/Screenshot%202.png" alt="Now Playing Default layout" width="180" /></td>
    <td align="center"><img src="docs/screenshots/Screenshot%205.png" alt="Full-screen synced lyrics with romanization and translation" width="180" /></td>
    <td align="center"><img src="docs/screenshots/Screenshot%206.png" alt="Home screen" width="180" /></td>
    <td align="center"><img src="docs/screenshots/Screenshot%207.png" alt="Library screen" width="180" /></td>
  </tr>
  <tr><th align="center">Profile</th><th align="center">Replay</th><th align="center">About Shift</th><th align="center">What's new</th></tr>
  <tr>
    <td align="center"><img src="docs/screenshots/Screenshot%208.png" alt="Profile sheet" width="180" /></td>
    <td align="center"><img src="docs/screenshots/Screenshot%209.png" alt="Replay listening stats" width="180" /></td>
    <td align="center"><img src="docs/screenshots/Screenshot%2010.png" alt="About Shift and in-app updater" width="180" /></td>
    <td align="center"><img src="docs/screenshots/Screenshot%2011.png" alt="What's new release highlights" width="180" /></td>
  </tr>
</table>

</details>

## Features

### Audio & Direct USB DAC
- **Bit-perfect output** — Rebuilt Direct USB engine (`usbdac` / `libusb`) up to 32-bit/384 kHz and DSD/DST, Android 14+ USB, exclusive AAudio, and DAP hi-res PCM with gapless rate switching.
- **Dedicated USB DAC page** — UAC 2 & direct engine tuning in one place: queue profile (Low latency, Balanced, Low CPU), adaptive USB queue, cancel queued audio on seek, 32-bit container for 24-bit PCM, extended compatibility rules, and unverified clock readback.
- **IEM safety plug** — Customizable startup volume cap when granting exclusive USB access (on by default at 30%), optional long-session fade-down timer, and a toggle to keep playing over phone videos.
- **DSP & fidelity** — 12-band EQ, ReplayGain, live Fidelity Score, and honest bit-perfect status reporting that explains whenever anything touches the signal.

### Now Playing & Expressive UI
- **Four player layouts** — **Default**, **Vinyl** (16 finishes + tonearm), **Poster** (word-by-word lyrics + rim visualizer), and **Stage** (full-bleed edge-to-edge artwork, wavy seekbar, inline & full-screen synced lyrics, and optional diffuse background).
- **Per-layout customization** — Independent **Audio information** toggles (codec, bit depth, sample rate, and multichannel badge), **AMOLED black background** across all four layouts, and animated album covers with separate Wi-Fi / mobile data limits.
- **Floating bars & quick queue** — Cover-tinted floating navigation bar with standalone Search button, auto-hide while browsing, and a mini player with heart and slide-up reorderable queue sheet.
- **Adaptive everywhere** — Phone, landscape, tablet, DAP, Android TV (`:tv`), Wear OS (`:wearos`), and car layouts.

### Library, Network Shares & Self-Hosted Servers
- **Local hi-res indexing** — Multi-folder scanning across internal storage, SD cards, and USB drives, `.cue` sheet splitting, `.m3u8`/`.pls` playlists, tag editing, and split multi-artist support.
- **SMB & WebDAV** — Browse, stream, and download tracks straight from your own shares.
- **Jellyfin & Plex** — Direct original-file playback (FLAC stays FLAC), play count syncing, server playlists, and Jellyfin lyrics.
- **Artist & album info** — Biographies, photos, top songs, similar artists, album notes, release dates, labels, and missing-track lists — toggleable off in Settings.

### Lyrics & Replay
- **Word-by-word & synced lyrics** — Prefers online word-by-word lyrics with embedded lyrics as offline fallback, plus an in-menu provider picker.
- **Customization & tools** — Size, weight, alignment, glow, shadow, line count, album-color tinting, translation, auto-romanization, per-song & global offset, Auto-Sync, and lyrics share cards/videos.
- **On-device Replay** — Full-screen listening stats and stories stored locally on your device.

### Listen Together & On-Demand Add-Ons
- **Listen Together *(Experimental)*** — Stay in sync through a party server you choose **or** opt-in **peer-to-peer (iroh)** rooms using invite links and optional direct host audio streaming (including local, Jellyfin, and Plex tracks).
- **Lean base APK** — Heavy optional engines (**Automix** and **iroh** P2P networking) download on demand as add-on packs inside both Release and Preview builds.
- **Diffuse plugin *(optional)*** — Install the free, separate [Diffuse](https://github.com/isaiahscape/diffuse/releases) app and the cover's colors flow behind your lyrics and the Stage player (**Settings → Appearance → Fluid lyrics background**).

## Download

Get signed APKs from [Releases](https://github.com/isaiahscape/shift/releases) or test the latest rolling build from [Preview](https://github.com/isaiahscape/shift/releases/tag/preview) (built via [Preview APK workflow](https://github.com/isaiahscape/shift/actions/workflows/preview-apk.yml)).

| Build | Package | Notes |
| --- | --- | --- |
| **Release** (`prodRelease`) | `app.shift.player` | Signed production builds for daily listening |
| **Preview** (`devRelease`) | `app.shift.player.preview` | Rolling pre-release builds; installs side-by-side with Release |

Every APK is built directly from this repository, where complete **Corresponding Source** is freely available under **GNU GPL-3.0**.

## Community

- **Channel:** [@thescapeofficial](https://t.me/thescapeofficial) — release announcements and updates
- **Community chat:** [@thescapecommunity](https://t.me/thescapecommunity) — feedback, help, and discussion
- **Network:** Scape Collective, LLC. ([@thescapenetwork](https://t.me/thescapenetwork))

## Build from Source

Requires Android Studio, Android SDK, NDK `27.0.12077973`, and JDK 17 ([CONTRIBUTING.md](CONTRIBUTING.md) · [STANDARDS.md](docs/STANDARDS.md)).

```bash
./gradlew :app:assembleDevDebug      # Preview debug build
./gradlew :app:assembleProdRelease   # Signed release build (requires keystore.properties)
```

Module overview: `:app` (phone/tablet/DAP/car), `:shared` (KMP domain & networking), `:sharedUi` (Compose Multiplatform UI), `:tv` ([Android TV](tv/README.md)), `:wearos` ([Wear OS](wearos/README.md)), and `backend/` ([party server](backend/README.md)).

## Credits

Shift is developed independently. See **[CREDITS.md](CREDITS.md)** for attributions and **[NOTICE](NOTICE)** for third-party copyrights and licenses.

## License

Licensed as a whole under **GNU General Public License v3.0 (GPL-3.0)** — see [LICENSE](LICENSE), [NOTICE](NOTICE), and [AGPL-3.0](docs/licenses/AGPL-3.0.txt) (combined under GPLv3 Section 13).

- **Derivative Work:** Modified from [BitChord](https://github.com/kushagrasinghx/BitChord) (© BitChord / Kushagra Singh & contributors) by way of [ReChord](https://github.com/dabestakoh/ReChord) (© 2026 [@dabestakoh](https://github.com/dabestakoh) & contributors); Shift changes © 2026 [@isaiahscape](https://github.com/isaiahscape) & contributors.
- **Copyleft:** Free to use, study, share, and modify under GPL-3.0 while preserving credits, marking changes, and sharing Corresponding Source under GPL-3.0.
- **No Warranty:** Provided **"as is"**, without warranty of any kind.
- **Independence:** Not affiliated with YouTube, Google, Spotify, Apple, Cider, Qobuz, or any music service. Hosts no copyrighted media; users are responsible for local laws and service terms.

## Support

Shift is free and open-source forever. If you'd like to support development, you can buy me a coffee on Ko-fi:

<a href="https://ko-fi.com/isaiahscape"><img src="https://img.shields.io/badge/Ko--fi-Support%20Shift-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white" alt="Support Shift on Ko-fi" /></a>

---

<p align="center">
  <strong>삶</strong><br />
  Scape Collective, LLC. · <a href="https://t.me/thescapenetwork">@thescapenetwork</a>
</p>
