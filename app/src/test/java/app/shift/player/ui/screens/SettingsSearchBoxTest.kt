package app.shift.player.ui.screens

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchBoxTest {
    @Test
    fun theButtonOpensTheFieldAndClosesItWithItsQuery() {
        val box = SettingsSearchBox()
        assertFalse(box.open)

        box.toggle()
        assertTrue(box.open)
        assertTrue(box.focusWanted)

        box.type("usb")
        box.toggle()
        assertFalse(box.open)
        assertEquals("", box.query)
        assertFalse(box.focusWanted)
    }

    @Test
    fun aFieldEmptiedByHandStaysOpen() {
        val box = SettingsSearchBox()
        box.toggle()
        box.type("usb")
        box.type("")
        assertTrue(box.open)
    }

    @Test
    fun aSearchComesBackWithoutTheKeyboard() {
        val box = SettingsSearchBox()
        box.toggle()
        box.type("usb")

        val saved = with(SettingsSearchBox.Saver) { SaverScope { true }.save(box) }
        val back = SettingsSearchBox.Saver.restore(saved!!)!!

        assertEquals("usb", back.query)
        assertTrue(back.open)
        assertFalse(back.focusWanted)
    }
}
