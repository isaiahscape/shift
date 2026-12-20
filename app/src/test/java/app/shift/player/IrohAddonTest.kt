package app.shift.player

import app.shift.player.data.addon.AddonPart
import app.shift.player.data.listentogether.IrohCancelled
import app.shift.player.data.listentogether.IrohManifest
import app.shift.player.data.listentogether.unpackIroh
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The iroh P2P add-on: only the exact verified libiroh_ffi.so is ever unpacked. */
class IrohAddonTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val root = listOf(File("."), File("..")).first { File(it, "settings.gradle.kts").isFile }

    private val engineBytes = ByteArray(128_000) { (it * 19).toByte() }
    private val manifest = IrohManifest(
        version = 1,
        abi = "arm64-v8a",
        files = listOf(AddonPart(IrohManifest.ENGINE, engineBytes.size.toLong(), sha(engineBytes))),
        downloadMb = 1,
    )

    private fun sha(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun zip(files: List<Pair<String, ByteArray>>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            files.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }.toByteArray()

    private fun unpack(zip: ByteArray, proceed: () -> Boolean = { true }): File =
        temp.newFolder().also { unpackIroh(ByteArrayInputStream(zip), manifest, it, proceed) }

    private fun refused(zip: ByteArray) {
        val into = temp.newFolder()
        assertThrows(IOException::class.java) { unpackIroh(ByteArrayInputStream(zip), manifest, into) { true } }
    }

    private fun read(vararg abis: String): IrohManifest? =
        File(root, "app/src/main/assets/iroh.properties").inputStream().use { IrohManifest.read(it, abis.toList()) }

    @Test
    fun theRightAddonIsUnpackedWhole() {
        val folder = unpack(zip(listOf(IrohManifest.ENGINE to engineBytes)))
        assertArrayEquals(engineBytes, File(folder, IrohManifest.ENGINE).readBytes())
        assertTrue(manifest.isIn(folder))
    }

    @Test
    fun anythingElseIsRefused() {
        refused(zip(listOf(IrohManifest.ENGINE to engineBytes.copyOf().also { it[3] = (it[3] + 1).toByte() })))
        refused(zip(listOf(IrohManifest.ENGINE to engineBytes.copyOf(engineBytes.size - 1))))
        refused(zip(listOf(IrohManifest.ENGINE to engineBytes.copyOf(engineBytes.size + 1))))
        refused(zip(emptyList()))
        refused("<html>Not found</html>".toByteArray())
    }

    @Test
    fun aFileOutsideItsFolderIsNeverWritten() {
        val into = temp.newFolder("inside")
        unpackIroh(
            ByteArrayInputStream(zip(listOf("../evil.so" to ByteArray(4), IrohManifest.ENGINE to engineBytes))),
            manifest,
            into,
        ) { true }
        assertFalse(File(into.parentFile, "evil.so").exists())
        assertEquals(setOf(IrohManifest.ENGINE), into.list().orEmpty().toSet())
    }

    @Test
    fun itStopsWhenAsked() {
        var asked = 0
        assertThrows(IrohCancelled::class.java) {
            unpack(zip(listOf(IrohManifest.ENGINE to engineBytes))) { ++asked < 2 }
        }
        assertEquals(2, asked)
    }

    @Test
    fun everyPhoneTypeHasItsOwn() {
        assertEquals("Shift-Iroh-1_arm64-v8a.zip", read("arm64-v8a", "armeabi-v7a")?.fileName)
        assertEquals("Shift-Iroh-1_armeabi-v7a.zip", read("armeabi-v7a")?.fileName)
        assertEquals("Shift-Iroh-1_x86_64.zip", read("x86_64", "arm64-v8a")?.fileName)
        assertNull(read("mips"))
    }
}
