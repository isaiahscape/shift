package app.shift.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Keeps the removed online platforms from coming back through an upstream sync.
 * See docs/UPSTREAM-SYNC-POLICY.md.
 */
class RemovedPlatformsTest {
    private val root: File = listOf(File("."), File(".."))
        .first { File(it, "settings.gradle.kts").isFile }

    private val modules = listOf("app", "shared", "sharedUi", "tv", "wearos")

    /** Main source sets only: `main`, and the `...Main` ones of the shared modules. */
    private val sources: List<File> = modules.flatMap { module ->
        File(root, "$module/src").listFiles().orEmpty()
            .filter { it.isDirectory && (it.name == "main" || it.name.endsWith("Main")) }
            .flatMap { set ->
                set.walkTopDown().filter { it.extension == "kt" || it.name == "AndroidManifest.xml" }
            }
    }

    private val buildFiles: List<File> =
        (listOf("build.gradle.kts", "settings.gradle.kts") + modules.map { "$it/build.gradle.kts" })
            .map { File(root, it) }
            .filter { it.isFile }

    private fun File.path() = relativeTo(root).invariantSeparatorsPath

    /** Every removed name in the tree, as file to name. Comments count too. */
    private val hits: Set<Pair<String, String>> = (sources + buildFiles).flatMapTo(LinkedHashSet()) { file ->
        val text = file.readText()
        REMOVED.filter { text.contains(it, ignoreCase = true) }.map { file.path() to it }
    }

    @Test
    fun noRemovedPlatformIsNamedOutsideTheAllowlist() {
        assertTrue("No sources found under ${root.absolutePath}", sources.size > 100 && buildFiles.size > 2)
        assertEquals(emptyList<Pair<String, String>>(), hits.filterNot { it in ALLOWED })
    }

    @Test
    fun theAllowlistHoldsNothingStale() {
        assertEquals(emptyList<Pair<String, String>>(), ALLOWED.filterNot { it in hits })
    }

    private companion object {
        val REMOVED = listOf(
            "youtube.com",
            "youtu.be",
            "googlevideo.com",
            "saavn",
            "spotify.com",
            "tidal.com",
            "innertube",
            "newpipe",
            // Allowed for Plex sign-in and server discovery only, in PlexAuth.
            "plex.tv",
            // Apple Music: read-only artist and album info and motion art, in
            // the applemusic client and parser only; never played from.
            "itunes.apple.com",
            "music.apple.com",
            "mvod.itunes.apple.com",
        )

        private const val APP = "app/src/main/java/app/shift/player"
        private const val AM = "shared/src/jvmSharedMain/kotlin/app/shift/player/data/metadata/applemusic"

        val ALLOWED = setOf(
            // Clears the logins and cookies an earlier version stored.
            "$APP/auth/RetiredLogins.kt" to "youtube.com",
            "$APP/auth/RetiredLogins.kt" to "spotify.com",
            // Skips the source kinds an earlier version stored.
            "$APP/data/sources/SourceRegistry.kt" to "saavn",
            // Plex sign-in and finding the account's servers; music never comes from it.
            "$APP/data/sources/server/plex/PlexAuth.kt" to "plex.tv",
            // Apple Music metadata: the one client, and the parser that accepts
            // only motion-art videos from Apple's video host.
            "$AM/AppleMusicClient.kt" to "itunes.apple.com",
            "$AM/AppleMusicClient.kt" to "music.apple.com",
            "$AM/AppleMusicParser.kt" to "mvod.itunes.apple.com",
            "$AM/AppleMusicParser.kt" to "itunes.apple.com",
            // Album covers for the Discord status of songs whose own cover Discord can't fetch.
            "$APP/data/discord/DiscordArtworkLookup.kt" to "itunes.apple.com",
            // Sizes the covers saved with older history and downloads.
            "shared/src/commonMain/kotlin/app/shift/player/data/model/Models.kt" to "youtube.com",
        )
    }
}
