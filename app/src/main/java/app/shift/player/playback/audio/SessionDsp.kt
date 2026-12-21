package app.shift.player.playback.audio

import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.EqualizerMode
import app.shift.player.playback.AudioOutputStatus
import app.shift.player.playback.CrossfadeController
import app.shift.player.playback.EqualizerProcessor
import app.shift.player.playback.LoudnessProcessor
import app.shift.player.playback.SpatialAudioProcessor
import app.shift.player.playback.TransitionFilterProcessor
import kotlin.math.pow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import app.shift.player.playback.toneCurve
import app.shift.player.playback.manualCurve

/**
 * The effects both players carry, one set each, and which set belongs to the
 * session player. The sets stay with their players; only the roles trade
 * places, at every handoff.
 */
internal class SessionDsp(
    private val scope: CoroutineScope,
    /** The player the session is on, read on the main thread. */
    private val player: () -> ExoPlayer?,
) {
    /** The stages built into one player's sink. */
    class Chain(
        val spatial: SpatialAudioProcessor,
        val equalizer: EqualizerProcessor,
        val filter: TransitionFilterProcessor,
        val loudness: LoudnessProcessor,
    )

    private fun chain() = Chain(
        SpatialAudioProcessor(),
        EqualizerProcessor(),
        TransitionFilterProcessor(),
        LoudnessProcessor().apply { gainFor = ::loudnessGainFor },
    )

    val first = chain()
    val second = chain()

    /** A chain of its own for a Mix it preview player, outside the session's two. */
    fun previewChain(): Chain = chain()

    /** Read on the playback thread to tell the audible sink from the spare. */
    var activeFilter: TransitionFilterProcessor = first.filter
        private set
    var spareFilter: TransitionFilterProcessor = second.filter
        private set

    /**
     * Whether the format currently arriving at the active player's decoder
     * is Dolby Atmos (E-AC-3 JOC). Widening a JOC stream would fight the
     * object-based mix Dolby already spatializes, so the effect is forced
     * off for as long as this is true.
     */
    var activeTrackIsDolbyAtmos = false

    fun swapRoles() {
        val held = activeFilter
        activeFilter = spareFilter
        spareFilter = held
    }

    /** Back to the roles the first player is built with. */
    fun resetRoles() {
        activeFilter = first.filter
        spareFilter = second.filter
    }

    /**
     * The loudness stage on the session player. Read off [activeFilter]'s role,
     * so the two can never disagree about which sink is which.
     */
    private fun activeLoudness(): LoudnessProcessor =
        if (activeFilter === first.filter) first.loudness else second.loudness

    private fun spareLoudness(): LoudnessProcessor =
        if (activeFilter === first.filter) second.loudness else first.loudness

    /** Points the session player's loudness at the track now queued after it. */
    fun followQueue(exoPlayer: ExoPlayer) {
        updateAlbumContexts(exoPlayer)
        activeLoudness().nextMediaId = nextMediaIdOf(exoPlayer)
    }

    /** Points the spare player's loudness at the track it is being armed with. */
    fun armSpare(mediaId: String, nextMediaId: String?) = spareLoudness().track(mediaId, nextMediaId)

    fun armSpare(mediaId: String, standby: ExoPlayer) {
        updateAlbumContexts(standby)
        armSpare(mediaId, nextMediaIdOf(standby))
    }

    fun setBlendTrim(trim: Float) {
        first.loudness.setBlendTrim(trim)
        second.loudness.setBlendTrim(trim)
    }

    fun parkEchoes() {
        first.filter.parkEcho()
        second.filter.parkEcho()
    }

    /**
     * Observes DSP-related settings (spatial audio, ReplayGain and equalizer) on [scope] and pushes updates into both player chains.
     */
    fun observeSettings() {
        scope.launch {
            AppSettings.spatialAudio.collect { applySpatialAudioEnabled() }
        }
        scope.launch {
            combine(
                AppSettings.replayGainMode,
                AppSettings.replayGainPreampDb,
                AppSettings.replayGainPreventClipping,
            ) { _, _, _ -> Unit }.collect {
                setupLoudness(player()?.currentMediaItem?.mediaId)
            }
        }
        scope.launch {
            // Explicit <Any, _>: these flows have mixed element types, and
            // letting the reified vararg combine() infer T lands on an
            // intersection type. Nothing is read out of the array — the
            // equaliser reads the settings it wants directly — because seven
            // sources of one curve is seven chances to destructure them in the
            // wrong order.
            combine<Any, Unit>(
                AppSettings.equalizerEnabled,
                AppSettings.equalizerMode,
                AppSettings.equalizerToneX,
                AppSettings.equalizerToneY,
                AppSettings.equalizerFocused,
                AppSettings.equalizerBalance,
                AppSettings.equalizerBands,
                AppSettings.equalizerPreampDb,
                AppSettings.equalizerAutoPreamp,
                AppSettings.equalizerLimiter,
            ) { }.collect { applyEqualizer() }
        }
    }

    fun applyEqualizer() {
        val enabled = AppSettings.equalizerEnabled.value
        val curve = when (AppSettings.equalizerMode.value) {
            EqualizerMode.DYNAMIC -> toneCurve(
                x = AppSettings.equalizerToneX.value,
                y = AppSettings.equalizerToneY.value,
                focused = AppSettings.equalizerFocused.value,
            )
            EqualizerMode.MANUAL -> manualCurve(
                bandsDb = AppSettings.equalizerBands.value,
                manualPreampDb = AppSettings.equalizerPreampDb.value,
                autoPreamp = AppSettings.equalizerAutoPreamp.value,
            )
        }
        val balance = AppSettings.equalizerBalance.value
        val limiter = AppSettings.equalizerLimiter.value
        first.equalizer.limiterEnabled = limiter
        second.equalizer.limiterEnabled = limiter
        first.equalizer.setTuning(enabled, curve, balance)
        second.equalizer.setTuning(enabled, curve, balance)
    }

    /**
     * The effective spatial-audio state: the user's toggle, unless the
     * active player's decoder is currently on a Dolby Atmos (E-AC-3 JOC)
     * stream, in which case it's forced off. [activeTrackIsDolbyAtmos] only
     * ever describes the active player — see [formatListener] — so both
     * processors are kept in lockstep rather than tracking a role swap.
     */
    fun applySpatialAudioEnabled() {
        val enabled = AppSettings.spatialAudio.value && !activeTrackIsDolbyAtmos
        first.spatial.enabled = enabled
        second.spatial.enabled = enabled
    }

    /**
     * The linear gain [LoudnessProcessor] applies to [mediaId]: its ReplayGain,
     * bounded, or exactly 1 when it has none or ReplayGain is off.
     *
     * Called on the audio thread, so it only reads things that are safe there:
     * StateFlow values and [ReplayGainStore]'s memory.
     */
    fun loudnessGainFor(mediaId: String): Float = replayGainDb(mediaId)
        ?.let { 10.0.pow(it.toDouble().coerceIn(MIN_REPLAYGAIN_DB, MAX_REPLAYGAIN_DB) / 20.0).toFloat() }
        ?: 1f

    private fun replayGainDb(mediaId: String?): Float? {
        val mode = AppSettings.replayGainMode.value
        if (mode == app.shift.player.data.settings.ReplayGainMode.OFF) return null
        val id = mediaId?.takeIf { it.isNotBlank() } ?: return null
        val info = ReplayGainStore.infoFor(id) ?: return null
        return ReplayGainStore.computeGainDb(
            info = info,
            mode = mode,
            isAlbumContext = ReplayGainStore.isAlbumContextFor(id),
            preampDb = AppSettings.replayGainPreampDb.value,
            preventClipping = AppSettings.replayGainPreventClipping.value,
        )
    }

    /**
     * Points the session player's loudness stage at [mediaId] and the track
     * queued after it, and publishes the figure for the pipeline readout.
     *
     * Only the session player's: the spare is pointed at its own track when a
     * transition arms it — see [CrossfadeController]'s `onArmIncoming` — which
     * is the whole point of the stage being per player.
     */
    fun setupLoudness(mediaId: String?) {
        val exoPlayer = player() ?: return
        updateAlbumContexts(exoPlayer)
        activeLoudness().track(mediaId, nextMediaIdOf(exoPlayer))
        publishLoudnessFor(mediaId)
    }

    private fun updateAlbumContexts(exoPlayer: ExoPlayer) {
        val cur = exoPlayer.currentMediaItemIndex
        if (cur in 0 until exoPlayer.mediaItemCount) {
            val id = exoPlayer.getMediaItemAt(cur).mediaId
            ReplayGainStore.setAlbumContext(id, isAlbumContextAt(exoPlayer, cur))
        }
        val next = exoPlayer.nextMediaItemIndex
        if (next != C.INDEX_UNSET && next in 0 until exoPlayer.mediaItemCount) {
            val nextId = exoPlayer.getMediaItemAt(next).mediaId
            ReplayGainStore.setAlbumContext(nextId, isAlbumContextAt(exoPlayer, next))
        }
    }

    private fun isAlbumContextAt(exoPlayer: ExoPlayer, index: Int): Boolean {
        if (exoPlayer.shuffleModeEnabled) return false
        val count = exoPlayer.mediaItemCount
        if (count < 2 || index !in 0 until count) return false
        val item = exoPlayer.getMediaItemAt(index)
        val album = item.mediaMetadata.albumTitle?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val artist = (item.mediaMetadata.albumArtist ?: item.mediaMetadata.artist)?.toString()?.trim().orEmpty()
        fun matchesNeighbor(neighborIndex: Int): Boolean {
            if (neighborIndex == index || neighborIndex !in 0 until count) return false
            val other = exoPlayer.getMediaItemAt(neighborIndex)
            val otherAlbum = other.mediaMetadata.albumTitle?.toString()?.trim() ?: return false
            if (!album.equals(otherAlbum, ignoreCase = true)) return false
            val otherArtist = (other.mediaMetadata.albumArtist ?: other.mediaMetadata.artist)?.toString()?.trim().orEmpty()
            return artist.isEmpty() || otherArtist.isEmpty() || artist.equals(otherArtist, ignoreCase = true)
        }
        return matchesNeighbor(index - 1) || matchesNeighbor(index + 1)
    }

    /** The track [exoPlayer] will move onto gaplessly, if any. */
    private fun nextMediaIdOf(exoPlayer: ExoPlayer): String? {
        val next = exoPlayer.nextMediaItemIndex
        if (next == C.INDEX_UNSET || next !in 0 until exoPlayer.mediaItemCount) return null
        return exoPlayer.getMediaItemAt(next).mediaId
    }

    private fun publishLoudnessFor(mediaId: String?) =
        AudioOutputStatus.publishLoudness(gainDb = replayGainDb(mediaId), lufs = null)

    private companion object {
        /** Bounds on a track's ReplayGain, in decibels. */
        const val MIN_REPLAYGAIN_DB = -20.0
        const val MAX_REPLAYGAIN_DB = 12.0
    }
}
