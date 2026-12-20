package app.shift.player.playback.lyrics

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import app.shift.player.data.lyrics.EmbeddedLyrics
import app.shift.player.data.lyrics.LyricLine
import app.shift.player.data.lyrics.LyricsRepository
import app.shift.player.data.lyrics.OwnLyrics
import app.shift.player.data.lyrics.lyricsArtist
import app.shift.player.data.settings.AppSettings
import app.shift.player.playback.toSong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The synced lyric line shown as the playing track's subtitle on the lock
 * screen, the notification and other controllers.
 */
internal class SessionLyrics(
    private val context: Context,
    private val scope: CoroutineScope,
    /** The player the session is on, read on the main thread. */
    private val player: () -> ExoPlayer?,
    /** Where a looping blend says the listener is; null outside one. */
    private val loopPositionMs: () -> Long?,
) {
    private var serviceLyricsJob: Job? = null
    private var serviceLyrics: List<LyricLine>? = null
    private var lyricsTickerJob: Job? = null

    /** The subtitle last published, or null before any. */
    var subtitle: String? = null
        private set

    fun close() {
        lyricsTickerJob?.cancel()
        lyricsTickerJob = null
        serviceLyricsJob?.cancel()
        serviceLyricsJob = null
        serviceLyrics = null
    }

    fun load() {
        val currentSong = player()?.currentMediaItem?.toSong() ?: run {
            serviceLyrics = null
            stop()
            return
        }

        if (!AppSettings.syncedLyrics.value) {
            serviceLyrics = null
            stop()
            return
        }

        val trackDurationMs = (player()?.duration ?: 0L).takeIf { it > 0 } ?: 0L

        serviceLyricsJob?.cancel()
        serviceLyricsJob = scope.launch(Dispatchers.IO) {
            val localUri = currentSong.localUri
            // Query online providers first so word-to-word synced lyrics win over
            // embedded tags; fall back to embedded lyrics only when offline or unmatched.
            val found = LyricsRepository.lyrics(
                videoId = currentSong.videoId,
                title = currentSong.title,
                artist = currentSong.lyricsArtist(),
                durationMs = trackDurationMs,
                album = currentSong.albumName,
                sources = AppSettings.lyricsSources.value,
                order = AppSettings.lyricsSourceOrder.value,
            )
            val onlineLines = found?.lines
            val lines: List<LyricLine>? = when {
                onlineLines != null && onlineLines.any { it.isWordSynced } -> onlineLines
                onlineLines != null && EmbeddedLyrics.isSynced(onlineLines) -> onlineLines
                else -> {
                    val embedded = OwnLyrics.forTrack(context, currentSong.videoId, localUri)
                    embedded?.takeIf(EmbeddedLyrics::isSynced) ?: onlineLines ?: embedded
                }
            }
            withContext(Dispatchers.Main) {
                serviceLyrics = lines
                if (player()?.isPlaying == true) {
                    update()
                }
            }
        }
    }

    fun start() {
        if (lyricsTickerJob?.isActive == true) return
        lyricsTickerJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                update()
                delay(500L)
            }
        }
    }

    fun stop() {
        lyricsTickerJob?.cancel()
        lyricsTickerJob = null
        update()
    }

    fun update() {
        val exoPlayer = player() ?: return
        val currentSong = exoPlayer.currentMediaItem?.toSong() ?: return
        val lines = serviceLyrics
        val pos = loopPositionMs() ?: exoPlayer.currentPosition
        val subtitleText = if (lines != null && lines.isNotEmpty() && AppSettings.syncedLyrics.value) {
            val idx = lines.indexOfLast { it.timeMs <= pos }
            val currentLine = lines.getOrNull(idx)
            if (currentLine != null && !currentLine.isGap && currentLine.text.isNotBlank()) {
                "♪ ${currentLine.text}"
            } else {
                currentSong.artist
            }
        } else {
            currentSong.artist
        }

        if (subtitleText != subtitle) {
            subtitle = subtitleText
            // buildUpon() off the metadata that's already playing, not a fresh
            // Builder() — a synced lyric line can advance every second or two,
            // and re-stating setArtworkUri() on every tick made media3 treat
            // the cover as newly changed that often, racing its own artwork
            // decode/cache against the legacy MediaSession broadcast and
            // crashing with "cannot use a recycled source in createBitmap".
            // Carrying the existing artwork field forward keeps that field
            // untouched while still firing onMediaMetadataChanged for the
            // subtitle itself.
            exoPlayer.playlistMetadata = exoPlayer.mediaMetadata
                .buildUpon()
                .setSubtitle(subtitleText)
                .build()
        }
    }
}
