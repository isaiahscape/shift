package app.shift.player.data.settings

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.flow.MutableStateFlow

/** What Now Playing draws behind the song. */
enum class TvPlayerStyle(val label: String) {
    /** The moving mesh of the artwork's colours. */
    DEFAULT("Default"),

    /** Pure black, so an OLED panel's pixels stay off around the cover and lyrics. */
    AMOLED("AMOLED"),
}

/**
 * The Android TV app's own preferences. They live in the same preferences file
 * as [AppSettings] — `shift_settings` — under `tv_`-prefixed keys, so the
 * phone's settings class carries nothing of TV. Loaded by
 * [app.shift.player.data.TvStartup] before anything reads them.
 */
object TvSettings {
    private lateinit var prefs: SharedPreferences

    val tvRefreshRate = MutableStateFlow("AUTO")
    val tvTheme = MutableStateFlow("dynamic_artwork")
    val spatialAudioEnabled = MutableStateFlow(true)
    val tvSetupVersionCompleted = MutableStateFlow(0)
    val tvPlayerStyle = MutableStateFlow(TvPlayerStyle.DEFAULT)

    /** UI density/scale multiplier for the TV layout: 0.8 (Small) → 1.0 (Normal) → 1.2 (Large) → 1.4 (XL). */
    val tvUiScale = MutableStateFlow(1.0f)

    fun init(preferences: SharedPreferences) {
        prefs = preferences
        TvPinThrottle.init(preferences)
        tvRefreshRate.value = prefs.getString(KEY_TV_REFRESH_RATE, "AUTO") ?: "AUTO"
        tvTheme.value = prefs.getString(KEY_TV_THEME, "dynamic_artwork") ?: "dynamic_artwork"
        spatialAudioEnabled.value = prefs.getBoolean(KEY_TV_SPATIAL_AUDIO, true)
        tvSetupVersionCompleted.value = prefs.getInt(KEY_TV_SETUP_VERSION, 0)
        tvUiScale.value = prefs.getFloat(KEY_TV_UI_SCALE, 1.0f).coerceIn(0.8f, 1.4f)
        tvPlayerStyle.value = runCatching {
            TvPlayerStyle.valueOf(prefs.getString(KEY_TV_PLAYER_STYLE, null) ?: TvPlayerStyle.DEFAULT.name)
        }.getOrDefault(TvPlayerStyle.DEFAULT)
    }

    fun init(context: Context) {
        init(context.getSharedPreferences("shift_settings", Context.MODE_PRIVATE))
    }

    private fun save(edit: SharedPreferences.Editor.() -> Unit) {
        if (this::prefs.isInitialized) prefs.edit().apply(edit).apply()
    }

    fun setTvUiScale(scale: Float) {
        val clamped = scale.coerceIn(0.8f, 1.4f)
        tvUiScale.value = clamped
        save { putFloat(KEY_TV_UI_SCALE, clamped) }
    }

    fun setSpatialAudioEnabled(enabled: Boolean) {
        spatialAudioEnabled.value = enabled
        save { putBoolean(KEY_TV_SPATIAL_AUDIO, enabled) }
    }

    fun setTvRefreshRate(value: String) {
        tvRefreshRate.value = value
        save { putString(KEY_TV_REFRESH_RATE, value) }
    }

    fun setTvPersonalization(themeId: String, version: Int = 1) {
        tvTheme.value = themeId
        tvSetupVersionCompleted.value = version
        save {
            putString(KEY_TV_THEME, themeId)
            putInt(KEY_TV_SETUP_VERSION, version)
        }
    }

    fun setTvTheme(themeId: String) {
        tvTheme.value = themeId
        save { putString(KEY_TV_THEME, themeId) }
    }

    fun setTvPlayerStyle(style: TvPlayerStyle) {
        tvPlayerStyle.value = style
        save { putString(KEY_TV_PLAYER_STYLE, style.name) }
    }

    /**
     * Stores a PBKDF2-HMAC-SHA256 salted hash of the given PIN per profile, or clears it if null/blank.
     */
    fun setProfilePin(profileId: String, pin: String?) {
        save {
            if (pin.isNullOrBlank()) {
                remove("$KEY_PROFILE_PIN_PREFIX$profileId")
            } else {
                val salt = ByteArray(PIN_SALT_BYTES).apply {
                    SecureRandom().nextBytes(this)
                }
                val hash = hashPin(pin, salt, PIN_PBKDF2_ITERATIONS)
                val stored = "$PIN_HASH_PREFIX:$PIN_PBKDF2_ITERATIONS:${salt.toHex()}:${hash.toHex()}"
                putString("$KEY_PROFILE_PIN_PREFIX$profileId", stored)
            }
        }
        TvPinThrottle.reset(profileId)
    }

    /**
     * Verifies the entered PIN against the profile's stored salted hash in constant time.
     * Also migrates legacy plaintext PINs if found upon successful match.
     */
    fun verifyProfilePin(profileId: String, pin: String): Boolean {
        if (!this::prefs.isInitialized) return false
        val stored = prefs.getString("$KEY_PROFILE_PIN_PREFIX$profileId", null) ?: return false
        if (stored.isBlank() || pin.isBlank()) return false

        if (stored.startsWith("$PIN_HASH_PREFIX:")) {
            val parts = stored.split(':')
            if (parts.size != 4) return false
            val iterations = parts[1].toIntOrNull() ?: return false
            val salt = parts[2].hexToByteArray() ?: return false
            val expectedHash = parts[3].hexToByteArray() ?: return false
            val computedHash = try {
                hashPin(pin, salt, iterations)
            } catch (_: Exception) {
                return false
            }
            val matches = MessageDigest.isEqual(computedHash, expectedHash)
            // Re-hash at the current cost when the stored hash predates a bump in iterations.
            if (matches && iterations < PIN_PBKDF2_ITERATIONS) setProfilePin(profileId, pin)
            return matches
        }

        // Backward compatibility: compare legacy plaintext PIN in constant time and upgrade on match.
        val storedBytes = stored.toByteArray(Charsets.UTF_8)
        val pinBytes = pin.toByteArray(Charsets.UTF_8)
        val matches = MessageDigest.isEqual(storedBytes, pinBytes)
        if (matches) {
            setProfilePin(profileId, pin)
        }
        return matches
    }

    fun isProfileLocked(profileId: String): Boolean {
        if (!this::prefs.isInitialized) return false
        val stored = prefs.getString("$KEY_PROFILE_PIN_PREFIX$profileId", null)
        return !stored.isNullOrBlank()
    }

    fun wipeAllPins() {
        if (!this::prefs.isInitialized) return
        save {
            prefs.all.keys
                .filter { it.startsWith(KEY_PROFILE_PIN_PREFIX) }
                .forEach { key -> remove(key) }
        }
        TvPinThrottle.resetAll()
    }

    /**
     * Whether the app itself is locked. A PIN set while this TV had accounts is
     * filed under that account's profile and still counts: the app stays locked,
     * and any PIN stored here opens it, so nobody who set one is shut out and
     * nobody loses the lock.
     */
    fun isAppLocked(): Boolean = lockedIds().isNotEmpty()

    /** Slow on purpose, once per stored PIN, so call it off the main thread. */
    fun verifyAppPin(pin: String): Boolean = lockedIds().any { verifyProfilePin(it, pin) }

    /** Makes [pin] the only one that opens the app. */
    fun setAppPin(pin: String) {
        wipeAllPins()
        setProfilePin(APP_LOCK_ID, pin)
    }

    private fun lockedIds(): List<String> {
        if (!this::prefs.isInitialized) return emptyList()
        return prefs.all.keys
            .filter { it.startsWith(KEY_PROFILE_PIN_PREFIX) }
            .map { it.removePrefix(KEY_PROFILE_PIN_PREFIX) }
            .filter(::isProfileLocked)
    }

    fun getPinThrottleDelayRemainingMs(profileId: String): Long =
        TvPinThrottle.getDelayRemainingMs(profileId)

    fun recordFailedPinAttempt(profileId: String): Long =
        TvPinThrottle.recordFailure(profileId)

    fun recordSuccessfulPinAttempt(profileId: String) {
        TvPinThrottle.recordSuccess(profileId)
    }

    private fun hashPin(pin: String, salt: ByteArray, iterations: Int = PIN_PBKDF2_ITERATIONS): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, PIN_HASH_BYTES * 8)
        return try {
            val factory = SecretKeyFactory.getInstance(PIN_ALGORITHM)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun ByteArray.toHex(): String {
        val hexChars = "0123456789abcdef"
        val sb = StringBuilder(size * 2)
        for (b in this) {
            val i = b.toInt() and 0xFF
            sb.append(hexChars[i ushr 4])
            sb.append(hexChars[i and 0x0F])
        }
        return sb.toString()
    }

    private fun String.hexToByteArray(): ByteArray? {
        if (length % 2 != 0) return null
        val bytes = ByteArray(length / 2)
        for (i in bytes.indices) {
            val hi = Character.digit(this[i * 2], 16)
            val lo = Character.digit(this[i * 2 + 1], 16)
            if (hi == -1 || lo == -1) return null
            bytes[i] = ((hi shl 4) or lo).toByte()
        }
        return bytes
    }

    /** What the app's own PIN is filed under, and what wrong entries are counted against. */
    const val APP_LOCK_ID = "app"

    private const val KEY_PROFILE_PIN_PREFIX = "tv_profile_pin_"
    private const val PIN_HASH_PREFIX = "pbkdf2_sha256"
    private const val PIN_SALT_BYTES = 16
    private const val PIN_HASH_BYTES = 32
    private const val PIN_PBKDF2_ITERATIONS = 120_000
    private const val PIN_ALGORITHM = "PBKDF2WithHmacSHA256"

    private const val KEY_TV_REFRESH_RATE = "tv_refresh_rate"
    private const val KEY_TV_THEME = "tv_theme"
    private const val KEY_TV_SPATIAL_AUDIO = "tv_spatial_audio"
    private const val KEY_TV_SETUP_VERSION = "tv_setup_version"
    private const val KEY_TV_UI_SCALE = "tv_ui_scale"
    private const val KEY_TV_PLAYER_STYLE = "tv_player_style"
}
