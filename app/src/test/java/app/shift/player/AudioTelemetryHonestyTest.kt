package app.shift.player

import app.shift.player.playback.AudioOutputStatus
import app.shift.player.playback.AudioRouting
import org.junit.Assert.assertNull
import org.junit.Test

class AudioTelemetryHonestyTest {

    @Test
    fun `unmeasured mixer rate and HAL format stay unknown`() {
        val snapshot = AudioOutputStatus.Snapshot(
            routeKind = AudioRouting.Kind.PHONE,
            actualSampleRateHz = 44_100,
            systemMixerRateHz = null,
        )

        val result = AudioOutputStatus.evaluateActualPath(snapshot)

        assertNull("44.1 kHz must not be reported as a fabricated 48 kHz mixer", result.systemMixerRateHz)
        assertNull("HAL format is not queryable and must stay unknown", result.halFormat)
    }

    @Test
    fun `unknown USB descriptors do not invent an endpoint format`() {
        val snapshot = AudioOutputStatus.Snapshot(
            routeKind = AudioRouting.Kind.USB,
            actualSampleRateHz = 48_000,
        )

        val result = AudioOutputStatus.evaluateActualPath(snapshot)

        assertNull(result.usbEndpointFormat)
        assertNull(result.halFormat)
    }
}
