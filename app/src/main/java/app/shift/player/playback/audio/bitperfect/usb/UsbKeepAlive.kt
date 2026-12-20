package app.shift.player.playback.audio.bitperfect.usb

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import app.shift.player.playback.audio.bitperfect.OutputDiagnostics

/**
 * Shared muted looping static AudioTrack active only while Direct USB is playing.
 * Created once and pinned to the built-in speaker so AudioFlinger is never churned
 * across sample-rate switches, while keeping Android 14+ (API 34+) and OEM schedulers
 * (e.g., Vivo OriginOS) aware that media playback is active during app switches or
 * screen-off transitions.
 */
internal object SilentKeepAlive {
    private val executor = java.util.concurrent.Executors.newSingleThreadExecutor {
        Thread(it, "Shift-keepalive").apply { isDaemon = true }
    }
    @Volatile private var unsupported = false
    @Volatile private var stallDetected = false
    private var track: AudioTrack? = null

    /**
     * Android 14+ (API 34+) App Freezer / background cgroup throttling can stall
     * Direct USB workers when AudioFlinger sees no active AudioTrack during
     * background or screen-off transitions; start proactively on API 34+ and on
     * vivo/iQOO devices instead of waiting for the first multi-second stall.
     */
    internal fun shouldStartProactively(sdkInt: Int, manufacturer: String): Boolean =
        sdkInt >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            manufacturer.equals("vivo", ignoreCase = true) ||
            manufacturer.equals("iqoo", ignoreCase = true)

    fun enableOnSchedulerStall(speaker: AudioDeviceInfo?) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        if (stallDetected) return
        stallDetected = true
        start(speaker)
    }

    fun start(speaker: AudioDeviceInfo?) {
        if (speaker == null || unsupported) return
        if (!shouldStartProactively(
                android.os.Build.VERSION.SDK_INT,
                android.os.Build.MANUFACTURER.orEmpty(),
            ) && !stallDetected
        ) return
        executor.execute {
            runCatching {
                if (unsupported) return@execute
                val active = track ?: createTrack(speaker)?.also { track = it } ?: run {
                    unsupported = true
                    return@execute
                }
                if (active.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    active.play()
                    if (active.playState != AudioTrack.PLAYSTATE_PLAYING) {
                        runCatching { active.release() }
                        track = null
                        unsupported = true
                        app.shift.player.data.AppDiagnostics.recordUsb(
                            "USB keep-alive track did not enter PLAYING state; disabling",
                        )
                    }
                }
            }.onFailure {
                runCatching { track?.release() }
                track = null
                unsupported = true
                Log.w("UsbDirectTransport", "SilentKeepAlive start failed; disabling", it)
                app.shift.player.data.AppDiagnostics.recordUsb(
                    "USB keep-alive start failed: ${OutputDiagnostics.sanitize(it.message ?: it.javaClass.simpleName, 120)}",
                )
            }
        }
    }

    fun pause() {
        if (unsupported) return
        executor.execute {
            runCatching {
                track?.takeIf { it.playState == AudioTrack.PLAYSTATE_PLAYING }?.pause()
            }
        }
    }

    /** Releases the native AudioTrack when Direct USB closes so no AudioFlinger slot stays pinned. */
    fun release() {
        executor.execute {
            val active = track ?: return@execute
            track = null
            runCatching {
                if (active.playState == AudioTrack.PLAYSTATE_PLAYING) active.pause()
            }
            runCatching { active.release() }
        }
    }

    private fun createTrack(speaker: AudioDeviceInfo): AudioTrack? {
        val sampleRate = 48_000
        val minBytes = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(0)
        val rawBytes = maxOf(minBytes, (sampleRate / 5) * 2)
        val bytes = (rawBytes + 1) and 1.inv()
        val frames = bytes / 2
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(bytes)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        return try {
            if (t.state == AudioTrack.STATE_UNINITIALIZED) {
                Log.w("UsbDirectTransport", "SilentKeepAlive track uninitialized (bytes=$bytes)")
                t.release()
                return null
            }
            val written = t.write(ByteArray(bytes), 0, bytes)
            if (written != bytes || t.state != AudioTrack.STATE_INITIALIZED) {
                Log.w("UsbDirectTransport", "SilentKeepAlive track failed after write (written=$written/$bytes, state=${t.state})")
                t.release()
                return null
            }
            if (!t.setPreferredDevice(speaker)) {
                Log.w("UsbDirectTransport", "SilentKeepAlive failed to pin built-in speaker; skipping")
                t.release()
                return null
            }
            val loopStatus = t.setLoopPoints(0, frames, -1)
            if (loopStatus != AudioTrack.SUCCESS) {
                Log.w("UsbDirectTransport", "SilentKeepAlive setLoopPoints failed: $loopStatus")
                t.release()
                return null
            }
            t.setVolume(0f)
            Log.i("UsbDirectTransport", "SilentKeepAlive pinned to built-in speaker (frames=$frames, bytes=$bytes)")
            t
        } catch (e: Throwable) {
            runCatching { t.release() }
            throw e
        }
    }
}
