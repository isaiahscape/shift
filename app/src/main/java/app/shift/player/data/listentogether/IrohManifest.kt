package app.shift.player.data.listentogether

import app.shift.player.data.addon.AddonPart
import app.shift.player.data.addon.unpackVerifiedAddonZip
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Properties

/** What the iroh P2P Listen Together add-on for one ABI contains, from `assets/iroh.properties`. */
internal class IrohManifest(
    val version: Int,
    val abi: String,
    val files: List<AddonPart>,
    /** Approximate download size, in MB, shown before downloading. */
    val downloadMb: Int,
) {
    val fileName: String get() = "Shift-Iroh-${version}_$abi.zip"
    val bytes: Long get() = files.sumOf { it.bytes }

    /** Whether all expected files are present in [folder]. Checked in full on unpack. */
    fun isIn(folder: File): Boolean = files.all { File(folder, it.name).length() == it.bytes }

    companion object {
        const val ENGINE = "libiroh_ffi.so"

        /** Returns the manifest for the first matching ABI in [abis], or null if unsupported. */
        fun read(source: InputStream, abis: List<String>): IrohManifest? {
            val values = Properties().apply { load(source) }
            val abi = abis.firstOrNull { values.getProperty("engine.$it") != null } ?: return null
            val (bytes, sha) = values.getProperty("engine.$abi").trim().split(' ')
            return IrohManifest(
                version = values.getProperty("version").trim().toInt(),
                abi = abi,
                files = listOf(AddonPart(ENGINE, bytes.toLong(), sha)),
                downloadMb = values.getProperty("download.$abi").trim().toInt(),
            )
        }
    }
}

internal fun unpackIroh(source: InputStream, manifest: IrohManifest, into: File, proceed: () -> Boolean) {
    unpackVerifiedAddonZip(
        source = source,
        parts = manifest.files,
        into = into,
        proceed = proceed,
        cancelled = { IrohCancelled() },
    )
}

internal class IrohCancelled : IOException("Cancelled")
