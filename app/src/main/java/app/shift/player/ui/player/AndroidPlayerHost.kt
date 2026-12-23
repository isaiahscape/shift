package app.shift.player.ui.player

import android.os.Build
import app.shift.player.playback.audio.LyricsAutoSyncEngine
import app.shift.player.playback.audio.PosterSpectrumTap
import app.shift.player.ui.components.AudioPipelineContent as AppAudioPipelineContent
import app.shift.player.ui.components.CastDialog as AppCastDialog
import app.shift.player.ui.components.rememberRemoteArtworkUrl as rememberAppRemoteArtworkUrl
import app.shift.player.ui.replay.year.BestPartStart
import app.shift.player.ui.replay.year.BestParts
import app.shift.player.wear.WearBridge
import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.shift.player.R
import app.shift.player.data.NerdStats
import app.shift.player.data.cider.CiderRemote
import app.shift.player.ui.icons.SfIcons
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.data.listentogether.ListenTogether
import app.shift.player.data.lyrics.LyricLine
import app.shift.player.data.lyrics.LyricsTranslation
import app.shift.player.data.model.Song
import app.shift.player.ui.applemusic.SongMotionArt
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.NowPlayingLayout
import app.shift.player.data.settings.TransitionWindow
import app.shift.player.data.settings.LastPlayerScreen
import app.shift.player.playback.AudioOutputStatus
import app.shift.player.playback.AudioRouting
import app.shift.player.playback.AutoMixVisualFeed
import app.shift.player.playback.fromCider
import app.shift.player.ui.mixit.MixItSheetRequest
import app.shift.player.playback.MixItPreviewer
import app.shift.player.playback.smart.MixItPair
import app.shift.player.playback.smart.MixItShape
import app.shift.player.playback.audio.bitperfect.BitPerfectOutput
import app.shift.player.playback.audio.bitperfect.DacVolume
import app.shift.player.playback.cast.CastController
import app.shift.player.ui.components.backdrop.backdrops.SnapshotBackdrop
import app.shift.player.ui.components.backdrop.backdrops.rememberSnapshotBackdrop
import app.shift.player.ui.components.backdrop.backdrops.snapshotBackdropSource
import app.shift.player.ui.components.PlayerQueueBridge
import app.shift.player.ui.components.menuBackdropFrost
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.util.Locale
import kotlin.math.roundToInt

private val NoTransition = MutableStateFlow<TransitionWindow?>(null)

/**
 * The phone's answers to [PlayerHost]: AppSettings,
 * AudioRouting and the music stream's volume, the party, and the lyric
 * translation endpoint — each exactly what the player read directly before it
 * moved into the shared module.
 */
class AndroidPlayerHost(context: Context) : PlayerHost {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = Handler(Looper.getMainLooper())

    private val autoSyncEngine = LyricsAutoSyncEngine(
        saveOffset = AppSettings::setLyricsOffsetFor,
    )

    override fun setVisualizerActive(active: Boolean) {
        PosterSpectrumTap.active = active
    }

    override fun readVisualizerSpectrum(out: FloatArray): Boolean =
        PosterSpectrumTap.read(out)

    override val lyricsAutoSync get() = autoSyncEngine.state

    override fun startLyricsAutoSync(
        songId: String,
        lines: List<LyricLine>,
        isPlaying: () -> Boolean,
        currentPositionMs: () -> Long,
        previousOffsetMs: Int,
    ) {
        autoSyncEngine.start(songId, lines, isPlaying, currentPositionMs, previousOffsetMs)
    }

    override fun cancelLyricsAutoSync() {
        autoSyncEngine.cancel()
    }

    override val autoMixVisualState get() = AutoMixVisualFeed.state

    override val mixIt: MixItHost = object : MixItHost {
        override val enabled get() = AppSettings.mixItEnabled
        override val pairs get() = AppSettings.mixItPairs
        override val shape get() = AppSettings.mixIt
        override val preview get() = MixItPreviewer.state
        override fun setEnabled(on: Boolean) = AppSettings.setMixItEnabled(on)
        override fun savePair(fromId: String, toId: String, pair: MixItPair) = AppSettings.setMixItPair(fromId, toId, pair)
        override fun resetPair(fromId: String, toId: String) = AppSettings.resetMixItPair(fromId, toId)
        override fun saveShape(shape: MixItShape) = AppSettings.setMixIt(shape)
        override fun startPreview() {
            MixItPreviewer.start()
        }
        override fun stopPreview() = MixItPreviewer.stop()
        override fun openMore() {
            MixItSheetRequest.open = true
        }
    }

    override fun onAutoMixScrubIntent() = AutoMixVisualFeed.cancel()

    @Composable
    override fun autoMixIncomingReveal(
        eased: () -> Float,
        reducedMotion: () -> Boolean,
        generation: Long,
        blur: Boolean,
    ): Modifier = androidAutoMixIncomingReveal(eased, reducedMotion, generation, blur)

    override val settings: PlayerSettingsSource = object : PlayerSettingsSource {
        override val fullBleedArtwork get() = AppSettings.fullBleedArtwork
        override val showTotalDuration get() = AppSettings.showTotalDuration
        override val hideSongStatus get() = AppSettings.hideSongStatus
        override val hideLyricsPreview get() = AppSettings.hideLyricsPreview
        override val showQueueHistory get() = AppSettings.showQueueHistory
        override val hideVolumeBar get() = AppSettings.hideVolumeBar
        override fun hideVolumeBarFor(layout: NowPlayingLayout) = when (layout) {
            NowPlayingLayout.DEFAULT -> AppSettings.hideVolumeBar
            NowPlayingLayout.VINYL -> AppSettings.hideVinylVolumeBar
            NowPlayingLayout.POSTER -> AppSettings.hidePosterVolumeBar
            NowPlayingLayout.STAGE -> AppSettings.hideStageVolumeBar
        }
        override fun showAudioInfoFor(layout: NowPlayingLayout) = when (layout) {
            NowPlayingLayout.DEFAULT -> AppSettings.showDefaultAudioInfo
            NowPlayingLayout.VINYL -> AppSettings.showVinylAudioInfo
            NowPlayingLayout.POSTER -> AppSettings.showPosterAudioInfo
            NowPlayingLayout.STAGE -> AppSettings.showStageAudioInfo
        }
        override val audioInfoUnderBar get() = AppSettings.audioInfoUnderBar
        override val playerAmoledBlack get() = AppSettings.playerAmoledBlack
        override val stageDiffuseBackground get() = AppSettings.stageDiffuseBackground
        override val hideStatusBar get() = AppSettings.hideStatusBarInPlayer
        override val lastPlayerScreen get() = AppSettings.lastPlayerScreen
        override val lyricsStyle get() = AppSettings.lyricsStyle
        override val vinylAppearance get() = AppSettings.vinylAppearance
        override val posterVisualizer get() = AppSettings.posterVisualizer
        override val posterInteractiveLyrics get() = AppSettings.posterInteractiveLyrics
        override val vinylLandscapeFullDisc get() = AppSettings.vinylLandscapeFullDisc
        override val playerTheme get() = AppSettings.playerTheme
        override val lyricsBlur get() = AppSettings.lyricsBlur
        override val lyricsOffsetMs get() = AppSettings.lyricsOffsetMs
        override val winDiffuseLyrics get() = AppSettings.winDiffuseLyrics
        override val perSongLyricsOffsets get() = AppSettings.perSongLyricsOffsets
        override val lyricsSourceOrder get() = AppSettings.lyricsSourceOrder
        override val reduceAnimation get() = AppSettings.reduceAnimation
        override val reduceDynamicBlur get() = AppSettings.reduceDynamicBlur
        override val disableBlendEffects get() = AppSettings.disableBlendEffects
        override val showNerdStats get() = AppSettings.showNerdStats
        override val showBestPart get() = AppSettings.showBestPart
        override val smartAnalysis get() = AppSettings.smartAnalysis
        override val automixDetail get() = AppSettings.automixDetail
        override val smartFadeEnabled get() = AppSettings.smartFadeEnabled
        override val autoMixArtwork get() = AppSettings.autoMixArtwork
        override val smartMixInProgress get() = AppSettings.smartMixInProgress
        override val smartMixBlend get() = AppSettings.smartMixBlend
        override val smartMixView get() = AppSettings.smartMixView
        override val smartMixProgress get() = AppSettings.smartMixProgress
        override val smartMixPreview get() = AppSettings.smartMixPreview
        // Planned for the song Shift has paused, not for the one Cider is playing.
        override val smartTransitionWindow
            get() = if (CiderRemote.inPlayer.value) NoTransition else AppSettings.smartTransitionWindow
        override val syncedLyrics get() = AppSettings.syncedLyrics
        override val autoRomanizeLyrics get() = AppSettings.autoRomanizeLyrics
        override val translationLanguage get() = AppSettings.translationLanguage

        override fun setLastPlayerScreen(value: LastPlayerScreen) = AppSettings.setLastPlayerScreen(value)
        override fun setLyricsOffsetMs(value: Int) = AppSettings.setLyricsOffsetMs(value)
        override fun setLyricsOffsetFor(songId: String, value: Int) = AppSettings.setLyricsOffsetFor(songId, value)
        override fun setMixViewOpen(open: Boolean) {
            // The Mix it sheet reads the same previews: the popup closing never cuts it off.
            AppSettings.mixViewOpen.value = open || MixItSheetRequest.open
        }
    }

    override suspend fun bestPartMs(song: Song): Long? {
        if (song.fromCider) return null
        return BestParts.startFor(app, song)
            .takeIf { it.source != BestPartStart.Source.FALLBACK }
            ?.startMs
    }

    @Composable
    override fun rememberRemoteArtworkUrl(song: Song?): String? =
        rememberAppRemoteArtworkUrl(song)

    // Lazy, all three: the player is not the first thing the process does, and
    // none of these objects should be woken for a launch that never opens it.
    override val volume: SystemVolume by lazy { CastAwareVolume(MusicStreamVolume(app), scope) }

    @Composable
    override fun rememberAudioOutputs(): List<AudioOutputDevice> {
        val outputs = rememberAndroidAudioOutputs()
        val cast by CastController.state.collectAsStateWithLifecycle()
        val watch by WearBridge.watchOutput.collectAsStateWithLifecycle()
        val cider by CiderRemote.inPlayer.collectAsStateWithLifecycle()
        // While a receiver is the speaker no output of this phone is the one
        // playing, so none of them is lit; the Cast, watch or Cider row is.
        return if (cast.casting || watch.active || cider) outputs.map { it.copy(isActive = false) } else outputs
    }

    @Composable
    override fun rememberOutputPicker(onOpen: () -> Unit): () -> Unit = rememberAndroidOutputPicker(onOpen)

    override fun selectAudioOutput(id: Int?) {
        // Picking an output of this phone is picking this phone: the receiver
        // is let go of, and the music carries on here if it was playing.
        if (CastController.state.value.casting) CastController.disconnect(resumeHere = true)
        AudioRouting.select(id)
        WearBridge.leaveWatchOutput()
        CiderRemote.leavePlayer()
    }

    override val remoteOutput: StateFlow<RemoteOutputUi> by lazy {
        combine(
            AppSettings.ciderLink,
            AppSettings.ciderPc,
            CiderRemote.inPlayer,
            // Shift's music stops for Cider, which in a party would stop it for everybody.
            ListenTogether.state.map { it.inParty }.distinctUntilChanged(),
        ) { link, pc, active, inParty ->
            RemoteOutputUi(available = CiderRemote.isConnected(link, pc) && !inParty, name = "Cider", active = active)
        }.stateIn(scope, SharingStarted.Eagerly, RemoteOutputUi())
    }

    override fun selectRemoteOutput() {
        // Neither hands the music back to this phone: it is about to be paused.
        if (CastController.state.value.casting) CastController.disconnect(resumeHere = false)
        WearBridge.leaveWatchOutput(resumeHere = false)
        CiderRemote.enterPlayer()
    }

    override val watchOutput: StateFlow<WatchOutputUi> by lazy {
        WearBridge.watchOutput
            .map { WatchOutputUi(available = it.available, name = it.name, active = it.active) }
            .stateIn(scope, SharingStarted.Eagerly, WatchOutputUi())
    }

    override fun refreshWatchOutput() = WearBridge.refreshWatchOutput(app)

    override fun selectWatchOutput() {
        // One speaker at a time: a receiver lets go first, quietly, and the
        // watch picks the queue up from where the phone's player is.
        if (CastController.state.value.casting) CastController.disconnect(resumeHere = false)
        CiderRemote.leavePlayer()
        WearBridge.selectWatchOutput()
    }

    override val outputFormat: StateFlow<OutputFormatUi> by lazy {
        val own = combine(
            AudioOutputStatus.current,
            BitPerfectOutput.status,
            NerdStats.current.map { it.isDsd() }.distinctUntilChanged(),
            CastController.state.map { it.casting }.distinctUntilChanged(),
            WearBridge.watchOutput.map { it.active }.distinctUntilChanged(),
        ) { status, bitPerfect, dsd, casting, watch ->
            status.toOutputFormat(bitPerfect, dsd, playingElsewhere = casting || watch)
        }
        // Cider's song never comes near this phone's output, so there is no format to tell.
        combine(own, CiderRemote.inPlayer) { format, cider -> if (cider) OutputFormatUi() else format }.stateIn(
            scope,
            SharingStarted.Eagerly,
            AudioOutputStatus.current.value.toOutputFormat(
                BitPerfectOutput.status.value,
                dsd = NerdStats.current.value.isDsd(),
                playingElsewhere = CastController.state.value.casting || WearBridge.watchOutput.value.active,
            ),
        )
    }

    override val party: StateFlow<PartyUi> by lazy {
        combine(
            ListenTogether.state,
            CiderRemote.inPlayer,
            CiderRemote.latest.map { it?.canControl == true }.distinctUntilChanged(),
        ) { state, cider, canControl ->
            // Only the public link: shown like a party whose host has the controls.
            state.toPartyUi().let { if (cider) it.copy(controlsLocked = !canControl) else it }
        }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, ListenTogether.state.value.toPartyUi())
    }

    override suspend fun translateLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsTranslationResult =
        when (val result = LyricsTranslation.translate(trackId, lines, targetLanguageTag)) {
            is LyricsTranslation.Result.Translated -> LyricsTranslationResult.Translated(result.lines)
            is LyricsTranslation.Result.SameLanguage -> LyricsTranslationResult.SameLanguage(result.language)
            LyricsTranslation.Result.Unavailable -> LyricsTranslationResult.Unavailable
        }

    override suspend fun romanizeLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsRomanizationResult =
        when (val result = LyricsTranslation.romanize(trackId, lines, targetLanguageTag)) {
            is LyricsTranslation.RomanizationResult.Romanized -> LyricsRomanizationResult.Romanized(result.lines)
            LyricsTranslation.RomanizationResult.AlreadyRomanized -> LyricsRomanizationResult.AlreadyRomanized
            LyricsTranslation.RomanizationResult.Unavailable -> LyricsRomanizationResult.Unavailable
        }

    override fun openPlayerQueue(): Boolean = PlayerQueueBridge.open()

    override fun closePlayerQueue() = PlayerQueueBridge.close()

    override fun dismissPlayer() = PlayerQueueBridge.dismissPlayer()

    @Composable
    override fun StageMotionWrap(content: @Composable () -> Unit) = PlayerQueueBridge.WrapWithAppMotion(content)

    override val audioRouteLatencyMs: StateFlow<Int> by lazy {
        AudioOutputStatus.current
            .map { snap -> estimateAudioRouteLatencyMs(snap) }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, 0)
    }

    override fun showMessage(message: String) {
        main.post { Toast.makeText(app, message, Toast.LENGTH_SHORT).show() }
    }

    @Composable
    override fun SpatialAudioControl() {
        val spatial by AppSettings.spatialAudio.collectAsStateWithLifecycle()
        val bypassed by BitPerfectOutput.ready.collectAsStateWithLifecycle()
        val format by NerdStats.current.collectAsStateWithLifecycle()
        val isActive = spatial && !bypassed
        AudioOutputOptionRow(
            icon = SfIcons.SurroundSound,
            title = stringResource(R.string.spatial_audio),
            subtitle = stringResource(
                when {
                    format?.isDolbyAtmos == true -> R.string.spatial_audio_atmos_subtitle
                    isActive -> R.string.spatial_audio_on_subtitle
                    else -> R.string.spatial_audio_subtitle
                },
            ),
            enabled = !bypassed,
            active = isActive,
            showChevronWhenNoTrailing = false,
            onClick = { AppSettings.setSpatialAudio(!spatial) },
            trailing = if (isActive) {
                {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else null,
        )
    }

    override val castState: StateFlow<CastUi> by lazy {
        CastController.ensureStarted(app)
        CastController.state
            .map { CastUi(supported = it.supported, connectedName = it.connectedName, connecting = it.connecting) }
            .stateIn(scope, SharingStarted.Eagerly, CastUi())
    }

    @Composable
    override fun FluidBackdrop(modifier: Modifier) = DiffuseBackdrop(modifier)

    @Composable
    override fun CoverMotion(song: Song?, tall: Boolean, alignment: Alignment, modifier: Modifier) =
        SongMotionArt(song, tall, alignment, modifier)

    @Composable
    override fun CastDialog(hazeState: HazeState, onDismiss: () -> Unit) =
        AppCastDialog(hazeState = hazeState, onDismiss = onDismiss)

    @Composable
    override fun AudioPipelineContent(isPlaying: Boolean) =
        AppAudioPipelineContent(isPlaying = isPlaying)

    // The ⋯ menu's own material: a still of the player, blurred under each
    // panel exactly as [menuBackdropFrost] blurs it under the menu. Below
    // Android 12 there is no RenderEffect to blur it with.
    @Composable
    override fun rememberPlayerFrost(): PlayerFrost? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val backdrop = rememberSnapshotBackdrop()
        return remember(backdrop) { BackdropPlayerFrost(backdrop) }
    }

    // The phone is the platform that can turn picked lyrics into a picture: a
    // bitmap, a canvas, the gallery and the chooser are all Android's here. The
    // desktop has no answer to it, so it never sees the pick mode at all.
    override val lyricsShareAvailable: Boolean get() = true

    @Composable
    override fun LyricsShareSheet(
        hazeState: HazeState,
        request: LyricsShareRequest,
        onDismiss: () -> Unit,
    ) = AndroidLyricsShareSheet(hazeState = hazeState, request = request, onDismiss = onDismiss)
}

/**
 * The output's format line, and whether the track is reaching the DAC
 * bit-perfect. On the exclusive output the format is the one written to
 * the DAC, not the ordinary AudioTrack's, which is idle meanwhile.
 */
private fun AudioOutputStatus.Snapshot.toOutputFormat(
    bitPerfect: BitPerfectOutput.Status,
    dsd: Boolean,
    playingElsewhere: Boolean,
): OutputFormatUi {
    val encoding = if (bitPerfect.active) "${bitPerfect.outputBits}-bit PCM" else AudioOutputStatus.encodingLabel(this)
    val rate = (if (bitPerfect.active) bitPerfect.sampleRateHz else actualSampleRateHz)?.takeIf { it > 0 }
    val format = if (rate == null) {
        encoding
    } else {
        "$encoding · ${"%.1f".format(Locale.ROOT, rate / 1000f).removeSuffix(".0")} kHz"
    }
    val dacLimited = bitPerfect.active && bitPerfect.dacLimited
    return outputPathUi(routeKind, deviceName, bitPerfect, dsd, playingElsewhere)
        .copy(summary = if (dacLimited) "$format · DAC max" else format)
}

private fun NerdStats.Snapshot?.isDsd(): Boolean = this?.mimeType?.startsWith("audio/dsd") == true

private fun ListenTogether.State.toPartyUi() = PartyUi(
    inParty = inParty,
    controlsLocked = controlsLocked,
    members = members,
    you = you,
    code = code,
)

/**
 * The volume bar's level: the receiver's while the music is on one, the DAC's
 * own while direct USB output drives it, the music stream's otherwise. The two are different numbers on different devices, and
 * the bar must never show one while moving the other.
 */
private class CastAwareVolume(
    private val system: SystemVolume,
    scope: CoroutineScope,
) : SystemVolume {
    init {
        // The output moved, or a volume in force changed: Android's is read again.
        VolumeFollowsRoute(
            scope,
            combine(
                AudioOutputStatus.current,
                BitPerfectOutput.status,
                AudioRouting.selectedId,
                AudioRouting.newest,
                BitPerfectOutput.volumeEvents,
            ) { _, _, _, _, _ -> },
            system::refresh,
        )
    }

    private val ownLevel = combine(
        system.level,
        CastController.volume,
        CastController.state.map { it.casting },
        WearBridge.watchOutput,
        // The DAC's own level, else the loudness being held while Android will not lower its volume.
        combine(DacVolume.level, BitPerfectOutput.guardedMediaLevel) { dac, held -> dac ?: held },
    ) { phone, receiver, casting, watch, dac ->
        when {
            casting -> receiver
            watch.active -> watch.volume
            // Direct USB: the music stream no longer reaches the DAC, so its
            // own hardware volume is the only one that means anything.
            dac != null -> dac
            else -> phone
        }
    }

    override val level: StateFlow<Float> = combine(
        ownLevel,
        CiderRemote.inPlayer,
        CiderRemote.latest.map { it?.volume }.distinctUntilChanged(),
    ) { own, cider, volume -> if (cider) volume ?: own else own }
        .stateIn(scope, SharingStarted.Eagerly, system.level.value)

    override fun set(level: Float) {
        when {
            CiderRemote.inPlayer.value -> CiderRemote.setVolume(level)
            CastController.state.value.casting -> CastController.setVolume(level)
            WearBridge.watchOutput.value.active -> WearBridge.setWatchVolume(level)
            DacVolume.level.value != null -> DacVolume.set(level)
            else -> system.set(level)
        }
    }

    override fun refresh() = system.refresh()
}

/**
 * The music stream's volume. Hardware keys and the system panel change it
 * behind the app's back, so Settings is watched and the level follows.
 */
private class MusicStreamVolume(private val context: Context) : SystemVolume {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val _level = MutableStateFlow(read())
    override val level: StateFlow<Float> = _level.asStateFlow()

    init {
        context.contentResolver.registerContentObserver(
            Settings.System.CONTENT_URI,
            true,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = refresh()
            },
        )
        // The system's own notice of a music volume change, which also covers a change of output.
        androidx.core.content.ContextCompat.registerReceiver(
            context,
            object : android.content.BroadcastReceiver() {
                override fun onReceive(context: Context, intent: android.content.Intent) {
                    if (intent.getIntExtra(EXTRA_STREAM_TYPE, -1) == AudioManager.STREAM_MUSIC) refresh()
                }
            },
            android.content.IntentFilter(VOLUME_CHANGED_ACTION),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private companion object {
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        const val EXTRA_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
    }

    private fun max(): Int = manager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15

    private fun read(): Float =
        (manager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0).toFloat() / max()

    override fun set(level: Float) {
        manager?.setStreamVolume(AudioManager.STREAM_MUSIC, (level * max()).roundToInt(), 0)
    }

    override fun refresh() {
        _level.value = read()
    }
}

private class BackdropPlayerFrost(private val backdrop: SnapshotBackdrop) : PlayerFrost {
    @Composable
    override fun Modifier.frostSource(): Modifier = snapshotBackdropSource(backdrop)

    override fun capture() = backdrop.capture()

    override fun release() = backdrop.release()

    override fun Modifier.frostPanel(shape: Shape, fill: Color): Modifier = menuBackdropFrost(backdrop, shape, fill)
}

/**
 * Safe output-route latency estimate (ms) so Bluetooth A2DP, HDMI, and buffered
 * USB DAC paths stay visually aligned with synced lyrics without touching audio timing.
 */
private fun estimateAudioRouteLatencyMs(snapshot: AudioOutputStatus.Snapshot): Int =
    when (snapshot.routeKind) {
        AudioRouting.Kind.BLUETOOTH -> 180
        AudioRouting.Kind.HDMI -> 80
        AudioRouting.Kind.USB -> {
            val frames = snapshot.bufferSize ?: return 40
            val rate = snapshot.actualSampleRateHz?.takeIf { it > 0 } ?: 48_000
            ((frames.toLong() * 1_000L) / rate).toInt().coerceIn(0, 160)
        }
        else -> 0
    }
