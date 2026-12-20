package app.shift.player.playback.smart

import app.shift.player.data.addon.AddonPart
import app.shift.player.data.addon.unpackVerifiedAddonZip
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Properties

/** What the Automix add-on for one phone type has to contain, from `assets/automix.properties`. */
internal class AutomixManifest(
    val version: Int,
    val abi: String,
    val files: List<Part>,
    /** The size of the download, in MB, to tell somebody before they start it. */
    val downloadMb: Int,
) {
    class Part(val name: String, val bytes: Long, val sha256: String)

    val fileName: String get() = "Shift-Automix-${version}_$abi.zip"
    val bytes: Long get() = files.sumOf { it.bytes }

    /** Whether all of it is in [folder]. By size: what is there was checked in full as it arrived. */
    fun isIn(folder: File): Boolean = files.all { File(folder, it.name).length() == it.bytes }

    companion object {
        const val ENGINE = "libonnxruntime.so"

        /** For the first of [abis], best first, that there is an add-on for; null when there is none. */
        fun read(source: InputStream, abis: List<String>): AutomixManifest? {
            val values = Properties().apply { load(source) }
            val abi = abis.firstOrNull { values.getProperty("engine.$it") != null } ?: return null
            fun part(key: String, name: String): Part {
                val (bytes, sha) = values.getProperty(key).trim().split(' ')
                return Part(name, bytes.toLong(), sha)
            }
            return AutomixManifest(
                version = values.getProperty("version").trim().toInt(),
                abi = abi,
                files = listOf(
                    part("engine.$abi", ENGINE),
                    part(BeatTracker.MODEL_ASSET, BeatTracker.MODEL_ASSET),
                    part(VocalTracker.MODEL_ASSET, VocalTracker.MODEL_ASSET),
                ),
                downloadMb = values.getProperty("download.$abi").trim().toInt(),
            )
        }
    }
}

/**
 * Unpacks the add-on from [source] into the empty folder [into], taking only
 * the files [manifest] names and only if each is exactly the one it describes.
 * Throws on anything else: missing, cut short, too long, or different.
 *
 * [proceed] is asked as it goes and stops it by answering false.
 */
internal fun unpackAutomix(source: InputStream, manifest: AutomixManifest, into: File, proceed: () -> Boolean) {
    unpackVerifiedAddonZip(
        source = source,
        parts = manifest.files.map { AddonPart(it.name, it.bytes, it.sha256) },
        into = into,
        proceed = proceed,
        cancelled = { AutomixCancelled() },
    )
}

internal class AutomixCancelled : IOException("Cancelled")
