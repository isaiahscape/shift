package app.shift.player.data.settings

import app.shift.player.playback.smart.MixItCodec
import app.shift.player.playback.smart.MixItPair
import app.shift.player.playback.smart.MixItPairs
import app.shift.player.playback.smart.MixItTempo
import app.shift.player.playback.smart.MixItPreset
import org.junit.Assert.assertEquals
import org.junit.Test

/** Mix it travels in a backup and comes back from one. */
class MixItBackupTest {

    private val stored = MixItCodec.encode(MixItPreset.ECHO_DROP.shape())
    private val pairs = MixItPairs.encode(
        mapOf(MixItPairs.key("song-a", "song-b") to MixItPair(outStartSeconds = 151.0, tempo = MixItTempo.MATCH_SONG_1, lengthMs = 12_450L, updatedAt = 1L)),
    )

    @Test
    fun `an export carries Mix it`() {
        val exported = AppSettings.exportable(
            mapOf("mix_it_enabled" to true, "mix_it_shape" to stored, "mix_it_pairs" to pairs, "listenbrainz_token" to "secret"),
        )
        assertEquals(mapOf<String, Any?>("mix_it_enabled" to true, "mix_it_shape" to stored, "mix_it_pairs" to pairs), exported)
    }

    @Test
    fun `an import restores Mix it over this device's own`() {
        val plan = AppSettings.planImport(
            existing = mapOf("mix_it_enabled" to false, "mix_it_shape" to MixItCodec.encode(MixItPreset.SMOOTH_BLEND.shape())),
            values = mapOf("mix_it_enabled" to true, "mix_it_shape" to stored, "mix_it_pairs" to pairs),
        )
        assertEquals(pairs, plan.merged["mix_it_pairs"])
        val restored = MixItPairs.decode(plan.merged["mix_it_pairs"] as String).getValue(MixItPairs.key("song-a", "song-b"))
        assertEquals(MixItTempo.MATCH_SONG_1, restored.tempo)
        assertEquals(12_450L, restored.lengthMs)
        assertEquals(true, plan.merged["mix_it_enabled"])
        assertEquals(stored, plan.merged["mix_it_shape"])
        assertEquals(MixItPreset.ECHO_DROP.shape(), MixItCodec.decode(plan.merged["mix_it_shape"] as String))
    }
}
