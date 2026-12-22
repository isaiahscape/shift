package app.shift.player.ui.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.util.Log
import android.view.Surface
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The Diffuse app as an add-on: where it is installed it draws its fluid
 * picture of the playing song onto a surface of ours. Nothing of its renderer is
 * in this app, and without it the lyrics lie on the blurred cover.
 *
 * Diffuse's V1 connection, the one it made for Flick: START carries the surface
 * and its size, READY says a first frame is on it, and unbinding ends it. It
 * reads the song from the phone's own media session, so none is sent. Diffuse
 * answers only the apps it knows, and says nothing at all to the rest.
 */
internal object DiffuseLink {

    enum class State {
        /** Not installed, or too old to draw for another app. */
        MISSING,
        READY,
        /** Installed, but this version does not answer this app. */
        REFUSED,
    }

    private const val TAG = "DiffuseLink"
    private const val SERVICE = "com.depthware.lwp.diffuse.service.FlickWallpaperService"
    private const val ACTION = "com.depthware.lwp.diffuse.action.FLICK_WALLPAPER_V1"
    private val PACKAGES = listOf("com.depthware.lwp.diffuse.v2", "com.depthware.lwp.diffuse.v2.flick")
    private const val START = 1
    private const val STOP = 2
    private const val READY = 3
    private const val FAILED = 4
    private const val FIRST_FRAME_MS = 8_000L
    private const val PREFS = "diffuse_link"
    private const val KEY_ANSWERED = "answered_install"

    private val current = MutableStateFlow(State.MISSING)
    val state: StateFlow<State> = current.asStateFlow()

    /** The install that gave nothing, so it is asked again only once it has been updated. */
    @Volatile
    private var refusedInstall: Long? = null

    /**
     * One picture at a time, which is all Diffuse draws: a second START ends the first without a
     * word to it. Stage's two panes both want one while they change places, so the next waits for
     * the one leaving instead of taking it away and leaving it to wait for an answer.
     */
    private val turn = Mutex()

    /** Looks for Diffuse again: it may have come, gone or been updated since. */
    fun refresh(context: Context): ComponentName? {
        val found = find(context)
        current.value = stateOf(found?.let { installedAt(context, it) }, refusedInstall)
        return found?.takeIf { current.value == State.READY }
    }

    internal fun stateOf(install: Long?, refused: Long?): State = when (install) {
        null -> State.MISSING
        refused -> State.REFUSED
        else -> State.READY
    }

    /**
     * Whether no first frame means that [install] does not know this app: it said nothing at all,
     * and never has answered. One that has only missed this time, starting up on a busy phone.
     */
    internal fun refuses(started: Boolean?, install: Long, answered: Long?): Boolean =
        started == null && install != answered

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun find(context: Context): ComponentName? = PACKAGES.firstNotNullOfOrNull { name ->
        val component = ComponentName(name, SERVICE)
        try {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getServiceInfo(component, 0)
            component.takeIf { info.exported && info.enabled && info.applicationInfo.enabled }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    private fun installedAt(context: Context, component: ComponentName): Long = try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(component.packageName, 0).lastUpdateTime
    } catch (_: PackageManager.NameNotFoundException) {
        0L
    }

    /**
     * Has Diffuse draw on [surface] until it stops or this is cancelled, with
     * [onFirstFrame] once there is something to see. True when there was. Waits for
     * another picture to end first. Main thread only.
     */
    suspend fun stream(
        context: Context,
        component: ComponentName,
        surface: Surface,
        width: Int,
        height: Int,
        onFirstFrame: () -> Unit,
    ): Boolean {
        return turn.withLock {
            val connection = Connection(context.applicationContext, surface, width, height)
            try {
                if (!connection.bind(component)) return@withLock false
                val started = withTimeoutOrNull(FIRST_FRAME_MS) { connection.firstFrame.await() }
                // Silence is the answer of a version that does not know this app. An
                // error, or silence from one that has answered before, is only this once.
                val install = installedAt(context, component)
                val answered = prefs(context).getLong(KEY_ANSWERED, -1L).takeIf { it >= 0L }
                if (refuses(started, install, answered)) {
                    Log.i(TAG, "Diffuse did not answer this app")
                    refusedInstall = install
                    current.value = State.REFUSED
                }
                if (started != true) return@withLock false
                if (answered != install) prefs(context).edit().putLong(KEY_ANSWERED, install).apply()
                onFirstFrame()
                connection.ended.await()
                true
            } finally {
                connection.close()
            }
        }
    }

    private class Connection(
        private val context: Context,
        private val surface: Surface,
        private val width: Int,
        private val height: Int,
    ) : ServiceConnection {
        /** True with the first frame, false when there will be none. */
        val firstFrame = CompletableDeferred<Boolean>()
        val ended = CompletableDeferred<Unit>()
        private var service: Messenger? = null
        private var bound = false

        private val reply = Messenger(
            Handler(Looper.getMainLooper()) { message ->
                when (message.what) {
                    READY -> firstFrame.complete(true)
                    FAILED -> end()
                }
                true
            },
        )

        fun bind(component: ComponentName): Boolean = try {
            // Even a bind that answers false has to be let go of.
            bound = true
            context.bindService(Intent(ACTION).setComponent(component), this, Context.BIND_AUTO_CREATE)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not reach Diffuse", e)
            false
        }

        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            if (ended.isCompleted) return
            val endpoint = Messenger(binder)
            service = endpoint
            try {
                endpoint.send(
                    Message.obtain(null, START, width, height).apply {
                        replyTo = reply
                        data = Bundle().apply { putParcelable("surface", surface) }
                    },
                )
            } catch (e: RemoteException) {
                end()
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not hand Diffuse a surface", e)
                end()
            }
        }

        override fun onServiceDisconnected(name: ComponentName) = end()
        override fun onBindingDied(name: ComponentName) = end()
        override fun onNullBinding(name: ComponentName) = end()

        private fun end() {
            firstFrame.complete(false)
            ended.complete(Unit)
        }

        fun close() {
            end()
            try {
                service?.send(Message.obtain(null, STOP).apply { replyTo = reply })
            } catch (_: RemoteException) {
                // Gone already.
            }
            service = null
            if (!bound) return
            bound = false
            try {
                context.unbindService(this)
            } catch (_: IllegalArgumentException) {
                // Android never took the connection.
            }
        }
    }
}

/**
 * The size Diffuse is asked to draw at: the screen's shape with its longer side
 * at most [longest]. The picture has no detail to lose, and Diffuse takes no
 * side over 1080.
 */
internal fun fluidFrameSize(width: Int, height: Int, longest: Int = 720): Pair<Int, Int>? {
    if (width <= 0 || height <= 0) return null
    val scale = (longest.toFloat() / maxOf(width, height)).coerceAtMost(1f)
    return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
}
