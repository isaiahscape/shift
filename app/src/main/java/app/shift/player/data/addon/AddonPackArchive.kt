package app.shift.player.data.addon

import android.content.Context
import android.os.Build
import android.os.Process
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

/** One verified file inside an on-demand add-on zip. */
internal class AddonPart(
    val name: String,
    val bytes: Long,
    val sha256: String,
)

/** Thrown when the user cancels an in-flight add-on download. */
internal class AddonPackCancelled : IOException("Cancelled")

/**
 * The ABI this process is actually running as, which can differ from what the
 * device prefers (for example, a 32-bit APK on a 64-bit phone).
 */
internal fun processAbiCandidates(context: Context): List<String> =
    when (File(context.applicationInfo.nativeLibraryDir.orEmpty()).name) {
        "arm64" -> listOf("arm64-v8a")
        "arm" -> listOf("armeabi-v7a")
        "x86_64" -> listOf("x86_64")
        "x86" -> listOf("x86")
        else -> (if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS else Build.SUPPORTED_32_BIT_ABIS).toList()
    }

/**
 * Unpacks an add-on zip from [source] into the empty folder [into], accepting
 * only the exact entries listed in [parts] and verifying both byte count and
 * SHA-256 as they stream to disk.
 *
 * Calls [proceed] while reading and throws [cancelled] if it returns false.
 */
internal fun unpackVerifiedAddonZip(
    source: InputStream,
    parts: List<AddonPart>,
    into: File,
    proceed: () -> Boolean,
    cancelled: () -> IOException = { AddonPackCancelled() },
) {
    val wanted = parts.associateBy { it.name }
    val done = HashSet<String>()
    val buffer = ByteArray(64 * 1024)
    ZipInputStream(source).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            // Looked up, never used as a path: a name with folders in it matches nothing.
            val part = wanted[entry.name] ?: continue
            if (!done.add(part.name)) throw IOException("${part.name} is in the add-on twice")
            val digest = MessageDigest.getInstance("SHA-256")
            var written = 0L
            File(into, part.name).outputStream().use { output ->
                while (true) {
                    if (!proceed()) throw cancelled()
                    val read = zip.read(buffer)
                    if (read < 0) break
                    written += read
                    if (written > part.bytes) throw IOException("${part.name} is larger than it should be")
                    output.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
            if (written != part.bytes || actual != part.sha256) throw IOException("${part.name} is not the expected file")
        }
    }
    val missing = wanted.keys - done
    if (missing.isNotEmpty()) throw IOException("The add-on is missing $missing")
}

/** Wraps an [InputStream] and reports download progress in whole percents. */
internal class ProgressCountingInputStream(
    source: InputStream,
    private val total: Long,
    private val onPercent: (Int) -> Unit,
) : FilterInputStream(source) {
    private var seen = 0L
    private var percent = 0

    override fun read(): Int = super.read().also { if (it >= 0) count(1) }

    override fun read(b: ByteArray, off: Int, len: Int): Int =
        super.read(b, off, len).also { if (it > 0) count(it) }

    private fun count(bytes: Int) {
        if (total <= 0L) return
        seen += bytes
        val now = (seen * 100 / total).toInt().coerceIn(0, 100)
        if (now != percent) {
            percent = now
            onPercent(now)
        }
    }
}
