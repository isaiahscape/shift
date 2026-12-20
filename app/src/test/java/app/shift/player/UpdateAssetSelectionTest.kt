package app.shift.player

import app.shift.player.data.AppUpdateChecker
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateAssetSelectionTest {

    private val release = Json.parseToJsonElement(
        """
        {"assets":[
          {"name":"Shift-v1.9.1.apk","browser_download_url":"https://x/universal","state":"uploaded","digest":"sha256:${"a".repeat(64)}","size":100},
          {"name":"Shift-v1.9.1_arm64-v8a.apk","browser_download_url":"https://x/arm64","state":"uploaded","digest":"sha256:${"b".repeat(64)}","size":70},
          {"name":"Shift-v1.9.1_armeabi-v7a.apk","browser_download_url":"https://x/arm","state":"uploaded","digest":"sha256:${"c".repeat(64)}","size":60},
          {"name":"ShiftTV-v1.9.1.apk","browser_download_url":"https://x/tv","state":"uploaded","digest":"sha256:${"d".repeat(64)}","size":90}
        ]}
        """.trimIndent(),
    ).jsonObject

    @Test
    fun `the device ABI split wins over the universal APK`() {
        val asset = AppUpdateChecker.selectUpdateApk(release, listOf("arm64-v8a", "armeabi-v7a"), "Shift-")
        assertEquals("Shift-v1.9.1_arm64-v8a.apk", asset?.name)
        assertEquals("https://x/arm64", asset?.url)
        assertEquals("b".repeat(64), asset?.sha256)
        assertEquals(70L, asset?.size)
    }

    @Test
    fun `the universal APK is the fallback when no ABI matches`() {
        val asset = AppUpdateChecker.selectUpdateApk(release, listOf("x86_64"), "Shift-")
        assertEquals("Shift-v1.9.1.apk", asset?.name)
    }

    @Test
    fun `the TV APK is never selected by the phone prefix`() {
        val asset = AppUpdateChecker.selectUpdateApk(release, listOf("arm64-v8a"), "Shift-")
        assertEquals("Shift-v1.9.1_arm64-v8a.apk", asset?.name)
        assertNull(AppUpdateChecker.selectUpdateApk(release, emptyList(), "NoSuchPrefix-"))
    }

    @Test
    fun `a different or unreadable package is refused, never thrown`() {
        assertEquals(true, AppUpdateChecker.isExpectedPackage("app.shift.player", "app.shift.player"))
        // A dev build offered the release APK.
        assertEquals(false, AppUpdateChecker.isExpectedPackage("app.shift.player", "app.shift.player.preview"))
        assertEquals(false, AppUpdateChecker.isExpectedPackage(null, "app.shift.player"))
    }

    @Test
    fun `preview prefix matches only preview arm64 APK and parses its build number`() {
        val previewRelease = Json.parseToJsonElement(
            """
            {"assets":[
              {"name":"Shift-v1.2.0_arm64-v8a.apk","browser_download_url":"https://x/prod","state":"uploaded","size":80},
              {"name":"Shift-Preview-v1.2.0-b55_arm64-v8a.apk","browser_download_url":"https://x/preview","state":"uploaded","digest":"sha256:${"e".repeat(64)}","size":75}
            ]}
            """.trimIndent(),
        ).jsonObject
        val asset = AppUpdateChecker.selectUpdateApk(previewRelease, listOf("arm64-v8a"), "Shift-Preview-")
        assertEquals("Shift-Preview-v1.2.0-b55_arm64-v8a.apk", asset?.name)
        assertEquals("https://x/preview", asset?.url)
        assertEquals("e".repeat(64), asset?.sha256)
        assertEquals(
            AppUpdateChecker.PreviewAssetVersion("1.2.0", 55),
            AppUpdateChecker.parsePreviewAssetVersion(asset!!.name),
        )
        assertEquals(
            AppUpdateChecker.PreviewAssetVersion("1.2.0-beta2", 56),
            AppUpdateChecker.parsePreviewAssetVersion("Shift-Preview-v1.2.0-beta2-b56_arm64-v8a.apk"),
        )
    }
}
