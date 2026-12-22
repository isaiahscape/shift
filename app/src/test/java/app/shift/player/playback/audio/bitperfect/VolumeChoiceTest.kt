package app.shift.player.playback.audio.bitperfect

import app.shift.player.playback.audio.bitperfect.BitPerfectOutput.volumeChoiceChanged
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What counts as choosing a DAC's volume, which reopens the output even while paused. */
class VolumeChoiceTest {
    @Test
    fun scalingAndAgreeingToFullScaleCount() {
        assertTrue(volumeChoiceChanged("7:true:false:null", "7:true:false:APP"))
        assertTrue(volumeChoiceChanged("7:true:false:APP", "7:true:true:NONE"))
    }

    @Test
    fun pluggingAndPermissionDoNot() {
        assertFalse(volumeChoiceChanged("7:true:false:APP", "7:true:false:APP"))
        assertFalse(volumeChoiceChanged("7:false:false:APP", "7:true:false:APP"))
        assertFalse("another DAC", volumeChoiceChanged("7:true:false:APP", "8:true:false:null"))
        assertFalse(volumeChoiceChanged(null, "7:true:false:APP"))
        assertFalse(volumeChoiceChanged("7:true:false:APP", null))
    }
}
