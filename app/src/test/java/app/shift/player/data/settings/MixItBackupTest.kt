package app.shift.player.data.settings

import app.shift.player.playback.smart.MixItCodec
import app.shift.player.playback.smart.MixItLength
import app.shift.player.playback.smart.MixItPreset
import org.junit.Assert.assertEquals
import org.junit.Test

/** Mix it travels in a backup and comes back from one. */
class MixItBackupTest {

    private val stored = MixItCodec.encode(MixItPreset.ECHO_DROP.shape(MixItLength.BARS_16))

    @Test
    fun `an export carries Mix it`() {
        val exported = AppSettings.exportable(
            mapOf("mix_it_enabled" to true, "mix_it_shape" to stored, "listenbrainz_token" to "secret"),
        )
        assertEquals(mapOf<String, Any?>("mix_it_enabled" to true, "mix_it_shape" to stored), exported)
    }

    @Test
    fun `an import restores Mix it over this device's own`() {
        val plan = AppSettings.planImport(
            existing = mapOf("mix_it_enabled" to false, "mix_it_shape" to MixItCodec.encode(MixItPreset.SMOOTH_BLEND.shape())),
            values = mapOf("mix_it_enabled" to true, "mix_it_shape" to stored),
        )
        assertEquals(true, plan.merged["mix_it_enabled"])
        assertEquals(stored, plan.merged["mix_it_shape"])
        assertEquals(MixItPreset.ECHO_DROP.shape(MixItLength.BARS_16), MixItCodec.decode(plan.merged["mix_it_shape"] as String))
    }
}
