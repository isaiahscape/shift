package app.shift.player.data.settings

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Romanized pronunciation is off for everyone once, then the listener's choice holds. */
class RomanizeDefaultOffTest {

    @Test
    fun `an install that had it on has it off after the update`() {
        val prefs = FakePrefs().apply { data["auto_romanize_lyrics"] = true }

        AppSettings.turnRomanizationOffOnce(prefs)

        assertEquals(false, prefs.data["auto_romanize_lyrics"])
        assertEquals(true, prefs.data[AppSettings.KEY_ROMANIZE_OFF_DONE])
    }

    @Test
    fun `turning it back on afterwards sticks`() {
        val prefs = FakePrefs().apply { data["auto_romanize_lyrics"] = true }
        AppSettings.turnRomanizationOffOnce(prefs)

        prefs.data["auto_romanize_lyrics"] = true
        AppSettings.turnRomanizationOffOnce(prefs)

        assertEquals(true, prefs.data["auto_romanize_lyrics"])
    }

    @Test
    fun `a new install starts with it off`() {
        val prefs = FakePrefs()

        AppSettings.turnRomanizationOffOnce(prefs)

        assertEquals(false, prefs.data["auto_romanize_lyrics"])
    }

    @Test
    fun `the marker stays out of backups`() {
        val plan = AppSettings.planImport(
            existing = emptyMap<String, Any?>(),
            values = mapOf(AppSettings.KEY_ROMANIZE_OFF_DONE to true, "auto_romanize_lyrics" to true),
        )
        assertFalse(AppSettings.KEY_ROMANIZE_OFF_DONE in plan.incoming)
        assertTrue("auto_romanize_lyrics" in plan.incoming)
    }

    private class FakePrefs : SharedPreferences {
        val data = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = key in data
        override fun edit(): SharedPreferences.Editor = Editor()
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        private inner class Editor : SharedPreferences.Editor {
            private val changes = mutableListOf<() -> Unit>()

            private fun put(key: String?, value: Any?): SharedPreferences.Editor {
                if (key != null) changes.add { data[key] = value }
                return this
            }

            override fun putString(key: String?, value: String?) = put(key, value)
            override fun putStringSet(key: String?, values: MutableSet<String>?) = put(key, values)
            override fun putInt(key: String?, value: Int) = put(key, value)
            override fun putLong(key: String?, value: Long) = put(key, value)
            override fun putFloat(key: String?, value: Float) = put(key, value)
            override fun putBoolean(key: String?, value: Boolean) = put(key, value)

            override fun remove(key: String?): SharedPreferences.Editor {
                if (key != null) changes.add { data.remove(key) }
                return this
            }

            override fun clear(): SharedPreferences.Editor {
                changes.add { data.clear() }
                return this
            }

            override fun commit(): Boolean {
                changes.forEach { it() }
                return true
            }

            override fun apply() {
                changes.forEach { it() }
            }
        }
    }
}
