package app.shift.player

import android.app.Application
import android.app.ActivityManager
import android.content.ComponentCallbacks2
import java.util.concurrent.FutureTask
import java.util.concurrent.ExecutionException
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.OkHttpClient
import app.shift.player.auth.AuthStore
import app.shift.player.data.DebugLog
import app.shift.player.data.RetiredPlatformCleanup
import app.shift.player.data.TrackLog
import app.shift.player.data.lyrics.LyricsTranslation
import androidx.appcompat.app.AppCompatDelegate
import app.shift.player.ui.player.AndroidPlayerHost
import app.shift.player.ui.player.PlayerPlatform
import app.shift.player.ui.theme.PlayerComposeBehaviour
import app.shift.player.data.smb.SmbCoverFetcher
import app.shift.player.data.webdav.WebDavCoilAuth
import app.shift.player.playback.AudioCache
import app.shift.player.playback.LastPlayed
import app.shift.player.playback.BoundedContextPersistence
import app.shift.player.data.listentogether.ListenTogether
import app.shift.player.data.scrobbling.ScrobbleRetry
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.SearchHistory
import app.shift.player.data.sources.SourceRegistry
import app.shift.player.data.sources.SourceResolver
import app.shift.player.data.stats.ArtistFacts
import app.shift.player.data.stats.ListeningStats
import app.shift.player.download.Downloads
import androidx.work.Configuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

class ShiftApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    init {
        if (!BuildConfig.DEBUG) System.setProperty("slf4j.internal.verbosity", "ERROR")
    }

    /** Read on first use rather than at launch, so WorkManager starts only when something needs it. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        app.shift.player.data.AppDiagnostics.install(this)
        // Begin preference parsing before the first dependent read, as in Auris.
        listOf("shift_auth", "shift_auth_plain", "shift_settings",
            "shift_last_played", "shift_bounded_context", "shift_listen_together",
            "audio_cache_state").forEach {
            getSharedPreferences(it, MODE_PRIVATE)
        }
        val authOpen = FutureTask { AuthStore(this) }
        thread(name = "startup-auth") { authOpen.run() }
        // The player is drawn by the shared UI module; this is what it reads
        // underneath — settings, outputs, the party.
        installTrackLog()
        PlayerPlatform.install(AndroidPlayerHost(this))
        app.shift.player.ui.AppUi.install(app.shift.player.ui.AndroidAppUiHost)
        DebugLog.sink = DebugLog.Sink { level, tag, message, error ->
            if (error != null && (level == 'W' || level == 'E')) {
                app.shift.player.data.AppDiagnostics.record("Shared app exception", error)
            }
            if (BuildConfig.DEBUG) {
                when (level) {
                    'D' -> android.util.Log.d(tag, message, error)
                    'I' -> android.util.Log.i(tag, message, error)
                    'W' -> android.util.Log.w(tag, message, error)
                    else -> android.util.Log.e(tag, message, error)
                }
            }
        }
        if (!BuildConfig.DEBUG) {
            // R8 strips android.util.Log from a release build (proguard-rules.pro);
            // this stops Media3 composing the lines it would have handed it.
            androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF)
            // java.util.logging reaches logcat without android.util.Log, through
            // the handler Android installs on its root logger — the Discord
            // gateway's connection chatter went out that way.
            java.util.logging.LogManager.getLogManager().reset()
            java.util.logging.Logger.getLogger("").level = java.util.logging.Level.OFF
        }
        PlayerComposeBehaviour.pin()
        migrateScriptOnlyAppLocale()
        LyricsTranslation.cacheDir = cacheDir
        authStore = try {
            authOpen.get()
        } catch (e: ExecutionException) {
            throw (e.cause ?: e)
        }
        // Before anything below restores the queue or reaches the network. On
        // this thread because the WebView's cookie jar expects the main one.
        RetiredPlatformCleanup.run(this, authStore)
        // Opened off the main thread, alongside everything below: none of these
        // reads a setting or the session, and between them they are the slowest
        // opens at startup — SourceRegistry's encrypted store most of all.
        // Started only once [AuthStore] exists, because both encrypted stores
        // share one keystore master key and a first launch must not have two
        // threads racing to create it. Joined before onCreate returns, so
        // nothing that runs after startup can see any of them half open.
        val backgroundInit = thread(name = "startup-init") {
            SourceRegistry.init(this)
            app.shift.player.data.smb.SmbTagCache.init(this)
            app.shift.player.data.LocalArtwork.warmAbsentCovers(this)
        }
        AppSettings.init(this, authStore)
        // No I/O: only remembers where its cache lives. Nothing is asked of
        // Apple until a page does, and only while the setting is on.
        app.shift.player.data.metadata.applemusic.AppleMusicRepository.init(cacheDir, BuildConfig.VERSION_NAME)
        // Run playback-critical I/O (AudioCache SQLite, Downloads JSON,
        // LosslessOutput AudioManager) in parallel off the main thread while
        // lightweight prefs/hooks initialize here.
        val cacheInit = thread(name = "startup-cache") {
            AudioCache.init(this)
        }
        val recordInit = thread(name = "startup-records") {
            app.shift.player.playback.audio.LosslessOutput.init(this)
            Downloads.init(this)
        }
        ScrobbleRetry.install(this)
        app.shift.player.playback.audio.bitperfect.usb.UsbDirectDevices.installForegroundPrompt(this)
        ListenTogether.init(this)
        LastPlayed.init(this)
        app.shift.player.data.LocalPlayHistory.init(this)
        BoundedContextPersistence.init(this)
        app.shift.player.playback.PartyPersonalQueueStash.init(this)
        val versionUpdated = AppSettings.consumeVersionUpdate(BuildConfig.VERSION_CODE)
        // Join the 3 parallel critical workers so playback/resolution/offline
        // queues never see half-open state.
        recordInit.join()
        // Bind listening and peer directories synchronously (lightweight; month warm-up
        // runs on ListeningStats' background writer) before DriveBackup registers its
        // foreground catch-up worker so a cold-start sync never sees an uninitialized store.
        ListeningStats.init(this)
        app.shift.player.data.backup.DriveBackup.init(this)
        cacheInit.join()
        backgroundInit.join()
        // Non-critical stats, search history, version-bump image cache clear,
        // and orphan cleanup run completely off the startup critical path.
        CoroutineScope(Dispatchers.IO).launch {
            SearchHistory.init(this@ShiftApplication)
            ArtistFacts.init(this@ShiftApplication)
            if (versionUpdated) {
                runCatching {
                    SingletonImageLoader.get(this@ShiftApplication).let { loader ->
                        loader.memoryCache?.clear()
                        loader.diskCache?.clear()
                    }
                }
            }
            Downloads.reclaimOrphanedPackages(this@ShiftApplication)
            Downloads.reclaimOrphanedArtwork(this@ShiftApplication)
        }
        ScrobbleRetry.flushAsync()
    }

    /** Where the exported playback log is echoed, and the lines that head it. */
    private fun installTrackLog() {
        // logcat on debug builds only; a release build keeps the lines for Copy
        // Log and writes them nowhere else.
        if (BuildConfig.DEBUG) {
            TrackLog.echo = { level, tag, message, error ->
                when (level) {
                    'D' -> android.util.Log.d(tag, message, error)
                    'I' -> android.util.Log.i(tag, message, error)
                    'W' -> android.util.Log.w(tag, message, error)
                    else -> android.util.Log.e(tag, message, error)
                }
            }
        }
        TrackLog.sourcesLine = { "sources: request=${SourceResolver.requestForNow()}" }
        TrackLog.headerLines = {
            listOf(
                "build: ${BuildConfig.VERSION_NAME} (${BuildConfig.BUILD_TYPE})",
                "device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, " +
                    "Android ${android.os.Build.VERSION.RELEASE}",
            )
        }
    }

    /**
     * Coil's own transport, separate from [Http][app.shift.player.data.Http]'s
     * playback-tuned client.
     *
     * Wikimedia (which serves signature art) answers generic clients with
     * HTTP 403 under its User-Agent policy, so every image request carries an
     * identifying agent. Anything else falls through to Coil's own fetchers.
     */
    private val coilHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header(
                            "User-Agent",
                            "Shift/${BuildConfig.VERSION_NAME} (Android; +${app.shift.player.data.ProjectLinks.REPOSITORY})",
                        )
                        .build(),
                )
            }
            .build()
    }

    /**
     * Artwork loading, which was previously left entirely on Coil's defaults.
     *
     * The defaults aren't unreasonable, but the disk cache is sized at 2% of
     * free space — which on a full phone is the 10MB floor, a few screens of
     * covers, and covers are exactly the thing worth still having tomorrow.
     * Naming a directory alongside it keeps that cache somewhere identifiable
     * rather than in the process's temp dir.
     */
    private val memoryBudget by lazy {
        app.shift.player.playback.PlaybackMemoryBudget(
            Runtime.getRuntime().maxMemory(),
            getSystemService(ActivityManager::class.java)?.isLowRamDevice == true,
        )
    }

    private val artworkMemoryCache by lazy {
        MemoryCache.Builder().maxSizeBytes(memoryBudget.artworkCacheBytes).build()
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (shouldTrimUiMemory(level)) {
            val backgrounded = level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
            trimUiCaches(includeVisualSurfaces = backgrounded)
        } else if (level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            artworkMemoryCache.trimToSize(artworkMemoryCache.maxSize / 2)
            app.shift.player.ui.player.trimSharedUiPlayerCaches()
        }
    }

    @Suppress("DEPRECATION")
    override fun onLowMemory() {
        super.onLowMemory()
        trimUiCaches(includeVisualSurfaces = true)
    }

    private fun trimUiCaches(includeVisualSurfaces: Boolean) {
        artworkMemoryCache.clear()
        app.shift.player.ui.theme.clearArtworkAnalysisCache()
        app.shift.player.widget.MediaWidgetArt.clear()
        if (includeVisualSurfaces) {
            // Only drop live animated-cover stills and widget fallback bitmaps once the UI is
            // backgrounded (or onLowMemory) so foreground gestures and widgets never flash blank.
            app.shift.player.ui.player.trimSharedUiPlayerCaches()
            app.shift.player.widget.MediaWidget.trimMemory()
            app.shift.player.widget.MediaWidgetPill.trimMemory()
            app.shift.player.data.LocalArtwork.trimMemory()
            app.shift.player.ui.TopPicksStore.trimMemory()
            app.shift.player.data.backup.DriveBackup.trimMemory()
        }
        app.shift.player.data.LocalGroups.clearCaches()
        app.shift.player.data.listentogether.PartyTracks.trimMemory()
        app.shift.player.data.LocalLibraryIndex.trimMemory()
        app.shift.player.data.smb.SmbTagCache.trimMemory()
        app.shift.player.data.sources.SourceRegistry.trimMemory()
        app.shift.player.data.discord.DiscordArtworkLookup.trimMemory()
        app.shift.player.data.metadata.applemusic.AppleMusicRepository.trimMemory()
        com.my.kizzy.rpc.KizzyRPC.trimArtworkCache()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            // Covers on the WebDAV server need the credential or every one
            // of them 401s — which reads as "this track has no artwork".
            // Coil's own transport never sees Http.client's interceptor, so
            // the header is attached per request instead. See WebDavCoilAuth.
            .components {
                add(WebDavCoilAuth())
                // Media server covers are saved token-free; see ServerArtwork.
                add(app.shift.player.data.sources.server.ServerArtwork.Auth())
                // Covers filed on the SMB share; anything else falls
                // through to Coil's own fetchers. See SmbCoverFetcher.
                add(SmbCoverFetcher.Factory())
                add(app.shift.player.data.LocalArtwork.Keyer())
                add(app.shift.player.data.LocalArtwork.Factory(context))
                // Artist signatures are usually SVG, which Coil can't
                // decode without this. See ArtistSignatureRepository.
                add(SvgDecoder.Factory())
                // Wikimedia 403s Coil's default client; see [coilHttpClient].
                add(OkHttpNetworkFetcherFactory(callFactory = { coilHttpClient }))
            }
            .memoryCache { artworkMemoryCache }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            // Default cover crossfade; browseArtworkRequest overrides this live
            // per-request when reduceAnimation is toggled (no restart needed).
            .crossfade(200)
            .allowHardware(!emulatedGpu)
            .build()

    /**
     * Whether graphics here go through an emulator's GL translator rather than
     * a real GPU driver — see [newImageLoader].
     *
     * On BlueStacks (Android 9) uploading a hardware bitmap aborts the whole
     * process: the renderer turns a cover into a texture, the translator
     * answers GL_INVALID_ENUM, and hwui's own error check kills the app —
     * `glGenTextures error! GL_INVALID_ENUM`, from RenderThread, each time the
     * app came back to the foreground with a 640px cover to decode. Covers in
     * ordinary bitmaps never take that path.
     *
     * Asked of the driver on disk rather than of build properties, because
     * emulators spoof those — BlueStacks reports itself as a Qualcomm Galaxy
     * S22. `libEGL_emulation` is the AOSP emulator's translator, which no
     * phone ships.
     */
    private val emulatedGpu: Boolean by lazy {
        listOf("/vendor/lib64", "/vendor/lib", "/system/lib64", "/system/lib")
            .any { java.io.File("$it/egl/libEGL_emulation.so").exists() }
    }

    companion object {
        lateinit var authStore: AuthStore
            private set

        /**
         * One-time move from region-less script tags to regional ones.
         *
         * Early builds of the Simplified/Traditional picker stored `zh-Hant` /
         * `zh-Hans`. Android Views resolve those (script qualifiers), but the
         * shared Compose resources only match language + region — so Settings
         * read Traditional while the player read Simplified. Regional tags
         * match on both systems. Bare `zh` is left alone: it historically
         * meant Simplified.
         */
        private fun migrateScriptOnlyAppLocale() {
            val current = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
            val replacement = when (current) {
                "zh-Hant" -> "zh-TW"
                "zh-Hans" -> "zh-CN"
                else -> return
            }
            AppCompatDelegate.setApplicationLocales(
                androidx.core.os.LocaleListCompat.forLanguageTags(replacement),
            )
        }
    }
}

/** Switching apps alone must not discard artwork needed by playback and widgets. */
@Suppress("DEPRECATION")
internal fun shouldTrimUiMemory(level: Int): Boolean =
    level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
        level in ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW..ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
