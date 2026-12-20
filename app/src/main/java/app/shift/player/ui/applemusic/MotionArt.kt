package app.shift.player.ui.applemusic

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Matrix
import android.os.PowerManager
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DefaultDatabaseProvider
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import app.shift.player.data.Http
import app.shift.player.data.metadata.applemusic.AmMotionArt
import app.shift.player.data.metadata.applemusic.AppleMusicRepository
import app.shift.player.data.model.Song
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.MotionArtGate
import app.shift.player.data.settings.MotionArtLimits
import app.shift.player.data.settings.MotionArtQuality
import app.shift.player.ui.player.PlayerPlatform
import app.shift.player.ui.player.UsbPath
import java.io.File

/**
 * Apple Music motion art for the playing song's album, over Now Playing's
 * cover. Looks the album up (cached) and draws [MotionArtVideo]; nothing at all
 * when the song has no album, the album has no motion art, or it may not play.
 * Asks Apple nothing while animated covers are off for the connection in use.
 */
@Composable
fun SongMotionArt(song: Song?, tall: Boolean, alignment: Alignment, modifier: Modifier) {
    val enabled by AppSettings.appleMusicInfo.collectAsStateWithLifecycle()
    val wifi by AppSettings.motionArtQualityWifi.collectAsStateWithLifecycle()
    val cellular by AppSettings.motionArtQualityCellular.collectAsStateWithLifecycle()
    val metered by AppSettings.meteredConnection.collectAsStateWithLifecycle()
    val wanted = enabled && MotionArtQuality.forConnection(metered, wifi, cellular) != MotionArtQuality.OFF
    val album = song?.albumName?.trim().orEmpty()
    val artist = song?.artist?.trim().orEmpty()
    val motion by produceState<AmMotionArt?>(null, album, artist, wanted) {
        value = null
        if (!wanted || album.isEmpty() || artist.isEmpty()) return@produceState
        val storefront = AppleMusicRepository.storefrontFor()
        value = AppleMusicRepository.cachedMotion(album, artist, storefront)
            ?: AppleMusicRepository.motion(album, artist, storefront)
    }
    val art = motion ?: return
    MotionArtVideo(art = art, tall = tall, alignment = alignment, modifier = modifier)
}

/**
 * Plays [art] silently and in a loop where it may: see [MotionArtGate]. Draws
 * nothing until the first frame is on screen (the still cover underneath shows
 * meanwhile). Starts only once it is at least [MIN_SIDE_PX], and pauses (rather
 * than going away) whenever it is smaller, so a cover shrinking into the mini
 * player doesn't rebuild its player on the way. Never takes audio focus and
 * has no audio track: the music output is never touched.
 */
@Composable
fun MotionArtVideo(art: AmMotionArt, tall: Boolean, alignment: Alignment, modifier: Modifier) {
    val enabled by AppSettings.appleMusicInfo.collectAsStateWithLifecycle()
    val wifi by AppSettings.motionArtQualityWifi.collectAsStateWithLifecycle()
    val cellular by AppSettings.motionArtQualityCellular.collectAsStateWithLifecycle()
    val metered by AppSettings.meteredConnection.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val output by PlayerPlatform.host.outputFormat.collectAsStateWithLifecycle()
    val batterySaver by rememberBatterySaver()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()

    val quality = MotionArtQuality.forConnection(metered, wifi, cellular)
    val usbPath = output.usb?.path
    val exclusive = output.bitPerfect || output.dacLimited || usbPath == UsbPath.BITPERFECT || usbPath == UsbPath.DIRECT
    if (!MotionArtGate.shouldPlay(enabled, quality, batterySaver, reduceAnimation, exclusive)) return

    val url = if (tall) art.tallHls ?: art.squareHls else art.squareHls
    BoxWithConstraints(modifier) {
        val sidePx = with(LocalDensity.current) { maxOf(maxWidth, maxHeight).roundToPx() }
        val bigEnough = sidePx >= MIN_SIDE_PX
        // One player per video: a new address gets a new surface and player together.
        key(url) {
            // Once started it stays, paused while small; until then nothing loads.
            var started by remember { mutableStateOf(false) }
            LaunchedEffect(bigEnough) { if (bigEnough) started = true }
            if (started || bigEnough) {
                MotionArtSurface(
                    url = url,
                    limits = quality.limits(sidePx.coerceAtLeast(MIN_SIDE_PX)),
                    playing = bigEnough && lifecycle.isAtLeast(Lifecycle.State.RESUMED),
                    topAligned = alignment == Alignment.TopCenter,
                )
            }
        }
    }
}

/** A player and the surface it draws to, bound whichever of them comes first. */
private class MotionArtBinding(topAligned: Boolean) {
    val crop = CenterCrop(topAligned)
    var player: ExoPlayer? = null
        set(value) {
            field = value
            bind()
        }
    var view: TextureView? = null
        set(value) {
            field = value
            crop.view = value
            bind()
        }

    private fun bind() {
        val p = player ?: return
        val v = view ?: return
        p.setVideoTextureView(v)
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun MotionArtSurface(url: String, limits: MotionArtLimits, playing: Boolean, topAligned: Boolean) {
    val context = LocalContext.current.applicationContext
    var firstFrame by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val binding = remember { MotionArtBinding(topAligned) }
    val currentLimits by rememberUpdatedState(limits)
    val currentPlaying by rememberUpdatedState(playing)

    // Built and released by the effect, never inside remember: an abandoned
    // composition then cannot leak a player.
    DisposableEffect(url) {
        val player = MotionArtPlayers.create(context)
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrame = true
            }

            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                binding.crop.video(videoSize.width, videoSize.height)
            }
        }
        player.addListener(listener)
        player.applyLimits(currentLimits)
        player.playWhenReady = currentPlaying
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
        binding.player = player
        onDispose {
            binding.player = null
            player.removeListener(listener)
            player.release()
        }
    }
    // Later changes; the effect above applied the values it was created with.
    LaunchedEffect(limits) { binding.player?.applyLimits(limits) }
    LaunchedEffect(playing) { binding.player?.playWhenReady = playing }
    LaunchedEffect(topAligned) {
        binding.crop.topAligned = topAligned
        binding.crop.apply()
    }

    if (failed) return
    val alpha by animateFloatAsState(if (firstFrame) 1f else 0f, tween(FADE_MS), label = "motion-art")
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).also { view ->
                view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> binding.crop.apply() }
                binding.view = view
            }
        },
        onRelease = { view ->
            binding.player?.clearVideoTextureView(view)
            binding.view = null
        },
        modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
    )
}

private fun ExoPlayer.applyLimits(limits: MotionArtLimits) {
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setMaxVideoSize(limits.maxSidePx, limits.maxSidePx)
        .setMaxVideoBitrate(limits.maxBitrate)
        .build()
}

/** Fills the view with the video, cropping the overflow, centred or from the top. */
private class CenterCrop(var topAligned: Boolean) {
    var view: TextureView? = null
    private var videoW = 0
    private var videoH = 0

    fun video(width: Int, height: Int) {
        videoW = width
        videoH = height
        apply()
    }

    fun apply() {
        val v = view ?: return
        val w = v.width.toFloat()
        val h = v.height.toFloat()
        if (w <= 0f || h <= 0f || videoW <= 0 || videoH <= 0) return
        val scale = maxOf(w / videoW, h / videoH)
        val sx = videoW * scale / w
        val sy = videoH * scale / h
        v.setTransform(Matrix().apply { setScale(sx, sy, w / 2f, if (topAligned) 0f else h / 2f) })
    }
}

/** Battery saver, kept current while composed. */
@Composable
private fun rememberBatterySaver(): State<Boolean> {
    val context = LocalContext.current.applicationContext
    return produceState(initialValue = false, context) {
        val power = context.getSystemService(PowerManager::class.java) ?: return@produceState
        value = power.isPowerSaveMode
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                value = power.isPowerSaveMode
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        awaitDispose { context.unregisterReceiver(receiver) }
    }
}

/**
 * Builds the video-only players. Each has no audio track selected, never
 * handles audio focus or noisy-audio events, takes no wake lock, and reads
 * through its own 150 MB disk cache so a loop replays from storage.
 */
@OptIn(UnstableApi::class)
internal object MotionArtPlayers {
    private const val CACHE_BYTES = 150L * 1024 * 1024
    private const val DIR = "motion_art"

    @Volatile
    private var cache: SimpleCache? = null

    @Synchronized
    private fun cache(context: Context): SimpleCache = cache ?: SimpleCache(
        File(context.cacheDir, DIR),
        LeastRecentlyUsedCacheEvictor(CACHE_BYTES),
        // Its own index database, apart from the audio cache's.
        DefaultDatabaseProvider(
            object : SQLiteOpenHelper(context, "motion_art_cache.db", null, 1) {
                override fun onCreate(db: SQLiteDatabase) = Unit
                override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            },
        ),
    ).also { cache = it }

    fun create(context: Context): ExoPlayer {
        val upstream = OkHttpDataSource.Factory(Http.transportClient)
        val source = CacheDataSource.Factory()
            .setCache(cache(context))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val player = ExoPlayer.Builder(context)
            .setMediaSourceFactory(HlsMediaSource.Factory(source))
            // A short loop needs seconds, not the default minute of buffer: caps
            // memory at a few MB per player even at 4K bitrates.
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(2_000, 8_000, 1_000, 1_000)
                    .setTargetBufferBytes(8 * 1024 * 1024)
                    .setPrioritizeTimeOverSizeThresholds(false)
                    .build(),
            )
            .setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ false)
            .setHandleAudioBecomingNoisy(false)
            .setWakeMode(C.WAKE_MODE_NONE)
            .build()
        player.volume = 0f
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        return player
    }

    /** The feature was turned off: drop the cached videos too, off the main thread. */
    fun clear(context: Context) {
        val appContext = context.applicationContext
        kotlin.concurrent.thread(name = "motion-art-clear") {
            synchronized(this) {
                val current = cache
                if (current != null) {
                    runCatching { current.keys.toList().forEach(current::removeResource) }
                } else {
                    File(appContext.cacheDir, DIR).deleteRecursively()
                }
            }
        }
    }
}

private const val MIN_SIDE_PX = 240
private const val FADE_MS = 400
