package app.shift.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The names this app had before it was Shift may stand only where they credit
 * the projects it comes from, or where it reads what those versions left
 * behind. Anywhere else they came back by mistake, most likely with a port.
 */
class OldNamesTest {
    private val root: File = listOf(File("."), File(".."))
        .first { File(it, "settings.gradle.kts").isFile }

    private val files: List<File> = root.walkTopDown()
        .onEnter { it == root || it.name !in SKIPPED_FOLDERS && !(it.parentFile?.name == ".claude" && it.name !in SHARED_CLAUDE) }
        .filter { it.isFile && it.name !in SKIPPED_FILES && it.extension.lowercase() !in SKIPPED_TYPES && it.parentFile?.name != ".claude" }
        .toList()

    private fun File.path() = relativeTo(root).invariantSeparatorsPath

    /** How many lines of each text file name an old name, licence notices aside. */
    private val hits: Map<String, Int> = files
        .filter { it.extension.lowercase() in TEXT || it.extension.isEmpty() }
        .associate { file -> file.path() to file.useLines { l -> l.count { OLD.containsMatchIn(it) && !LICENCE_NOTICE.containsMatchIn(it) } } }
        .filterValues { it > 0 }

    @Test
    fun oldNamesStandOnlyWhereTheyAreAllowed() {
        assertTrue("Only ${files.size} files under ${root.absolutePath}", files.size > 1000)
        assertEquals(CODE.toSortedMap(), hits.filterKeys { it !in CREDITS_AND_POLICY }.toSortedMap())
    }

    @Test
    fun theAllowlistHoldsNothingStale() {
        assertEquals(emptyList<String>(), CREDITS_AND_POLICY.filterNot { it in hits })
    }

    @Test
    fun noFileOrFolderIsNamedAfterThem() {
        assertEquals(emptyList<String>(), files.map { it.path() }.filter { OLD.containsMatchIn(it) })
    }

    @Test
    fun theLicenceNoticesAreStillThere() {
        val notices = files.filter { it.extension in setOf("kt", "cc", "cpp", "h", "java") }
            .sumOf { file -> file.useLines { l -> l.count { OLD.containsMatchIn(it) && LICENCE_NOTICE.containsMatchIn(it) } } }
        assertTrue("Only $notices notices left", notices >= 70)
        val notice = File(root, "NOTICE").readText()
        listOf("github.com/kushagrasinghx/BitChord", "github.com/dabestakoh/ReChord").forEach {
            assertTrue("NOTICE no longer names $it", it in notice)
        }
    }

    private companion object {
        val OLD = Regex("bitchord|rechord", RegexOption.IGNORE_CASE)

        /** The header lines of files that come from those projects, kept word for word. */
        val LICENCE_NOTICE = Regex(
            """Copyright \(C\) 2026|here into BitChord -- a work licensed|Vendored by BitChord from androidx|""" +
                """Modified for BitChord \(2026\)|Combined into BitChord \(GPL|BitChord: the Automix loop mix""",
        )

        val SKIPPED_FOLDERS = setOf(
            ".git", ".gradle", ".kotlin", ".idea", ".vscode", ".cxx", "build", "node_modules", "captures", "output",
            ".shots", ".tmp_verify", ".debug", ".externalNativeBuild", ".navigation",
        )

        /** The folders of `.claude` that are part of the project; the rest is each person's own. */
        val SHARED_CLAUDE = setOf("rules", "agents", "skills")

        /** Built packages and keys, which `.gitignore` keeps out too. */
        val SKIPPED_TYPES = setOf("apk", "aab", "jks", "keystore", "p12", "log", "iml", "hprof")

        /** Written by a build or a person on their own machine, not part of the project. */
        val SKIPPED_FILES = setOf("local.properties", "keystore.properties", ".git")

        val TEXT = setOf(
            "kt", "kts", "java", "xml", "c", "cc", "cpp", "h", "map", "txt", "md", "yml", "yaml", "json", "js", "go", "mod",
            "py", "sh", "service", "toml", "properties", "pro", "svg", "example", "html", "cfg",
        )

        val CREDITS_AND_POLICY = setOf(
            "NOTICE", "README.md", "CREDITS.md", "MAINTAINERS.md", "CONTRIBUTING.md", "AGENTS.md",
            "docs/STANDARDS.md", "docs/UPSTREAM-SYNC-POLICY.md",
            // Says which backups to keep restoring.
            ".agents/rules/data-network.md",
            // The Credits pages of the phone and the TV, and what finds the phone's in the search of Settings.
            "app/src/main/java/app/shift/player/ui/screens/CreditsSection.kt",
            "tv/src/main/java/app/shift/player/ui/tv/dialogs/TvDialogs.kt",
            "app/src/test/java/app/shift/player/OldNamesTest.kt",
            "app/src/test/java/app/shift/player/data/stats/BackupCompatibilityTest.kt",
        )

        /** Exact counts, so a new one beside an allowed one is noticed too. */
        val CODE = mapOf(
            // The release footer, which credits both projects.
            ".github/workflows/android.yml" to 1,
            "shared/src/commonMain/kotlin/app/shift/player/data/LegacyNames.kt" to 4,
            "app/src/main/java/app/shift/player/ui/screens/SettingsSheet.kt" to 1,
            // A setting restored from a backup of the old app.
            "app/src/test/java/app/shift/player/AppearanceSettingsTest.kt" to 2,
        )
    }
}
