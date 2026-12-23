package app.shift.player.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import app.shift.player.data.listentogether.PartyMember
import app.shift.player.data.lyrics.LyricLine
import app.shift.player.data.lyrics.LyricsSource
import app.shift.player.data.model.Song
import app.shift.player.data.settings.LastPlayerScreen
import app.shift.player.data.settings.NowPlayingLayout
import app.shift.player.data.settings.LyricsStyle
import app.shift.player.data.settings.VinylAppearance
import app.shift.player.data.settings.WinDiffuseLyricsConfig
import app.shift.player.data.settings.PlayerTheme
import app.shift.player.data.settings.SmartAnalysis
import app.shift.player.data.settings.MixBlend
import app.shift.player.data.settings.MixTransitionView
import app.shift.player.data.settings.TransitionWindow
import app.shift.player.playback.AutoMixVisualState
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Everything the player takes from the application it is drawn in.
 *
 * The player itself — its layout, its gestures, its animations, the lyric sheet
 * and the queue — is one piece of code for the phone and the desktop alike.
 * What differs is underneath it: where settings are kept, what an audio output
 * is, which party this device is in. Each
 * application answers those once, here, and installs its answer with
 * [PlayerPlatform.install] before the player is first drawn.
 */
interface PlayerHost {
    val settings: PlayerSettingsSource

    /** Mix it editing from the mix view; platforms without it leave it absent and the view read-only. */
    val mixIt: MixItHost? get() = null

    /** Optional in-process feed; platforms without AutoMix leave it absent. */
    val autoMixVisualState: StateFlow<AutoMixVisualState?>? get() = null

    /** Visual-only seek intent, before the scrubber dispatches its transport command. */
    fun onAutoMixScrubIntent() = Unit

    /** Incoming layer only. [blur] is off for thumbnails, independently of the reveal. */
    @Composable
    fun autoMixIncomingReveal(
        eased: () -> Float,
        reducedMotion: () -> Boolean,
        generation: Long,
        blur: Boolean,
    ): Modifier = Modifier.graphicsLayer { alpha = eased() }

    /**
     * Where [song]'s best part starts, in ms: its chorus. Null when that isn't
     * known — a guess is not worth a button.
     */
    suspend fun bestPartMs(song: Song): Long? = null

    /** Tells the host whether a player visualizer is actively on screen. */
    fun setVisualizerActive(active: Boolean) = Unit

    /** Reads the latest live audio spectrum bars (0..1) into [out], returning false if inactive or silent. */
    fun readVisualizerSpectrum(out: FloatArray): Boolean = false

    /** Live status of the one-tap Lyrics Auto-Sync engine. */
    val lyricsAutoSync: StateFlow<LyricsAutoSyncState> get() = DefaultLyricsAutoSync

    /** Starts listening to the playing song's vocals to compute the best per-song lyrics offset. */
    fun startLyricsAutoSync(
        songId: String,
        lines: List<LyricLine>,
        isPlaying: () -> Boolean,
        currentPositionMs: () -> Long,
        previousOffsetMs: Int,
    ) = Unit

    /** Cancels any in-progress auto-sync listening run. */
    fun cancelLyricsAutoSync() = Unit

    /**
     * Artwork for [song], resolving covers that live inside a remote file
     * (WebDAV, SMB) where the platform can. Returns [Song.thumbnailUrl] otherwise.
     */
    @Composable
    fun rememberRemoteArtworkUrl(song: Song?): String?

    /** The system output level the player's volume bar drives, if it drives one. */
    val volume: SystemVolume

    /** The outputs the output drawer lists, the active one marked. */
    @Composable
    fun rememberAudioOutputs(): List<AudioOutputDevice>

    /**
     * Wraps opening the output drawer in whatever it needs first — on Android,
     * the Bluetooth permission that lets it name headphones.
     */
    @Composable
    fun rememberOutputPicker(onOpen: () -> Unit): () -> Unit

    fun selectAudioOutput(id: Int?)

    /** The negotiated output format, as the pipeline row and the hi-res shine read it. */
    val outputFormat: StateFlow<OutputFormatUi>

    /** The Listen Together party this device is in, as the player draws it. */
    val party: StateFlow<PartyUi>

    suspend fun translateLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsTranslationResult

    suspend fun romanizeLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsRomanizationResult

    /** A short, non-blocking notice — a Toast on the phone. */
    fun showMessage(message: String)

    /** The full signal-chain readout: the body of the output drawer's pipeline page. */
    @Composable
    fun AudioPipelineContent(isPlaying: Boolean)

    /** The platform's existing spatial-audio setting, shown in the output drawer. */
    @Composable
    fun SpatialAudioControl() = Unit

    /** Casting to a network receiver. Absent, and so never drawn, where the platform has none. */
    val castState: StateFlow<CastUi> get() = NoCast

    /**
     * The Shift watch app as an output: the watch plays the queue the way a
     * Cast receiver does. Absent, and so never drawn, where there is no watch.
     */
    val watchOutput: StateFlow<WatchOutputUi> get() = NoWatch

    /** The output drawer opening: look for a watch in reach again. */
    fun refreshWatchOutput() = Unit

    /** Make the watch the speaker. */
    fun selectWatchOutput() = Unit

    /**
     * Another player this app shows and controls but plays none of: Cider, on
     * the phone. Absent, and so never drawn, where there is none.
     */
    val remoteOutput: StateFlow<RemoteOutputUi> get() = NoRemote

    /** Hand the player over to [remoteOutput]. */
    fun selectRemoteOutput() = Unit

    /** The device picker the output drawer's Cast row opens, in the pipeline dialog's card. */
    @Composable
    fun CastDialog(hazeState: HazeState, onDismiss: () -> Unit) = Unit

    /**
     * The ⋯ menu's frost for the player's drawers and popups — see
     * [PlayerFrost]. Null where the platform can't draw it, and the drawers
     * fall back to the player's haze.
     */
    @Composable
    fun rememberPlayerFrost(): PlayerFrost? = null

    /**
     * A moving picture of the playing song for the lyrics to lie on, where this
     * platform has something to draw one. Nothing otherwise, or until its first
     * frame: what is under it shows.
     */
    @Composable
    fun FluidBackdrop(modifier: Modifier) = Unit

    /**
     * An animated cover for [song]'s album, drawn over its still cover where
     * this platform has one; nothing otherwise, or until its first frame.
     * [tall] asks for the portrait variant, for the full-bleed banner.
     */
    @Composable
    fun CoverMotion(song: Song?, tall: Boolean, alignment: Alignment, modifier: Modifier) = Unit

    /**
     * Whether lines can be put on a share card here. False hides the pick mode
     * altogether rather than offering a mode with nowhere to put its result.
     */
    val lyricsShareAvailable: Boolean get() = false

    /**
     * The picked lines, drawn as a picture this platform can write out and send.
     * Absent, and so never called, where [lyricsShareAvailable] is false.
     */
    @Composable
    fun LyricsShareSheet(hazeState: HazeState, request: LyricsShareRequest, onDismiss: () -> Unit) = Unit

    /** Opens the shared pop-up queue sheet over the expanded player, where the host provides one. */
    fun openPlayerQueue(): Boolean = false

    /** Dismisses any open pop-up queue sheet that sits over the expanded player. */
    fun closePlayerQueue() = Unit

    /** Collapses the expanded player through the host's normal close curve. */
    fun dismissPlayer() = Unit

    /** Applies the host app's live motion scheme inside skins that opt into it. */
    @Composable
    fun StageMotionWrap(content: @Composable () -> Unit) = content()

    /** Estimated output latency (Bluetooth / USB DAC / speaker) in ms for lyric sync. */
    val audioRouteLatencyMs: StateFlow<Int> get() = DefaultZero
}

private val NoCast = MutableStateFlow(CastUi())

private val NoWatch = MutableStateFlow(WatchOutputUi())

private val NoRemote = MutableStateFlow(RemoteOutputUi())

/** What the output drawer needs to draw the other player's row. */
data class RemoteOutputUi(
    val available: Boolean = false,
    /** The other player's own name, the same in every language. */
    val name: String = "",
    /** The player is showing it. */
    val active: Boolean = false,
)

/** What the output drawer needs to draw the watch's row. */
data class WatchOutputUi(
    /** A watch with Shift on it is in reach. False (and not [active]) hides the row. */
    val available: Boolean = false,
    /** What the watch calls itself; the drawer has a generic name for when it says nothing. */
    val name: String? = null,
    /** The watch is the speaker. */
    val active: Boolean = false,
)

/** What the output drawer needs to know about casting to draw its row. */
data class CastUi(
    /** Whether this device can cast at all. False hides the row. */
    val supported: Boolean = false,
    /** The receiver the music is on now, or null when it is on this device. */
    val connectedName: String? = null,
    val connecting: Boolean = false,
)

/** Where the installed [PlayerHost] lives. */
object PlayerPlatform {
    @Volatile
    private var installed: PlayerHost? = null

    val host: PlayerHost
        get() = installed ?: error("PlayerPlatform.install() was never called")

    fun install(host: PlayerHost) {
        installed = host
    }
}

/** The settings the player reads, named and typed as the phone's AppSettings has them. */
interface PlayerSettingsSource {
    val fullBleedArtwork: StateFlow<Boolean>
    val showTotalDuration: StateFlow<Boolean> get() = DefaultFalse
    val hideSongStatus: StateFlow<Boolean>
    /** Hides the lyrics preview strip on the main and mini player screens. */
    val hideLyricsPreview: StateFlow<Boolean> get() = DefaultFalse
    val showQueueHistory: StateFlow<Boolean>
    val hideVolumeBar: StateFlow<Boolean>
    fun hideVolumeBarFor(layout: NowPlayingLayout): StateFlow<Boolean> = hideVolumeBar
    fun showAudioInfoFor(layout: NowPlayingLayout): StateFlow<Boolean> = DefaultFalse
    /** Whether the audio information stands under the progress bar, in the quality badge's place. */
    val audioInfoUnderBar: StateFlow<Boolean> get() = DefaultFalse
    val playerAmoledBlack: StateFlow<Boolean> get() = DefaultFalse
    val stageDiffuseBackground: StateFlow<Boolean> get() = DefaultFalse
    /** Hide the device status bar while the player is up. Always false where there is none. */
    val hideStatusBar: StateFlow<Boolean>
    val lastPlayerScreen: StateFlow<LastPlayerScreen>
    val lyricsStyle: StateFlow<LyricsStyle> get() = DefaultLyricsStyle
    val vinylAppearance: StateFlow<VinylAppearance> get() = DefaultVinylAppearance
    val posterVisualizer: StateFlow<Boolean> get() = DefaultPosterVisualizer
    val posterInteractiveLyrics: StateFlow<Boolean> get() = DefaultTrue
    val vinylLandscapeFullDisc: StateFlow<Boolean> get() = DefaultVinylLandscapeFullDisc
    val playerTheme: StateFlow<PlayerTheme>
    val lyricsBlur: StateFlow<Boolean>
    val lyricsOffsetMs: StateFlow<Int>
    val perSongLyricsOffsets: StateFlow<Map<String, Int>> get() = DefaultPerSongLyricsOffsets
    val winDiffuseLyrics: StateFlow<WinDiffuseLyricsConfig> get() = DefaultWinDiffuseLyrics
    val lyricsSourceOrder: StateFlow<List<LyricsSource>>
    val reduceAnimation: StateFlow<Boolean>
    val reduceDynamicBlur: StateFlow<Boolean>
    /** Turns [LocalPlayerChrome] off: glyphs and text over the artwork in plain white. */
    val disableBlendEffects: StateFlow<Boolean>
    val showNerdStats: StateFlow<Boolean>
    /** Whether the "Best Part" button is offered on the artwork. */
    val showBestPart: StateFlow<Boolean> get() = DefaultTrue
    val smartAnalysis: StateFlow<SmartAnalysis>
    /**
     * Automix's detailed stats line — both songs' analysis, then the planned
     * mix (loop lengths and what cleared them, the tempo ramp) — or null when
     * there is nothing to say beyond [smartAnalysis].
     */
    val automixDetail: StateFlow<String?>
    val smartFadeEnabled: StateFlow<Boolean>
    val autoMixArtwork: StateFlow<AutoMixArtworkPreferences> get() = defaultAutoMixArtwork
    /** True only while an analysed Automix transition is audibly mixing two tracks. */
    val smartMixInProgress: StateFlow<Boolean>
    /** The Automix blend in flight, for the scrubber's beat glow; null between blends. */
    val smartMixBlend: StateFlow<MixBlend?>
    /** The Automix blend in flight laid out for the mix popup; null between blends. */
    val smartMixView: StateFlow<MixTransitionView?>
    /** Progress through [smartMixView]'s blend, 0..1. */
    val smartMixProgress: StateFlow<Float>
    /** The next transition as planned, while the mix popup is open between blends; null otherwise. */
    val smartMixPreview: StateFlow<MixTransitionView?>
    val smartTransitionWindow: StateFlow<TransitionWindow?>
    val syncedLyrics: StateFlow<Boolean>
    val autoRomanizeLyrics: StateFlow<Boolean> get() = DefaultFalse
    val translationLanguage: StateFlow<String>

    fun setLastPlayerScreen(value: LastPlayerScreen)
    fun setLyricsOffsetMs(value: Int)
    fun setLyricsOffsetFor(songId: String, value: Int) = setLyricsOffsetMs(value)
    /** Whether the mix popup is up, so the host lays out [smartMixPreview] for it. */
    fun setMixViewOpen(open: Boolean)
}

sealed interface LyricsAutoSyncState {
    data object Idle : LyricsAutoSyncState
    data class Listening(val songId: String, val progress: Float) : LyricsAutoSyncState
    data class Synced(val songId: String, val offsetMs: Int, val previousOffsetMs: Int) : LyricsAutoSyncState
    data class Failed(val songId: String, val needsPlayback: Boolean = false) : LyricsAutoSyncState
}

private val DefaultFalse = MutableStateFlow(false)
private val DefaultZero = MutableStateFlow(0)
private val DefaultWinDiffuseLyrics = MutableStateFlow(WinDiffuseLyricsConfig())
private val DefaultTrue = MutableStateFlow(true)
private val DefaultLyricsStyle = MutableStateFlow(LyricsStyle.DEFAULT)
private val DefaultVinylAppearance = MutableStateFlow(VinylAppearance())
private val DefaultPosterVisualizer = MutableStateFlow(false)
private val DefaultVinylLandscapeFullDisc = MutableStateFlow(false)
private val DefaultPerSongLyricsOffsets = MutableStateFlow<Map<String, Int>>(emptyMap())
private val DefaultLyricsAutoSync = MutableStateFlow<LyricsAutoSyncState>(LyricsAutoSyncState.Idle)
private val defaultAutoMixArtwork: StateFlow<AutoMixArtworkPreferences> = MutableStateFlow(AutoMixArtworkPreferences())

/** The player's name for the installed host's settings, read where AppSettings used to be. */
internal val PlayerSettings: PlayerSettingsSource
    get() = PlayerPlatform.host.settings

/** The lyric offset sheet's range, in milliseconds either way. */
const val MIN_LYRICS_OFFSET_MS = -5_000
const val MAX_LYRICS_OFFSET_MS = 5_000

/** A system output level, 0..1, and the means to set it. */
interface SystemVolume {
    /** The level as the system reports it, following hardware keys and other apps. */
    val level: StateFlow<Float>
    fun set(level: Float)

    /**
     * Reads the level again. Android keeps one media volume per output and
     * swaps which is in force on a route change without announcing it.
     */
    fun refresh()
}

enum class AudioOutputKind { PHONE, WIRED, USB, BLUETOOTH, HDMI, OTHER }

data class AudioOutputDevice(
    val id: Int,
    /** Blank for a device with no name of its own; the drawer supplies one. */
    val name: String,
    val kind: AudioOutputKind,
    val isActive: Boolean = false,
    /**
     * What shape of thing a [AudioOutputKind.BLUETOOTH] device is. Buds and
     * speakers connect as the same A2DP sink, so this is worked out from the
     * device's name and class — and [BluetoothForm.UNKNOWN] wherever neither
     * says, rather than a guess drawn as fact.
     */
    val form: BluetoothForm = BluetoothForm.UNKNOWN,
)

enum class BluetoothForm { UNKNOWN, BUDS, HEADPHONES, SPEAKER, CAR }

data class OutputFormatUi(
    /** "24-bit PCM · 48 kHz" — whichever parts are known. */
    val summary: String = "",
    /**
     * Whether the music is reaching the DAC bit-perfect right now: on the
     * exclusive output, with every sample of the track carried exactly.
     */
    val bitPerfect: Boolean = false,
    /**
     * On the exclusive output, converted to the best format the DAC has because
     * it can't take the track's own. As good as this DAC gets, but not bit-perfect.
     */
    val dacLimited: Boolean = false,
    /** Set while a USB output of this phone is the one playing. */
    val usb: UsbOutputUi? = null,
)

/** How the music reaches a USB DAC, best first. */
enum class UsbPath { BITPERFECT, DIRECT, AUDIO }

/** [deviceName] is blank when the DAC gives none. */
data class UsbOutputUi(val path: UsbPath, val deviceName: String)

data class PartyUi(
    val inParty: Boolean = false,
    val controlsLocked: Boolean = false,
    val members: List<PartyMember> = emptyList(),
    val you: PartyMember? = null,
    val code: String? = null,
)

sealed interface LyricsTranslationResult {
    data class Translated(val lines: List<LyricLine>) : LyricsTranslationResult
    data class SameLanguage(val language: String) : LyricsTranslationResult
    data object Unavailable : LyricsTranslationResult
}

sealed interface LyricsRomanizationResult {
    data class Romanized(val lines: List<LyricLine>) : LyricsRomanizationResult
    data object AlreadyRomanized : LyricsRomanizationResult
    data object Unavailable : LyricsRomanizationResult
}

/** Media3's repeat modes, by value, so the transport can speak them without Media3. */
object RepeatModes {
    const val OFF = 0
    const val ONE = 1
    const val ALL = 2
}

@Composable
internal fun rememberAudioOutputs(): List<AudioOutputDevice> = PlayerPlatform.host.rememberAudioOutputs()

@Composable
internal fun rememberOutputPicker(onOpen: () -> Unit): () -> Unit =
    PlayerPlatform.host.rememberOutputPicker(onOpen)

@Composable
internal fun rememberRemoteArtworkUrl(song: Song?): String? =
    PlayerPlatform.host.rememberRemoteArtworkUrl(song)

@Composable
internal fun AudioPipelineContent(isPlaying: Boolean) =
    PlayerPlatform.host.AudioPipelineContent(isPlaying)

/**
 * What the mix view edits through: Mix it's switch, its per-pair settings and shape,
 * and its preview. The platform owns where they are kept and how a preview plays.
 */
interface MixItHost {
    val enabled: StateFlow<Boolean>
    val pairs: StateFlow<Map<String, app.shift.player.playback.smart.MixItPair>>
    val shape: StateFlow<app.shift.player.playback.smart.MixItShape>
    val preview: StateFlow<app.shift.player.playback.MixItPreviewState>
    fun setEnabled(on: Boolean)
    fun savePair(fromId: String, toId: String, pair: app.shift.player.playback.smart.MixItPair)
    fun resetPair(fromId: String, toId: String)
    fun saveShape(shape: app.shift.player.playback.smart.MixItShape)
    fun startPreview()
    fun stopPreview()

    /** The rest of Mix it — presets, effects, bass swap — in the app's own sheet. */
    fun openMore()
}
