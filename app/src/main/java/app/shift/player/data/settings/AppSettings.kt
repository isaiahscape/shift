package app.shift.player.data.settings

import app.shift.player.data.cider.CiderPc
import app.shift.player.data.cider.ciderPcUrl
import app.shift.player.data.metadata.applemusic.AppleMusicRepository
import app.shift.player.data.LegacyNames
import app.shift.player.data.webdav.update
import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import androidx.media3.common.Player
import app.shift.player.auth.AuthStore
import app.shift.player.data.scrobbling.ScrobbleRetry
import app.shift.player.data.lyrics.LyricsSource
import app.shift.player.download.DownloadPathTemplate
import app.shift.player.playback.AutoMixVisualFeed
import app.shift.player.playback.EqLayout
import app.shift.player.playback.EqualizerPreset
import app.shift.player.playback.smart.AutomixPack
import app.shift.player.playback.smart.MixItCodec
import app.shift.player.playback.smart.MixItPair
import app.shift.player.playback.smart.MixItPairs
import app.shift.player.playback.smart.MixItShape
import app.shift.player.ui.player.AutoMixArtworkPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File


enum class DownloadSaveMode {
    MUSIC,
    CUSTOM,
    PRIVATE,
}

/**
 * PCM format requested from Media3's AudioTrack sink.
 *
 * FLOAT_32 is not a cosmetic "hi-res" switch: it makes Media3 convert
 * high-resolution integer PCM to IEEE-754 float and configure AudioTrack for
 * PCM_FLOAT. Android may still route/resample it according to the selected
 * output device, which is why the player exposes the negotiated format.
 */
enum class OutputPcmMode(val label: String) {
    AUTO("Auto"),
    PCM_16("16-bit PCM"),
    FLOAT_32("32-bit float"),
}

/**
 * Which exclusive output, if any, a track is sent to unchanged. Declared in
 * the order the settings picker lists them; persisted by name, so the order
 * can change freely.
 *
 * Bit-perfect output bypasses the equalizer, loudness normalization,
 * crossfade, Automix, playback speed and software volume: any of them would
 * change the samples. Volume belongs to the DAC.
 *
 * See [app.shift.player.playback.audio.bitperfect.BitPerfectOutput].
 */
/** Preferred output driver for wired headphone / DAP built-in jacks. */
enum class WiredHiResDriver {
    /** Automatically uses AAudio Exclusive or Direct Hi-Res PCM when supported. */
    AUTO,

    /** Skips exclusive/direct and uses standard AudioTrack with full 32-bit float precision. */
    STANDARD_AUDIO_TRACK,
}

enum class BitPerfectMode {
    OFF,

    /**
     * Shift plays to the DAC itself, through the usbdac library: any Android version,
     * volume set on the DAC itself. Requires USB permission.
     */
    USB_DIRECT,

    /** An AAudio exclusive stream to a built-in DAC, for digital audio players. */
    DAP_EXCLUSIVE,

    /** Android 14's bit-perfect mixer for a USB DAC. */
    USB_ANDROID,
}

/**
 * What to keep when a track is saved to the device.
 *
 * Deliberately not [AudioQuality]. That enum budgets a *stream*, and is priced
 * per hour because the same bytes are spent again on every replay. A download is
 * the opposite trade — paid for once, kept, played from disk forever after — so
 * the figure that decides it is what one track costs, and the rung worth
 * defaulting to is the top one rather than the cheap one.
 *
 * [LOSSLESS] has no streaming counterpart: it is the only rung that asks a
 * configured source for its bit-exact file to keep as a file on disk.
 */
enum class DownloadQuality(
    /** Ceiling asked of the source. [Int.MAX_VALUE] means "whichever rendition is best". */
    val maxKbps: Int,
    val label: String,
    val detail: String,
    /** Roughly what one four-minute track costs at this rung, sans unit context. */
    val perTrack: String,
    /** Whether a source's bit-exact file is worth keeping, or a transcode will do. */
    val keepsLossless: Boolean,
) {
    STANDARD(128, "Standard", "~128 kbps Opus · fits more on the device", "~4 MB", false),
    HIGH(Int.MAX_VALUE, "High", "Best audio on offer; source quality first", "~8 MB", false),
    LOSSLESS(
        Int.MAX_VALUE,
        "Lossless",
        "Bit-exact if a source has it, best Opus if not",
        "~35 MB",
        true,
    ),
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"), LIGHT("Light"), DARK("Dark")
}

/** What the app stands on outside Now Playing: tinted surfaces, or pure black and white, where only an album keeps its cover's colour. */
enum class AppBackground { COLOURFUL, BLACK_AND_WHITE }

/** Where the app's accent colour comes from. [WALLPAPER] needs Android 12. */
enum class AppAccent { WALLPAPER, SHIFT, BLACK_AND_WHITE }

/**
 * The saved theme and background as they read today. AMOLED used to be a theme
 * of its own; it is Dark on a black and white background now, and a background
 * picked since is left alone. Null when there is nothing to rewrite.
 */
internal fun migratedAmoledTheme(theme: String?, background: String?): Pair<ThemeMode, AppBackground>? =
    if (theme != "AMOLED") {
        null
    } else {
        ThemeMode.DARK to (AppBackground.entries.firstOrNull { it.name == background } ?: AppBackground.BLACK_AND_WHITE)
    }

/** The accent saved as [stored], or the phone's default: its wallpaper where it can offer one. */
internal fun accentOrDefault(stored: String?, hasWallpaperColours: Boolean): AppAccent {
    val name = if (stored == LegacyNames.ACCENT) AppAccent.SHIFT.name else stored
    val saved = AppAccent.entries.firstOrNull { it.name == name }
    return when {
        saved == null -> if (hasWallpaperColours) AppAccent.WALLPAPER else AppAccent.SHIFT
        // Restored from a newer phone onto one that has no wallpaper colours.
        saved == AppAccent.WALLPAPER && !hasWallpaperColours -> AppAccent.SHIFT
        else -> saved
    }
}

/** The skin saved as [stored], or Vinyl for whoever never picked one. */
internal fun layoutOrDefault(stored: String?): NowPlayingLayout =
    NowPlayingLayout.entries.firstOrNull { it.name == stored } ?: NowPlayingLayout.VINYL

/** Whether Shift holds the screen awake beyond Android's normal display timeout. */
enum class KeepScreenOnMode {
    OFF, NOW_PLAYING, ALWAYS
}

/**
 * How the app's Google Sans Flex is set. [DEFAULT] draws each weight one cut
 * lighter and spaces it to Apple Music's own screens; [LEGACY] is the cut the
 * app shipped with before that, every weight its own and spaced tight.
 */
enum class AppFont { DEFAULT, LEGACY }

/**
 * Which of the equaliser's two tabs is driving the sound.
 *
 * One at a time rather than both at once: they are two ways of describing the
 * same curve, and summing them would mean a tone pad sitting at dead centre
 * still quietly altering whatever the sliders said.
 */
enum class EqualizerMode {
    /** The tone pad: tilt, contour, and how wide each is. */
    DYNAMIC,

    /** Seven sliders and a preset list. */
    MANUAL,
}

/** Stable persisted ordering for each on-device music library. */
enum class LocalMusicSort {
    TITLE_ASC,
    TITLE_DESC,
    DATE_ADDED,
    DATE_ADDED_OLDEST,
    DATE_MODIFIED,
    DATE_MODIFIED_OLDEST,
    ARTIST_ASC,
    ARTIST_DESC,
    ALBUM_ASC,
    ALBUM_DESC,
    GENRE_ASC,
    GENRE_DESC,
    YEAR_DESC,
    YEAR_ASC,
    DURATION_DESC,
    DURATION_ASC,
    FILENAME_ASC,
    FILENAME_DESC,
    SAMPLE_RATE_DESC,
    SAMPLE_RATE_ASC,
    TRACK_NUMBER_ASC,
    TRACK_NUMBER_DESC,
    TRACK_COUNT_DESC,
    TRACK_COUNT_ASC,
}

/** Whether Local Music uses the A–Z letter index rail or a continuous fast scroll bar. */
enum class LibraryScrollStyle {
    ALPHABET,
    SCROLL_BAR,
}

/** Whether Local Music's root view shows the category list or classic horizontal tab pills. */
enum class LocalMusicLayout {
    HUB,
    TABS,
}

/** ReplayGain normalization strategy for local files carrying RG tags (bypassed during Bit-Perfect output). */
enum class ReplayGainMode {
    OFF,
    TRACK,
    ALBUM,
    SMART,
}

/** Whether Local Music has been configured and how it scans storage. */
enum class LocalMusicScanMode {
    NOT_CONFIGURED,
    ALL_FOLDERS,
    SPECIFIC_FOLDERS,
}

/** Whether direct legacy/external filesystem scanning runs alongside MediaStore and SAF. */
enum class LocalLegacyScanMode {
    AUTO,
    ENABLED,
    DISABLED,
}

/** One user-selected or excluded folder for Local Music scanning. */
@Serializable
data class LocalScanFolder(
    /** SAF tree URI string when [isTreeUri] is true, or canonical absolute path otherwise. */
    val id: String,
    val isTreeUri: Boolean,
    val label: String,
    val includeSubfolders: Boolean = true,
)

/** App-only metadata override for formats without safe in-place tag writers (WAV/AIFF/WV/APE/DSF). */
@Serializable
data class LocalTagOverride(
    val title: String? = null,
    val artist: String? = null,
    val albumName: String? = null,
    val albumArtist: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val genre: String? = null,
    val year: Int? = null,
    val customArtworkPath: String? = null,
    val preferEmbeddedCover: Boolean = false,
)

/**
 * Ordering for the track list on an album or playlist page — the same idea as
 * the Downloads folder's sort, with a date option for the one thing a
 * catalogue row can still be dated by: the position it sits at. A playlist's
 * running order is the order songs were added in, each addition at the
 * foot, so read backwards it *is* a date order, newest first.
 * DetailScreen.kt holds the sort itself. Persisted app-wide rather than per
 * page: one choice, kept until the user makes another.
 */
enum class SongSort {
    DEFAULT,

    /**
     * By the file's own track-number tag — only offered on a page whose rows
     * carry one, which in practice means an album off the device's files.
     */
    TRACK_NUMBER,
    TITLE_ASC,
    TITLE_DESC,
    ARTIST_ASC,
    ARTIST_DESC,
    ALBUM_ASC,
    ALBUM_DESC,
    GENRE_ASC,
    GENRE_DESC,
    YEAR_DESC,
    YEAR_ASC,
    DATE_ADDED_ASC,
    DATE_ADDED_DESC,
    DATE_MODIFIED_ASC,
    DATE_MODIFIED_DESC,
    DURATION_DESC,
    DURATION_ASC,
    FILENAME_ASC,
    FILENAME_DESC,
    SAMPLE_RATE_DESC,
    SAMPLE_RATE_ASC,
}

/**
 * App settings, backed by SharedPreferences and exposed as flows.
 *
 * PlaybackService runs in the same process as the UI, so it observes these
 * same flows and applies changes to the live ExoPlayer instance immediately —
 * no restart, no rebinding.
 */
object AppSettings {

    private lateinit var prefs: SharedPreferences

    /** Only for the Discord, WebDAV and SMB secrets — everything else on here is plain prefs. */
    private lateinit var authStore: AuthStore

    /**
     * Quality ceilings, one per kind of connection — the point of the split is
     * that Wi-Fi can stay on Lossless while mobile data is capped. Both
     * default to Lossless; the mobile plan is the user's to budget, not ours
     * to assume.
     */
    val audioQualityWifi = MutableStateFlow(AudioQuality.LOSSLESS)
    val audioQualityCellular = MutableStateFlow(AudioQuality.LOSSLESS)

    /**
     * What a saved file should be, answered on its own terms.
     *
     * Kept apart from the two ceilings above on purpose. Those are about what
     * this minute's connection costs, and a download outlives the minute it was
     * started in — capping a permanent file at whichever network happened to be
     * in hand bakes a temporary decision into a lasting artefact, and the
     * reverse (a High ceiling on Wi-Fi implying 35MB FLACs of everything) is
     * just as wrong in the other direction.
     *
     * Data spend on a download is [wifiOnlyDownloads]' problem, not this
     * setting's, which is what lets this one be purely about the file.
     *
     * Defaults to [DownloadQuality.LOSSLESS] because that is what the download
     * path already did on an uncapped connection, and [migrateDownloadQuality]
     * keeps it that way for the people it didn't.
     */
    val downloadQuality = MutableStateFlow(DownloadQuality.LOSSLESS)

    /**
     * Refuse to start a download while the connection charges for data.
     *
     * Metered rather than literally-Wi-Fi, the same test [effectiveAudioQuality]
     * makes, because the thing worth protecting is the bill and not the radio: a
     * tethered hotspot is Wi-Fi that costs money, and an unmetered home
     * connection is worth using whether or not it arrives over Wi-Fi.
     *
     * On by default, and that is a deliberate change of behaviour for anyone
     * updating. [downloadQuality] defaulting to Lossless means a tap that used
     * to spend four megabytes of mobile data can now spend thirty-five, and of
     * the two ways to get that wrong — silently overspending a data plan, or
     * refusing with a sentence naming the switch that would allow it — only the
     * second is recoverable by the person it happens to.
     */
    val wifiOnlyDownloads = MutableStateFlow(true)

    /**
     * Where new downloads are stored: Music/Shift (default), a user-picked
     * SAF folder, or app-private storage. Offline HLS/DASH packages always stay
     * private regardless of this setting.
     */
    val downloadSaveMode = MutableStateFlow(DownloadSaveMode.MUSIC)

    /** Persisted SAF tree URI when [downloadSaveMode] is [DownloadSaveMode.CUSTOM]. */
    val downloadFolderUri = MutableStateFlow<String?>(null)

    /** Path template for single songs, albums, and artist downloads. */
    val downloadTemplate = MutableStateFlow(DownloadPathTemplate.DEFAULT_TEMPLATE)

    /** Path template for playlist downloads. */
    val downloadPlaylistTemplate = MutableStateFlow(DownloadPathTemplate.DEFAULT_PLAYLIST_TEMPLATE)

    /** Whether downloads go to visible user storage (Music/Shift or custom folder). */
    val downloadsUseVisibleStorage: Boolean
        get() = downloadSaveMode.value != DownloadSaveMode.PRIVATE

    /** Whether the active network charges for data. `null` while offline. */
    val meteredConnection = MutableStateFlow<Boolean?>(null)

    // `losslessAudio` used to live here, behind a "Prefer lossless" switch on
    // the Sources screen. It is gone: sources are asked for their best and each
    // degrades on its own terms, so the switch's only real effect was to ask a
    // source for a worse file than it was holding. See
    // [SourceResolver.requestForNow][app.shift.player.data.sources.SourceResolver.requestForNow],
    // which now reads [effectiveAudioQuality] and nothing else.

    val crossfadeSeconds = MutableStateFlow(0)
    /** Smooth volume fade duration (ms) for play, pause, next, and previous (0 = off, 100..1000 ms). */
    val playbackFadeMs = MutableStateFlow(0)

    /**
     * Lets Automix's analyzer decide the transition's timing and length
     * from each track's tempo, energy and structure, replacing the fixed
     * [crossfadeSeconds] window rather than needing it set to anything first
     * — [crossfadeSeconds] only matters here as a fallback while a pair is
     * still being analysed. Off by default: analysis costs a background
     * decode per track.
     *
     * See [app.shift.player.playback.smart.TransitionPlanner].
     */
    val smartFadeEnabled = MutableStateFlow(false)
    private val _autoMixArtwork = MutableStateFlow(AutoMixArtworkPreferences())
    val autoMixArtwork = _autoMixArtwork.asStateFlow()
    val sleepTimerFadeOut = MutableStateFlow(true)

    /** The CPU budget used by Beat This! and vocal analysis for Automix. */
    val automixPerformanceMode = MutableStateFlow(AutomixPerformanceMode.BALANCED)

    private val _mixItEnabled = MutableStateFlow(false)

    /** Mix it: every Automix blend follows [mixIt] instead of Automix's own faders. Off by default. */
    val mixItEnabled = _mixItEnabled.asStateFlow()
    private val _mixIt = MutableStateFlow(MixItShape())

    /** The listener's Mix it shape, always sanitized; see [app.shift.player.playback.smart.withMixIt]. */
    val mixIt = _mixIt.asStateFlow()
    private val _mixItPairs = MutableStateFlow<Map<String, MixItPair>>(emptyMap())

    /**
     * Mix it per song pair, keyed by [MixItPairs.key]: where each mix starts, its
     * length and tempo. See [app.shift.player.playback.smart.withMixItPair].
     */
    val mixItPairs = _mixItPairs.asStateFlow()
    val skipSilence = MutableStateFlow(false)

    /** Requested PCM representation at the Android AudioTrack boundary. */
    val outputPcmMode = MutableStateFlow(OutputPcmMode.AUTO)

    /**
     * Android 14+ defaults to Android USB bit-perfect; Android 13 and below
     * (most DAPs) default to Direct USB. Both active modes also automatically
     * engage the built-in Hi-Res DAC on wired/DAP outputs when no USB DAC is routed.
     */
    private fun defaultBitPerfectMode(): BitPerfectMode =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) BitPerfectMode.USB_ANDROID
        else BitPerfectMode.USB_DIRECT

    private fun compatibleBitPerfectMode(mode: BitPerfectMode): BitPerfectMode = when {
        mode == BitPerfectMode.DAP_EXCLUSIVE -> defaultBitPerfectMode()
        mode == BitPerfectMode.USB_ANDROID &&
            Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> BitPerfectMode.USB_DIRECT
        else -> mode
    }

    /** Unprocessed output to a DAC; see [BitPerfectMode]. */
    val bitPerfectMode = MutableStateFlow(defaultBitPerfectMode())

    /** Preferred driver for wired / DAP built-in headphone jacks. */
    val wiredHiResDriver = MutableStateFlow(WiredHiResDriver.AUTO)

    /** Remembers the user's chosen USB driver across Bit-Perfect Off/On toggles. */
    val usbBitPerfectDriver = MutableStateFlow(defaultBitPerfectMode())

    val usbQueueProfile = MutableStateFlow("BALANCED")
    val usbAdaptiveQueue = MutableStateFlow(true)
    val usbSafetyPlugEnabled = MutableStateFlow(true)
    val usbSafetyPlugCap = MutableStateFlow(0.30f)
    val usbHearingFadeEnabled = MutableStateFlow(false)
    val usbHearingFadeMinutes = MutableStateFlow(30)
    val usbHearingFadeFloor = MutableStateFlow(0.20f)
    val usbIgnoreAudioFocus = MutableStateFlow(false)
    val usbCancelInFlightOnFlush = MutableStateFlow(true)
    val usbPadded24Bit = MutableStateFlow(false)
    val usbExtendedQuirks = MutableStateFlow(false)
    val usbAllowUnverifiedClock = MutableStateFlow(false)

    /**
     * Lets the exclusive output convert a track its DAC can't take as it is, to
     * the DAC's highest format. Off, such a track goes to normal output and no
     * sample on the exclusive path is ever changed.
     */
    val convertForLimitedDac = MutableStateFlow(true)

    val replayGainMode = MutableStateFlow(ReplayGainMode.OFF)
    val replayGainPreampDb = MutableStateFlow(0f)
    val replayGainPreventClipping = MutableStateFlow(true)

    /**
     * Whether a source offering a Dolby Atmos rendition is allowed to serve it.
     *
     * On by default: where the device can decode it, Atmos is the premium
     * rendition the catalogue holds and the one most people are paying a
     * subscription for.
     *
     * Off is a real preference and not just a safety valve. Atmos is E-AC-3,
     * which is *lossy* — a track with an Atmos master is frequently also held
     * as a FLAC, and someone listening on wired headphones may well prefer the
     * bit-exact stereo copy to a spatial mix their output can't render. Turning
     * this off is how they say so.
     *
     * Independent of whether the device *can* decode it — that question is
     * [DeviceCodecs.playsDolbyAtmos][app.shift.player.data.sources.DeviceCodecs],
     * and the two are deliberately not folded together: this one is the
     * listener's answer, is persisted, and must survive being read on a phone
     * that cannot honour it (a restored backup, a swapped device) without
     * quietly rewriting itself.
     */
    /**
     * Request Dolby Atmos renditions when available: skips platform E-AC-3 decoder
     * gating, overrides Bit-Perfect USB mode so Atmos plays through Android's
     * mixer/spatializer, and asks add-ons for Atmos renditions.
     */
    val dolbyAtmos = MutableStateFlow(false)

    /** Resolve addons before playback; prepare only the current and next queued tracks. */
    val directSourceStream = MutableStateFlow(false)


    /**
     * Widens stereo output via [app.shift.player.playback.SpatialAudioProcessor],
     * a stereo widening + cross-feed effect running inside ExoPlayer's own
     * pipeline. Not true object-based spatial audio: it only widens the stereo
     * stream it is given.
     */
    val spatialAudio = MutableStateFlow(false)

    /**
     * The app's own equaliser, master switch.
     *
     * Separate from the system equaliser row beside it, which is still there and
     * still opens the device's panel. The two stack rather than compete — this
     * one runs inside ExoPlayer before the sink, that one hangs off the audio
     * session after it — so someone who prefers their OEM's can leave this off
     * and lose nothing.
     */
    val equalizerEnabled = MutableStateFlow(false)

    /** Which tab is driving it. */
    val equalizerMode = MutableStateFlow(EqualizerMode.DYNAMIC)

    /** Tone pad, horizontal: warm at -5, bright at +5. */
    val equalizerToneX = MutableStateFlow(0)

    /** Tone pad, vertical: scooped at -5, mid-forward at +5. */
    val equalizerToneY = MutableStateFlow(0)

    /** Tone pad bandwidth: Broad when false, Focused when true. */
    val equalizerFocused = MutableStateFlow(false)

    /** Left/right trim, -1 hard left to +1 hard right. Applies to both tabs. */
    val equalizerBalance = MutableStateFlow(0f)

    /** The manual tab's twelve gains, in decibels, low to high. */
    val equalizerBands = MutableStateFlow(EqualizerPreset.FLAT.bands)

    /** Manual preamp trim, -12 dB to +12 dB. */
    val equalizerPreampDb = MutableStateFlow(0f)

    /** Whether automatic boost headroom compensation is added on top of [equalizerPreampDb]. */
    val equalizerAutoPreamp = MutableStateFlow(true)

    /** Whether the EQ peak limiter protects against clipping past 0 dBFS. */
    val equalizerLimiter = MutableStateFlow(true)

    /** User-saved custom equalizer presets (bands + preamp). */
    val equalizerCustomPresets = MutableStateFlow<List<app.shift.player.playback.CustomEqualizerPreset>>(emptyList())

    /**
     * Which preset the bands currently are, or [EqualizerPreset.CUSTOM].
     *
     * Derived from [equalizerBands] rather than independent of it — see
     * [setEqualizerBands] — so a slider dragged back to where a preset left it
     * makes the row say that preset's name again instead of "Custom" forever.
     */
    val equalizerPreset = MutableStateFlow(EqualizerPreset.FLAT)

    val playbackSpeed = MutableStateFlow(1.0f)
    val themeMode = MutableStateFlow(ThemeMode.DARK)
    val appBackground = MutableStateFlow(AppBackground.COLOURFUL)
    val appAccent = MutableStateFlow(accentOrDefault(null, hasWallpaperColours))

    /** Colours the floating bar, the mini player and the song menu from the cover. */
    val matchAlbumArt = MutableStateFlow(true)

    /** Lets the Diffuse app draw behind the lyrics, where it is installed. */
    val fluidBackground = MutableStateFlow(true)

    /** Whether Android offers colours taken from the wallpaper. */
    val hasWallpaperColours: Boolean get() = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
    val appFont = MutableStateFlow(AppFont.DEFAULT)

    /** Keep playing similar music once the queue runs out. */
    val autoplay = MutableStateFlow(true)

    /** Whether the queue is held in shuffled order (Mix button). */
    val shuffleEnabled = MutableStateFlow(false)

    /**
     * Whether the Play button on an album or playlist turns shuffle off so the
     * release plays in order. Off by default: shuffle stays as the listener left it.
     */
    val playResetsShuffle = MutableStateFlow(false)

    /**
     * When an album finishes (with Repeat Off), automatically queue the next album
     * (local library order or online artist discography) before falling back to Autoplay.
     */
    val continueNextAlbum = MutableStateFlow(false)

    /** Repeat mode for the player — Off, All, or One. */
    val repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)

    /** Put the playing track's codec, bitrate and sample rate on the player. */
    val showNerdStats = MutableStateFlow(false)

    /**
     * The "Best Part" button on the player's artwork, which skips to the part of
     * the song listeners replay most. On unless turned off.
     */
    val showBestPart = MutableStateFlow(false)

    /** Playlists as a tab of the floating bar, between Library and Search. On unless turned off. */
    val barPlaylistsTab = MutableStateFlow(true)

    /** Folders as a tab of the floating bar, after Playlists. Off unless turned on. */
    val barFoldersTab = MutableStateFlow(false)

    /** Freezes the main player's mesh gradient instead of letting it drift/crossfade. */
    val reduceAnimation = MutableStateFlow(false)

    /** Keeps the display awake on Now Playing or across the entire app while foregrounded. */
    val keepScreenOn = MutableStateFlow(KeepScreenOnMode.OFF)

    /**
     * Whether the welcome pages (party name) have been through. Absent rather than true for anyone updating from a build that
     * had no onboarding, so they get it once too — they have no party name yet.
     */
    val onboardingComplete = MutableStateFlow(false)

    /** Requests a sustained high-refresh UI. Off keeps Android's automatic policy. */
    val highPerformanceMode = MutableStateFlow(false)

    /** Preferred UI refresh rate while [highPerformanceMode] is enabled. */
    val performanceRefreshRate = MutableStateFlow(DEFAULT_PERFORMANCE_REFRESH_RATE)

    /** Stop playback when the app is swiped away from the recent apps screen. */
    val stopOnTaskRemoved = MutableStateFlow(true)

    /** Hides the volume slider on the main player, leaving the rest of the layout to reflow. */
    val hideVolumeBar = MutableStateFlow(false)
    val hideVinylVolumeBar = MutableStateFlow(false)
    val hidePosterVolumeBar = MutableStateFlow(false)
    val hideStageVolumeBar = MutableStateFlow(false)
    val showDefaultAudioInfo = MutableStateFlow(false)
    val showVinylAudioInfo = MutableStateFlow(false)
    val showPosterAudioInfo = MutableStateFlow(false)
    val showStageAudioInfo = MutableStateFlow(false)

    /**
     * Whether the audio information, where it is shown, stands under the progress
     * bar in place of the quality badge. Stage has it at its foot either way.
     */
    val audioInfoUnderBar = MutableStateFlow(false)
    val playerAmoledBlack = MutableStateFlow(false)
    val stageDiffuseBackground = MutableStateFlow(false)
    val posterVisualizer = MutableStateFlow(false)
    val posterInteractiveLyrics = MutableStateFlow(true)
    val vinylLandscapeFullDisc = MutableStateFlow(false)
    /** Per-song lyrics timing offsets in milliseconds, keyed by song videoId. */
    val perSongLyricsOffsets = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** Hides the device status bar (clock, battery, notifications) while the main player is open. */
    val hideStatusBarInPlayer = MutableStateFlow(false)

    /** Hides the "Playing from" / "Played by" caption at the top of the main player. */
    val hideSongStatus = MutableStateFlow(false)

    /** Hides the lyrics preview strip on the main and mini player screens. */
    val hideLyricsPreview = MutableStateFlow(false)

    /** Draws the Shift mark at the top of a shared lyrics card. */
    val lyricsCardLogo = MutableStateFlow(true)

    val showQueueHistory = MutableStateFlow(false)

    /** Swiping a song row plays it next instead of adding it to the end of the queue. */
    val swipeToPlayNext = MutableStateFlow(false)

    /** Drops the blur behind what opens over Now Playing, and lyrics focus, for a solid-fill look. */
    val reduceDynamicBlur = MutableStateFlow(false)

    /**
     * Draws the player's glyphs and text, and the dark menus' rows, in plain white
     * over what is behind them instead of blending the artwork's colour into them.
     */
    val disableBlendEffects = MutableStateFlow(false)

    /** Blurs unfocused lyric lines, keeping the active line sharp. */
    val lyricsBlur = MutableStateFlow(true)

    /** Positive values delay synced lyrics; negative values bring them forward. */
    val lyricsOffsetMs = MutableStateFlow(0)

    /** Shared WinDiffuse lyrics appearance settings across Default, Vinyl, and Stage. */
    val winDiffuseLyrics = MutableStateFlow(app.shift.player.data.settings.WinDiffuseLyricsConfig())

    /**
     * Which language the lyrics translate button translates *into*.
     *
     * Blank — the default — means "whatever the app is set to", and is stored
     * as blank rather than resolved once: someone who has never touched this
     * has expressed no preference, and switching the app to Spanish should
     * carry their lyrics with it rather than leaving them on the English they
     * happened to be reading the day the setting was written.
     */
    val translationLanguage = MutableStateFlow("")

    /** Automatically romanizes non-Latin lyrics when loaded. Seeded on for fresh installs. */
    val autoRomanizeLyrics = MutableStateFlow(false)

    /**
     * Secondary artist art: a user-hosted artist-signature API used only when
     * Apple Music has no title logo. Blank URL means unconfigured and the
     * lookup is skipped entirely — there is no hosted default.
     */
    val signatureApiEnabled = MutableStateFlow(false)

    /**
     * Artist and album info (biography, notes, label, top songs, similar
     * artists) and animated covers from Apple Music's public catalogue, looked
     * up by artist and album name. Read-only: nothing plays from Apple. On by
     * default; off makes no Apple request at all and forgets what was cached.
     */
    val appleMusicInfo = MutableStateFlow(true)

    /** Animated cover quality on an unmetered connection. */
    val motionArtQualityWifi = MutableStateFlow(MotionArtQuality.DEFAULT_WIFI)

    /** Animated cover quality on a metered connection; off unless asked for. */
    val motionArtQualityCellular = MutableStateFlow(MotionArtQuality.DEFAULT_CELLULAR)
    val signatureApiUrl = MutableStateFlow("")

    /**
     * Blows the player's cover art out to a full-bleed banner running off the
     * top of the screen, rather than sitting it in a square card.
     *
     * The treatment motion artwork has always had, applied to still sleeves too.
     * Off restores the card: the sleeve keeps its corners, its shadow and its
     * shrink-while-paused, and only a clip goes full-bleed. Phones only either
     * way — see the hero notes in
     * [NowPlayingScreen][app.shift.player.ui.player.NowPlayingScreen].
     */
    val fullBleedArtwork = MutableStateFlow(true)

    /**
     * The album and playlist page's answer to [fullBleedArtwork]: the sleeve
     * runs edge to edge off the top of the screen and dissolves into the page
     * colour, instead of sitting framed in the middle. Everything under it —
     * the page colour, title, credit and buttons — stays as it is. Off by
     * default, the framed sleeve being the page's own look.
     */
    val fullBleedDetailArtwork = MutableStateFlow(false)
    /** Use Now Playing's spatial multi-color artwork mesh behind album and artist pages. */
    val detailMeshBackground = MutableStateFlow(true)

    /** Shows the track's total duration at the end of the player scrubber. */
    val showTotalDuration = MutableStateFlow(false)

    /**
     * What the main player stands on below the artwork.
     *
     * [PlayerTheme.DEFAULT] because that is the look people asked to have back,
     * and because the alternatives each give something up: see
     * [ArtworkMesh][app.shift.player.ui.player.ArtworkMesh] for what
     * [PlayerTheme.LEGACY]'s quantiser does to a cover that is nine-tenths black
     * with a red stripe (a red screen), and
     * [ArtworkMeshBackdrop][app.shift.player.ui.player.ArtworkMeshBackdrop] for
     * its cost (blobs that drift are a full-screen blur redrawn while they move,
     * where a mesh is drawn once per track and then composited).
     */
    val nowPlayingLayout = MutableStateFlow(NowPlayingLayout.VINYL)
    val lyricsStyle = MutableStateFlow(LyricsStyle.MOTION)
    val vinylAppearance = MutableStateFlow(VinylAppearance())
    private const val VINYL_COLOR_MODE = "vinyl_color_mode"
    private const val VINYL_FINISH = "vinyl_finish"
    private const val VINYL_CUSTOM_COLOR = "vinyl_custom_color"
    private const val VINYL_SECONDARY_COLOR = "vinyl_secondary_color"
    val playerTheme = MutableStateFlow(PlayerTheme.DEFAULT)

    /** Restores the expanded player to the surface the listener left open. */
    val lastPlayerScreen = MutableStateFlow(LastPlayerScreen.MAIN)

    /**
     * Time-synced lyrics on the player, lit up as they are sung.
     *
     * On by default — it is most of the point of the player screen — but it
     * reaches third-party lyric databases for every track played, so it stays
     * a switch, and [lyricsSources] narrows which of them get asked.
     */
    val syncedLyrics = MutableStateFlow(true)

    /** The databases [syncedLyrics] may ask. Empty is the same as off. */
    val lyricsSources = MutableStateFlow(LyricsSource.defaultEnabled)

    /**
     * The order [lyricsSources] are asked in — see [LyricsRepository][app.shift.player.data.lyrics.LyricsRepository]:
     * every enabled source is asked at once, but a higher-priority one still
     * pending is never preempted by a lower one that happened to answer first.
     * Reordered from Settings, so this is a full permutation of
     * [LyricsSource.offered] rather than a subset — enabling and ordering are
     * independent choices.
     */
    val lyricsSourceOrder = MutableStateFlow<List<LyricsSource>>(LyricsSource.offered)

    /**
     * Disk budget for cached audio. [AudioCache][app.shift.player.playback.AudioCache] evicts past it.
     * [UNLIMITED_CACHE_LIMIT_BYTES] means no ceiling of the app's own.
     */
    val audioCacheLimitBytes = MutableStateFlow(DEFAULT_CACHE_LIMIT_BYTES)

    /**
     * Whether Library's "On device" shelf carries the Cached songs folder —
     * the streamed tracks the song cache is holding. Off by
     * default: the cache is an implementation detail most people never need
     * to look inside.
     */
    val showCacheFolder = MutableStateFlow(false)

    // ── Replay ──────────────────────────────────────────────────────────────

    // ── Library ─────────────────────────────────────────────────────────────

    /** Hides short clips, recorder output and non-music formats from Local Music. */
    val filterNonMusicAudio = MutableStateFlow(true)

    val localMusicSort = MutableStateFlow(LocalMusicSort.TITLE_ASC)
    val downloadedMusicSort = MutableStateFlow(LocalMusicSort.TITLE_ASC)
    val localMusicViewType = MutableStateFlow(LibraryViewType.LIST)
    val downloadedMusicViewType = MutableStateFlow(LibraryViewType.LIST)
    /** Layout used by the Recents shelf on Play; compact tracks are the default. */
    val librarySort = MutableStateFlow(LibrarySort.DEFAULT)

    /**
     * Each album/playlist page's track-list order, keyed by browse id —
     * Spotify-style, every page keeps its own. A page never touched reads as
     * [SongSort.DEFAULT].
     */
    val detailSongSorts = MutableStateFlow<Map<String, SongSort>>(emptyMap())

    /** Empty means every MediaStore folder; otherwise this is a persisted SAF tree URI. */
    val localMusicFolderUri = MutableStateFlow("")

    val localMusicScanMode = MutableStateFlow(LocalMusicScanMode.NOT_CONFIGURED)
    val localMusicFolders = MutableStateFlow<List<LocalScanFolder>>(emptyList())
    val localMusicExcludedFolders = MutableStateFlow<List<LocalScanFolder>>(emptyList())
    val localLegacyScanMode = MutableStateFlow(LocalLegacyScanMode.AUTO)
    val libraryScrollStyle = MutableStateFlow(LibraryScrollStyle.ALPHABET)
    val localMusicLayout = MutableStateFlow(LocalMusicLayout.HUB)
    /** Skip folders containing a `.nomedia` marker during direct/SAF scans (true on fresh installs, preserved for upgrades). */
    val localMusicRespectNomedia = MutableStateFlow(false)
    /**
     * `LocalFolderTab.name` entries Library leaves out (never all of them): the
     * ones it starts without, and the ones switched off. See [HubCategories].
     */
    val localHubHiddenCategories = MutableStateFlow(HubCategories.DEFAULT_HIDDEN)
    /** The ones the listener switched off themselves, which Home's shortcuts leave out too. */
    val localHubSwitchedOff = MutableStateFlow<Set<String>>(emptySet())
    /** Which of [HubCategories.DEFAULT_HIDDEN] the listener switched on. */
    @Volatile
    private var localHubSwitchedOn: Set<String> = emptySet()
    /** Minimum audio duration in seconds (0..60, step 5) when [filterNonMusicAudio] is enabled. */
    val localMusicMinDurationSec = MutableStateFlow(DEFAULT_LOCAL_MIN_DURATION_SEC)
    /** Local song URIs hidden via "Remove from library" (survives rescans, never deletes files). */
    val localMusicIgnoredUris = MutableStateFlow<Set<String>>(emptySet())
    /** App-only tag overrides keyed by song localUri (survives rescans, never modifies file). */
    val localMusicTagOverrides = MutableStateFlow<Map<String, LocalTagOverride>>(emptyMap())
    /** True once the optional All-files access prompt has been shown for tag edit / delete. */
    val localAllFilesPromptShown = MutableStateFlow(false)

    // ── WebDAV ────────────────────────────────────────────────────────────

    /**
     * Remote music library over WebDAV (e.g. Nextcloud's Music folder).
     *
     * The URL and username live in plain prefs like every other setting; the
     * password is mirrored out of [AuthStore] so it stays encrypted at rest
     * and out of backup exports — see [exportPrefs]. Empty URL means
     * unconfigured, and the library simply reads as empty.
     */
    val webdavUrl = MutableStateFlow("")
    val webdavUsername = MutableStateFlow("")
    val webdavPassword = MutableStateFlow("")

    // ── SMB ───────────────────────────────────────────────────────────────

    /**
     * Remote music library on an SMB file share (a NAS, a Windows box).
     *
     * Stored like the WebDAV settings: host, share, base folder and username
     * in plain prefs, the password mirrored out of [AuthStore] so it stays
     * encrypted at rest and out of backup exports. Empty host or share means
     * unconfigured, and the library simply reads as empty.
     */
    val smbHost = MutableStateFlow("")
    val smbShare = MutableStateFlow("")
    val smbBasePath = MutableStateFlow("")
    val smbUsername = MutableStateFlow("")
    val smbPassword = MutableStateFlow("")

    /**
     * Browse ids of the playlists pinned to the top of the Library tab, in the
     * order they were pinned.
     *
     * A [List] rather than a [Set]: pin order is part of what a pin means here —
     * the whole point is a small, hand-picked front row, and a set would leave
     * that order to hash iteration. Capped at [MAX_PINNED_PLAYLISTS] by
     * [togglePinnedPlaylist], the only way this is ever written.
     */
    val pinnedPlaylists = MutableStateFlow<List<String>>(emptyList())

    /** How many playlists [pinnedPlaylists] can hold at once. */
    const val MAX_PINNED_PLAYLISTS = 5

    // ── Scrobbling ──────────────────────────────────────────────────────

    val listenBrainzEnabled = MutableStateFlow(false)
    val listenBrainzToken = MutableStateFlow("")
    val listenBrainzPrimaryArtistOnly = MutableStateFlow(false)

    // ── Cider ───────────────────────────────────────────────────────────

    /** The user's Cider public link, or empty. A secret: whoever holds it sees what they play. */
    val ciderLink = MutableStateFlow("")

    /** The computer whose Cider lets Shift control it, or null. */
    val ciderPc = MutableStateFlow<CiderPc?>(null)

    // ── Discord Rich Presence ───────────────────────────────────────────

    /**
     * The connected Discord account's token, mirrored out of [AuthStore] so
     * [PlaybackService][app.shift.player.playback.PlaybackService] can pick
     * up a login without polling for one. Empty means not connected.
     *
     * Only the mirror is here — the persisted copy is encrypted, because unlike
     * a scrobbler key this one is the account itself.
     */
    val discordToken = MutableStateFlow("")

    /**
     * Who the token belongs to, cached at login. Kept so the settings screen
     * can show the account without a round trip every time it opens, and can
     * still show it offline.
     */
    val discordUsername = MutableStateFlow("")
    val discordName = MutableStateFlow("")
    val discordAvatar = MutableStateFlow("")

    val discordRpcEnabled = MutableStateFlow(true)

    /** Put the track title on the bold profile line, in place of the artist. */
    val discordUseDetails = MutableStateFlow(false)

    /** Show measured Hi-Res, Lossless, or Dolby specs on the presence card. */
    val discordShowAudioQuality = MutableStateFlow(true)

    /** Online catalog used to look up album covers for local tracks on Discord. */
    val discordArtworkSource = MutableStateFlow("auto")

    /** Reveals the presence-shape controls: status, activity type/name, buttons. */
    val discordAdvancedMode = MutableStateFlow(false)

    val discordStatus = MutableStateFlow("online")
    val discordActivityType = MutableStateFlow("listening")

    /** Overrides the "Listening to ___" line; empty means the app's own name. */
    val discordActivityName = MutableStateFlow("")

    val discordButtonText = MutableStateFlow("")
    val discordButtonVisible = MutableStateFlow(true)

    /** The notice about what connecting an account actually does has been read. */
    val discordInfoDismissed = MutableStateFlow(false)

    /** Published by PlaybackService so the UI can open the system equalizer. */
    val audioSessionId = MutableStateFlow(0)

    /**
     * True only while a Automix transition that is actually *mixing* is
     * audible — one that beat-matched, cued the incoming track into its
     * arrangement, or rode a filter.
     *
     * Deliberately not "a crossfade is running". The fallback case, where
     * neither track was analysed in time and the incoming one starts from 0:00
     * under a plain equal-power fade, is exactly what this must stay dark for:
     * the whole point is that seeing it means the analysis landed and did
     * something a plain crossfade could not.
     */
    val smartMixInProgress = MutableStateFlow(false)

    /**
     * The Automix blend in flight — its progress and the beat it runs on — or
     * null between blends. Published by the crossfade controller every fade
     * tick; read it in draw, not in composition.
     */
    val smartMixBlend = MutableStateFlow<MixBlend?>(null)

    /** The Automix blend in flight laid out for the mix popup, or null between blends. */
    val smartMixView = MutableStateFlow<MixTransitionView?>(null)

    /** How far through [smartMixView]'s blend playback is, 0..1. Read it in draw. */
    val smartMixProgress = MutableStateFlow(0f)

    /**
     * The *next* Automix transition laid out for the mix popup, as the plan
     * stands right now — for a popup opened by hand from the player's menu
     * between blends. Only published while [mixViewOpen], and null whenever
     * [smartMixView] has a blend to show instead.
     */
    val smartMixPreview = MutableStateFlow<MixTransitionView?>(null)

    /** The mix popup is up. Written by the player; tells the crossfade controller someone is looking. */
    val mixViewOpen = MutableStateFlow(false)

    /** The Mix it editor is open: its decks are decoded over whole songs, so they drag anywhere. */
    val mixItEditorOpen = MutableStateFlow(false)


    /**
     * How much of the *upcoming* transition has been analysed, for stats for
     * nerds. Published by the crossfade controller, which is the only thing
     * that knows which two tracks the next transition is between.
     */
    val smartAnalysis = MutableStateFlow(SmartAnalysis())

    /**
     * Automix's detailed line for stats for nerds: each song's analysis while
     * it waits, then the planned mix (a loop mix's loops and tempo ramp, a
     * blend's length and stretch, or why the pair isn't beatmatched). Published
     * by the crossfade controller; null while Automix is off.
     */
    val automixDetail = MutableStateFlow<String?>(null)

    /**
     * Where on the *playing* track the next transition is planned to happen, as
     * fractions of its duration, or null when there is nothing worth drawing.
     *
     * Only published once both tracks are measured. Before that the planner is
     * still working from a fallback window that moves as evidence arrives, and
     * a marker that slides around the bar would be worse than no marker.
     */
    val smartTransitionWindow = MutableStateFlow<TransitionWindow?>(null)

    /**
     * A temporary cap on [effectiveAudioQuality], for as long as something other
     * than this phone's own speaker is playing — the Shift watch app, whose
     * audio goes over a Bluetooth link that cannot keep up with lossless. Never
     * persisted, never shown: the listener's own settings are untouched, and
     * apply again the moment the phone takes the music back.
     */
    val streamCeilingOverride = MutableStateFlow<AudioQuality?>(null)

    /** The ceiling that applies to a stream started right now. */
    val effectiveAudioQuality: AudioQuality
        get() = ceilingFor(
            wifi = audioQualityWifi.value,
            cellular = audioQualityCellular.value,
            metered = meteredConnection.value,
            override = streamCeilingOverride.value,
        )

    /**
     * [effectiveAudioQuality] from values a caller already holds — a screen
     * that collected the four flows so it recomposes when any of them moves.
     */
    fun ceilingFor(
        wifi: AudioQuality,
        cellular: AudioQuality,
        metered: Boolean?,
        override: AudioQuality?,
    ): AudioQuality {
        val chosen = if (metered == true) cellular else wifi
        val cap = override ?: return chosen
        return if (chosen.ordinal > cap.ordinal) cap else chosen
    }

    /**
     * Whether a download may start on the connection in hand.
     *
     * A null [meteredConnection] means there is no active network, and that is
     * deliberately allowed through: a download with nothing to download over
     * fails on the network and says so, which is true, where refusing it here
     * would blame a Wi-Fi setting for an outage.
     */
    val downloadsAllowedNow: Boolean
        get() = !wifiOnlyDownloads.value || meteredConnection.value != true

    /**
     * [authStore] is the application's own, passed in rather than opened again:
     * each open of the encrypted store is a keystore round trip, and a second
     * one here was a measurable slice of cold start.
     */
    fun init(context: Context, authStore: AuthStore) {
        prefs = context.getSharedPreferences("shift_settings", Context.MODE_PRIVATE)
        this.authStore = authStore
        // Automix and iroh P2P are only ready when their add-ons are present.
        AutomixPack.init(context)
        app.shift.player.data.listentogether.IrohPack.init(context)
        if (prefs.all.isEmpty()) {
            val isCarMode = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) ==
                android.content.res.Configuration.UI_MODE_TYPE_CAR
            val isLowRam = context.getSystemService(android.app.ActivityManager::class.java)?.isLowRamDevice == true
            val editor = prefs.edit()
                .putBoolean(KEY_NERD_STATS, true)
                .putString(KEY_LOCAL_MUSIC_SCAN_MODE, LocalMusicScanMode.NOT_CONFIGURED.name)
                .putInt(KEY_LOCAL_MUSIC_MIN_DURATION_SEC, DEFAULT_LOCAL_MIN_DURATION_SEC)
                .putBoolean(KEY_LOCAL_MUSIC_RESPECT_NOMEDIA, true)
            if (isCarMode || isLowRam) {
                editor.putBoolean(KEY_REDUCE_BLUR, true)
            }
            editor.apply()
        } else if (!prefs.contains(KEY_LOCAL_MUSIC_SCAN_MODE)) {
            migrateLegacyLocalMusicConfig(context)
        }
        RetiredSettings.removeFrom(prefs)
        turnRomanizationOffOnce(prefs)
        moveSecretsOutOfSettings()
        app.shift.player.data.spotify.LocalPlaylistStore.init(context)
        app.shift.player.data.OfflinePlaylists.init(
            context,
            likedTitle = context.getString(app.shift.player.R.string.auto_liked),
        )
        readAll()
        watchConnection(context)
    }

    /**
     * Re-reads every setting off disk.
     *
     * The one caller is an import ([Backup][app.shift.player.data.stats.Backup]),
     * which writes the whole preference file underneath these flows. Nothing
     * else in the app changes a preference without going through the setter
     * beside it, so nothing else has a reason to ask.
     *
     * Deliberately not re-registering the network callback: that watches the
     * device, not the preferences, and a second one would have both firing.
     */
    fun reload() {
        if (!this::prefs.isInitialized) return
        readAll()
    }

    /**
     * Credentials ([SECRETS]) live in [authStore]'s encrypted file, not this
     * one: this file is in Android's Auto Backup, so a scrobbler session key
     * kept here was copied to the cloud in plain text and
     * came back on any phone restored from it.
     *
     * Older versions kept them here, so they are moved once — and also after an
     * Auto Backup restore from such a version, which writes them back. A value
     * already in the encrypted store wins: it is the one written since.
     */
    private fun moveSecretsOutOfSettings() {
        val stale = SECRETS.filter { prefs.contains(it) }
        if (stale.isEmpty()) return
        stale.forEach { key ->
            val value = prefs.getString(key, null)
            if (!value.isNullOrEmpty() && !authStore.hasSettingSecret(key)) {
                authStore.setSettingSecret(key, value)
            }
        }
        prefs.edit().apply { stale.forEach { remove(it) } }.apply()
    }

    private fun secret(key: String): String = authStore.settingSecret(key).orEmpty()

    private fun putSecret(key: String, value: String) = authStore.setSettingSecret(key, value)

    private fun readAll() {
        migrateSingleQuality()
        audioQualityWifi.value = readQuality(KEY_QUALITY_WIFI)
        audioQualityCellular.value = readQuality(KEY_QUALITY_CELLULAR)
        migrateDownloadQuality()
        downloadQuality.value = readDownloadQuality()
        wifiOnlyDownloads.value = prefs.getBoolean(KEY_WIFI_ONLY_DOWNLOADS, true)
        val folderUri = prefs.getString(KEY_DOWNLOAD_FOLDER_URI, null)?.takeIf { it.isNotBlank() }
        downloadFolderUri.value = folderUri
        val resolvedMode = resolveDownloadSaveMode(
            storedMode = prefs.getString(KEY_DOWNLOAD_SAVE_MODE, null),
            hasLegacyExportKey = prefs.contains(KEY_EXPORT_DOWNLOADS),
            legacyExportValue = prefs.getBoolean(KEY_EXPORT_DOWNLOADS, false),
            folderUri = folderUri,
        )
        downloadSaveMode.value = resolvedMode
        downloadTemplate.value = DownloadPathTemplate.effective(
            prefs.getString(KEY_DOWNLOAD_TEMPLATE, null),
            isPlaylist = false,
        )
        downloadPlaylistTemplate.value = DownloadPathTemplate.effective(
            prefs.getString(KEY_DOWNLOAD_PLAYLIST_TEMPLATE, null),
            isPlaylist = true,
        )
        crossfadeSeconds.value = prefs.getInt(KEY_CROSSFADE, 0)
        playbackFadeMs.value = sanitizePlaybackFadeMs(prefs.getInt(KEY_PLAYBACK_FADE_MS, 0))
        val wantsAutomix = prefs.getBoolean(KEY_SMART_FADE, false)
        smartFadeEnabled.value = wantsAutomix && AutomixPack.ready
        if (wantsAutomix) AutomixPack.downloadIfFree()
        _autoMixArtwork.value = AutoMixArtworkPreferences(
            artTransition = prefs.getBoolean(KEY_AUTOMIX_ART_TRANSITION, false),
            miniPlayerTransition = prefs.getBoolean(KEY_AUTOMIX_MINI_ART_TRANSITION, false),
        )
        sleepTimerFadeOut.value = prefs.getBoolean(KEY_SLEEP_TIMER_FADE_OUT, true)
        automixPerformanceMode.value = runCatching {
            AutomixPerformanceMode.valueOf(
                prefs.getString(KEY_AUTOMIX_PERFORMANCE_MODE, null) ?: AutomixPerformanceMode.BALANCED.name,
            )
        }.getOrDefault(AutomixPerformanceMode.BALANCED)
        _mixItEnabled.value = prefs.getBoolean(KEY_MIX_IT_ENABLED, false)
        _mixIt.value = MixItCodec.decode(prefs.getString(KEY_MIX_IT_SHAPE, null))
        _mixItPairs.value = MixItPairs.decode(prefs.getString(KEY_MIX_IT_PAIRS, null))
        skipSilence.value = prefs.getBoolean(KEY_SKIP_SILENCE, false)
        outputPcmMode.value = runCatching {
            OutputPcmMode.valueOf(
                prefs.getString(KEY_OUTPUT_PCM_MODE, OutputPcmMode.AUTO.name)
                    ?: OutputPcmMode.AUTO.name,
            )
        }.getOrDefault(OutputPcmMode.AUTO)
        bitPerfectMode.value = compatibleBitPerfectMode(runCatching {
            BitPerfectMode.valueOf(prefs.getString(KEY_BIT_PERFECT_MODE, null) ?: defaultBitPerfectMode().name)
        }.getOrDefault(defaultBitPerfectMode()))
        usbBitPerfectDriver.value = bitPerfectMode.value.takeIf { it != BitPerfectMode.OFF }
            ?: compatibleBitPerfectMode(runCatching {
                BitPerfectMode.valueOf(prefs.getString(KEY_LAST_USB_DRIVER, null) ?: defaultBitPerfectMode().name)
            }.getOrDefault(defaultBitPerfectMode()))
        wiredHiResDriver.value = runCatching {
            WiredHiResDriver.valueOf(prefs.getString(KEY_WIRED_HIRES_DRIVER, null) ?: WiredHiResDriver.AUTO.name)
        }.getOrDefault(WiredHiResDriver.AUTO)
        usbQueueProfile.value = prefs.getString(KEY_USB_QUEUE_PROFILE, "BALANCED") ?: "BALANCED"
        usbAdaptiveQueue.value = prefs.getBoolean(KEY_USB_ADAPTIVE_QUEUE, true)
        usbSafetyPlugEnabled.value = prefs.getBoolean(KEY_USB_SAFETY_PLUG_ENABLED, true)
        usbSafetyPlugCap.value = prefs.getFloat(KEY_USB_SAFETY_PLUG_CAP, 0.30f).coerceIn(0.10f, 0.80f)
        usbHearingFadeEnabled.value = prefs.getBoolean(KEY_USB_HEARING_FADE_ENABLED, false)
        usbHearingFadeMinutes.value = prefs.getInt(KEY_USB_HEARING_FADE_MINUTES, 30).coerceIn(15, 60)
        usbHearingFadeFloor.value = prefs.getFloat(KEY_USB_HEARING_FADE_FLOOR, 0.20f).coerceIn(0.10f, 0.50f)
        usbIgnoreAudioFocus.value = prefs.getBoolean(KEY_USB_IGNORE_AUDIO_FOCUS, false)
        usbCancelInFlightOnFlush.value = prefs.getBoolean(KEY_USB_CANCEL_ON_FLUSH, true)
        usbPadded24Bit.value = prefs.getBoolean(KEY_USB_PADDED_24_BIT, false)
        usbExtendedQuirks.value = prefs.getBoolean(KEY_USB_EXTENDED_QUIRKS, false)
        usbAllowUnverifiedClock.value = prefs.getBoolean(KEY_USB_ALLOW_UNVERIFIED_CLOCK, false)
        convertForLimitedDac.value = prefs.getBoolean(KEY_CONVERT_FOR_LIMITED_DAC, true)
        replayGainMode.value = prefs.getString(KEY_REPLAYGAIN_MODE, null)
            ?.let { raw -> ReplayGainMode.entries.firstOrNull { it.name == raw } }
            ?: ReplayGainMode.OFF
        replayGainPreampDb.value = prefs.getFloat(KEY_REPLAYGAIN_PREAMP_DB, 0f).coerceIn(-6f, 6f)
        replayGainPreventClipping.value = prefs.getBoolean(KEY_REPLAYGAIN_PREVENT_CLIPPING, true)
        if (!prefs.getBoolean(KEY_ATMOS_FOLDED_MIGRATED, false)) {
            val legacyForcedAtmos = prefs.getBoolean(KEY_FORCE_DOLBY_ATMOS, false)
            dolbyAtmos.value = when {
                legacyForcedAtmos -> true
                bitPerfectMode.value != BitPerfectMode.OFF -> false
                else -> prefs.getBoolean(KEY_DOLBY_ATMOS, false)
            }
            prefs.edit()
                .putBoolean(KEY_DOLBY_ATMOS, dolbyAtmos.value)
                .putBoolean(KEY_ATMOS_FOLDED_MIGRATED, true)
                .remove(KEY_FORCE_DOLBY_ATMOS)
                .apply()
        } else {
            dolbyAtmos.value = prefs.getBoolean(KEY_DOLBY_ATMOS, false)
        }
        directSourceStream.value = prefs.getBoolean(KEY_DIRECT_SOURCE_STREAM, false)
        spatialAudio.value = prefs.getBoolean(KEY_SPATIAL_AUDIO, false)
        equalizerEnabled.value = prefs.getBoolean(KEY_EQ_ENABLED, false)
        equalizerMode.value = runCatching {
            EqualizerMode.valueOf(prefs.getString(KEY_EQ_MODE, null) ?: EqualizerMode.DYNAMIC.name)
        }.getOrDefault(EqualizerMode.DYNAMIC)
        equalizerToneX.value = prefs.getInt(KEY_EQ_TONE_X, 0).coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS)
        equalizerToneY.value = prefs.getInt(KEY_EQ_TONE_Y, 0).coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS)
        equalizerFocused.value = prefs.getBoolean(KEY_EQ_FOCUSED, false)
        equalizerBalance.value = prefs.getFloat(KEY_EQ_BALANCE, 0f).coerceIn(-1f, 1f)
        equalizerBands.value = readEqualizerBands()
        equalizerPreampDb.value = prefs.getFloat(KEY_EQ_PREAMP_DB, 0f)
            .coerceIn(-EqLayout.PREAMP_RANGE_DB, EqLayout.PREAMP_RANGE_DB)
        equalizerAutoPreamp.value = prefs.getBoolean(KEY_EQ_AUTO_PREAMP, true)
        equalizerLimiter.value = prefs.getBoolean(KEY_EQ_LIMITER, true)
        equalizerCustomPresets.value = readCustomEqualizerPresets()
        equalizerPreset.value = EqualizerPreset.matching(equalizerBands.value)
        playbackSpeed.value = prefs.getFloat(KEY_SPEED, 1.0f)
        migratedAmoledTheme(prefs.getString(KEY_THEME, null), prefs.getString(KEY_BACKGROUND, null))
            ?.let { (theme, background) ->
                prefs.edit()
                    .putString(KEY_THEME, theme.name)
                    .putString(KEY_BACKGROUND, background.name)
                    .apply()
            }
        themeMode.value = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "DARK")
        }.getOrDefault(ThemeMode.DARK)
        val savedBackground = prefs.getString(KEY_BACKGROUND, null)
        appBackground.value = AppBackground.entries.firstOrNull { it.name == savedBackground } ?: AppBackground.COLOURFUL
        appAccent.value = accentOrDefault(prefs.getString(KEY_ACCENT, null), hasWallpaperColours)
        matchAlbumArt.value = prefs.getBoolean(KEY_MATCH_ALBUM_ART, true)
        fluidBackground.value = prefs.getBoolean(KEY_FLUID_BACKGROUND, true)
        appFont.value = runCatching {
            AppFont.valueOf(prefs.getString(KEY_APP_FONT, null) ?: AppFont.DEFAULT.name)
        }.getOrDefault(AppFont.DEFAULT)
        autoplay.value = prefs.getBoolean(KEY_AUTOPLAY, true)
        shuffleEnabled.value = prefs.getBoolean(KEY_SHUFFLE_ENABLED, false)
        playResetsShuffle.value = prefs.getBoolean(KEY_PLAY_RESETS_SHUFFLE, false)
        continueNextAlbum.value = prefs.getBoolean(KEY_CONTINUE_NEXT_ALBUM, false)
        repeatMode.value = prefs.getInt(KEY_REPEAT_MODE, Player.REPEAT_MODE_OFF)
        showNerdStats.value = prefs.getBoolean(KEY_NERD_STATS, false)
        showBestPart.value = prefs.getBoolean(KEY_BEST_PART, false)
        barPlaylistsTab.value = prefs.getBoolean(KEY_BAR_PLAYLISTS_TAB, true)
        barFoldersTab.value = prefs.getBoolean(KEY_BAR_FOLDERS_TAB, false)
        reduceAnimation.value = prefs.getBoolean(KEY_REDUCE_ANIMATION, false)
        keepScreenOn.value = runCatching {
            KeepScreenOnMode.valueOf(prefs.getString(KEY_KEEP_SCREEN_ON, null) ?: KeepScreenOnMode.OFF.name)
        }.getOrDefault(KeepScreenOnMode.OFF)
        onboardingComplete.value = prefs.getBoolean(KEY_ONBOARDING_COMPLETE, false)
        highPerformanceMode.value = prefs.getBoolean(KEY_HIGH_PERFORMANCE_MODE, false)
        performanceRefreshRate.value = normalizePerformanceRefreshRate(
            prefs.getInt(KEY_PERFORMANCE_REFRESH_RATE, DEFAULT_PERFORMANCE_REFRESH_RATE),
        )
        stopOnTaskRemoved.value = prefs.getBoolean(KEY_STOP_ON_TASK_REMOVED, true)
        hideVolumeBar.value = prefs.getBoolean(KEY_HIDE_VOLUME_BAR, false)
        hideVinylVolumeBar.value = prefs.getBoolean(KEY_HIDE_VINYL_VOLUME_BAR, false)
        hidePosterVolumeBar.value = prefs.getBoolean(KEY_HIDE_POSTER_VOLUME_BAR, false)
        hideStageVolumeBar.value = prefs.getBoolean(KEY_HIDE_STAGE_VOLUME_BAR, false)
        val legacyAudioInfoDefault = prefs.getBoolean(KEY_NERD_STATS, false)
        showDefaultAudioInfo.value = prefs.getBoolean(KEY_SHOW_DEFAULT_AUDIO_INFO, legacyAudioInfoDefault)
        showVinylAudioInfo.value = prefs.getBoolean(KEY_SHOW_VINYL_AUDIO_INFO, legacyAudioInfoDefault)
        showPosterAudioInfo.value = prefs.getBoolean(KEY_SHOW_POSTER_AUDIO_INFO, legacyAudioInfoDefault)
        showStageAudioInfo.value = prefs.getBoolean(KEY_SHOW_STAGE_AUDIO_INFO, legacyAudioInfoDefault)
        audioInfoUnderBar.value = prefs.getBoolean(KEY_AUDIO_INFO_UNDER_BAR, false)
        playerAmoledBlack.value = prefs.getBoolean(KEY_PLAYER_AMOLED_BLACK, false)
        stageDiffuseBackground.value = prefs.getBoolean(KEY_STAGE_DIFFUSE_BACKGROUND, false)
        posterVisualizer.value = prefs.getBoolean(KEY_POSTER_VISUALIZER, false)
        posterInteractiveLyrics.value = prefs.getBoolean(KEY_POSTER_INTERACTIVE_LYRICS, true)
        vinylLandscapeFullDisc.value = prefs.getBoolean(KEY_VINYL_LANDSCAPE_FULL_DISC, false)
        perSongLyricsOffsets.value = parsePerSongOffsets(prefs.getString(KEY_PER_SONG_LYRICS_OFFSETS, null))
        hideStatusBarInPlayer.value = prefs.getBoolean(KEY_HIDE_STATUS_BAR_IN_PLAYER, false)
        hideSongStatus.value = prefs.getBoolean(KEY_HIDE_SONG_STATUS, false)
        hideLyricsPreview.value = prefs.getBoolean(KEY_HIDE_LYRICS_PREVIEW, false)
        lyricsCardLogo.value = prefs.getBoolean(KEY_LYRICS_CARD_LOGO, true)
        showQueueHistory.value = prefs.getBoolean(KEY_SHOW_QUEUE_HISTORY, false)
        swipeToPlayNext.value = prefs.getBoolean(KEY_SWIPE_TO_PLAY_NEXT, false)
        reduceDynamicBlur.value = prefs.getBoolean(KEY_REDUCE_BLUR, false)
        disableBlendEffects.value = prefs.getBoolean(KEY_DISABLE_BLEND_EFFECTS, false)
        lyricsBlur.value = prefs.getBoolean(KEY_LYRICS_BLUR, true)
        lyricsOffsetMs.value = prefs.getInt(KEY_LYRICS_OFFSET_MS, 0)
            .coerceIn(MIN_LYRICS_OFFSET_MS, MAX_LYRICS_OFFSET_MS)
        winDiffuseLyrics.value = app.shift.player.data.settings.WinDiffuseLyricsConfig(
            textSizeSp = prefs.getFloat(KEY_WD_LYRICS_SIZE, 24f).coerceIn(14f, 40f),
            opacity = prefs.getFloat(KEY_WD_LYRICS_OPACITY, 1f).coerceIn(0.2f, 1f),
            verticalPosition = prefs.getFloat(KEY_WD_LYRICS_POSITION, 0.5f).coerceIn(0.1f, 0.9f),
            contextLines = prefs.getInt(KEY_WD_LYRICS_CONTEXT, 1).coerceIn(0, 2),
            alignment = runCatching {
                app.shift.player.data.settings.LyricsAlignment.valueOf(
                    prefs.getString(KEY_WD_LYRICS_ALIGN, null) ?: app.shift.player.data.settings.LyricsAlignment.LEFT.name,
                )
            }.getOrDefault(app.shift.player.data.settings.LyricsAlignment.LEFT),
            wordSweep = prefs.getBoolean(KEY_WD_LYRICS_WORD_SWEEP, true),
            matchAlbumColors = prefs.getBoolean(KEY_WD_LYRICS_MATCH_ALBUM, false),
            textShadow = prefs.getBoolean(KEY_WD_LYRICS_SHADOW, true),
            fontWeight = runCatching {
                app.shift.player.data.settings.LyricsWeight.valueOf(
                    prefs.getString(KEY_WD_LYRICS_WEIGHT, null) ?: app.shift.player.data.settings.LyricsWeight.BOLD.name,
                )
            }.getOrDefault(app.shift.player.data.settings.LyricsWeight.BOLD),
            glowStrength = prefs.getFloat(KEY_WD_LYRICS_GLOW, 0.6f).coerceIn(0f, 1f),
            hideWhenPaused = prefs.getBoolean(KEY_WD_LYRICS_HIDE_PAUSED, false),
        )
        translationLanguage.value = prefs.getString(KEY_TRANSLATION_LANGUAGE, "").orEmpty()
        autoRomanizeLyrics.value = prefs.getBoolean(KEY_AUTO_ROMANIZE_LYRICS, false)
        if (highPerformanceMode.value) {
            reduceAnimation.value = false
            reduceDynamicBlur.value = false
        }
        signatureApiEnabled.value = prefs.getBoolean(KEY_SIGNATURE_API_ENABLED, false)
        appleMusicInfo.value = prefs.getBoolean(KEY_APPLE_MUSIC_INFO, true)
        motionArtQualityWifi.value =
            MotionArtQuality.fromStored(prefs.getString(KEY_MOTION_ART_QUALITY_WIFI, null), MotionArtQuality.DEFAULT_WIFI)
        motionArtQualityCellular.value =
            MotionArtQuality.fromStored(prefs.getString(KEY_MOTION_ART_QUALITY_CELLULAR, null), MotionArtQuality.DEFAULT_CELLULAR)
        signatureApiUrl.value = normalizeSignatureApiUrl(prefs.getString(KEY_SIGNATURE_API_URL, "").orEmpty())
        fullBleedArtwork.value = prefs.getBoolean(KEY_FULL_BLEED_ARTWORK, true)
        fullBleedDetailArtwork.value = prefs.getBoolean(KEY_FULL_BLEED_DETAIL_ARTWORK, false)
        detailMeshBackground.value = prefs.getBoolean(KEY_DETAIL_MESH_BACKGROUND, true)
        showTotalDuration.value = prefs.getBoolean(KEY_SHOW_TOTAL_DURATION, false)
        // The old legacy mesh switch answers until a theme has been picked.
        nowPlayingLayout.value = layoutOrDefault(prefs.getString(KEY_NOW_PLAYING_LAYOUT, null))
        val defaultVinyl = VinylAppearance()
        val vinylColor = prefs.getString(VINYL_COLOR_MODE, null)
        val vinylFinish = prefs.getString(VINYL_FINISH, null)
        vinylAppearance.value = VinylAppearance(
            colorMode = VinylColorMode.entries.firstOrNull { it.name == vinylColor } ?: defaultVinyl.colorMode,
            finish = VinylFinish.entries.firstOrNull { it.name == vinylFinish } ?: defaultVinyl.finish,
            customColor = prefs.getInt(VINYL_CUSTOM_COLOR, defaultVinyl.customColor),
            secondaryColor = if (prefs.contains(VINYL_SECONDARY_COLOR)) prefs.getInt(VINYL_SECONDARY_COLOR, 0) else null,
        )
        val savedLyricsStyle = prefs.getString(KEY_LYRICS_STYLE, null)
        lyricsStyle.value = LyricsStyle.entries.firstOrNull { it.name == savedLyricsStyle && it != LyricsStyle.DEFAULT }
            ?: LyricsStyle.MOTION
        playerTheme.value = runCatching {
            PlayerTheme.valueOf(prefs.getString(KEY_PLAYER_THEME, null).orEmpty())
        }.getOrElse {
            if (prefs.getBoolean(KEY_LEGACY_MESH_GRADIENT, false)) PlayerTheme.LEGACY else PlayerTheme.DEFAULT
        }
        lastPlayerScreen.value = runCatching {
            LastPlayerScreen.valueOf(
                prefs.getString(KEY_LAST_PLAYER_SCREEN, null) ?: LastPlayerScreen.MAIN.name,
            )
        }.getOrDefault(LastPlayerScreen.MAIN)
        syncedLyrics.value = prefs.getBoolean(KEY_SYNCED_LYRICS, true)
        lyricsSources.value = readLyricsSources()
        lyricsSourceOrder.value = readLyricsSourceOrder()
        // PaxSenix was removed upstream (1.10.1): drop any credential an older build saved.
        if (prefs.contains(KEY_PAXSENIX_API_KEY) || secret(KEY_PAXSENIX_API_KEY).isNotBlank()) {
            prefs.edit().remove(KEY_PAXSENIX_API_KEY).apply()
            putSecret(KEY_PAXSENIX_API_KEY, "")
        }
        audioCacheLimitBytes.value = clampCacheLimit(prefs.getLong(KEY_CACHE_LIMIT, DEFAULT_CACHE_LIMIT_BYTES))
        showCacheFolder.value = prefs.getBoolean(KEY_SHOW_CACHE_FOLDER, false)
        listenBrainzEnabled.value = prefs.getBoolean(KEY_LISTENBRAINZ_ENABLED, false)
        listenBrainzToken.value = secret(KEY_LISTENBRAINZ_TOKEN)
        ciderLink.value = secret(KEY_CIDER_LINK)
        ciderPc.value = secret(KEY_CIDER_PC).takeIf { it.isNotEmpty() }
            ?.let { runCatching { Json.decodeFromString(CiderPc.serializer(), it) }.getOrNull() }
            ?.takeIf { ciderPcUrl(it.address) != null }
        listenBrainzPrimaryArtistOnly.value = prefs.getBoolean(KEY_LISTENBRAINZ_PRIMARY_ARTIST_ONLY, false)
        filterNonMusicAudio.value = prefs.getBoolean(KEY_FILTER_NON_MUSIC_AUDIO, true)
        localMusicSort.value = readLocalMusicSort(KEY_LOCAL_MUSIC_SORT)
        downloadedMusicSort.value = readLocalMusicSort(KEY_DOWNLOADED_MUSIC_SORT)
        localMusicViewType.value = readLibraryViewType(KEY_LOCAL_MUSIC_VIEW_TYPE)
        downloadedMusicViewType.value = readLibraryViewType(KEY_DOWNLOADED_MUSIC_VIEW_TYPE)
        librarySort.value = prefs.getString(KEY_LIBRARY_SORT, null)
            ?.let { saved -> LibrarySort.entries.firstOrNull { it.name == saved } }
            ?: LibrarySort.DEFAULT
        detailSongSorts.value = readDetailSongSorts()
        localMusicFolderUri.value = prefs.getString(KEY_LOCAL_MUSIC_FOLDER_URI, "").orEmpty()
        localMusicScanMode.value = prefs.getString(KEY_LOCAL_MUSIC_SCAN_MODE, null)
            ?.let { saved -> LocalMusicScanMode.entries.firstOrNull { it.name == saved } }
            ?: LocalMusicScanMode.NOT_CONFIGURED
        localMusicFolders.value = readScanFolders(KEY_LOCAL_MUSIC_FOLDERS)
        localMusicExcludedFolders.value = readScanFolders(KEY_LOCAL_MUSIC_EXCLUDED_FOLDERS)
        localLegacyScanMode.value = prefs.getString(KEY_LOCAL_LEGACY_SCAN_MODE, null)
            ?.let { saved -> LocalLegacyScanMode.entries.firstOrNull { it.name == saved } }
            ?: LocalLegacyScanMode.AUTO
        libraryScrollStyle.value = prefs.getString(KEY_LIBRARY_SCROLL_STYLE, null)
            ?.let { saved -> LibraryScrollStyle.entries.firstOrNull { it.name == saved } }
            ?: LibraryScrollStyle.ALPHABET
        localMusicLayout.value = prefs.getString(KEY_LOCAL_MUSIC_LAYOUT, null)
            ?.let { saved -> LocalMusicLayout.entries.firstOrNull { it.name == saved } }
            ?: LocalMusicLayout.HUB
        localMusicRespectNomedia.value = prefs.getBoolean(KEY_LOCAL_MUSIC_RESPECT_NOMEDIA, false)
        localHubSwitchedOff.value = prefs.getStringSet(KEY_LOCAL_HUB_HIDDEN_CATEGORIES, emptySet())
            ?.filter { it.isNotBlank() }?.toSet().orEmpty()
        localHubSwitchedOn = prefs.getStringSet(KEY_LOCAL_HUB_SHOWN_CATEGORIES, emptySet())
            ?.filter { it.isNotBlank() }?.toSet().orEmpty()
        localHubHiddenCategories.value = HubCategories.hidden(localHubSwitchedOff.value, localHubSwitchedOn)
        localMusicMinDurationSec.value = normalizeLocalMinDurationSec(
            prefs.getInt(KEY_LOCAL_MUSIC_MIN_DURATION_SEC, DEFAULT_LOCAL_MIN_DURATION_SEC),
        )
        localMusicIgnoredUris.value = prefs.getStringSet(KEY_LOCAL_MUSIC_IGNORED_URIS, emptySet())
            ?.filter { it.isNotBlank() }?.toSet().orEmpty()
        localMusicTagOverrides.value = readTagOverrides()
        localAllFilesPromptShown.value = prefs.getBoolean(KEY_LOCAL_ALL_FILES_PROMPT_SHOWN, false)
        webdavUrl.value = prefs.getString(KEY_WEBDAV_URL, "").orEmpty()
        webdavUsername.value = prefs.getString(KEY_WEBDAV_USERNAME, "").orEmpty()
        webdavPassword.value = authStore.webdavPassword.orEmpty()
        smbHost.value = prefs.getString(KEY_SMB_HOST, "").orEmpty()
        smbShare.value = prefs.getString(KEY_SMB_SHARE, "").orEmpty()
        smbBasePath.value = prefs.getString(KEY_SMB_BASE_PATH, "").orEmpty()
        smbUsername.value = prefs.getString(KEY_SMB_USERNAME, "").orEmpty()
        smbPassword.value = authStore.smbPassword.orEmpty()
        app.shift.player.data.smb.SmbAuth.update(
            smbHost.value,
            smbShare.value,
            smbBasePath.value,
            smbUsername.value,
            smbPassword.value,
        )
        app.shift.player.data.webdav.WebDavAuth.update(
            webdavUrl.value,
            webdavUsername.value,
            webdavPassword.value,
        )
        pinnedPlaylists.value = readPinnedPlaylists()
        discordToken.value = authStore.discordToken.orEmpty()
        discordUsername.value = prefs.getString(KEY_DISCORD_USERNAME, "").orEmpty()
        discordName.value = prefs.getString(KEY_DISCORD_NAME, "").orEmpty()
        discordAvatar.value = prefs.getString(KEY_DISCORD_AVATAR, "").orEmpty()
        discordRpcEnabled.value = prefs.getBoolean(KEY_DISCORD_RPC_ENABLED, true)
        discordUseDetails.value = prefs.getBoolean(KEY_DISCORD_USE_DETAILS, false)
        discordShowAudioQuality.value = prefs.getBoolean(KEY_DISCORD_SHOW_AUDIO_QUALITY, true)
        discordArtworkSource.value = prefs.getString(KEY_DISCORD_ARTWORK_SOURCE, "auto").orEmpty()
        discordAdvancedMode.value = prefs.getBoolean(KEY_DISCORD_ADVANCED_MODE, false)
        discordStatus.value = prefs.getString(KEY_DISCORD_STATUS, "online").orEmpty()
        discordActivityType.value = prefs.getString(KEY_DISCORD_ACTIVITY_TYPE, "listening").orEmpty()
        discordActivityName.value = prefs.getString(KEY_DISCORD_ACTIVITY_NAME, "").orEmpty()
        discordButtonText.value = prefs.getString(KEY_DISCORD_BUTTON_TEXT, "").orEmpty()
        discordButtonVisible.value = prefs.getBoolean(KEY_DISCORD_BUTTON_VISIBLE, true)
        discordInfoDismissed.value = prefs.getBoolean(KEY_DISCORD_INFO_DISMISSED, false)
    }

    /**
     * True the first time this is called after [currentVersionCode] rises above
     * whatever was last recorded — i.e. once per update, on the first launch
     * after it installs. A fresh install has nothing to compare against, so
     * the very first call seeds the stored value from [currentVersionCode]
     * rather than reporting an update.
     *
     * Shift ships sideloaded (see [app.shift.player.data.AppUpdateChecker]),
     * so installing a new APK over the old one is the only "update" there is —
     * app data, this pref included, survives it exactly like a Play Store
     * update. Call once per process start, before anything reads a cache that
     * an update should invalidate.
     */
    fun consumeVersionUpdate(currentVersionCode: Int): Boolean {
        val last = prefs.getInt(KEY_LAST_VERSION_CODE, currentVersionCode)
        if (last != currentVersionCode) {
            prefs.edit().putInt(KEY_LAST_VERSION_CODE, currentVersionCode).apply()
        }
        return currentVersionCode > last
    }

    /**
     * A ceiling saved when there was only one applies to both connections.
     * Someone who picked Low to protect a data plan would not thank us for
     * quietly putting Wi-Fi *and* mobile back on High.
     */
    private fun migrateSingleQuality() {
        val legacy = prefs.getString(KEY_QUALITY_LEGACY, null) ?: return
        prefs.edit()
            .putString(KEY_QUALITY_WIFI, legacy)
            .putString(KEY_QUALITY_CELLULAR, legacy)
            .remove(KEY_QUALITY_LEGACY)
            .apply()
    }

    private fun readQuality(key: String): AudioQuality {
        val stored = prefs.getString(key, null) ?: return AudioQuality.LOSSLESS
        return runCatching { AudioQuality.valueOf(stored) }.getOrDefault(AudioQuality.LOSSLESS)
    }

    /**
     * Write down what the download path was already doing, before it starts
     * being asked instead.
     *
     * Download quality used to be derived rather than chosen: a lossless copy
     * was kept when `SourceResolver.requestForNow()` said Lossless, which meant
     * a download quietly turned on the lossless preference and off again with
     * it. Someone who switched that off on the Sources screen was getting AAC
     * downloads on purpose, and defaulting them to Lossless now would answer a
     * question they had already answered — with thirty-five megabytes a track.
     *
     * The ceilings are deliberately *not* consulted. They were only in that
     * derivation because there was nowhere else to say "not on mobile data",
     * and [wifiOnlyDownloads] is now where that is said.
     */
    private fun migrateDownloadQuality() {
        if (prefs.contains(KEY_QUALITY_DOWNLOAD)) return
        // Was derived from the old `losslessAudio` switch, which defaulted to
        // on; LOSSLESS is what that produced for all but the few installs that
        // had turned it off, and is the default a fresh install gets anyway.
        prefs.edit().putString(KEY_QUALITY_DOWNLOAD, DownloadQuality.LOSSLESS.name).apply()
    }

    private fun readDownloadQuality(): DownloadQuality {
        val stored = prefs.getString(KEY_QUALITY_DOWNLOAD, null) ?: return DownloadQuality.LOSSLESS
        return runCatching { DownloadQuality.valueOf(stored) }.getOrDefault(DownloadQuality.LOSSLESS)
    }

    /**
     * Track the active network so [effectiveAudioQuality] can answer without
     * touching ConnectivityManager. Stream resolution happens off the main
     * thread mid-playback; a callback keeps that lookup off the hot path and
     * lets the settings page show which ceiling is currently in force.
     */
    private fun watchConnection(context: Context) {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        val refresh = {
            meteredConnection.value = runCatching {
                if (manager.activeNetwork == null) null else manager.isActiveNetworkMetered
            }.getOrNull()
        }
        refresh()
        runCatching {
            manager.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = refresh()
                    override fun onLost(network: Network) = refresh()
                    override fun onCapabilitiesChanged(
                        network: Network,
                        capabilities: NetworkCapabilities,
                    ) = refresh()
                },
            )
        }
    }

    fun setAutoplay(value: Boolean) {
        autoplay.value = value
        prefs.edit().putBoolean(KEY_AUTOPLAY, value).apply()
    }

    fun setShuffleEnabled(value: Boolean) {
        shuffleEnabled.value = value
        prefs.edit().putBoolean(KEY_SHUFFLE_ENABLED, value).apply()
    }

    fun setPlayResetsShuffle(value: Boolean) {
        playResetsShuffle.value = value
        prefs.edit().putBoolean(KEY_PLAY_RESETS_SHUFFLE, value).apply()
    }

    fun setContinueNextAlbum(value: Boolean) {
        continueNextAlbum.value = value
        prefs.edit().putBoolean(KEY_CONTINUE_NEXT_ALBUM, value).apply()
    }

    fun setRepeatMode(value: Int) {
        repeatMode.value = value
        prefs.edit().putInt(KEY_REPEAT_MODE, value).apply()
    }

    fun setAudioQualityWifi(value: AudioQuality) {
        audioQualityWifi.value = value
        prefs.edit().putString(KEY_QUALITY_WIFI, value.name).apply()
    }

    fun setAudioQualityCellular(value: AudioQuality) {
        audioQualityCellular.value = value
        prefs.edit().putString(KEY_QUALITY_CELLULAR, value.name).apply()
    }

    fun setDownloadQuality(value: DownloadQuality) {
        downloadQuality.value = value
        prefs.edit().putString(KEY_QUALITY_DOWNLOAD, value.name).apply()
    }

    fun setWifiOnlyDownloads(value: Boolean) {
        wifiOnlyDownloads.value = value
        prefs.edit().putBoolean(KEY_WIFI_ONLY_DOWNLOADS, value).apply()
    }

    fun setCrossfadeSeconds(value: Int) {
        crossfadeSeconds.value = value
        prefs.edit().putInt(KEY_CROSSFADE, value).apply()
    }

    fun setPlaybackFadeMs(value: Int) {
        val clamped = sanitizePlaybackFadeMs(value)
        playbackFadeMs.value = clamped
        prefs.edit().putInt(KEY_PLAYBACK_FADE_MS, clamped).apply()
    }

    private fun sanitizePlaybackFadeMs(value: Int): Int {
        val bounded = value.coerceIn(0, 1000)
        return ((bounded + 50) / 100) * 100
    }

    /** Automix, switched on or off by the listener. On takes effect once its add-on is here. */
    fun setSmartFadeEnabled(value: Boolean) {
        prefs.edit().putBoolean(KEY_SMART_FADE, value).apply()
        applySmartFade(value && AutomixPack.ready)
    }

    /** From [AutomixPack], as the add-on arrives: on now, if that is what it was fetched for. */
    fun onAutomixReady() = applySmartFade(prefs.getBoolean(KEY_SMART_FADE, false))

    private fun applySmartFade(value: Boolean) {
        if (smartFadeEnabled.value != value) {
            val previous = _autoMixArtwork.value
            _autoMixArtwork.value = previous.copy(
                skipArtworkThrough = artworkCutoff(previous.skipArtworkThrough),
                skipMiniThrough = artworkCutoff(previous.skipMiniThrough),
            )
        }
        smartFadeEnabled.value = value
    }

    fun setAutoMixArtTransition(value: Boolean) {
        val previous = _autoMixArtwork.value
        if (previous.artTransition == value) return
        _autoMixArtwork.value = previous.copy(
            artTransition = value,
            skipArtworkThrough = artworkCutoff(previous.skipArtworkThrough),
        )
        prefs.edit().putBoolean(KEY_AUTOMIX_ART_TRANSITION, value).apply()
    }

    fun setAutoMixMiniPlayerTransition(value: Boolean) {
        val previous = _autoMixArtwork.value
        if (previous.miniPlayerTransition == value) return
        _autoMixArtwork.value = previous.copy(
            miniPlayerTransition = value,
            skipMiniThrough = artworkCutoff(previous.skipMiniThrough),
        )
        prefs.edit().putBoolean(KEY_AUTOMIX_MINI_ART_TRANSITION, value).apply()
    }

    // At either edge, skip the generation already in flight. Even a rapid
    // off/on round trip cannot revive the artwork on a renderer just mounting.
    private fun artworkCutoff(previous: Long): Long =
        maxOf(previous, AutoMixVisualFeed.state.value?.generation ?: 0L)

    fun setSleepTimerFadeOut(value: Boolean) {
        sleepTimerFadeOut.value = value
        prefs.edit().putBoolean(KEY_SLEEP_TIMER_FADE_OUT, value).apply()
    }

    fun setAutomixPerformanceMode(value: AutomixPerformanceMode) {
        automixPerformanceMode.value = value
        prefs.edit().putString(KEY_AUTOMIX_PERFORMANCE_MODE, value.name).apply()
    }

    fun setMixItEnabled(value: Boolean) {
        _mixItEnabled.value = value
        prefs.edit().putBoolean(KEY_MIX_IT_ENABLED, value).apply()
    }

    /** Stores [shape] sanitized, as one JSON string ([MixItCodec]), so backups carry it whole. */
    fun setMixIt(shape: MixItShape) {
        val clean = shape.sanitized()
        _mixIt.value = clean
        prefs.edit().putString(KEY_MIX_IT_SHAPE, MixItCodec.encode(clean)).apply()
    }

    fun resetMixIt() = setMixIt(MixItShape())

    /** Saves [pair] for [fromId] playing into [toId]; a pair back at its defaults is forgotten. */
    fun setMixItPair(fromId: String, toId: String, pair: MixItPair) {
        val key = MixItPairs.key(fromId, toId)
        val updated = _mixItPairs.value.toMutableMap()
        val clean = pair.sanitized().copy(updatedAt = System.currentTimeMillis())
        if (clean.isDefault) updated.remove(key) else updated[key] = clean
        val kept = MixItPairs.trimmed(updated)
        _mixItPairs.value = kept
        prefs.edit().putString(KEY_MIX_IT_PAIRS, MixItPairs.encode(kept)).apply()
    }

    fun resetMixItPair(fromId: String, toId: String) = setMixItPair(fromId, toId, MixItPair())

    fun setSkipSilence(value: Boolean) {
        skipSilence.value = value
        prefs.edit().putBoolean(KEY_SKIP_SILENCE, value).apply()
    }

    fun setDolbyAtmos(value: Boolean) {
        dolbyAtmos.value = value
        prefs.edit().putBoolean(KEY_DOLBY_ATMOS, value).apply()
    }

    fun effectiveBitPerfectMode(): BitPerfectMode =
        if (dolbyAtmos.value) BitPerfectMode.OFF else bitPerfectMode.value

    fun setDirectSourceStream(value: Boolean) {
        directSourceStream.value = value
        prefs.edit().putBoolean(KEY_DIRECT_SOURCE_STREAM, value).apply()
    }

    fun setSpatialAudio(value: Boolean) {
        spatialAudio.value = value
        prefs.edit().putBoolean(KEY_SPATIAL_AUDIO, value).apply()
    }

    fun setEqualizerEnabled(value: Boolean) {
        equalizerEnabled.value = value
        prefs.edit().putBoolean(KEY_EQ_ENABLED, value).apply()
    }

    fun setEqualizerMode(value: EqualizerMode) {
        equalizerMode.value = value
        prefs.edit().putString(KEY_EQ_MODE, value.name).apply()
    }

    fun setEqualizerTone(x: Int, y: Int) {
        val steps = EqLayout.TONE_STEPS
        val clampedX = x.coerceIn(-steps, steps)
        val clampedY = y.coerceIn(-steps, steps)
        equalizerToneX.value = clampedX
        equalizerToneY.value = clampedY
        prefs.edit().putInt(KEY_EQ_TONE_X, clampedX).putInt(KEY_EQ_TONE_Y, clampedY).apply()
    }

    fun setEqualizerFocused(value: Boolean) {
        equalizerFocused.value = value
        prefs.edit().putBoolean(KEY_EQ_FOCUSED, value).apply()
    }

    fun setEqualizerBalance(value: Float) {
        val clamped = if (!value.isFinite()) 0f else value.coerceIn(-1f, 1f)
        equalizerBalance.value = clamped
        prefs.edit().putFloat(KEY_EQ_BALANCE, clamped).apply()
    }

    fun setEqualizerBands(values: List<Float>) {
        val clamped = List(EqLayout.MANUAL_COUNT) {
            val raw = values.getOrElse(it) { 0f }
            if (!raw.isFinite()) 0f else raw.coerceIn(-EqLayout.MANUAL_RANGE_DB, EqLayout.MANUAL_RANGE_DB)
        }
        equalizerBands.value = clamped
        equalizerPreset.value = EqualizerPreset.matching(clamped)
        prefs.edit().putString(KEY_EQ_BANDS, clamped.joinToString(",")).apply()
    }

    fun setEqualizerPreampDb(value: Float) {
        val clamped = if (!value.isFinite()) 0f else value.coerceIn(-EqLayout.PREAMP_RANGE_DB, EqLayout.PREAMP_RANGE_DB)
        equalizerPreampDb.value = clamped
        prefs.edit().putFloat(KEY_EQ_PREAMP_DB, clamped).apply()
    }

    fun setEqualizerAutoPreamp(value: Boolean) {
        equalizerAutoPreamp.value = value
        prefs.edit().putBoolean(KEY_EQ_AUTO_PREAMP, value).apply()
    }

    fun setEqualizerLimiter(value: Boolean) {
        equalizerLimiter.value = value
        prefs.edit().putBoolean(KEY_EQ_LIMITER, value).apply()
    }

    /** Applies a built-in preset's curve (and resets manual preamp to 0 dB). */
    fun setEqualizerPreset(preset: EqualizerPreset) {
        if (preset == EqualizerPreset.CUSTOM) return
        setEqualizerPreampDb(0f)
        setEqualizerBands(preset.bands)
    }

    fun saveCustomEqualizerPreset(name: String, bands: List<Float> = equalizerBands.value, preampDb: Float = equalizerPreampDb.value): app.shift.player.playback.CustomEqualizerPreset? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        val clampedBands = app.shift.player.playback.migrateEqualizerBands(bands)
        val clampedPreamp = preampDb.coerceIn(-EqLayout.PREAMP_RANGE_DB, EqLayout.PREAMP_RANGE_DB)
        val existing = equalizerCustomPresets.value.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
        val preset = app.shift.player.playback.CustomEqualizerPreset(
            id = existing?.id ?: "eq_${System.currentTimeMillis()}_${(trimmed.hashCode().toUInt()).toString(36)}",
            name = trimmed,
            bandsDb = clampedBands,
            preampDb = clampedPreamp,
        )
        val updated = listOf(preset) + equalizerCustomPresets.value.filterNot { it.id == preset.id }
        equalizerCustomPresets.value = updated
        persistCustomEqualizerPresets(updated)
        return preset
    }

    fun renameCustomEqualizerPreset(id: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        if (equalizerCustomPresets.value.any { it.id != id && it.name.equals(trimmed, ignoreCase = true) }) return
        val updated = equalizerCustomPresets.value.map {
            if (it.id == id) it.copy(name = trimmed) else it
        }
        equalizerCustomPresets.value = updated
        persistCustomEqualizerPresets(updated)
    }

    fun deleteCustomEqualizerPreset(id: String) {
        val updated = equalizerCustomPresets.value.filterNot { it.id == id }
        equalizerCustomPresets.value = updated
        persistCustomEqualizerPresets(updated)
    }

    fun applyCustomEqualizerPreset(preset: app.shift.player.playback.CustomEqualizerPreset) {
        setEqualizerPreampDb(preset.preampDb)
        setEqualizerBands(preset.bandsDb)
    }

    private fun readEqualizerBands(): List<Float> {
        val raw = prefs.getString(KEY_EQ_BANDS, null)
        val stored = raw
            ?.split(",")
            ?.mapNotNull { it.trim().toFloatOrNull() }
            .orEmpty()
        val migrated = app.shift.player.playback.migrateEqualizerBands(stored)
        if (stored.size == EqLayout.LEGACY_7_BANDS_HZ.size && raw != null) {
            val edit = prefs.edit().putString(KEY_EQ_BANDS, migrated.joinToString(","))
            if (!prefs.contains(KEY_EQ_BANDS_LEGACY_7)) {
                edit.putString(KEY_EQ_BANDS_LEGACY_7, raw)
            }
            edit.apply()
        }
        return migrated
    }

    private fun readCustomEqualizerPresets(): List<app.shift.player.playback.CustomEqualizerPreset> {
        val raw = prefs.getString(KEY_EQ_CUSTOM_PRESETS, null) ?: return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name", "").takeIf { it.isNotBlank() } ?: continue
                    val bandsArr = obj.optJSONArray("bands") ?: continue
                    val rawBands = List(bandsArr.length()) { idx -> bandsArr.optDouble(idx, 0.0).toFloat() }
                    val bands = app.shift.player.playback.migrateEqualizerBands(rawBands)
                    val rawPreamp = obj.optDouble("preamp", 0.0).toFloat()
                    val preamp = if (!rawPreamp.isFinite()) 0f else rawPreamp.coerceIn(-EqLayout.PREAMP_RANGE_DB, EqLayout.PREAMP_RANGE_DB)
                    add(app.shift.player.playback.CustomEqualizerPreset(id, name, bands, preamp))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistCustomEqualizerPresets(list: List<app.shift.player.playback.CustomEqualizerPreset>) {
        if (!this::prefs.isInitialized) return
        runCatching {
            val arr = org.json.JSONArray()
            for (preset in list) {
                val obj = org.json.JSONObject()
                obj.put("id", preset.id)
                obj.put("name", preset.name)
                obj.put("preamp", preset.preampDb.toDouble())
                val bandsArr = org.json.JSONArray()
                preset.bandsDb.forEach { bandsArr.put(it.toDouble()) }
                obj.put("bands", bandsArr)
                arr.put(obj)
            }
            prefs.edit().putString(KEY_EQ_CUSTOM_PRESETS, arr.toString()).apply()
        }
    }

    fun setPlaybackSpeed(value: Float) {
        playbackSpeed.value = value
        prefs.edit().putFloat(KEY_SPEED, value).apply()
    }

    fun setShowNerdStats(value: Boolean) {
        showNerdStats.value = value
        prefs.edit().putBoolean(KEY_NERD_STATS, value).apply()
    }

    fun setShowBestPart(value: Boolean) {
        showBestPart.value = value
        prefs.edit().putBoolean(KEY_BEST_PART, value).apply()
    }

    fun setBarPlaylistsTab(value: Boolean) {
        barPlaylistsTab.value = value
        prefs.edit().putBoolean(KEY_BAR_PLAYLISTS_TAB, value).apply()
    }

    fun setBarFoldersTab(value: Boolean) {
        barFoldersTab.value = value
        prefs.edit().putBoolean(KEY_BAR_FOLDERS_TAB, value).apply()
    }

    fun setThemeMode(value: ThemeMode) {
        themeMode.value = value
        prefs.edit().putString(KEY_THEME, value.name).apply()
    }

    fun setAppBackground(value: AppBackground) {
        appBackground.value = value
        prefs.edit().putString(KEY_BACKGROUND, value.name).apply()
    }

    fun setAppAccent(value: AppAccent) {
        appAccent.value = value
        prefs.edit().putString(KEY_ACCENT, value.name).apply()
    }

    fun setMatchAlbumArt(value: Boolean) {
        matchAlbumArt.value = value
        prefs.edit().putBoolean(KEY_MATCH_ALBUM_ART, value).apply()
    }

    fun setFluidBackground(value: Boolean) {
        fluidBackground.value = value
        prefs.edit().putBoolean(KEY_FLUID_BACKGROUND, value).apply()
    }

    fun setAppFont(value: AppFont) {
        appFont.value = value
        prefs.edit().putString(KEY_APP_FONT, value.name).apply()
    }

    fun setKeepScreenOn(value: KeepScreenOnMode) {
        keepScreenOn.value = value
        prefs.edit().putString(KEY_KEEP_SCREEN_ON, value.name).apply()
    }

    fun setReduceAnimation(value: Boolean) {
        reduceAnimation.value = value
        if (value) highPerformanceMode.value = false
        val editor = prefs.edit().putBoolean(KEY_REDUCE_ANIMATION, value)
        if (value) editor.putBoolean(KEY_HIGH_PERFORMANCE_MODE, false)
        editor.apply()
    }

    fun setOnboardingComplete() {
        onboardingComplete.value = true
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETE, true).apply()
    }

    fun setStopOnTaskRemoved(value: Boolean) {
        stopOnTaskRemoved.value = value
        prefs.edit().putBoolean(KEY_STOP_ON_TASK_REMOVED, value).apply()
    }

    fun setHideVolumeBar(value: Boolean) {
        hideVolumeBar.value = value
        prefs.edit().putBoolean(KEY_HIDE_VOLUME_BAR, value).apply()
    }

    fun setHideStatusBarInPlayer(value: Boolean) {
        hideStatusBarInPlayer.value = value
        prefs.edit().putBoolean(KEY_HIDE_STATUS_BAR_IN_PLAYER, value).apply()
    }

    fun setHideSongStatus(value: Boolean) {
        hideSongStatus.value = value
        prefs.edit().putBoolean(KEY_HIDE_SONG_STATUS, value).apply()
    }

    fun setHideLyricsPreview(value: Boolean) {
        hideLyricsPreview.value = value
        prefs.edit().putBoolean(KEY_HIDE_LYRICS_PREVIEW, value).apply()
    }

    fun setLyricsCardLogo(value: Boolean) {
        lyricsCardLogo.value = value
        prefs.edit().putBoolean(KEY_LYRICS_CARD_LOGO, value).apply()
    }

    fun setShowQueueHistory(value: Boolean) {
        showQueueHistory.value = value
        prefs.edit().putBoolean(KEY_SHOW_QUEUE_HISTORY, value).apply()
    }

    fun setSwipeToPlayNext(value: Boolean) {
        swipeToPlayNext.value = value
        prefs.edit().putBoolean(KEY_SWIPE_TO_PLAY_NEXT, value).apply()
    }

    fun setDisableBlendEffects(value: Boolean) {
        disableBlendEffects.value = value
        prefs.edit().putBoolean(KEY_DISABLE_BLEND_EFFECTS, value).apply()
    }

    fun setReduceDynamicBlur(value: Boolean) {
        reduceDynamicBlur.value = value
        if (value) highPerformanceMode.value = false
        val editor = prefs.edit().putBoolean(KEY_REDUCE_BLUR, value)
        if (value) editor.putBoolean(KEY_HIGH_PERFORMANCE_MODE, false)
        editor.apply()
    }

    fun setHighPerformanceMode(value: Boolean) {
        highPerformanceMode.value = value
        if (value) {
            reduceAnimation.value = false
            reduceDynamicBlur.value = false
        }
        val editor = prefs.edit().putBoolean(KEY_HIGH_PERFORMANCE_MODE, value)
        if (value) {
            editor.putBoolean(KEY_REDUCE_ANIMATION, false)
            editor.putBoolean(KEY_REDUCE_BLUR, false)
        }
        editor.apply()
    }

    fun setPerformanceRefreshRate(value: Int) {
        val normalized = normalizePerformanceRefreshRate(value)
        performanceRefreshRate.value = normalized
        prefs.edit().putInt(KEY_PERFORMANCE_REFRESH_RATE, normalized).apply()
    }

    fun setLyricsBlur(value: Boolean) {
        lyricsBlur.value = value
        prefs.edit().putBoolean(KEY_LYRICS_BLUR, value).apply()
    }

    fun setLyricsOffsetMs(value: Int) {
        val normalized = value.coerceIn(MIN_LYRICS_OFFSET_MS, MAX_LYRICS_OFFSET_MS)
        if (lyricsOffsetMs.value == normalized) return
        lyricsOffsetMs.value = normalized
        prefs.edit().putInt(KEY_LYRICS_OFFSET_MS, normalized).apply()
    }

    fun setWinDiffuseLyrics(config: app.shift.player.data.settings.WinDiffuseLyricsConfig) {
        val clean = config.copy(
            textSizeSp = config.textSizeSp.coerceIn(14f, 40f),
            opacity = config.opacity.coerceIn(0.2f, 1f),
            verticalPosition = config.verticalPosition.coerceIn(0.1f, 0.9f),
            contextLines = config.contextLines.coerceIn(0, 2),
            glowStrength = config.glowStrength.coerceIn(0f, 1f),
        )
        if (winDiffuseLyrics.value == clean) return
        winDiffuseLyrics.value = clean
        prefs.edit()
            .putFloat(KEY_WD_LYRICS_SIZE, clean.textSizeSp)
            .putFloat(KEY_WD_LYRICS_OPACITY, clean.opacity)
            .putFloat(KEY_WD_LYRICS_POSITION, clean.verticalPosition)
            .putInt(KEY_WD_LYRICS_CONTEXT, clean.contextLines)
            .putString(KEY_WD_LYRICS_ALIGN, clean.alignment.name)
            .putBoolean(KEY_WD_LYRICS_WORD_SWEEP, clean.wordSweep)
            .putBoolean(KEY_WD_LYRICS_MATCH_ALBUM, clean.matchAlbumColors)
            .putBoolean(KEY_WD_LYRICS_SHADOW, clean.textShadow)
            .putString(KEY_WD_LYRICS_WEIGHT, clean.fontWeight.name)
            .putFloat(KEY_WD_LYRICS_GLOW, clean.glowStrength)
            .putBoolean(KEY_WD_LYRICS_HIDE_PAUSED, clean.hideWhenPaused)
            .apply()
    }

    /** Blank restores "follow the app language"; see [translationLanguage]. */
    fun setTranslationLanguage(value: String) {
        translationLanguage.value = value
        prefs.edit().putString(KEY_TRANSLATION_LANGUAGE, value).apply()
    }

    fun setAutoRomanizeLyrics(value: Boolean) {
        autoRomanizeLyrics.value = value
        prefs.edit().putBoolean(KEY_AUTO_ROMANIZE_LYRICS, value).apply()
    }

    /**
     * Romanized pronunciation under lyrics is off by default from 1.2.2, and
     * that includes installs that already had it on: earlier versions switched
     * it on for every new install, so most people never chose it. Done once per
     * device; turning it back on afterwards sticks. The marker is
     * [DEVICE_LOCAL], so a restored backup neither repeats nor skips it.
     */
    internal fun turnRomanizationOffOnce(prefs: SharedPreferences) {
        if (prefs.getBoolean(KEY_ROMANIZE_OFF_DONE, false)) return
        prefs.edit()
            .putBoolean(KEY_AUTO_ROMANIZE_LYRICS, false)
            .putBoolean(KEY_ROMANIZE_OFF_DONE, true)
            .apply()
    }

    fun setSyncedLyrics(value: Boolean) {
        syncedLyrics.value = value
        prefs.edit().putBoolean(KEY_SYNCED_LYRICS, value).apply()
    }

    fun setLyricsSources(value: Set<LyricsSource>) {
        lyricsSources.value = value
        prefs.edit()
            .putString(KEY_LYRICS_SOURCES, value.joinToString(",") { it.name })
            // Everything that was on the list this choice was made from, so a
            // later build can tell a source the user turned off from one they
            // have never been shown. See [readLyricsSources].
            .putString(KEY_LYRICS_SOURCES_SEEN, LyricsSource.offered.joinToString(",") { it.name })
            .apply()
    }

    /**
     * Stored as a joined list of names rather than a string set: a name that
     * no longer exists — a source dropped in a later build — has to fall out
     * quietly, and the default when nothing has been saved is "all of them",
     * which a missing key and an empty set would otherwise be unable to tell
     * apart.
     *
     * A source *added* by an upgrade is enabled rather than left out. Absence
     * from a saved list is a decision only about the sources that list was
     * chosen from; a new one was never on it, so its absence says nothing, and
     * treating it as "off" would ship a source nobody could discover without
     * first going and looking for it. [KEY_LYRICS_SOURCES_SEEN] is what makes
     * the two cases distinguishable — before it existed, [LEGACY_SOURCES]
     * stands in as the list of everything there was to have an opinion about.
     */
    private fun readLyricsSources(): Set<LyricsSource> {
        val stored = prefs.getString(KEY_LYRICS_SOURCES, null)
            ?: return LyricsSource.defaultEnabled
        val chosen = stored.split(",").toSources()
        val seen = prefs.getString(KEY_LYRICS_SOURCES_SEEN, null)
            ?.split(",")?.toSources()
            ?: LEGACY_SOURCES
        return (chosen + LyricsSource.entries.filter { it !in seen }).filterNot { it.hidden }.toSet()
    }

    private fun List<String>.toSources(): Set<LyricsSource> =
        mapNotNull { name -> LyricsSource.entries.firstOrNull { it.name == name } }.toSet()

    /**
     * The sources that existed before [KEY_LYRICS_SOURCES_SEEN] was written.
     * Fixed forever: it describes what an old build could have saved, so it
     * does not grow when [LyricsSource] does.
     */
    private val LEGACY_SOURCES = setOf(
        LyricsSource.LYRICS_PLUS,
        LyricsSource.BETTER_LYRICS,
        LyricsSource.KUGOU,
        LyricsSource.LRCLIB,
        LyricsSource.GENIUS,
    )

    fun setLyricsSourceOrder(value: List<LyricsSource>) {
        lyricsSourceOrder.value = value
        prefs.edit().putString(KEY_LYRICS_SOURCE_ORDER, value.joinToString(",") { it.name }).apply()
    }

    /**
     * A named source dropped from the stored order — an upgrade removed or
     * hid it since it was saved — falls out on read; one added since slots in
     * after its declared neighbour (see [LyricsSource.ordered]), so a fresh
     * install and an upgraded one agree on where a new source lands until the
     * user says otherwise.
     */
    private fun readLyricsSourceOrder(): List<LyricsSource> {
        val stored = prefs.getString(KEY_LYRICS_SOURCE_ORDER, null)
            ?: return LyricsSource.offered
        val saved = stored.split(",")
            .mapNotNull { name -> LyricsSource.entries.firstOrNull { it.name == name } }
        return LyricsSource.ordered(saved)
    }

    /**
     * Restores the source list and order from a fresh install. [syncedLyrics] itself is left alone —
     * this is "start over on *which* lyrics", not "turn lyrics off".
     */
    fun resetLyricsSourceSettings() {
        setLyricsSources(LyricsSource.defaultEnabled)
        setLyricsSourceOrder(LyricsSource.offered)
    }

    fun setAppleMusicInfo(value: Boolean) {
        appleMusicInfo.value = value
        prefs.edit().putBoolean(KEY_APPLE_MUSIC_INFO, value).apply()
        if (!value) AppleMusicRepository.clear()
    }

    fun setMotionArtQualityWifi(value: MotionArtQuality) {
        motionArtQualityWifi.value = value
        prefs.edit().putString(KEY_MOTION_ART_QUALITY_WIFI, value.name).apply()
    }

    fun setMotionArtQualityCellular(value: MotionArtQuality) {
        motionArtQualityCellular.value = value
        prefs.edit().putString(KEY_MOTION_ART_QUALITY_CELLULAR, value.name).apply()
    }

    /** The animated cover quality for the connection in use now. */
    fun effectiveMotionArtQuality(): MotionArtQuality =
        MotionArtQuality.forConnection(meteredConnection.value, motionArtQualityWifi.value, motionArtQualityCellular.value)

    fun setSignatureApiEnabled(value: Boolean) {
        signatureApiEnabled.value = value
        prefs.edit().putBoolean(KEY_SIGNATURE_API_ENABLED, value).apply()
    }

    /** Normalizes (trim + strip trailing slash); blank forgets the provider. */
    fun setSignatureApiUrl(value: String) {
        val normalized = normalizeSignatureApiUrl(value)
        signatureApiUrl.value = normalized
        prefs.edit().putString(KEY_SIGNATURE_API_URL, normalized).apply()
    }

    fun setFullBleedArtwork(value: Boolean) {
        fullBleedArtwork.value = value
        prefs.edit().putBoolean(KEY_FULL_BLEED_ARTWORK, value).apply()
    }

    fun setFullBleedDetailArtwork(value: Boolean) {
        fullBleedDetailArtwork.value = value
        prefs.edit().putBoolean(KEY_FULL_BLEED_DETAIL_ARTWORK, value).apply()
    }

    fun setDetailMeshBackground(value: Boolean) {
        detailMeshBackground.value = value
        prefs.edit().putBoolean(KEY_DETAIL_MESH_BACKGROUND, value).apply()
    }

    fun applyNowPlayingLayoutSettings(
        layout: NowPlayingLayout,
        defaultHideVolume: Boolean,
        vinylHideVolume: Boolean,
        posterHideVolume: Boolean,
        fullBleed: Boolean,
        theme: PlayerTheme,
        stageHideVolume: Boolean = hideStageVolumeBar.value,
        defaultAudioInfo: Boolean = showDefaultAudioInfo.value,
        vinylAudioInfo: Boolean = showVinylAudioInfo.value,
        posterAudioInfo: Boolean = showPosterAudioInfo.value,
        stageAudioInfo: Boolean = showStageAudioInfo.value,
        amoledBlack: Boolean = playerAmoledBlack.value,
    ) {
        prefs.edit()
            .putString(KEY_NOW_PLAYING_LAYOUT, layout.name)
            .putBoolean(KEY_HIDE_VOLUME_BAR, defaultHideVolume)
            .putBoolean(KEY_HIDE_VINYL_VOLUME_BAR, vinylHideVolume)
            .putBoolean(KEY_HIDE_POSTER_VOLUME_BAR, posterHideVolume)
            .putBoolean(KEY_HIDE_STAGE_VOLUME_BAR, stageHideVolume)
            .putBoolean(KEY_SHOW_DEFAULT_AUDIO_INFO, defaultAudioInfo)
            .putBoolean(KEY_SHOW_VINYL_AUDIO_INFO, vinylAudioInfo)
            .putBoolean(KEY_SHOW_POSTER_AUDIO_INFO, posterAudioInfo)
            .putBoolean(KEY_SHOW_STAGE_AUDIO_INFO, stageAudioInfo)
            .putBoolean(KEY_PLAYER_AMOLED_BLACK, amoledBlack)
            .putBoolean(KEY_FULL_BLEED_ARTWORK, fullBleed)
            .putString(KEY_PLAYER_THEME, theme.name)
            .apply()
        hideVolumeBar.value = defaultHideVolume
        hideVinylVolumeBar.value = vinylHideVolume
        hidePosterVolumeBar.value = posterHideVolume
        hideStageVolumeBar.value = stageHideVolume
        showDefaultAudioInfo.value = defaultAudioInfo
        showVinylAudioInfo.value = vinylAudioInfo
        showPosterAudioInfo.value = posterAudioInfo
        showStageAudioInfo.value = stageAudioInfo
        playerAmoledBlack.value = amoledBlack
        fullBleedArtwork.value = fullBleed
        playerTheme.value = theme
        nowPlayingLayout.value = layout
    }

    fun setShowAudioInfo(layout: NowPlayingLayout, value: Boolean) {
        val key = when (layout) {
            NowPlayingLayout.DEFAULT -> {
                showDefaultAudioInfo.value = value
                KEY_SHOW_DEFAULT_AUDIO_INFO
            }
            NowPlayingLayout.VINYL -> {
                showVinylAudioInfo.value = value
                KEY_SHOW_VINYL_AUDIO_INFO
            }
            NowPlayingLayout.POSTER -> {
                showPosterAudioInfo.value = value
                KEY_SHOW_POSTER_AUDIO_INFO
            }
            NowPlayingLayout.STAGE -> {
                showStageAudioInfo.value = value
                KEY_SHOW_STAGE_AUDIO_INFO
            }
        }
        prefs.edit().putBoolean(key, value).apply()
    }

    fun setAudioInfoUnderBar(value: Boolean) {
        audioInfoUnderBar.value = value
        prefs.edit().putBoolean(KEY_AUDIO_INFO_UNDER_BAR, value).apply()
    }

    fun setPlayerAmoledBlack(value: Boolean) {
        playerAmoledBlack.value = value
        prefs.edit().putBoolean(KEY_PLAYER_AMOLED_BLACK, value).apply()
    }

    fun setStageDiffuseBackground(value: Boolean) {
        stageDiffuseBackground.value = value
        prefs.edit().putBoolean(KEY_STAGE_DIFFUSE_BACKGROUND, value).apply()
    }

    fun setNowPlayingLayout(value: NowPlayingLayout) {
        if (nowPlayingLayout.value == value) return
        nowPlayingLayout.value = value
        prefs.edit().putString(KEY_NOW_PLAYING_LAYOUT, value.name).apply()
    }

    fun setPosterVisualizer(enabled: Boolean) {
        if (posterVisualizer.value == enabled) return
        posterVisualizer.value = enabled
        prefs.edit().putBoolean(KEY_POSTER_VISUALIZER, enabled).apply()
    }

    fun setPosterInteractiveLyrics(enabled: Boolean) {
        if (posterInteractiveLyrics.value == enabled) return
        posterInteractiveLyrics.value = enabled
        prefs.edit().putBoolean(KEY_POSTER_INTERACTIVE_LYRICS, enabled).apply()
    }

    fun setVinylLandscapeFullDisc(enabled: Boolean) {
        if (vinylLandscapeFullDisc.value == enabled) return
        vinylLandscapeFullDisc.value = enabled
        prefs.edit().putBoolean(KEY_VINYL_LANDSCAPE_FULL_DISC, enabled).apply()
    }

    fun setLyricsOffsetFor(songId: String, offsetMs: Int) {
        if (songId.isBlank()) return
        val clamped = offsetMs.coerceIn(-5_000, 5_000)
        val updated = LinkedHashMap(perSongLyricsOffsets.value)
        updated.remove(songId)
        if (clamped != 0) {
            updated[songId] = clamped
            while (updated.size > 500) {
                val oldest = updated.keys.firstOrNull() ?: break
                updated.remove(oldest)
            }
        }
        perSongLyricsOffsets.value = updated
        val serialized = updated.entries.joinToString("\n") { "${it.key}=${it.value}" }
        prefs.edit().putString(KEY_PER_SONG_LYRICS_OFFSETS, serialized).apply()
    }

    private fun parsePerSongOffsets(raw: String?): Map<String, Int> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        raw.lineSequence().forEach { line ->
            val sep = line.lastIndexOf('=')
            if (sep > 0) {
                val id = line.substring(0, sep)
                val value = line.substring(sep + 1).toIntOrNull()
                if (id.isNotBlank() && value != null && value != 0) {
                    out[id] = value.coerceIn(-5_000, 5_000)
                }
            }
        }
        return out
    }

    fun setVinylAppearance(value: VinylAppearance) {
        if (vinylAppearance.value == value) return
        vinylAppearance.value = value
        val editor = prefs.edit()
            .putString(VINYL_COLOR_MODE, value.colorMode.name)
            .putString(VINYL_FINISH, value.finish.name)
            .putInt(VINYL_CUSTOM_COLOR, value.customColor)
        val secondary = value.secondaryColor
        if (secondary == null) editor.remove(VINYL_SECONDARY_COLOR) else editor.putInt(VINYL_SECONDARY_COLOR, secondary)
        editor.apply()
    }

    fun setLyricsStyle(value: LyricsStyle) {
        if (lyricsStyle.value == value) return
        lyricsStyle.value = value
        prefs.edit().putString(KEY_LYRICS_STYLE, value.name).apply()
    }

    fun setShowTotalDuration(value: Boolean) {
        showTotalDuration.value = value
        prefs.edit().putBoolean(KEY_SHOW_TOTAL_DURATION, value).apply()
    }

    fun setPlayerTheme(value: PlayerTheme) {
        playerTheme.value = value
        prefs.edit().putString(KEY_PLAYER_THEME, value.name).apply()
    }

    fun setLastPlayerScreen(value: LastPlayerScreen) {
        if (lastPlayerScreen.value == value) return
        lastPlayerScreen.value = value
        prefs.edit().putString(KEY_LAST_PLAYER_SCREEN, value.name).apply()
    }

    /**
     * Clamped to [DEFAULT_CACHE_LIMIT_BYTES]..[MAX_CACHE_LIMIT_BYTES] — the floor is the default, not zero.
     * Anything past [MAX_CACHE_LIMIT_BYTES] is [UNLIMITED_CACHE_LIMIT_BYTES].
     */
    fun setAudioCacheLimitBytes(value: Long) {
        val clamped = clampCacheLimit(value)
        audioCacheLimitBytes.value = clamped
        prefs.edit().putLong(KEY_CACHE_LIMIT, clamped).apply()
    }

    private fun clampCacheLimit(value: Long): Long =
        if (value > MAX_CACHE_LIMIT_BYTES) UNLIMITED_CACHE_LIMIT_BYTES
        else value.coerceAtLeast(DEFAULT_CACHE_LIMIT_BYTES)

    fun setShowCacheFolder(value: Boolean) {
        showCacheFolder.value = value
        prefs.edit().putBoolean(KEY_SHOW_CACHE_FOLDER, value).apply()
    }

    fun setOutputPcmMode(value: OutputPcmMode) {
        outputPcmMode.value = value
        prefs.edit().putString(KEY_OUTPUT_PCM_MODE, value.name).apply()
    }

    fun setBitPerfectMode(value: BitPerfectMode) {
        val compatible = compatibleBitPerfectMode(value)
        if (compatible != BitPerfectMode.OFF) {
            usbBitPerfectDriver.value = compatible
            prefs.edit().putString(KEY_LAST_USB_DRIVER, compatible.name).apply()
        }
        bitPerfectMode.value = compatible
        prefs.edit().putString(KEY_BIT_PERFECT_MODE, compatible.name).apply()
    }

    fun setBitPerfectEnabled(enabled: Boolean) {
        setBitPerfectMode(if (enabled) usbBitPerfectDriver.value else BitPerfectMode.OFF)
    }

    fun setUsbBitPerfectDriver(driver: BitPerfectMode) {
        val compatible = compatibleBitPerfectMode(driver).takeIf { it != BitPerfectMode.OFF }
            ?: defaultBitPerfectMode()
        usbBitPerfectDriver.value = compatible
        prefs.edit().putString(KEY_LAST_USB_DRIVER, compatible.name).apply()
        if (bitPerfectMode.value != BitPerfectMode.OFF) {
            bitPerfectMode.value = compatible
            prefs.edit().putString(KEY_BIT_PERFECT_MODE, compatible.name).apply()
        }
    }

    fun setWiredHiResDriver(value: WiredHiResDriver) {
        wiredHiResDriver.value = value
        prefs.edit().putString(KEY_WIRED_HIRES_DRIVER, value.name).apply()
    }

    fun setUsbQueueProfile(value: String) {
        usbQueueProfile.value = value
        prefs.edit().putString(KEY_USB_QUEUE_PROFILE, value).apply()
    }

    fun setUsbAdaptiveQueue(value: Boolean) {
        usbAdaptiveQueue.value = value
        prefs.edit().putBoolean(KEY_USB_ADAPTIVE_QUEUE, value).apply()
    }

    fun setUsbSafetyPlugEnabled(value: Boolean) {
        usbSafetyPlugEnabled.value = value
        if (this::prefs.isInitialized) prefs.edit().putBoolean(KEY_USB_SAFETY_PLUG_ENABLED, value).apply()
    }

    fun setUsbSafetyPlugCap(value: Float) {
        val clamped = (kotlin.math.round(value * 20f) / 20f).coerceIn(0.10f, 0.80f)
        usbSafetyPlugCap.value = clamped
        if (this::prefs.isInitialized) prefs.edit().putFloat(KEY_USB_SAFETY_PLUG_CAP, clamped).apply()
    }

    fun setUsbHearingFadeEnabled(value: Boolean) {
        usbHearingFadeEnabled.value = value
        if (this::prefs.isInitialized) prefs.edit().putBoolean(KEY_USB_HEARING_FADE_ENABLED, value).apply()
    }

    fun setUsbHearingFadeMinutes(value: Int) {
        val clamped = value.coerceIn(15, 60)
        usbHearingFadeMinutes.value = clamped
        if (this::prefs.isInitialized) prefs.edit().putInt(KEY_USB_HEARING_FADE_MINUTES, clamped).apply()
    }

    fun setUsbHearingFadeFloor(value: Float) {
        val clamped = (kotlin.math.round(value * 20f) / 20f).coerceIn(0.10f, 0.50f)
        usbHearingFadeFloor.value = clamped
        if (this::prefs.isInitialized) prefs.edit().putFloat(KEY_USB_HEARING_FADE_FLOOR, clamped).apply()
    }

    fun setUsbIgnoreAudioFocus(value: Boolean) {
        usbIgnoreAudioFocus.value = value
        if (this::prefs.isInitialized) prefs.edit().putBoolean(KEY_USB_IGNORE_AUDIO_FOCUS, value).apply()
    }

    fun setUsbCancelInFlightOnFlush(value: Boolean) {
        usbCancelInFlightOnFlush.value = value
        prefs.edit().putBoolean(KEY_USB_CANCEL_ON_FLUSH, value).apply()
    }

    fun setUsbPadded24Bit(value: Boolean) {
        usbPadded24Bit.value = value
        prefs.edit().putBoolean(KEY_USB_PADDED_24_BIT, value).apply()
    }

    fun setUsbExtendedQuirks(value: Boolean) {
        usbExtendedQuirks.value = value
        prefs.edit().putBoolean(KEY_USB_EXTENDED_QUIRKS, value).apply()
    }

    fun setUsbAllowUnverifiedClock(value: Boolean) {
        usbAllowUnverifiedClock.value = value
        prefs.edit().putBoolean(KEY_USB_ALLOW_UNVERIFIED_CLOCK, value).apply()
    }

    fun setConvertForLimitedDac(value: Boolean) {
        convertForLimitedDac.value = value
        prefs.edit().putBoolean(KEY_CONVERT_FOR_LIMITED_DAC, value).apply()
    }

    fun setReplayGainMode(mode: ReplayGainMode) {
        replayGainMode.value = mode
        prefs.edit().putString(KEY_REPLAYGAIN_MODE, mode.name).apply()
    }

    fun setReplayGainPreampDb(db: Float) {
        // Snap cleanly to 0.5 dB steps within [-6.0, +6.0].
        val snapped = (kotlin.math.round(db.coerceIn(-6f, 6f) * 2f) / 2f)
        replayGainPreampDb.value = snapped
        prefs.edit().putFloat(KEY_REPLAYGAIN_PREAMP_DB, snapped).apply()
    }

    fun setReplayGainPreventClipping(value: Boolean) {
        replayGainPreventClipping.value = value
        prefs.edit().putBoolean(KEY_REPLAYGAIN_PREVENT_CLIPPING, value).apply()
    }

    fun setDownloadSaveMode(mode: DownloadSaveMode) {
        val effective = if (mode == DownloadSaveMode.CUSTOM && downloadFolderUri.value.isNullOrBlank()) {
            DownloadSaveMode.MUSIC
        } else {
            mode
        }
        downloadSaveMode.value = effective
        prefs.edit()
            .putString(KEY_DOWNLOAD_SAVE_MODE, effective.name)
            .putBoolean(KEY_EXPORT_DOWNLOADS, effective != DownloadSaveMode.PRIVATE)
            .apply()
    }

    fun setDownloadFolderUri(uri: String?) {
        val cleaned = uri?.takeIf { it.isNotBlank() }
        downloadFolderUri.value = cleaned
        prefs.edit().apply {
            if (cleaned == null) remove(KEY_DOWNLOAD_FOLDER_URI) else putString(KEY_DOWNLOAD_FOLDER_URI, cleaned)
        }.apply()
        if (cleaned == null && downloadSaveMode.value == DownloadSaveMode.CUSTOM) {
            setDownloadSaveMode(DownloadSaveMode.MUSIC)
        }
    }

    fun setDownloadTemplate(template: String) {
        val valid = DownloadPathTemplate.effective(template, isPlaylist = false)
        downloadTemplate.value = valid
        prefs.edit().putString(KEY_DOWNLOAD_TEMPLATE, valid).apply()
    }

    fun setDownloadPlaylistTemplate(template: String) {
        val valid = DownloadPathTemplate.effective(template, isPlaylist = true)
        downloadPlaylistTemplate.value = valid
        prefs.edit().putString(KEY_DOWNLOAD_PLAYLIST_TEMPLATE, valid).apply()
    }

    internal fun resolveDownloadSaveMode(
        storedMode: String?,
        hasLegacyExportKey: Boolean,
        legacyExportValue: Boolean,
        folderUri: String?,
    ): DownloadSaveMode {
        val parsed = storedMode?.let { raw ->
            runCatching { DownloadSaveMode.valueOf(raw) }.getOrNull()
        }
        val mode = when {
            parsed != null -> parsed
            hasLegacyExportKey -> if (legacyExportValue) DownloadSaveMode.MUSIC else DownloadSaveMode.PRIVATE
            else -> DownloadSaveMode.MUSIC
        }
        return if (mode == DownloadSaveMode.CUSTOM && folderUri.isNullOrBlank()) {
            DownloadSaveMode.MUSIC
        } else {
            mode
        }
    }

    fun setListenBrainzEnabled(value: Boolean) {
        listenBrainzEnabled.value = value
        prefs.edit().putBoolean(KEY_LISTENBRAINZ_ENABLED, value).apply()
    }

    fun setCiderLink(value: String) {
        ciderLink.value = value
        putSecret(KEY_CIDER_LINK, value)
    }

    /** One value, so that a token is never kept beside an address it was not given for. */
    fun setCiderPc(value: CiderPc?) {
        ciderPc.value = value
        putSecret(KEY_CIDER_PC, value?.let { Json.encodeToString(CiderPc.serializer(), it) }.orEmpty())
    }

    fun setListenBrainzToken(value: String) {
        val previous = listenBrainzToken.value
        val trimmed = value.trim()
        listenBrainzToken.value = trimmed
        putSecret(KEY_LISTENBRAINZ_TOKEN, trimmed)
        if (trimmed.isBlank()) {
            setListenBrainzEnabled(false)
            ScrobbleRetry.clearListenBrainz()
        } else {
            if (previous.isNotBlank() && previous != trimmed) {
                ScrobbleRetry.clearListenBrainz()
            }
            setListenBrainzEnabled(true)
        }
    }

    fun setListenBrainzPrimaryArtistOnly(value: Boolean) {
        listenBrainzPrimaryArtistOnly.value = value
        prefs.edit().putBoolean(KEY_LISTENBRAINZ_PRIMARY_ARTIST_ONLY, value).apply()
    }

    /** Writes through to the encrypted store; pass "" to disconnect. */
    fun setDiscordToken(value: String) {
        discordToken.value = value
        authStore.discordToken = value.ifEmpty { null }
    }

    fun setDiscordAccount(username: String, name: String, avatar: String?) {
        discordUsername.value = username
        discordName.value = name
        discordAvatar.value = avatar.orEmpty()
        prefs.edit()
            .putString(KEY_DISCORD_USERNAME, username)
            .putString(KEY_DISCORD_NAME, name)
            .putString(KEY_DISCORD_AVATAR, avatar.orEmpty())
            .apply()
    }

    fun setDiscordRpcEnabled(value: Boolean) {
        discordRpcEnabled.value = value
        prefs.edit().putBoolean(KEY_DISCORD_RPC_ENABLED, value).apply()
    }

    fun setDiscordUseDetails(value: Boolean) {
        discordUseDetails.value = value
        prefs.edit().putBoolean(KEY_DISCORD_USE_DETAILS, value).apply()
    }

    fun setDiscordShowAudioQuality(value: Boolean) {
        discordShowAudioQuality.value = value
        prefs.edit().putBoolean(KEY_DISCORD_SHOW_AUDIO_QUALITY, value).apply()
    }

    fun setDiscordArtworkSource(value: String) {
        discordArtworkSource.value = value
        prefs.edit().putString(KEY_DISCORD_ARTWORK_SOURCE, value).apply()
    }

    fun setDiscordAdvancedMode(value: Boolean) {
        discordAdvancedMode.value = value
        prefs.edit().putBoolean(KEY_DISCORD_ADVANCED_MODE, value).apply()
    }

    fun setDiscordStatus(value: String) {
        discordStatus.value = value
        prefs.edit().putString(KEY_DISCORD_STATUS, value).apply()
    }

    fun setDiscordActivityType(value: String) {
        discordActivityType.value = value
        prefs.edit().putString(KEY_DISCORD_ACTIVITY_TYPE, value).apply()
    }

    fun setDiscordActivityName(value: String) {
        discordActivityName.value = value
        prefs.edit().putString(KEY_DISCORD_ACTIVITY_NAME, value).apply()
    }

    fun setDiscordButtonText(value: String) {
        discordButtonText.value = value
        prefs.edit().putString(KEY_DISCORD_BUTTON_TEXT, value).apply()
    }

    fun setDiscordButtonVisible(value: Boolean) {
        discordButtonVisible.value = value
        prefs.edit().putBoolean(KEY_DISCORD_BUTTON_VISIBLE, value).apply()
    }

    fun setDiscordInfoDismissed(value: Boolean) {
        discordInfoDismissed.value = value
        prefs.edit().putBoolean(KEY_DISCORD_INFO_DISMISSED, value).apply()
    }

    fun setFilterNonMusicAudio(value: Boolean) {
        filterNonMusicAudio.value = value
        prefs.edit().putBoolean(KEY_FILTER_NON_MUSIC_AUDIO, value).apply()
    }

    fun setLocalMusicSort(value: LocalMusicSort) {
        localMusicSort.value = value
        prefs.edit().putString(KEY_LOCAL_MUSIC_SORT, value.name).apply()
    }

    fun setDownloadedMusicSort(value: LocalMusicSort) {
        downloadedMusicSort.value = value
        prefs.edit().putString(KEY_DOWNLOADED_MUSIC_SORT, value.name).apply()
    }

    fun setLibrarySort(value: LibrarySort) {
        librarySort.value = value
        prefs.edit().putString(KEY_LIBRARY_SORT, value.name).apply()
    }

    fun setDetailSongSort(browseId: String, value: SongSort) {
        detailSongSorts.value = detailSongSorts.value + (browseId to value)
        prefs.edit().putString(
            KEY_DETAIL_SONG_SORTS,
            serializeDetailSongSorts(detailSongSorts.value),
        ).apply()
    }

    fun setLocalMusicViewType(value: LibraryViewType) {
        localMusicViewType.value = value
        prefs.edit().putString(KEY_LOCAL_MUSIC_VIEW_TYPE, value.name).apply()
    }

    fun setDownloadedMusicViewType(value: LibraryViewType) {
        downloadedMusicViewType.value = value
        prefs.edit().putString(KEY_DOWNLOADED_MUSIC_VIEW_TYPE, value.name).apply()
    }

    fun setLocalMusicScanMode(value: LocalMusicScanMode) {
        localMusicScanMode.value = value
        if (this::prefs.isInitialized) {
            prefs.edit().putString(KEY_LOCAL_MUSIC_SCAN_MODE, value.name).apply()
        }
    }

    fun setLibraryScrollStyle(value: LibraryScrollStyle) {
        libraryScrollStyle.value = value
        if (this::prefs.isInitialized) {
            prefs.edit().putString(KEY_LIBRARY_SCROLL_STYLE, value.name).apply()
        }
    }

    fun setLocalMusicLayout(value: LocalMusicLayout) {
        localMusicLayout.value = value
        if (this::prefs.isInitialized) {
            prefs.edit().putString(KEY_LOCAL_MUSIC_LAYOUT, value.name).apply()
        }
    }

    fun setLocalMusicRespectNomedia(value: Boolean) {
        localMusicRespectNomedia.value = value
        if (this::prefs.isInitialized) {
            prefs.edit().putBoolean(KEY_LOCAL_MUSIC_RESPECT_NOMEDIA, value).apply()
        }
    }

    /**
     * Toggles whether [tabName] (`LocalFolderTab.name`) is visible in Local Music's menu and tabs.
     * Refuses to hide the final remaining category when [totalCategories] is known.
     */
    fun setLocalHubCategoryVisible(tabName: String, visible: Boolean, totalCategories: Int = 12) {
        if (tabName.isBlank()) return
        val off = localHubSwitchedOff.value
        val on = localHubSwitchedOn
        val (nextOff, nextOn) = HubCategories.switched(off, on, tabName, visible, totalCategories)
        if (nextOff == off && nextOn == on) return
        localHubSwitchedOff.value = nextOff
        localHubSwitchedOn = nextOn
        localHubHiddenCategories.value = HubCategories.hidden(nextOff, nextOn)
        if (this::prefs.isInitialized) {
            prefs.edit()
                .putStringSet(KEY_LOCAL_HUB_HIDDEN_CATEGORIES, nextOff)
                .putStringSet(KEY_LOCAL_HUB_SHOWN_CATEGORIES, nextOn)
                .apply()
        }
    }

    /** Back to the categories Library starts with. */
    fun resetLocalHubCategories() {
        localHubSwitchedOff.value = emptySet()
        localHubSwitchedOn = emptySet()
        localHubHiddenCategories.value = HubCategories.DEFAULT_HIDDEN
        if (this::prefs.isInitialized) {
            prefs.edit()
                .remove(KEY_LOCAL_HUB_HIDDEN_CATEGORIES)
                .remove(KEY_LOCAL_HUB_SHOWN_CATEGORIES)
                .apply()
        }
    }

    fun setLocalMusicFolders(folders: List<LocalScanFolder>) {
        val cleaned = folders.distinctBy { "${it.isTreeUri}:${it.id}" }
        localMusicFolders.value = cleaned
        if (this::prefs.isInitialized) {
            val encoded = localFoldersJson.encodeToString(ListSerializer(LocalScanFolder.serializer()), cleaned)
            prefs.edit().putString(KEY_LOCAL_MUSIC_FOLDERS, encoded).apply()
        }
    }

    fun setLocalMusicExcludedFolders(folders: List<LocalScanFolder>) {
        val cleaned = folders.distinctBy { "${it.isTreeUri}:${it.id}" }
        localMusicExcludedFolders.value = cleaned
        if (this::prefs.isInitialized) {
            val encoded = localFoldersJson.encodeToString(ListSerializer(LocalScanFolder.serializer()), cleaned)
            prefs.edit().putString(KEY_LOCAL_MUSIC_EXCLUDED_FOLDERS, encoded).apply()
        }
    }

    fun addLocalMusicExcludedFolder(folder: LocalScanFolder) {
        setLocalMusicExcludedFolders(localMusicExcludedFolders.value + folder)
    }

    fun setLocalLegacyScanMode(value: LocalLegacyScanMode) {
        localLegacyScanMode.value = value
        if (this::prefs.isInitialized) {
            prefs.edit().putString(KEY_LOCAL_LEGACY_SCAN_MODE, value.name).apply()
        }
    }

    fun setLocalMusicMinDurationSec(seconds: Int) {
        val clamped = normalizeLocalMinDurationSec(seconds)
        localMusicMinDurationSec.value = clamped
        if (this::prefs.isInitialized) {
            prefs.edit().putInt(KEY_LOCAL_MUSIC_MIN_DURATION_SEC, clamped).apply()
        }
    }

    fun addIgnoredLocalSongUris(uris: Collection<String>) {
        val next = localMusicIgnoredUris.value + uris.filter { it.isNotBlank() }
        localMusicIgnoredUris.value = next
        if (this::prefs.isInitialized) {
            prefs.edit().putStringSet(KEY_LOCAL_MUSIC_IGNORED_URIS, next).apply()
        }
    }

    fun removeIgnoredLocalSongUri(uri: String) {
        val next = localMusicIgnoredUris.value - uri
        localMusicIgnoredUris.value = next
        if (this::prefs.isInitialized) {
            prefs.edit().putStringSet(KEY_LOCAL_MUSIC_IGNORED_URIS, next).apply()
        }
    }

    fun clearIgnoredLocalSongUris() {
        localMusicIgnoredUris.value = emptySet()
        if (this::prefs.isInitialized) {
            prefs.edit().remove(KEY_LOCAL_MUSIC_IGNORED_URIS).apply()
        }
    }

    fun setLocalTagOverride(uri: String, override: LocalTagOverride) {
        if (uri.isBlank()) return
        val next = localMusicTagOverrides.value + (uri to override)
        localMusicTagOverrides.value = next
        if (this::prefs.isInitialized) {
            val encoded = localFoldersJson.encodeToString(
                MapSerializer(String.serializer(), LocalTagOverride.serializer()),
                next,
            )
            prefs.edit().putString(KEY_LOCAL_MUSIC_TAG_OVERRIDES, encoded).apply()
        }
    }

    fun removeLocalTagOverrides(uris: Collection<String>) {
        if (uris.isEmpty()) return
        val next = localMusicTagOverrides.value - uris.toSet()
        localMusicTagOverrides.value = next
        if (this::prefs.isInitialized) {
            val encoded = localFoldersJson.encodeToString(
                MapSerializer(String.serializer(), LocalTagOverride.serializer()),
                next,
            )
            prefs.edit().putString(KEY_LOCAL_MUSIC_TAG_OVERRIDES, encoded).apply()
        }
    }

    fun markLocalAllFilesPromptShown() {
        localAllFilesPromptShown.value = true
        if (this::prefs.isInitialized) {
            prefs.edit().putBoolean(KEY_LOCAL_ALL_FILES_PROMPT_SHOWN, true).apply()
        }
    }

    private fun readTagOverrides(): Map<String, LocalTagOverride> {
        val raw = prefs.getString(KEY_LOCAL_MUSIC_TAG_OVERRIDES, null).orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            localFoldersJson.decodeFromString(
                MapSerializer(String.serializer(), LocalTagOverride.serializer()),
                raw,
            )
        }.getOrDefault(emptyMap())
    }

    /** Resets Local Music scan configuration back to the first-time opt-in screen. */
    fun resetLocalMusicConfig() {
        localMusicScanMode.value = LocalMusicScanMode.NOT_CONFIGURED
        localMusicFolders.value = emptyList()
        localMusicExcludedFolders.value = emptyList()
        localMusicFolderUri.value = ""
        localMusicIgnoredUris.value = emptySet()
        localMusicTagOverrides.value = emptyMap()
        if (this::prefs.isInitialized) {
            prefs.edit()
                .putString(KEY_LOCAL_MUSIC_SCAN_MODE, LocalMusicScanMode.NOT_CONFIGURED.name)
                .remove(KEY_LOCAL_MUSIC_FOLDERS)
                .remove(KEY_LOCAL_MUSIC_EXCLUDED_FOLDERS)
                .remove(KEY_LOCAL_MUSIC_IGNORED_URIS)
                .remove(KEY_LOCAL_MUSIC_TAG_OVERRIDES)
                .putString(KEY_LOCAL_MUSIC_FOLDER_URI, "")
                .apply()
        }
    }

    internal fun normalizeLocalMinDurationSec(seconds: Int): Int {
        val clamped = seconds.coerceIn(0, MAX_LOCAL_MIN_DURATION_SEC)
        return ((clamped + LOCAL_MIN_DURATION_STEP_SEC / 2) / LOCAL_MIN_DURATION_STEP_SEC) * LOCAL_MIN_DURATION_STEP_SEC
    }

    private fun readScanFolders(key: String): List<LocalScanFolder> {
        val raw = prefs.getString(key, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            localFoldersJson.decodeFromString(ListSerializer(LocalScanFolder.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    private fun migrateLegacyLocalMusicConfig(context: Context) {
        val legacyUri = prefs.getString(KEY_LOCAL_MUSIC_FOLDER_URI, "").orEmpty()
        val editor = prefs.edit()
        when {
            legacyUri.isNotBlank() -> {
                val label = app.shift.player.data.LocalMediaRepository.selectedFolderLabel(legacyUri) ?: legacyUri
                val migrated = listOf(
                    LocalScanFolder(
                        id = legacyUri,
                        isTreeUri = true,
                        label = label,
                        includeSubfolders = true,
                    ),
                )
                editor.putString(KEY_LOCAL_MUSIC_SCAN_MODE, LocalMusicScanMode.SPECIFIC_FOLDERS.name)
                editor.putString(
                    KEY_LOCAL_MUSIC_FOLDERS,
                    localFoldersJson.encodeToString(ListSerializer(LocalScanFolder.serializer()), migrated),
                )
            }
            File(context.filesDir, "local-music-index-v1.json").exists() ||
                File(context.filesDir, "local-music-index-v2.json").exists() -> {
                editor.putString(KEY_LOCAL_MUSIC_SCAN_MODE, LocalMusicScanMode.ALL_FOLDERS.name)
            }
            else -> {
                editor.putString(KEY_LOCAL_MUSIC_SCAN_MODE, LocalMusicScanMode.NOT_CONFIGURED.name)
            }
        }
        editor.apply()
    }

    private val localFoldersJson = Json { ignoreUnknownKeys = true }

    fun setWebDavUrl(value: String) {
        val normalized = value.trim().trimEnd('/')
        webdavUrl.value = normalized
        prefs.edit().putString(KEY_WEBDAV_URL, normalized).apply()
        publishWebDavAuth()
    }

    fun setWebDavUsername(value: String) {
        val normalized = value.trim()
        webdavUsername.value = normalized
        prefs.edit().putString(KEY_WEBDAV_USERNAME, normalized).apply()
        publishWebDavAuth()
    }

    /** Writes through to the encrypted store; pass "" to forget. */
    fun setWebDavPassword(value: String) {
        webdavPassword.value = value
        authStore.webdavPassword = value.ifEmpty { null }
        publishWebDavAuth()
    }

    fun clearWebDav() {
        setWebDavUrl("")
        setWebDavUsername("")
        setWebDavPassword("")
    }

    fun setSmbHost(value: String) {
        val normalized = value.trim()
        smbHost.value = normalized
        prefs.edit().putString(KEY_SMB_HOST, normalized).apply()
        publishSmbAuth()
    }

    fun setSmbShare(value: String) {
        val normalized = value.trim().trim('/')
        smbShare.value = normalized
        prefs.edit().putString(KEY_SMB_SHARE, normalized).apply()
        publishSmbAuth()
    }

    fun setSmbBasePath(value: String) {
        val normalized = value.trim().trim('/')
        smbBasePath.value = normalized
        prefs.edit().putString(KEY_SMB_BASE_PATH, normalized).apply()
        publishSmbAuth()
    }

    fun setSmbUsername(value: String) {
        val normalized = value.trim()
        smbUsername.value = normalized
        prefs.edit().putString(KEY_SMB_USERNAME, normalized).apply()
        publishSmbAuth()
    }

    /** Writes through to the encrypted store; pass "" to forget. */
    fun setSmbPassword(value: String) {
        smbPassword.value = value
        authStore.smbPassword = value.ifEmpty { null }
        publishSmbAuth()
    }

    fun clearSmb() {
        setSmbHost("")
        setSmbShare("")
        setSmbBasePath("")
        setSmbUsername("")
        setSmbPassword("")
    }

    private fun publishSmbAuth() {
        if (!this::prefs.isInitialized || !this::authStore.isInitialized) return
        app.shift.player.data.smb.SmbAuth.update(
            smbHost.value,
            smbShare.value,
            smbBasePath.value,
            smbUsername.value,
            smbPassword.value,
        )
    }

    private fun publishWebDavAuth() {
        if (!this::prefs.isInitialized || !this::authStore.isInitialized) return
        app.shift.player.data.webdav.WebDavAuth.update(
            webdavUrl.value,
            webdavUsername.value,
            webdavPassword.value,
        )
    }

    private fun readLocalMusicSort(key: String): LocalMusicSort =
        when (val saved = prefs.getString(key, null)) {
            // Date modified is no longer a library ordering. Keep upgrades deterministic
            // instead of silently treating the removed value as alphabetical.
            "DATE_MODIFIED" -> LocalMusicSort.DATE_ADDED
            else -> LocalMusicSort.entries.firstOrNull { it.name == saved } ?: LocalMusicSort.TITLE_ASC
        }

    private fun readLibraryViewType(key: String): LibraryViewType =
        prefs.getString(key, null)
            ?.let { saved -> LibraryViewType.entries.firstOrNull { it.name == saved } }
            ?: LibraryViewType.LIST

    /**
     * Pins or unpins [browseId], returning whether it is pinned afterwards.
     *
     * Pinning past [MAX_PINNED_PLAYLISTS] is refused rather than evicting the
     * oldest pin: a silent swap would mean a playlist someone pinned on purpose
     * disappears from the row without them ever having touched it, the moment
     * they pin a sixth. Unpinning always succeeds.
     */
    fun togglePinnedPlaylist(browseId: String): Boolean {
        val current = pinnedPlaylists.value
        val updated = when {
            browseId in current -> current - browseId
            current.size >= MAX_PINNED_PLAYLISTS -> return false
            else -> current + browseId
        }
        pinnedPlaylists.value = updated
        prefs.edit().putString(KEY_PINNED_PLAYLISTS, updated.joinToString(",")).apply()
        return browseId in updated
    }

    private fun readDetailSongSorts(): Map<String, SongSort> =
        parseDetailSongSorts(prefs.getString(KEY_DETAIL_SONG_SORTS, null))

    internal fun serializeDetailSongSorts(map: Map<String, SongSort>): String =
        Json.encodeToString(
            MapSerializer(String.serializer(), String.serializer()),
            map.mapValues { (_, sort) -> sort.name },
        )

    internal fun parseDetailSongSorts(raw: String?): Map<String, SongSort> {
        if (raw.isNullOrBlank()) return emptyMap()
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) {
            val decoded = runCatching {
                Json.decodeFromString(
                    MapSerializer(String.serializer(), String.serializer()),
                    trimmed,
                )
            }.getOrNull()
            if (decoded != null) {
                return decoded.mapNotNull { (id, name) ->
                    val sort = SongSort.entries.firstOrNull { it.name == name }
                    if (id.isBlank() || sort == null) null else id to sort
                }.toMap()
            }
        }
        // Legacy comma-separated `id=SORT` fallback.
        return trimmed.split(",")
            .mapNotNull { entry ->
                val eq = entry.lastIndexOf('=')
                if (eq <= 0) return@mapNotNull null
                val id = entry.substring(0, eq)
                val sort = SongSort.entries.firstOrNull { it.name == entry.substring(eq + 1) }
                if (id.isBlank() || sort == null) null else id to sort
            }
            .toMap()
    }

    private fun readPinnedPlaylists(): List<String> {
        val stored = prefs.getString(KEY_PINNED_PLAYLISTS, null) ?: return emptyList()
        return stored.split(",").filter { it.isNotBlank() }
    }

    /** Forgets the account: token and cached profile. */
    fun clearDiscordAccount() {
        setDiscordToken("")
        setDiscordAccount("", "", null)
    }

    // ── Backup ──────────────────────────────────────────────────────────────

    /**
     * Every stored preference, for an export.
     *
     * Read off the preference file wholesale rather than assembled from the
     * flows above, so a setting added in a later build is in the backup the day
     * it is added instead of the day somebody remembers to list it here. What is
     * *left out* is therefore the part worth stating explicitly, and it is
     * [SECRETS]: an export is a file the user is about to put in Drive or a
     * chat, and a scrobbler session key or an API secret in it is a credential
     * that has left the device in plain text. Signing back in after a restore is
     * a minute; a leaked session key is not recoverable at all.
     *
     * The Discord token is not here for the same reason and one more: it never
     * reaches this file. It lives in the encrypted store — see [AuthStore] — so
     * it cannot be exported by accident.
     */
    fun exportPrefs(): Map<String, Any?> {
        if (!this::prefs.isInitialized) return emptyMap()
        return exportable(prefs.all)
    }

    internal fun exportable(stored: Map<String, *>): Map<String, Any?> =
        stored.filterKeys { it !in SECRETS && it !in DEVICE_LOCAL && it !in RetiredSettings.KEYS }

    /**
     * What an import works from: [kept] is this device's own, [incoming] is what
     * the backup may set, and [merged] is the file the two make together.
     */
    internal class ImportPlan(
        val kept: Map<String, Any?>,
        val incoming: Map<String, Any?>,
        val merged: Map<String, Any?>,
    )

    /** [RetiredSettings.KEYS] are dropped from both sides, so an old backup cannot bring one back. */
    internal fun planImport(existing: Map<String, *>, values: Map<String, Any?>): ImportPlan {
        val kept = existing.filterKeys {
            (it in SECRETS || it in DEVICE_LOCAL) && it !in RetiredSettings.KEYS
        }
        val merged = LinkedHashMap<String, Any?>(kept)
        val incoming = LinkedHashMap<String, Any?>()
        values.forEach { (key, value) ->
            if (key in SECRETS || key in DEVICE_LOCAL || key in RetiredSettings.KEYS) return@forEach
            val prior = existing[key]
            val typeMatches = value != null && (
                prior == null || prior::class == value::class || (prior is Set<*> && value is Set<*>)
            )
            if (typeMatches) {
                incoming[key] = value
                merged[key] = value
            } else if (prior != null) {
                // Keep the existing value if an incoming fork key is malformed or mismatched.
                merged[key] = prior
            }
        }
        return ImportPlan(kept, incoming, merged)
    }

    /**
     * Replaces the preference file with [values] and re-reads it.
     *
     * A replace, not a merge: a partial restore leaves a device holding half of
     * one configuration and half of another, which is the one outcome nobody
     * asked for. Keys in [SECRETS] survive untouched — they were never in the
     * file being restored from, and clearing them would sign the user out of
     * services the backup has nothing to say about.
     */
    fun importPrefs(values: Map<String, Any?>) {
        if (!this::prefs.isInitialized) return
        val existing = prefs.all
        val plan = planImport(existing, values)
        fun writeMap(entries: Map<String, Any?>) {
            prefs.edit().apply {
                clear()
                entries.forEach { (key, value) ->
                    when (value) {
                        is Boolean -> putBoolean(key, value)
                        is Int -> putInt(key, value)
                        is Long -> putLong(key, value)
                        is Float -> putFloat(key, value)
                        is String -> putString(key, value)
                        is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                        else -> Unit
                    }
                }
            }.apply()
        }
        writeMap(plan.merged)
        try {
            reload()
        } catch (_: ClassCastException) {
            // On a fresh install, another fork may store a known key with a different primitive
            // type. Re-apply incoming keys individually and drop only the colliding ones.
            val safe = LinkedHashMap<String, Any?>(plan.kept)
            writeMap(safe)
            for ((key, value) in plan.incoming) {
                safe[key] = value
                writeMap(safe)
                if (runCatching { reload() }.isFailure) {
                    safe.remove(key)
                    existing[key]?.let { safe[key] = it }
                    writeMap(safe)
                }
            }
            runCatching { reload() }
        }
    }

    /**
     * Preferences an export must not carry — credentials, not configuration.
     * See [exportPrefs].
     */
    private val SECRETS = setOf(
        // Legacy keys kept excluded from backups so old credentials are never exported.
        "lastfm_session_key",
        "lastfm_api_key",
        "lastfm_secret",
        KEY_LISTENBRAINZ_TOKEN,
        KEY_CIDER_LINK,
        KEY_CIDER_PC,
    )

    /**
     * Preferences that describe *this device* rather than this configuration,
     * and so are neither exported nor overwritten by an import.
     *
     * [Downloads][app.shift.player.download.Downloads] keeps its record of
     * what is saved in this same preference file, and that record is a list of
     * files on this phone's storage. Carrying it into a backup would restore a
     * folder full of tracks that are not here; clearing it on import would leave
     * the files on disk with nothing pointing at them, which is worse — the
     * Downloads page would read as empty while the space stayed used.
     */
    private val DEVICE_LOCAL = setOf(
        "downloaded_tracks",
        "downloaded_tracks_metadata",
        "downloaded_track_copies",
        "downloaded_collections",
        "pending_download_jobs_v1",
        KEY_DOWNLOAD_FOLDER_URI,
        KEY_LOCAL_MUSIC_FOLDER_URI,
        KEY_LOCAL_MUSIC_SCAN_MODE,
        KEY_LOCAL_MUSIC_FOLDERS,
        KEY_LOCAL_MUSIC_EXCLUDED_FOLDERS,
        KEY_LAST_VERSION_CODE,
        KEY_ONBOARDING_COMPLETE,
        "unlock_fingerprint",
        "unlock_checked_at",
        "unlock_device_id",
        "telemetry_last_ping_ms",
        "telemetry_fallback_id",
        KEY_FORCE_DOLBY_ATMOS,
        KEY_LOCAL_ALL_FILES_PROMPT_SHOWN,
        KEY_ROMANIZE_OFF_DONE,
    )

    const val DEFAULT_LOCAL_MIN_DURATION_SEC = 30
    const val MAX_LOCAL_MIN_DURATION_SEC = 60
    const val LOCAL_MIN_DURATION_STEP_SEC = 5

    const val DEFAULT_CACHE_LIMIT_BYTES = 512L * 1024 * 1024
    const val MAX_CACHE_LIMIT_BYTES = 10L * 1024 * 1024 * 1024

    /** The cache limit with no ceiling: only free storage bounds it. */
    const val UNLIMITED_CACHE_LIMIT_BYTES = Long.MAX_VALUE

    const val MIN_LYRICS_OFFSET_MS = -5_000
    const val MAX_LYRICS_OFFSET_MS = 5_000

    private const val DEFAULT_PERFORMANCE_REFRESH_RATE = 120

    private fun normalizePerformanceRefreshRate(value: Int): Int =
        value.takeIf { it in 50..240 } ?: DEFAULT_PERFORMANCE_REFRESH_RATE

    fun normalizeSignatureApiUrl(raw: String): String =
        raw.trim().trimEnd('/').take(500)

    private const val KEY_QUALITY_LEGACY = "audio_quality"
    private const val KEY_QUALITY_WIFI = "audio_quality_wifi"
    private const val KEY_QUALITY_CELLULAR = "audio_quality_cellular"
    private const val KEY_QUALITY_DOWNLOAD = "audio_quality_download"
    private const val KEY_WIFI_ONLY_DOWNLOADS = "wifi_only_downloads"
    private const val KEY_EXPORT_DOWNLOADS = "export_downloads"
    private const val KEY_DOWNLOAD_SAVE_MODE = "download_save_mode"
    private const val KEY_DOWNLOAD_FOLDER_URI = "download_folder_uri"
    private const val KEY_DOWNLOAD_TEMPLATE = "download_template"
    private const val KEY_DOWNLOAD_PLAYLIST_TEMPLATE = "download_playlist_template"
    private const val KEY_CROSSFADE = "crossfade_seconds"
    private const val KEY_PLAYBACK_FADE_MS = "playback_fade_ms"
    private const val KEY_SMART_FADE = "smart_fade_enabled"
    private const val KEY_AUTOMIX_ART_TRANSITION = "automix_art_transition"
    private const val KEY_AUTOMIX_MINI_ART_TRANSITION = "automix_mini_art_transition"
    private const val KEY_SLEEP_TIMER_FADE_OUT = "sleep_timer_fade_out"
    private const val KEY_AUTOMIX_PERFORMANCE_MODE = "automix_performance_mode"
    private const val KEY_MIX_IT_ENABLED = "mix_it_enabled"
    private const val KEY_MIX_IT_SHAPE = "mix_it_shape"
    private const val KEY_MIX_IT_PAIRS = "mix_it_pairs"
    private const val KEY_SKIP_SILENCE = "skip_silence"
    private const val KEY_OUTPUT_PCM_MODE = "output_pcm_mode"
    private const val KEY_BIT_PERFECT_MODE = "bit_perfect_mode"
    private const val KEY_LAST_USB_DRIVER = "last_usb_bit_perfect_driver"
    private const val KEY_WIRED_HIRES_DRIVER = "wired_hires_driver"
    private const val KEY_CONVERT_FOR_LIMITED_DAC = "convert_for_limited_dac"
    private const val KEY_REPLAYGAIN_MODE = "replaygain_mode"
    private const val KEY_REPLAYGAIN_PREAMP_DB = "replaygain_preamp_db"
    private const val KEY_REPLAYGAIN_PREVENT_CLIPPING = "replaygain_prevent_clipping"
    private const val KEY_DOLBY_ATMOS = "dolby_atmos"
    private const val KEY_FORCE_DOLBY_ATMOS = "force_dolby_atmos"
    private const val KEY_ATMOS_FOLDED_MIGRATED = "dolby_atmos_folded_v1"
    private const val KEY_DIRECT_SOURCE_STREAM = "direct_source_stream"
    private const val KEY_SPATIAL_AUDIO = "spatial_audio"
    private const val KEY_EQ_ENABLED = "equalizer_enabled"
    private const val KEY_EQ_MODE = "equalizer_mode"
    private const val KEY_EQ_TONE_X = "equalizer_tone_x"
    private const val KEY_EQ_TONE_Y = "equalizer_tone_y"
    private const val KEY_EQ_FOCUSED = "equalizer_focused"
    private const val KEY_EQ_BALANCE = "equalizer_balance"
    private const val KEY_EQ_BANDS = "equalizer_bands"
    private const val KEY_EQ_BANDS_LEGACY_7 = "equalizer_bands_legacy_7"
    private const val KEY_EQ_PREAMP_DB = "equalizer_preamp_db"
    private const val KEY_EQ_AUTO_PREAMP = "equalizer_auto_preamp"
    private const val KEY_EQ_LIMITER = "equalizer_limiter"
    private const val KEY_EQ_CUSTOM_PRESETS = "equalizer_custom_presets"
    private const val KEY_SPEED = "playback_speed"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_BACKGROUND = "app_background"
    private const val KEY_ACCENT = "app_accent"
    private const val KEY_MATCH_ALBUM_ART = "match_album_art"
    private const val KEY_FLUID_BACKGROUND = "fluid_background"
    private const val KEY_APP_FONT = "app_font"
    private const val KEY_AUTOPLAY = "autoplay"
    private const val KEY_SHUFFLE_ENABLED = "shuffle_enabled"
    private const val KEY_PLAY_RESETS_SHUFFLE = "play_resets_shuffle"
    private const val KEY_CONTINUE_NEXT_ALBUM = "continue_next_album"
    private const val KEY_REPEAT_MODE = "repeat_mode"
    private const val KEY_NERD_STATS = "show_nerd_stats"
    private const val KEY_BEST_PART = "show_best_part"
    private const val KEY_BAR_PLAYLISTS_TAB = "bar_tab_playlists"
    private const val KEY_BAR_FOLDERS_TAB = "bar_tab_folders"
    private const val KEY_CACHE_LIMIT = "audio_cache_limit_bytes"
    private const val KEY_REDUCE_ANIMATION = "reduce_animation"
    private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
    private const val KEY_ONBOARDING_COMPLETE = "onboarding_complete"
    private const val KEY_HIGH_PERFORMANCE_MODE = "high_performance_mode"
    private const val KEY_PERFORMANCE_REFRESH_RATE = "performance_refresh_rate"
    private const val KEY_STOP_ON_TASK_REMOVED = "stop_on_task_removed"
    private const val KEY_HIDE_VOLUME_BAR = "hide_volume_bar"
    private const val KEY_HIDE_VINYL_VOLUME_BAR = "hide_vinyl_volume_bar"
    private const val KEY_HIDE_POSTER_VOLUME_BAR = "hide_poster_volume_bar"
    private const val KEY_HIDE_STAGE_VOLUME_BAR = "hide_stage_volume_bar"
    private const val KEY_SHOW_DEFAULT_AUDIO_INFO = "show_default_audio_info"
    private const val KEY_SHOW_VINYL_AUDIO_INFO = "show_vinyl_audio_info"
    private const val KEY_SHOW_POSTER_AUDIO_INFO = "show_poster_audio_info"
    private const val KEY_SHOW_STAGE_AUDIO_INFO = "show_stage_audio_info"
    private const val KEY_AUDIO_INFO_UNDER_BAR = "audio_info_under_bar"
    private const val KEY_PLAYER_AMOLED_BLACK = "player_amoled_black"
    private const val KEY_STAGE_DIFFUSE_BACKGROUND = "stage_diffuse_background"
    private const val KEY_USB_QUEUE_PROFILE = "usb_queue_profile"
    private const val KEY_USB_ADAPTIVE_QUEUE = "usb_adaptive_queue"
    private const val KEY_USB_SAFETY_PLUG_ENABLED = "usb_safety_plug_enabled"
    private const val KEY_USB_SAFETY_PLUG_CAP = "usb_safety_plug_cap"
    private const val KEY_USB_HEARING_FADE_ENABLED = "usb_hearing_fade_enabled"
    private const val KEY_USB_HEARING_FADE_MINUTES = "usb_hearing_fade_minutes"
    private const val KEY_USB_HEARING_FADE_FLOOR = "usb_hearing_fade_floor"
    private const val KEY_USB_IGNORE_AUDIO_FOCUS = "usb_ignore_audio_focus"
    private const val KEY_USB_CANCEL_ON_FLUSH = "usb_cancel_in_flight_on_flush"
    private const val KEY_USB_PADDED_24_BIT = "usb_padded_24_bit"
    private const val KEY_USB_EXTENDED_QUIRKS = "usb_extended_quirks"
    private const val KEY_USB_ALLOW_UNVERIFIED_CLOCK = "usb_allow_unverified_clock"
    private const val KEY_POSTER_VISUALIZER = "poster_visualizer"
    private const val KEY_POSTER_INTERACTIVE_LYRICS = "poster_interactive_lyrics"
    private const val KEY_VINYL_LANDSCAPE_FULL_DISC = "vinyl_landscape_full_disc"
    private const val KEY_PER_SONG_LYRICS_OFFSETS = "per_song_lyrics_offsets"
    private const val KEY_HIDE_STATUS_BAR_IN_PLAYER = "hide_status_bar_in_player"
    private const val KEY_HIDE_SONG_STATUS = "hide_song_status"
    private const val KEY_HIDE_LYRICS_PREVIEW = "hide_lyrics_preview"
    private const val KEY_LYRICS_CARD_LOGO = "lyrics_card_logo"
    private const val KEY_SHOW_QUEUE_HISTORY = "show_queue_history"
    private const val KEY_SWIPE_TO_PLAY_NEXT = "swipe_to_play_next"
    private const val KEY_REDUCE_BLUR = "reduce_dynamic_blur"
    private const val KEY_DISABLE_BLEND_EFFECTS = "disable_blend_effects"
    private const val KEY_LYRICS_BLUR = "lyrics_blur"
    private const val KEY_LYRICS_OFFSET_MS = "lyrics_offset_ms"
    private const val KEY_WD_LYRICS_SIZE = "wd_lyrics_size_sp"
    private const val KEY_WD_LYRICS_OPACITY = "wd_lyrics_opacity"
    private const val KEY_WD_LYRICS_POSITION = "wd_lyrics_position"
    private const val KEY_WD_LYRICS_CONTEXT = "wd_lyrics_context_lines"
    private const val KEY_WD_LYRICS_ALIGN = "wd_lyrics_alignment"
    private const val KEY_WD_LYRICS_WORD_SWEEP = "wd_lyrics_word_sweep"
    private const val KEY_WD_LYRICS_MATCH_ALBUM = "wd_lyrics_match_album"
    private const val KEY_WD_LYRICS_SHADOW = "wd_lyrics_shadow"
    private const val KEY_WD_LYRICS_WEIGHT = "wd_lyrics_weight"
    private const val KEY_WD_LYRICS_GLOW = "wd_lyrics_glow"
    private const val KEY_WD_LYRICS_HIDE_PAUSED = "wd_lyrics_hide_paused"
    private const val KEY_TRANSLATION_LANGUAGE = "translation_language"
    private const val KEY_AUTO_ROMANIZE_LYRICS = "auto_romanize_lyrics"

    /** Set once [turnRomanizationOffOnce] has run on this device. */
    internal const val KEY_ROMANIZE_OFF_DONE = "default_reset_romanize_off_v1"
    private const val KEY_SIGNATURE_API_ENABLED = "signature_api_enabled"
    private const val KEY_APPLE_MUSIC_INFO = "apple_music_info"
    private const val KEY_MOTION_ART_QUALITY_WIFI = "motion_art_quality_wifi"
    private const val KEY_MOTION_ART_QUALITY_CELLULAR = "motion_art_quality_cellular"
    private const val KEY_SIGNATURE_API_URL = "signature_api_url"
    private const val KEY_FULL_BLEED_ARTWORK = "full_bleed_artwork"
    private const val KEY_FULL_BLEED_DETAIL_ARTWORK = "full_bleed_detail_artwork"
    private const val KEY_DETAIL_MESH_BACKGROUND = "detail_mesh_background"
    private const val KEY_NOW_PLAYING_LAYOUT = "now_playing_layout"
    private const val KEY_LYRICS_STYLE = "lyrics_style"
    private const val KEY_SHOW_TOTAL_DURATION = "show_total_duration"
    private const val KEY_PLAYER_THEME = "player_theme"
    private const val KEY_LEGACY_MESH_GRADIENT = "legacy_mesh_gradient"
    private const val KEY_LAST_PLAYER_SCREEN = "last_player_screen"
    private const val KEY_SYNCED_LYRICS = "synced_lyrics"
    private const val KEY_LYRICS_SOURCES = "lyrics_sources"
    private const val KEY_LYRICS_SOURCES_SEEN = "lyrics_sources_seen"
    private const val KEY_LYRICS_SOURCE_ORDER = "lyrics_source_order"
    private const val KEY_PAXSENIX_API_KEY = "paxsenix_api_key"
    private const val KEY_FILTER_NON_MUSIC_AUDIO = "filter_non_music_audio"
    private const val KEY_SHOW_CACHE_FOLDER = "show_cache_folder"
    private const val KEY_LOCAL_MUSIC_SORT = "local_music_sort"
    private const val KEY_DOWNLOADED_MUSIC_SORT = "downloaded_music_sort"
    private const val KEY_LIBRARY_SORT = "library_sort"
    private const val KEY_DETAIL_SONG_SORTS = "detail_song_sorts"
    private const val KEY_LOCAL_MUSIC_VIEW_TYPE = "local_music_view_type"
    private const val KEY_DOWNLOADED_MUSIC_VIEW_TYPE = "downloaded_music_view_type"
    private const val KEY_LOCAL_MUSIC_FOLDER_URI = "local_music_folder_uri"
    private const val KEY_LOCAL_MUSIC_SCAN_MODE = "local_music_scan_mode"
    private const val KEY_LOCAL_MUSIC_FOLDERS = "local_music_folders"
    private const val KEY_LOCAL_MUSIC_EXCLUDED_FOLDERS = "local_music_excluded_folders"
    private const val KEY_LOCAL_LEGACY_SCAN_MODE = "local_legacy_scan_mode"
    private const val KEY_LOCAL_MUSIC_MIN_DURATION_SEC = "local_music_min_duration_sec"
    private const val KEY_LOCAL_MUSIC_IGNORED_URIS = "local_music_ignored_uris"
    private const val KEY_LOCAL_MUSIC_TAG_OVERRIDES = "local_music_tag_overrides"
    private const val KEY_LOCAL_ALL_FILES_PROMPT_SHOWN = "local_all_files_prompt_shown"
    private const val KEY_WEBDAV_URL = "webdav_url"
    private const val KEY_WEBDAV_USERNAME = "webdav_username"
    private const val KEY_SMB_HOST = "smb_host"
    private const val KEY_SMB_SHARE = "smb_share"
    private const val KEY_SMB_BASE_PATH = "smb_base_path"
    private const val KEY_SMB_USERNAME = "smb_username"
    private const val KEY_PINNED_PLAYLISTS = "pinned_playlists"

    private const val KEY_LISTENBRAINZ_ENABLED = "listenbrainz_enabled"
    private const val KEY_LISTENBRAINZ_TOKEN = "listenbrainz_token"
    private const val KEY_CIDER_LINK = "cider_link"
    private const val KEY_CIDER_PC = "cider_pc"
    private const val KEY_LISTENBRAINZ_PRIMARY_ARTIST_ONLY = "listenbrainz_primary_artist_only"

    private const val KEY_DISCORD_USERNAME = "discord_username"
    private const val KEY_DISCORD_NAME = "discord_name"
    private const val KEY_DISCORD_AVATAR = "discord_avatar"
    private const val KEY_DISCORD_RPC_ENABLED = "discord_rpc_enabled"
    private const val KEY_DISCORD_USE_DETAILS = "discord_use_details"
    private const val KEY_DISCORD_SHOW_AUDIO_QUALITY = "discord_show_audio_quality"
    private const val KEY_DISCORD_ARTWORK_SOURCE = "discord_artwork_source"
    private const val KEY_DISCORD_ADVANCED_MODE = "discord_advanced_mode"
    private const val KEY_DISCORD_STATUS = "discord_status"
    private const val KEY_DISCORD_ACTIVITY_TYPE = "discord_activity_type"
    private const val KEY_DISCORD_ACTIVITY_NAME = "discord_activity_name"
    private const val KEY_DISCORD_BUTTON_TEXT = "discord_button_2_text"
    private const val KEY_DISCORD_BUTTON_VISIBLE = "discord_button_2_visible"
    private const val KEY_DISCORD_INFO_DISMISSED = "discord_info_dismissed"
    private const val KEY_LAST_VERSION_CODE = "last_version_code"
    private const val KEY_LIBRARY_SCROLL_STYLE = "library_scroll_style"
    private const val KEY_LOCAL_MUSIC_LAYOUT = "local_music_layout"
    private const val KEY_LOCAL_HUB_HIDDEN_CATEGORIES = "local_hub_hidden_categories"
    private const val KEY_LOCAL_HUB_SHOWN_CATEGORIES = "local_hub_shown_categories"
    private const val KEY_LOCAL_MUSIC_RESPECT_NOMEDIA = "local_music_respect_nomedia"
}



