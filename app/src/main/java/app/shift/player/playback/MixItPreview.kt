/*
 * Shift: "Preview this mix" for the Mix it editor.
 *
 * Previewing a hand-made transition on two players of its own is adapted from
 * the Mix It editor in Mochy Music by @realidkroo
 * (https://github.com/realidkroo/Mochy-Music, GPL-3.0;
 * playback/MixItPreviewController.kt). See NOTICE.
 */

package app.shift.player.playback

import androidx.annotation.OptIn
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import app.shift.player.data.settings.AppSettings
import app.shift.player.playback.audio.SessionDsp
import app.shift.player.playback.player.PlayerFactory
import app.shift.player.playback.smart.TransitionPlan
import app.shift.player.playback.smart.glideFactor
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** The editor's handle on the preview, which the playback service owns. */
object MixItPreviewer {
    internal val mutableState = MutableStateFlow(MixItPreviewState())
    val state: StateFlow<MixItPreviewState> = mutableState.asStateFlow()

    @Volatile
    private var preview: MixItPreview? = null

    internal fun attach(preview: MixItPreview) {
        this.preview = preview
    }

    internal fun detach() {
        preview?.release()
        preview = null
    }

    /** Previews the upcoming mix as it stands; false when there is none to preview. */
    fun start(): Boolean = preview?.start() == true

    fun stop() {
        preview?.stop()
    }
}

/** The upcoming transition as planned, with the faders and filter moves it will be played with. */
internal class MixItPreviewRequest(
    val outgoing: MediaItem,
    val incoming: MediaItem,
    val plan: TransitionPlan,
    val render: BlendRender,
)

/**
 * Plays the upcoming mix on two temporary players, from a few seconds before it
 * starts to a few seconds after it ends, then gives way to the listener's music.
 *
 * Kept wholly outside the session: the queue does not move, and nothing is added to
 * the listening history, scrobbled, shown on Discord or reported to a media server —
 * those all follow the session's players, which are only paused. The faders, filters,
 * bass swap and echo come from the same [BlendRide] the real mix is played with, on
 * each player's own [SessionDsp.Chain]; the beat phase lock and the outgoing tempo
 * ramp are not run (the speeds are applied from the start instead).
 */
@OptIn(UnstableApi::class)
internal class MixItPreview(
    private val scope: CoroutineScope,
    private val buildPlayer: (SessionDsp.Chain) -> ExoPlayer,
    private val newChain: () -> SessionDsp.Chain,
    private val releasePlayer: (ExoPlayer) -> Unit,
    private val session: () -> ExoPlayer?,
    private val request: () -> MixItPreviewRequest?,
) {
    private var job: Job? = null

    /** Counts previews, so one that is still winding down never touches the one after it. */
    private var generation = 0

    /**
     * Whether the listener's music was playing when the first of a run of previews paused it:
     * kept across a stop-and-restart, so it is resumed once, at the end, if it was.
     */
    private var resumeAfter: Boolean? = null

    /** The service is gone: its player is released and must not be resumed. */
    private var released = false

    fun start(): Boolean {
        if (released) return false
        if (job?.isActive == true) return true
        val req = request() ?: run {
            MixItPreviewer.mutableState.value = MixItPreviewState(failed = true)
            return false
        }
        val ticket = ++generation
        job = scope.launch { play(req, ticket) }
        return true
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /** Stops for good, without resuming the session's player, which is being released. */
    fun release() {
        released = true
        stop()
    }

    private suspend fun play(req: MixItPreviewRequest, ticket: Int) {
        val state = MixItPreviewer.mutableState
        state.value = MixItPreviewState(active = true, preparing = true)
        val main = session()
        if (resumeAfter == null) resumeAfter = main?.playWhenReady == true
        main?.pause()
        var out: ExoPlayer? = null
        var into: ExoPlayer? = null
        var failed = false
        try {
            val outChain = newChain()
            val inChain = newChain()
            val outPlayer = buildPlayer(outChain).also { out = it }
            val inPlayer = buildPlayer(inChain).also { into = it }
            // Read by the filters below: a ride pass aimed at one side leaves the other alone.
            var aim: BlendRide? = null
            val filters = object : TransitionFilters {
                override fun incoming(lowPassHz: Float, highPassHz: Float) {
                    if (aim?.aimIncoming != false) inChain.filter.setCutoffs(lowPassHz, highPassHz)
                }
                override fun outgoing(lowPassHz: Float, highPassHz: Float) {
                    if (aim?.aimOutgoing != false) outChain.filter.setCutoffs(lowPassHz, highPassHz)
                }
                override fun incomingLeadMs(): Long = inChain.filter.leadUs / 1000
                override fun outgoingLeadMs(): Long = outChain.filter.leadUs / 1000
                override fun incomingEcho(delaySeconds: Float, send: Float, dry: Float) =
                    inChain.filter.setEcho(delaySeconds, send, dry)
                override fun outgoingEcho(delaySeconds: Float, send: Float, dry: Float) {
                    if (aim?.aimOutgoing != false) outChain.filter.setEcho(delaySeconds, send, dry)
                }
                override fun incomingBands(low: Float, mid: Float, high: Float) {
                    if (aim?.aimIncoming != false) inChain.filter.setBands(low, mid, high)
                }
                override fun outgoingBands(low: Float, mid: Float, high: Float) {
                    if (aim?.aimOutgoing != false) outChain.filter.setBands(low, mid, high)
                }
            }
            val ride = BlendRide(routed = filters, raw = filters).also { it.render = req.render }
            aim = ride
            val plan = req.plan
            val startMs = (plan.transitionStart * 1000).roundToLong()
            val fadeMs = plan.fadeMs.coerceAtLeast(1L)
            // A Mix it lead-in: the window starts this long before Song 2 comes in, Song 1
            // walking its tempo across it, as the live mix does.
            val leadMs = (plan.leadInSeconds * 1000).roundToLong().coerceAtLeast(0L)
            val windowMs = startMs - leadMs
            val fromMs = (windowMs - LEAD_IN_MS).coerceAtLeast(0L)
            val tailMs = maxOf(TAIL_MS, req.render.echoTailMs.toLong())
            val endMs = startMs + fadeMs + tailMs
            val ratio = plan.incomingPlaybackRate / plan.outgoingPlaybackRate.coerceAtLeast(0.01)
            val wallSpan = (fadeMs * if (req.render.advanced) ratio else 1.0).toFloat()
            val speed = AppSettings.playbackSpeed.value

            filters.open()
            outPlayer.setMediaItem(req.outgoing, fromMs)
            inPlayer.setMediaItem(req.incoming, (plan.incomingCueTime * 1000).roundToLong())
            outPlayer.volume = 1f
            inPlayer.volume = 0f
            var walk = if (leadMs > 0L) 1.0 else plan.outgoingPlaybackRate
            outPlayer.setPlaybackSpeed((speed * walk).toFloat())
            inPlayer.setPlaybackSpeed((speed * plan.incomingPlaybackRate).toFloat())
            outPlayer.prepare()
            inPlayer.prepare()
            withTimeout(READY_TIMEOUT_MS) {
                while (outPlayer.playbackState != Player.STATE_READY || inPlayer.playbackState != Player.STATE_READY) {
                    if (outPlayer.playerError != null || inPlayer.playerError != null) error("preview player failed")
                    // Cued past its end: nothing to wait for.
                    if (outPlayer.playbackState == Player.STATE_ENDED || inPlayer.playbackState == Player.STATE_ENDED) {
                        error("preview cued past the end")
                    }
                    delay(POLL_MS)
                }
            }
            state.value = MixItPreviewState(active = true)
            outPlayer.play()
            // Song 1's position leads up to the mix; from its start the clock does, in Song 1's
            // media time at the speed it is gliding at, because Song 1 may well end first.
            val glideTo = req.render.glideTo
            var glide = 1.0
            var blending = false
            var position = 0L
            var mediaMs = 0.0
            var lastTick = 0L
            while (true) {
                // The listener pressed play on their music: the preview gives way at once.
                if (main?.isPlaying == true) break
                val now = SystemClock.elapsedRealtime()
                if (!blending) {
                    position = outPlayer.currentPosition
                    if (leadMs > 0L && position >= windowMs) {
                        val rate = 1.0 + (plan.outgoingPlaybackRate - 1.0) *
                            ((position - windowMs).toDouble() / leadMs).coerceIn(0.0, 1.0)
                        if (abs(rate - walk) >= GLIDE_STEP) {
                            walk = rate
                            outPlayer.setPlaybackSpeed((speed * rate).toFloat())
                        }
                    }
                    if (position >= startMs) {
                        if (walk != plan.outgoingPlaybackRate) {
                            walk = plan.outgoingPlaybackRate
                            outPlayer.setPlaybackSpeed((speed * walk).toFloat())
                        }
                        blending = true
                        mediaMs = startMs.toDouble()
                        lastTick = now
                        inPlayer.play()
                    }
                } else {
                    mediaMs += (now - lastTick) * speed * plan.outgoingPlaybackRate * glide
                    lastTick = now
                    position = mediaMs.roundToLong()
                }
                val progress = (position - startMs).toFloat() / fadeMs
                if (progress >= 0f) {
                    val at = progress.coerceIn(0f, 1f)
                    // Mix it Blend: both songs slide together from Song 1's tempo to Song 2's.
                    if (glideTo != 1.0) {
                        val g = glideFactor(glideTo, at)
                        if (abs(g - glide) >= GLIDE_STEP) {
                            glide = g
                            if (outPlayer.playbackState != Player.STATE_ENDED) {
                                outPlayer.setPlaybackSpeed((speed * plan.outgoingPlaybackRate * g).toFloat())
                            }
                            inPlayer.setPlaybackSpeed((speed * plan.incomingPlaybackRate * g).toFloat())
                        }
                    }
                    val rise = ride.mixRise(at)
                    val trim = crossfadeHeadroom(rise, ride.outgoingLevel(at, wallSpan))
                    inPlayer.volume = rise * trim
                    outPlayer.volume = (if (outPlayer.playbackState == Player.STATE_ENDED) 0f else ride.mixFall(at)) * trim
                    // Each side's filter is aimed where its sink is processing, its lead ahead of the speaker.
                    ride.rideFilters(
                        (at + filters.incomingLeadMs().toFloat() / fadeMs).coerceIn(0f, 1f),
                        (at + filters.outgoingLeadMs().toFloat() / fadeMs).coerceIn(0f, 1f),
                    )
                }
                state.value = MixItPreviewState(
                    active = true,
                    progress = ((position - fromMs).toFloat() / (endMs - fromMs)).coerceIn(0f, 1f),
                )
                if (position >= endMs || inPlayer.playbackState == Player.STATE_ENDED) break
                if (outPlayer.playerError != null || inPlayer.playerError != null) error("preview player failed")
                delay(FRAME_MS)
            }
            // A short fade so the preview never stops on a cut.
            val outFrom = outPlayer.volume
            val inFrom = inPlayer.volume
            for (step in FADE_STEPS downTo 0) {
                outPlayer.volume = outFrom * step / FADE_STEPS
                inPlayer.volume = inFrom * step / FADE_STEPS
                delay(FADE_STEP_MS)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        } finally {
            out?.let(releasePlayer)
            into?.let(releasePlayer)
            // Only the latest preview reports and resumes: one stopped and restarted hands both on.
            if (ticket == generation) {
                state.value = MixItPreviewState(failed = failed)
                val resume = resumeAfter == true
                resumeAfter = null
                if (resume && !released && main?.isPlaying != true) main?.play()
            }
        }
    }

    companion object {
        /** How much of Song 1 plays before the mix starts. */
        const val LEAD_IN_MS = 4_000L

        /** How much of Song 2 plays after the mix ends. */
        const val TAIL_MS = 3_000L

        const val READY_TIMEOUT_MS = 15_000L
        const val POLL_MS = 50L
        const val FRAME_MS = 20L
        const val FADE_STEPS = 10
        const val FADE_STEP_MS = 30L

        /** Matches the live blend's glide step: 0.2%. */
        const val GLIDE_STEP = 0.002

        /** A preview built on the service's own player factory, audio chains and planned transition. */
        fun forSession(
            scope: CoroutineScope,
            factory: PlayerFactory,
            dsp: SessionDsp,
            session: () -> ExoPlayer?,
            controller: () -> CrossfadeController?,
        ) = MixItPreview(
            scope = scope,
            buildPlayer = { chain -> factory.buildPlayer(chain, ownsSession = false) },
            newChain = dsp::previewChain,
            releasePlayer = { player ->
                factory.bitPerfectPlayerTokens.remove(player)
                factory.bufferControls.remove(player)
                player.release()
            },
            session = session,
            request = { controller()?.previewRequest() },
        )
    }
}
