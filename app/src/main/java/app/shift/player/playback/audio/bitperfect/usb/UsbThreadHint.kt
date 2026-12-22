package app.shift.player.playback.audio.bitperfect.usb

import android.content.Context
import android.os.Build
import android.os.PerformanceHintManager
import android.os.Process
import android.util.Log
import androidx.annotation.RequiresApi
import java.io.File
import java.util.concurrent.Executors

/**
 * Keeps the thread that feeds the DAC on time. `usbdac` asks for a real-time thread, which Android
 * does not give an ordinary app, so on a phone saving power it can come back later than the audio
 * queued on the bus lasts. This gives it the highest priority an app may set, and from Android 12
 * tells the phone that it and the player's thread have a deadline, so it keeps the CPU up for them.
 * Best effort: a phone without either plays on as before.
 */
internal object UsbThreadHint {
    private const val TAG = "UsbThreadHint"

    /** The library's own name for the thread. */
    private const val THREAD_NAME = "usbdac-output"

    /** The rhythm of the player's own thread, which renews the hint. */
    private const val TARGET_NS = 10_000_000L

    /** Phones let a hint lapse after a fraction of a second without news. */
    private const val RENEW_NS = 20_000_000L

    private val executor = Executors.newSingleThreadExecutor {
        Thread(it, "Shift-USB-hint").apply { isDaemon = true }
    }

    // Written on [executor] only.
    @Volatile private var session: Any? = null
    private var tids: List<Int> = emptyList()

    // The player's thread only.
    private var renewedNs = 0L
    private var lateSeen = 0L
    private var late = false

    /** The stream plays; [feederTid] is the player's thread, which fills it. */
    fun start(context: Context?, feederTid: Int) = later {
        val threads = outputThreads()
        if (threads.isEmpty()) {
            Log.w(TAG, "No USB thread found")
            return@later
        }
        // Without effect on a thread that did get real-time scheduling.
        threads.forEach { tid ->
            runCatching { Process.setThreadPriority(tid, Process.THREAD_PRIORITY_URGENT_AUDIO) }
                .onFailure { Log.w(TAG, "Could not raise the USB thread", it) }
        }
        val wanted = (threads + feederTid).filter { it > 0 }.distinct()
        if (session != null && wanted == tids) return@later
        close()
        tids = wanted
        if (Build.VERSION.SDK_INT >= 31 && context != null) session = open(context, wanted)
    }

    /** The library's figures were read: [lateness] only grows within a stream, each time the thread was late. */
    fun onLateness(lateness: Long) {
        if (isLate(lateness, lateSeen)) late = true
        lateSeen = lateness
    }

    /** Renews the hint; called on every round of the player's thread while playing. */
    fun tick(nowNs: Long) {
        if (Build.VERSION.SDK_INT < 31 || nowNs - renewedNs < RENEW_NS) return
        val open = session as? PerformanceHintManager.Session ?: return
        renewedNs = nowNs
        // A session closed this moment by [executor] only loses its last word.
        runCatching { open.reportActualWorkDuration(workNs(late)) }
        late = false
    }

    fun stop() = later(::close)

    internal fun isLate(lateness: Long, seen: Long): Boolean = lateness > seen

    /**
     * What to report as the time taken. Exactly the target holds the CPU where it is: less would let
     * the phone slow it down until the thread is late again. Twice as much asks for more.
     */
    internal fun workNs(late: Boolean): Long = if (late) TARGET_NS * 2 else TARGET_NS

    /** The ids under [tasks] of the threads called [THREAD_NAME]. */
    internal fun outputThreads(tasks: File = File("/proc/self/task")): List<Int> =
        tasks.listFiles().orEmpty().mapNotNull { task ->
            val name = runCatching { File(task, "comm").readText().trim() }.getOrNull()
            if (name == THREAD_NAME) task.name.toIntOrNull() else null
        }.sorted()

    @RequiresApi(31)
    private fun open(context: Context, threads: List<Int>): Any? =
        context.getSystemService(PerformanceHintManager::class.java)
            ?.createHintSession(threads.toIntArray(), TARGET_NS)

    private fun close() {
        if (Build.VERSION.SDK_INT >= 31) (session as? PerformanceHintManager.Session)?.close()
        session = null
        tids = emptyList()
    }

    private fun later(action: () -> Unit) {
        executor.execute { runCatching(action).onFailure { Log.w(TAG, "Hint failed", it) } }
    }
}
