import java.util.Properties
import java.security.MessageDigest
import java.io.FileInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

/**
 * Signing details, kept out of the repository in `keystore.properties`
 * (see keystore.properties.example). Absent on a fresh checkout, in which case
 * the release build still runs and simply comes out unsigned rather than
 * failing — only whoever holds the key can produce a shippable APK.
 */
val signing = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

/*
 * Where Listen Together's party server lives. Not a credential — it is a public
 * URL, and every device in a party has to be pointed at the same one — but it is
 * deployment-specific rather than a property of the source, which is what puts
 * it here beside the others instead of in a constant.
 *
 * Empty is a supported state, not a broken build: the field below is only the
 * *default* the address box on the Listen Together screen starts with, and
 * anything typed there wins and persists. So a fresh checkout without this line
 * builds and runs, contacts no server, and keeps creating and joining off until
 * somebody enters an address. See ListenTogether.defaultServer.
 */
val listenTogetherServer: String = (
    localProps.getProperty("LISTEN_TOGETHER_SERVER")?.takeIf { it.isNotBlank() }
        ?: System.getenv("LISTEN_TOGETHER_SERVER")?.takeIf { it.isNotBlank() }
        ?: ""
    ).trim().trimEnd('/')

// See the root build.gradle.kts: one version for the phone and its watch app.
val betaSuffix = rootProject.extra["shiftBetaSuffix"] as String

android {
    namespace = "app.shift.player"
    // Compiled against 37.1, which Compose 1.13 requires; targetSdk (runtime behaviour) stays 36.
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    // The NDK the native audio code has always been built with, not AGP's newer default.
    ndkVersion = "27.0.12077973"

    defaultConfig {
        applicationId = "app.shift.player"
        // 26 keeps reach wide; real-time blur (RenderEffect) kicks in on API 31+,
        // Haze falls back to a translucent scrim below that.
        minSdk = 26
        targetSdk = 36
        versionCode = rootProject.extra["shiftVersionCode"] as Int
        versionName = rootProject.extra["shiftVersionName"] as String

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField(
            "String",
            "LISTEN_TOGETHER_SERVER",
            "\"${listenTogetherServer.replace("\\", "\\\\").replace("\"", "\\\"")}\"",
        )
        // Anonymous active-device telemetry endpoint base URL. Empty disables pings. See AppTelemetry.
        val statsApiUrl = (
            localProps.getProperty("STATS_API_URL")?.takeIf { it.isNotBlank() }
                ?: providers.environmentVariable("STATS_API_URL").orNull
            ).orEmpty().trim()
        buildConfigField("String", "STATS_API_URL", "\"${statsApiUrl.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
        // Which release assets are this app's: the phone and TV APKs ship in
        // the same GitHub release, told apart by file name. See
        // AppUpdateChecker.apkAssetUrl.
        buildConfigField("String", "UPDATE_APK_PREFIX", "\"Shift-\"")
        // The Automix add-on: not in this app but beside it in the same release.
        // The release and Preview builds say which one that is.
        val automixUrl = providers.gradleProperty("shift.automixUrl").orNull?.takeIf { it.isNotBlank() }
            ?: "https://github.com/isaiahscape/shift/releases/download/v${rootProject.extra["shiftVersionName"]}"
        buildConfigField("String", "AUTOMIX_URL", "\"${automixUrl.trimEnd('/')}\"")
        buildConfigField("boolean", "AUTOMIX_BUNDLED", "false")
        // The iroh P2P Listen Together add-on: beside the APKs in the same release
        // (and on iroh-<version> for Preview builds).
        val irohUrl = providers.gradleProperty("shift.irohUrl").orNull?.takeIf { it.isNotBlank() }
            ?: "https://github.com/isaiahscape/shift/releases/download/v${rootProject.extra["shiftVersionName"]}"
        buildConfigField("String", "IROH_URL", "\"${irohUrl.trimEnd('/')}\"")
        // Set by the Preview CI to the run number so a tester can tell builds
        // apart; empty for every other build. Not part of versionName.
        buildConfigField("String", "BUILD_NUMBER", "\"${providers.gradleProperty("shift.buildNumber").orNull.orEmpty().filter { it.isDigit() }}\"")
    }

    splits {
        abi {
            isEnable = true
            reset()
            if (providers.gradleProperty("shiftArm64Only").orNull == "true") {
                include("arm64-v8a")
                isUniversalApk = false
            } else {
                include("armeabi-v7a", "arm64-v8a", "x86_64")
                isUniversalApk = true
            }
        }
    }

    // The phone <-> watch protocol, one file shared with the watch app so the
    // two cannot drift. See wearos/protocol/.../WearProtocol.kt.
    sourceSets {
        getByName("main") { java.srcDir("../wearos/protocol") }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // applicationId can only be overridden per flavor, not per build type, so a
    // dev/prod dimension exists purely to let both sit installed side by side
    // on the same device instead of the dev build overwriting the prod one.
    flavorDimensions += "env"
    productFlavors {
        create("dev") {
            dimension = "env"
            applicationId = "app.shift.player.preview"
            resValue("string", "app_name", "Shift Preview")
            buildConfigField("String", "UPDATE_APK_PREFIX", "\"Shift-Preview-\"")
        }
        create("prod") {
            dimension = "env"
            // Matches defaultConfig — this is the package already shipped/installed.
        }
    }

    signingConfigs {
        // One persistent debug certificate for repeatable ARM64 Preview APK updates.
        if (providers.gradleProperty("shiftArm64Only").orNull == "true") {
            getByName("debug") {
                storeFile = rootProject.file("ci-debug.keystore")
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }

        // Both halves have to be there, not just the properties file: it *names*
        // the keystore rather than containing it, and both are gitignored
        // separately, so a checkout can easily end up with the one and not the
        // other. A signing config pointing at a keystore that is not on disk
        // fails the release build outright at validateSigningRelease — which is
        // exactly the failure the unsigned fallback above exists to avoid, so
        // the keystore has to be looked for rather than assumed.
        val store = signing.getProperty("storeFile")?.let { rootProject.file(it) }
        if (store != null && store.exists()) {
            create("release") {
                storeFile = store
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            if (betaSuffix.isNotEmpty()) versionNameSuffix = "-$betaSuffix"
        }
        release {
            // Carried here too — see [betaSuffix]. A sideloaded beta is a
            // release build, and it is the one that most needs the marker.
            if (betaSuffix.isNotEmpty()) versionNameSuffix = "-$betaSuffix"
            /*
             * On for what it does to speed, not size. Compose is written to be
             * run through R8 — without it every composable keeps the debug-era
             * shape the compiler emits, and the whole UI runs measurably slower.
             *
             * Nothing is renamed (-dontobfuscate), and every library that reaches
             * for classes by name — SMBJ, ONNX's JNI, Ktor — is kept whole: see
             * proguard-rules.pro. What R8
             * is left to optimise is Compose, Media3, coroutines and our own
             * code, which is where the time goes. Checked on a device through the
             * `benchmark` build type below before it ships.
             */
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Null without a keystore to sign with: the build then produces
            // app-release-unsigned.apk instead of failing outright.
            // ARM64 CI Preview builds (-PshiftArm64Only=true) sign devRelease
            // with the persistent Preview keystore so updates install in-place
            // with full R8 + non-debuggable release performance.
            signingConfig = signingConfigs.findByName("release")
                ?: if (providers.gradleProperty("shiftArm64Only").orNull == "true") {
                    signingConfigs.getByName("debug")
                } else {
                    null
                }
        }
        /*
         * The release build, installable next to the dev and prod apps: same R8,
         * same non-debuggable runtime, signed with the debug key under its own
         * package so it never replaces either. For measuring startup the way
         * users get it and for checking that shrinking broke nothing — a debug
         * build is interpreted and verified at runtime and says little about
         * either. `./gradlew installDevBenchmark`.
         */
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".benchmark"
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        // The Automix and iroh P2P engines ship as on-demand add-ons
        // (see automixPacks and irohPacks), not inside the APKs.
        jniLibs.excludes += setOf("**/libonnxruntime.so", "**/libiroh_ffi.so")
        resources {
            // Desktop native libraries inside the transitive computer.iroh:iroh JAR.
            excludes += setOf(
                "darwin-aarch64/libiroh_ffi.dylib",
                "linux-aarch64/libiroh_ffi.so",
                "linux-x86-64/libiroh_ffi.so",
                "win32-x86-64/iroh_ffi.dll",
            )
            // SMBJ's BouncyCastle and jspecify both ship this descriptor.
            excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            // The three BouncyCastle jars (bcprov, bcutil, bcpkix) ship one licence between them.
            pickFirsts += setOf("META-INF/LICENSE.md", "META-INF/LICENSE.txt", "META-INF/NOTICE.md")
            // BouncyCastle data nothing here reads (~1.2 MB).
            excludes += setOf(
                "org/bouncycastle/pqc/**",
                "org/bouncycastle/x509/CertPathReviewerMessages*.properties",
                "org/bouncycastle/pkix/CertPathReviewerMessages*.properties",
            )
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }
    testOptions {
        unitTests {
            // Unit tests run against a stub android.jar whose methods throw
            // rather than return. That is the right default for anything whose
            // behaviour depends on the framework, and wrong for android.util.Log
            // — which [TrackLog] calls on every decision the source layer makes,
            // so a test of that layer fails on the logging rather than on the
            // logic it was written to check.
            isReturnDefaultValues = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(project(":sharedUi"))

    // ---- Compose (Material 3) ----
    // Compose 1.13.1 and material3 1.5.0. Move it together with `cmp` in
    // sharedUi/build.gradle.kts, and check the pins in PlayerComposeBehaviour:
    // Now Playing is held to how it looked and moved on Compose 1.10.
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    // ProcessLifecycleOwner: whether the app is on screen, for the open-app count.
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    // Installs app/src/main/baseline-prof.txt into ART on sideloaded APKs too.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    // Work that outlives the screen: resuming downloads, Drive backups, scrobble retries.
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")

    // ---- Media playback: Media3 / ExoPlayer ----
    implementation("androidx.media3:media3-exoplayer:1.11.0")
    implementation("androidx.media3:media3-session:1.11.0")
    implementation("androidx.media3:media3-common:1.11.0")
    implementation("androidx.media3:media3-datasource-okhttp:1.11.0")
    // The lyrics share's video: a canvas clip, blurred, with the card laid over it.
    implementation("androidx.media3:media3-transformer:1.11.0")
    implementation("androidx.media3:media3-effect:1.11.0")
    // An addon can answer a track with an HLS manifest rather than a file.
    implementation("androidx.media3:media3-exoplayer-hls:1.11.0")
    // Or with a DASH one; which kind is the server's choice, not ours. Without
    // this artifact a DASH manifest is not merely unplayed —
    // DefaultMediaSourceFactory cannot build a source for it, falls back to
    // progressive, and the extractors try to sniff XML as audio
    // (ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED). See withResolvedStreamType.
    implementation("androidx.media3:media3-exoplayer-dash:1.11.0")
    // Direct USB DAC engine (johnneerdael/usbdac v0.2.6, GPL-3.0-only, vendored).
    implementation("dev.usbdac:usbdac:0.2.6")
    // FFmpeg audio decoding for what the phone has no decoder of its own for:
    // ALAC on every phone, and AC-4, E-AC-3 / AC-3 (Dolby Atmos music),
    // TrueHD and DTS on phones without Dolby or DTS licensed in. Added as the
    // *last* audio renderer in silenceSkippingRenderers, so a platform decoder
    // still wins wherever one exists. No artifact: the extension's Java half is
    // vendored under app/src/main/java/androidx/media3/decoder/ffmpeg, and
    // libffmpegJNI.so under src/main/jniLibs is built from librempeg (the only
    // FFmpeg line with an AC-4 decoder) by native/ffmpeg/build.sh. It needs
    // media3-decoder, which media3-exoplayer already brings.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.9.0")

    // ---- Images: Coil 3 + Palette (dominant colors for the mesh gradient) ----
    implementation("io.coil-kt.coil3:coil-compose:3.0.4")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")
    // Title logos are PNG, but artist signatures are usually SVG — without
    // this Coil can't decode them (see ArtistSignatureRepository).
    implementation("io.coil-kt.coil3:coil-svg:3.0.4")
    // SF Symbols as Compose vectors, for the iOS-style settings and menus (as Convx uses).
    // Without its own dependencies: it asks for Compose 1.12, which needs a newer Android
    // Gradle plugin than this build, and the plain ImageVectors used here need nothing
    // the app's own Compose doesn't already have.
    implementation("com.github.cosmictaserdev-creator.Jetpack_SF_Symbols:sfsymbols-android:1.1.1") {
        isTransitive = false
    }
    implementation("androidx.palette:palette-ktx:1.0.0")

    // ---- Frosted glass / progressive blur (Telegram-style bars) ----
    implementation("dev.chrisbanes.haze:haze:1.3.1")
    implementation("dev.chrisbanes.haze:haze-materials:1.3.1")

    // ---- QR encoding, for the party invite ----
    // `core` only: the `android-core`/`zxing-android-embedded` artifacts bring
    // a camera scanner and an Activity with it, and a party is joined by
    // tapping somebody else's link or typing six characters. This produces the bit matrix; the drawing is ours, in
    // [app.shift.player.ui.components.QrCode], so the result is styled like
    // the rest of the app rather than a stock black-and-white bitmap.
    implementation("com.google.zxing:core:3.5.3")
    // The one code Shift reads: the one Cider pairs with. See CodeScanner.
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")

    // ---- Markdown rendering (release notes in the update dialog) ----
    // Pure Compose, not an AndroidView wrapper — needed so the text composes
    // correctly under the dialog's Haze blur.
    implementation("com.halilibo.compose-richtext:richtext-ui-material3:0.20.0")
    implementation("com.halilibo.compose-richtext:richtext-commonmark:0.20.0")

    // ---- HTTP: Ktor + kotlinx.serialization ----
    // At the versions :shared declares, so the two cannot drift. The OkHttp the
    // app calls directly is the one ktor-client-okhttp exposes.
    implementation("io.ktor:ktor-client-core:3.6.0")
    implementation("io.ktor:ktor-client-okhttp:3.6.0")
    implementation("io.ktor:ktor-client-content-negotiation:3.6.0")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.6.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")

    // ---- Discord Rich Presence: the gateway is a WebSocket, so Ktor needs the plugin ----
    implementation("io.ktor:ktor-client-websockets:3.6.0")

    // Annotations only: the crypto library below refers to them without
    // carrying them, which R8 reports as missing classes.
    implementation("com.google.code.findbugs:jsr305:3.0.2")

    // ---- Auth/session storage ----
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // ---- SMB file shares: pure-Java SMB2/3 client (listing + streaming) ----
    implementation("com.hierynomus:smbj:0.15.0")

    // ---- Automix: on-device beat/downbeat model (Beat This!, MIT-licensed) ----
    // The full android artifact, not onnxruntime-mobile: mobile only loads .ort
    // files, which would put an offline conversion step between the model and
    // the app for a saving that does not matter in a self-distributed APK.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.28.0")

    // ---- iroh P2P Listen Together: Kotlin/JNA bindings (MIT / Apache-2.0) ----
    // Use computer.iroh:iroh (excluding desktop JNA) + jna Android AAR instead
    // of iroh-android so our own computer.iroh.IrohAndroid skips loadLibrary()
    // and binds directly to the on-demand libiroh_ffi.so loaded via System.load.
    // The full iroh-android AAR is still fetched by irohEngine for irohPacks.
    implementation("computer.iroh:iroh:1.2.0") {
        exclude(group = "net.java.dev.jna", module = "jna")
    }
    implementation("net.java.dev.jna:jna:5.15.0@aar") {
        isTransitive = false
    }

    // ---- Casting: Google Cast sender + the route discovery it sits on ----
    // The framework and the router only. media3-cast is left out on purpose:
    // its CastPlayer hands the receiver whatever URI a MediaItem carries, and
    // ours are `shift://` addresses that only the service's resolver can
    // turn into a real stream — see [app.shift.player.playback.cast.CastPlayback].
    implementation("com.google.android.gms:play-services-cast-framework:22.2.0")
    implementation("androidx.mediarouter:mediarouter:1.8.1")

    // ---- The watch app (wearos/): Data Layer state out, commands in ----
    // See app.shift.player.wear.WearBridge. Rides on the Play services base
    // the Cast framework already brings, so it adds very little.
    implementation("com.google.android.gms:play-services-wearable:20.0.1")

    // ---- Google Drive backup: the device's own Google sign-in ----
    // See app.shift.player.data.backup.DriveAuth. Only the authorization
    // client: Drive itself is plain REST calls over OkHttp.
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    // Opens the watch app after an update, so its install prompt is on screen.
    implementation("androidx.wear:wear-remote-interactions:1.1.0")

    // ---- "Shift for Wear OS": the first install onto a watch ----
    // Without the Play Store only ADB can install on a watch, so this phone is
    // the ADB client, over the watch's Wireless debugging — see WatchInstaller.
    // GPL-3.0/Apache-2.0 dual-licensed. Its own BouncyCastle (jdk15to18) is the
    // same classes as the jdk18on one SMBJ already brings, so it is excluded;
    // bcpkix supplies the certificate the ADB client identifies itself with.
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1") {
        exclude(group = "org.bouncycastle")
    }
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.85")

    testImplementation("junit:junit:4.13.2")
    // A real HTTP server for the addon tests. The addon protocol is entirely
    // "what does this app send, and what does it do with what comes back", and
    // a hand-rolled fake of the client would be a test of the fake. Pinned to
    // the OkHttp version already on the runtime classpath.
    testImplementation("com.squareup.okhttp3:mockwebserver:5.3.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}

/*
 * A debug APK lands on the device uncompiled — `dumpsys package dexopt` reports
 * it as run-from-apk — so every launch verifies the whole app's classes at
 * runtime before a line of our code runs. Measured on the BlueStacks box, that
 * was about two seconds of every cold start and most of why the dev build felt
 * so much slower than a release one. `verify` is the cheapest filter that
 * removes it (~15s once per install), and unlike `speed` it leaves the debug
 * build debuggable exactly as before.
 *
 * Runs after `installDevDebug` from the command line. Android Studio's Run
 * button deploys on its own and never reaches this task, so from there run
 * `./gradlew verifyDevInstall` after installing.
 */
val verifyDevInstall = tasks.register("verifyDevInstall") {
    group = "install"
    description = "Pre-verifies the installed dev build on every connected device."
    val adb = androidComponents.sdkComponents.adb
    doLast {
        val adbPath = adb.get().asFile.absolutePath
        val serials = ProcessBuilder(adbPath, "devices").start()
            .inputStream.bufferedReader().readLines()
            .drop(1)
            .mapNotNull { line -> line.split('\t').takeIf { it.size == 2 && it[1] == "device" }?.get(0) }
        serials.forEach { serial ->
            logger.lifecycle("verifyDevInstall: compiling app.shift.player.preview on $serial")
            ProcessBuilder(
                adbPath, "-s", serial, "shell", "cmd", "package", "compile",
                "-m", "verify", "-f", "app.shift.player.preview",
            ).inheritIO().start().waitFor()
        }
    }
}
tasks.matching { it.name == "installDevDebug" }.configureEach { finalizedBy(verifyDevInstall) }

/*
 * The Automix add-on: the analysis engine and its models, one file per phone
 * type, to go beside the APKs in a release. What the app accepts is written down
 * in src/main/assets/automix.properties, which every file here has to match.
 */
val automixEngine: Configuration by configurations.creating { isTransitive = false }
dependencies { automixEngine("com.microsoft.onnxruntime:onnxruntime-android:1.28.0@aar") }

val automixPacks = tasks.register("automixPacks") {
    description = "Builds the Automix add-on for each phone type into build/outputs/automix."
}
val automixVersion = Properties().apply {
    file("src/main/assets/automix.properties").inputStream().use { load(it) }
}.getProperty("version").trim()
for (abi in listOf("arm64-v8a", "armeabi-v7a", "x86_64")) {
    val pack = tasks.register<Zip>("automixPack_$abi") {
        from({ zipTree(automixEngine.singleFile) }) {
            include("jni/$abi/libonnxruntime.so")
            eachFile { path = name }
            includeEmptyDirs = false
        }
        from("../native/automix") { include("*.onnx") }
        archiveFileName.set("Shift-Automix-${automixVersion}_$abi.zip")
        destinationDirectory.set(layout.buildDirectory.dir("outputs/automix"))
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
    }
    automixPacks.configure { dependsOn(pack) }
}

/*
 * The iroh P2P Listen Together add-on: libiroh_ffi.so, one zip per phone ABI,
 * matching src/main/assets/iroh.properties.
 */
val irohEngine: Configuration by configurations.creating { isTransitive = false }
dependencies { irohEngine("computer.iroh:iroh-android:1.2.0@aar") }

val irohPacks = tasks.register("irohPacks") {
    description = "Builds the iroh P2P add-on for each phone ABI into build/outputs/iroh."
}
val irohVersion = Properties().apply {
    file("src/main/assets/iroh.properties").inputStream().use { load(it) }
}.getProperty("version").trim()
for (abi in listOf("arm64-v8a", "armeabi-v7a", "x86_64")) {
    val pack = tasks.register<Zip>("irohPack_$abi") {
        from({ zipTree(irohEngine.singleFile) }) {
            include("jni/$abi/libiroh_ffi.so")
            eachFile { path = name }
            includeEmptyDirs = false
        }
        archiveFileName.set("Shift-Iroh-${irohVersion}_$abi.zip")
        destinationDirectory.set(layout.buildDirectory.dir("outputs/iroh"))
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
    }
    irohPacks.configure { dependsOn(pack) }
}

/*
 * The watch app rides inside the phone app, so "Shift for Wear OS" in
 * Settings can put it on a watch — or update it — with no computer involved.
 *
 * Each phone variant carries the watch build of the same flavor *and* build
 * type: the same package (dev with dev, prod with prod) and the same signing
 * key, which is what the Wearable Data Layer needs before the two will talk at
 * all. A SHA-256 travels with it, so the phone can tell the watch's build from
 * the one it carries even when the version numbers match.
 *
 * Costs a watch build per phone build; -Pshift.bundleWear=false skips it
 * for a quick local iteration (Settings then offers no install).
 */
abstract class BundleWearApk : DefaultTask() {
    @get:InputFiles
    abstract val apks: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun bundle() {
        val out = outputDir.get().asFile.resolve("wear")
        out.deleteRecursively()
        out.mkdirs()
        val apk = apks.asFileTree.matching { include("*.apk") }.files.singleOrNull()
            ?: throw GradleException("Expected exactly one watch APK in ${apks.files}")
        val target = out.resolve("ShiftWear.apk")
        apk.copyTo(target, overwrite = true)
        val digest = MessageDigest.getInstance("SHA-256")
        target.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        out.resolve("ShiftWear.sha256").writeText(digest.digest().joinToString("") { "%02x".format(it) })
    }
}

if (providers.gradleProperty("shift.bundleWear").orNull != "false" && findProject(":wearos") != null) {
    androidComponents.onVariants { variant ->
        val flavor = variant.productFlavors.firstOrNull { it.first == "env" }?.second ?: return@onVariants
        val type = variant.buildType ?: return@onVariants
        // The benchmark build has no watch counterpart.
        if (type != "debug" && type != "release") return@onVariants
        val cap = variant.name.replaceFirstChar { it.uppercase() }
        val bundle = tasks.register<BundleWearApk>("bundleWearApk$cap") {
            dependsOn(":wearos:assemble$cap")
            apks.from(rootProject.layout.projectDirectory.dir("wearos/build/outputs/apk/$flavor/$type"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(bundle, BundleWearApk::outputDir)
    }
}
