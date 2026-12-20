package app.shift.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every Kotlin `external fun` needs a C++ function whose name spells out its
 * package, class and own name. The compiler checks neither side: a mismatch
 * only shows as a crash the first time that function is used, which for USB or
 * DSD output can be long after a rename.
 */
class NativeNamesTest {
    private val root: File = listOf(File("."), File(".."))
        .first { File(it, "settings.gradle.kts").isFile }

    private val kotlin: List<File> = listOf("app", "shared", "sharedUi", "tv", "wearos")
        .flatMap {
            File(root, "$it/src").walkTopDown().filter { f ->
                f.extension == "kt" &&
                    "est/" !in f.invariantSeparatorsPath &&
                    // External JNI wrapper whose native symbol lives in the on-demand libiroh_ffi.so add-on.
                    !f.invariantSeparatorsPath.endsWith("computer/iroh/IrohAndroid.kt")
            }
        }

    private val cpp = File(root, "app/src/main/cpp")

    /** The C name each `external fun` is looked up under. */
    private val wanted: Set<String> = kotlin.flatMapTo(sortedSetOf()) { file ->
        val lines = file.readLines()
        val pkg = lines.firstOrNull { it.startsWith("package ") }?.removePrefix("package ")?.trim().orEmpty()
        lines.indices.mapNotNull { i ->
            val name = EXTERNAL.find(lines[i])?.groupValues?.get(1) ?: return@mapNotNull null
            "Java_" + "$pkg.${owner(file, lines, i)}.$name".replace('.', '_')
        }
    }

    /** The class around line [at]. A companion's `@JvmStatic` functions belong to the class it is in. */
    private fun owner(file: File, lines: List<String>, at: Int): String {
        var indent = lines[at].indent()
        for (i in at downTo 0) {
            val line = lines[i]
            if (line.isBlank() || line.indent() >= indent) continue
            if (COMPANION.containsMatchIn(line)) {
                assertTrue("${file.name}:${at + 1} needs @JvmStatic", "@JvmStatic" in lines[at])
                indent = line.indent()
                continue
            }
            val type = TYPE.find(line)?.groupValues?.get(1) ?: continue
            assertEquals("${file.name}: $type is nested, which this test does not read", 0, line.indent())
            return type
        }
        error("No class around ${file.name}:${at + 1}")
    }

    private fun String.indent() = length - trimStart().length

    /** The C functions there are, with the two macros that build names written out. */
    private val present: Set<String> = cpp.walkTopDown()
        .filter { it.extension in setOf("c", "cpp", "h") }
        .flatMapTo(sortedSetOf()) { file ->
            val text = file.readText()
            val macros = MACRO.findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
            val plain = PLAIN.findAll(text).map { it.groupValues[1] }
            val built = macros.flatMap { (macro, prefix) ->
                Regex("""JNICALL\s+$macro\((\w+)\)""").findAll(text).map { prefix + it.groupValues[1] }
            }
            plain.toList() + built
        }

    @Test
    fun everyExternalFunctionHasItsNativeName() {
        assertTrue("Only ${wanted.size} external functions found", wanted.size > 30)
        assertEquals(wanted.joinToString("\n"), present.joinToString("\n"))
    }

    @Test
    fun theExportListLetsTheUsbAndExclusiveFunctionsOut() {
        val exported = Regex("""(Java_\w+)\*;""").find(File(cpp, "bitperfect/exports.map").readText())!!.groupValues[1]
        val hidden = wanted.filter { "_bitperfect_" in it && !it.startsWith(exported) }
        assertEquals(emptyList<String>(), hidden)
        assertTrue(wanted.count { it.startsWith(exported) } >= 10)
    }

    @Test
    fun everyLoadedLibraryIsBuilt() {
        val built = Regex("""add_library\((\w+) SHARED""").findAll(File(cpp, "CMakeLists.txt").readText())
            .map { it.groupValues[1] }.toSortedSet()
        val loaded = kotlin.flatMapTo(sortedSetOf()) { file ->
            val text = file.readText()
            (Regex("""loadLibrary\("(\w+)"\)""").findAll(text) + Regex("""LIBRARY_NAME = "(\w+)"""").findAll(text))
                .map { it.groupValues[1] }.toList()
        }
        assertEquals(built, loaded)
    }

    private companion object {
        val EXTERNAL = Regex("""^[^/*]*\bexternal fun (\w+)""")
        val COMPANION = Regex("""\bcompanion object\b""")
        val TYPE = Regex("""^\s*(?:@\w+(?:\([^)]*\))?\s+)*(?:(?:internal|private|public|open|abstract|final|data|sealed)\s+)*(?:class|object) (\w+)""")
        val MACRO = Regex("""#define (\w+)\(name\) (Java_\w+_)##name""")
        val PLAIN = Regex("""\b(Java_\w+)\(""")
    }
}
