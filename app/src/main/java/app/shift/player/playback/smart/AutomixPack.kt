package app.shift.player.playback.smart

import ai.onnxruntime.OrtEnvironment
import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import app.shift.player.BuildConfig
import app.shift.player.data.Http
import app.shift.player.data.addon.ProgressCountingInputStream
import app.shift.player.data.addon.processAbiCandidates
import app.shift.player.data.settings.AppSettings
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.Request

/**
 * Automix's analysis engine and its two models, as an add-on.
 *
 * They are two thirds of the app's size and Automix is off until somebody turns
 * it on, so they come from the app's own release the first time it is. After
 * that everything runs on the phone, offline, as it would from the APK.
 *
 * A build with [BuildConfig.AUTOMIX_BUNDLED] carries them itself and is always ready.
 *
 * Only [file] loads the engine, and only once it is here: its classes look for
 * it the moment they are touched, and stay broken for the life of the process
 * if it isn't found.
 */
object AutomixPack {
    sealed interface State {
        /** Not on this phone, and not on its way. */
        data class Missing(val problem: Problem? = null) : State
        data class Downloading(val fraction: Float) : State
        data object Ready : State

        /** There is no add-on for this kind of processor, or its engine would not start on it. */
        data object Unsupported : State
    }

    enum class Problem { DOWNLOAD, SPACE }

    private const val TAG = "AutomixPack"

    /** Room left over for the phone itself after unpacking. */
    private const val SPARE_BYTES = 50L * 1024 * 1024

    private val _state = MutableStateFlow<State>(State.Missing())
    val state = _state.asStateFlow()
    val ready: Boolean get() = _state.value == State.Ready

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private var job: Job? = null
    @Volatile private var cancelled = false
    @Volatile private var call: Call? = null
    @Volatile private var engineLoaded = false
    private lateinit var app: Context
    private var manifest: AutomixManifest? = null

    /** The size of the download and of what it unpacks to, in MB. */
    val downloadMb: Int get() = manifest?.downloadMb ?: 0
    val installedMb: Int get() = ((manifest?.bytes ?: 0L) / 1_000_000L).toInt()

    /** What has to be free for it, in MB. */
    val neededMb: Int get() = (((manifest?.bytes ?: 0L) + SPARE_BYTES) / 1_000_000L).toInt()

    /** Out of reach of Android's own backup: it is fetched again, not restored. */
    private val root: File get() = File(app.noBackupFilesDir, "automix")
    private fun folder(manifest: AutomixManifest) = File(root, manifest.version.toString())

    /** Before anything asks for [ready]: settings are read against it. */
    fun init(context: Context) {
        app = context.applicationContext
        if (BuildConfig.AUTOMIX_BUNDLED) {
            _state.value = State.Ready
            scope.launch { File(app.filesDir, BeatTracker.RETIRED_MODEL_ASSET).delete() }
            return
        }
        val found = runCatching {
            app.assets.open("automix.properties").use { AutomixManifest.read(it, processAbiCandidates(app)) }
        }.onFailure { Log.w(TAG, "Automix add-on description unreadable", it) }.getOrNull()
        manifest = found
        _state.value = when {
            found == null -> State.Unsupported
            found.isIn(folder(found)) -> State.Ready
            else -> State.Missing()
        }
        scope.launch { clearLeftovers() }
    }

    /** Half a download, an older version's add-on, and the models the app used to unpack from itself. */
    private fun clearLeftovers() {
        synchronized(lock) {
            if (job?.isActive == true) return
            root.listFiles()?.filter { it.name != manifest?.version?.toString() }?.forEach { it.deleteRecursively() }
        }
        for (name in listOf(BeatTracker.MODEL_ASSET, BeatTracker.RETIRED_MODEL_ASSET, VocalTracker.MODEL_ASSET)) {
            File(app.filesDir, name).delete()
        }
    }

    /** Fetches it. Automix comes on by itself once it is here, if it is wanted by then. */
    fun download() = start(asked = true)

    /**
     * Fetches it unasked for somebody who has Automix on and not the add-on: they
     * updated from an app that carried it, or moved to a new phone. Not over a
     * connection that may cost them; there it waits to be switched on again.
     */
    fun downloadIfFree() {
        if (_state.value !is State.Missing) return
        val network = app.getSystemService(ConnectivityManager::class.java) ?: return
        if (network.activeNetwork != null && !network.isActiveNetworkMetered) start(asked = false)
    }

    private fun start(asked: Boolean) {
        val wanted = manifest ?: return
        synchronized(lock) {
            if (_state.value !is State.Missing || job?.isActive == true) return
            cancelled = false
            _state.value = State.Downloading(0f)
            job = scope.launch { fetch(wanted, asked) }
        }
    }

    fun cancel() {
        cancelled = true
        // Not left to the next read, which on a dead connection is a long time coming.
        call?.cancel()
    }

    private fun fetch(wanted: AutomixManifest, asked: Boolean) {
        val coming = File(root, "coming")
        val outcome = runCatching {
            coming.deleteRecursively()
            if (!coming.mkdirs()) throw IOException("No folder to download into")
            if (coming.usableSpace < wanted.bytes + SPARE_BYTES) throw NoSpace()
            val request = Request.Builder().url("${BuildConfig.AUTOMIX_URL}/${wanted.fileName}").build()
            val started = Http.transportClient.newCall(request).also { call = it }
            if (cancelled) throw AutomixCancelled()
            started.execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val total = response.body.contentLength().takeIf { it > 0 } ?: (wanted.downloadMb * 1_000_000L)
                val counting = ProgressCountingInputStream(response.body.byteStream(), total) { percent ->
                    _state.value = State.Downloading(percent / 100f)
                }
                unpackAutomix(counting, wanted, coming) { !cancelled }
            }
            // Newer Androids only load code nothing can write to.
            File(coming, AutomixManifest.ENGINE).setReadOnly()
            val home = folder(wanted)
            home.deleteRecursively()
            if (!coming.renameTo(home)) throw IOException("Could not put the add-on in place")
            // Asked here rather than by the first song, where a phone that can't
            // run it would only ever show as mixes that aren't there.
            try {
                loadEngine(home)
                OrtEnvironment.getEnvironment()
            } catch (failed: Throwable) {
                home.deleteRecursively()
                throw EngineFailed(failed)
            }
        }
        call = null
        coming.deleteRecursively()
        val failure = outcome.exceptionOrNull()
        if (failure != null && !cancelled) Log.w(TAG, "Automix add-on not installed", failure)
        // Before the switch can be used again, or this would undo the next use of it.
        // Cancelled, it is off already; and nobody is told of a try they didn't make.
        if (failure != null && !cancelled && asked) AppSettings.setSmartFadeEnabled(false)
        synchronized(lock) {
            job = null
            _state.value = when {
                failure == null -> State.Ready
                cancelled -> State.Missing()
                // Its classes stay broken until the app restarts: fetching it again can't help.
                failure is EngineFailed -> State.Unsupported
                !asked -> State.Missing()
                failure is NoSpace || failure.message?.contains("ENOSPC") == true -> State.Missing(Problem.SPACE)
                else -> State.Missing(Problem.DOWNLOAD)
            }
        }
        if (failure == null) AppSettings.onAutomixReady()
    }

    /** Frees the space. Automix is off by then, and fetches it again if it is turned back on. */
    fun remove() {
        val home = manifest?.let(::folder) ?: return
        scope.launch {
            synchronized(lock) {
                if (job?.isActive == true || AppSettings.smartFadeEnabled.value) return@launch
                _state.value = State.Missing()
                home.deleteRecursively()
            }
        }
    }

    /**
     * The path of [name], one of the add-on's models, with the engine ready to
     * open it. Throws while the add-on isn't here, before anything of the
     * engine's has been touched.
     */
    internal fun file(name: String): String {
        if (BuildConfig.AUTOMIX_BUNDLED) return unpackedAsset(name)
        val home = manifest?.let(::folder)
        if (home == null || !ready) throw IOException("The Automix add-on is not on this phone")
        loadEngine(home)
        return File(home, name).absolutePath
    }

    /**
     * Loaded by path, ahead of the engine's own Java side: the small library that
     * one loads from the APK asks for this one by name, and finds it already there.
     */
    @SuppressLint("UnsafeDynamicallyLoadedCode")
    private fun loadEngine(home: File) {
        if (engineLoaded) return
        synchronized(lock) {
            if (engineLoaded) return
            System.load(File(home, AutomixManifest.ENGINE).absolutePath)
            engineLoaded = true
        }
    }

    /** ONNX Runtime wants a file it can memory-map, and an asset inside the APK is not one. */
    private fun unpackedAsset(name: String): String {
        val file = File(app.filesDir, name)
        if (!file.exists() || file.length() == 0L) {
            app.assets.open(name).use { input -> file.outputStream().use { input.copyTo(it) } }
        }
        return file.absolutePath
    }

    private class NoSpace : IOException("Not enough space")
    private class EngineFailed(cause: Throwable) : IOException("The engine does not run here", cause)
}
