package app.shift.player.data.listentogether

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import app.shift.player.BuildConfig
import app.shift.player.data.Http
import app.shift.player.data.addon.ProgressCountingInputStream
import app.shift.player.data.addon.processAbiCandidates
import computer.iroh.IrohAndroid
import computer.iroh.SecretKey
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
 * On-demand native engine (`libiroh_ffi.so`) for peer-to-peer Listen Together.
 *
 * Downloaded once from the app's release (or `iroh-<version>` pre-release on
 * Preview builds) only when the user opts into P2P mode, verified by SHA-256,
 * stored under `noBackupFilesDir`, and loaded lazily ahead of any `computer.iroh`
 * call so users who never enable P2P pay zero APK size and zero startup cost.
 */
object IrohPack {
    sealed interface State {
        data class Missing(val problem: Problem? = null) : State
        data class Downloading(val fraction: Float) : State
        data object Ready : State
        data object Unsupported : State
    }

    enum class Problem { DOWNLOAD, SPACE }

    private const val TAG = "IrohPack"

    /** Free disk headroom kept after unpacking. */
    private const val SPARE_BYTES = 50L * 1024 * 1024

    private val _state = MutableStateFlow<State>(State.Missing())
    val state = _state.asStateFlow()
    val ready: Boolean get() = _state.value == State.Ready

    private val _lastError = MutableStateFlow<String?>(null)
    /** Short diagnostic detail from the most recent load failure, if any. */
    val lastError = _lastError.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private var job: Job? = null
    @Volatile private var cancelled = false
    @Volatile private var call: Call? = null
    @Volatile private var engineLoaded = false
    private lateinit var app: Context
    private var manifest: IrohManifest? = null

    val downloadMb: Int get() = manifest?.downloadMb ?: 0
    val installedMb: Int get() = ((manifest?.bytes ?: 0L) / 1_000_000L).toInt()
    val neededMb: Int get() = (((manifest?.bytes ?: 0L) + SPARE_BYTES) / 1_000_000L).toInt()

    /** Excluded from Android auto-backup: re-downloaded on restore. */
    private val root: File get() = File(app.noBackupFilesDir, "iroh")
    private fun folder(manifest: IrohManifest) = File(root, manifest.version.toString())

    fun init(context: Context) {
        app = context.applicationContext
        val found = runCatching {
            app.assets.open("iroh.properties").use { IrohManifest.read(it, processAbiCandidates(app)) }
        }.onFailure { Log.w(TAG, "iroh add-on manifest unreadable", it) }.getOrNull()
        manifest = found
        _state.value = when {
            found == null -> State.Unsupported
            found.isIn(folder(found)) -> State.Ready
            else -> State.Missing()
        }
        scope.launch { clearLeftovers() }
    }

    private fun clearLeftovers() {
        synchronized(lock) {
            if (job?.isActive == true) return
            root.listFiles()?.filter { it.name != manifest?.version?.toString() }?.forEach { it.deleteRecursively() }
        }
    }

    fun download(onReady: (() -> Unit)? = null) {
        val wanted = manifest ?: return
        synchronized(lock) {
            if (_state.value !is State.Missing || job?.isActive == true) return
            cancelled = false
            _state.value = State.Downloading(0f)
            job = scope.launch { fetch(wanted, onReady) }
        }
    }

    fun cancel() {
        cancelled = true
        call?.cancel()
    }

    private fun fetch(wanted: IrohManifest, onReady: (() -> Unit)?) {
        val coming = File(root, "coming")
        val outcome = runCatching {
            if (BuildConfig.IROH_URL.isBlank()) throw IOException("No iroh add-on download URL configured")
            coming.deleteRecursively()
            if (!coming.mkdirs()) throw IOException("No folder to download into")
            if (coming.usableSpace < wanted.bytes + SPARE_BYTES) throw NoSpace()
            val request = Request.Builder().url("${BuildConfig.IROH_URL}/${wanted.fileName}").build()
            val started = Http.transportClient.newCall(request).also { call = it }
            if (cancelled) throw IrohCancelled()
            started.execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val total = response.body.contentLength().takeIf { it > 0 } ?: (wanted.downloadMb * 1_000_000L)
                val counting = ProgressCountingInputStream(response.body.byteStream(), total) { percent ->
                    _state.value = State.Downloading(percent / 100f)
                }
                unpackIroh(counting, wanted, coming) { !cancelled }
            }
            // Newer Android releases refuse to load writable native code.
            File(coming, IrohManifest.ENGINE).setReadOnly()
            val home = folder(wanted)
            home.deleteRecursively()
            if (!coming.renameTo(home)) throw IOException("Could not put the iroh add-on in place")
            try {
                loadEngine(home)
                _lastError.value = null
            } catch (failed: Throwable) {
                val detail = "${failed.javaClass.simpleName}: ${failed.message.orEmpty()}"
                Log.e(TAG, "iroh engine failed to load: $detail", failed)
                _lastError.value = detail
                home.deleteRecursively()
                throw EngineFailed(failed)
            }
        }
        call = null
        coming.deleteRecursively()
        val failure = outcome.exceptionOrNull()
        if (failure != null && !cancelled) Log.w(TAG, "iroh add-on not installed", failure)
        synchronized(lock) {
            job = null
            _state.value = when {
                failure == null -> State.Ready
                cancelled -> State.Missing()
                failure is EngineFailed -> State.Unsupported
                failure is NoSpace || failure.message?.contains("ENOSPC") == true -> State.Missing(Problem.SPACE)
                else -> State.Missing(Problem.DOWNLOAD)
            }
        }
        if (failure == null) onReady?.invoke()
    }

    /** Frees disk space occupied by the downloaded P2P engine. */
    fun remove(canRemove: () -> Boolean = { true }) {
        val home = manifest?.let(::folder) ?: return
        scope.launch {
            synchronized(lock) {
                if (job?.isActive == true || !canRemove()) return@launch
                _state.value = State.Missing()
                home.deleteRecursively()
            }
        }
    }

    /**
     * Ensures `libiroh_ffi.so` is loaded and [IrohAndroid.installAndroidContext]
     * has run before any `computer.iroh` endpoint call. Throws if missing.
     */
    internal fun ensureLoaded() {
        val home = manifest?.let(::folder)
        if (home == null || !ready) throw IOException("The iroh P2P add-on is not on this phone")
        loadEngine(home)
    }

    @SuppressLint("UnsafeDynamicallyLoadedCode")
    private fun loadEngine(home: File) {
        if (engineLoaded) return
        synchronized(lock) {
            if (engineLoaded) return
            val engineFile = File(home, IrohManifest.ENGINE)
            if (!engineFile.isFile) throw IOException("Missing ${IrohManifest.ENGINE}")
            val enginePath = engineFile.absolutePath
            // Tell UniFFI/JNA the exact verified file path before touching UniffiLib or IrohAndroid.
            System.setProperty("uniffi.component.iroh_ffi.libraryOverride", enginePath)
            System.setProperty("jna.library.path", home.absolutePath)
            System.load(enginePath)
            IrohAndroid.installAndroidContext(app)
            // Smoke-test JNA/UniFFI binding immediately so missing native bridges fail loudly on install.
            SecretKey.generate().close()
            engineLoaded = true
        }
    }

    private class NoSpace : IOException("Not enough space")
    private class EngineFailed(cause: Throwable) : IOException("The iroh engine does not run here", cause)
}
