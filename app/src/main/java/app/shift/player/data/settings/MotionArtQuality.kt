package app.shift.player.data.settings

/**
 * How sharp an animated cover (Apple Music motion art) may play, chosen apart
 * for Wi-Fi and for mobile data like audio quality.
 *
 * Apple's playlists offer square rungs from 360 px to 2160 px (H.264 and
 * HEVC, roughly 0.3 to 25 Mbit/s); each level caps the side and the bitrate
 * the video player may pick. [OFF] makes no request at all.
 */
enum class MotionArtQuality {
    OFF,
    DATA_SAVER,
    AUTO,
    HIGH,
    MAXIMUM,
    ;

    /** What the video player may pick at this level, for a view [viewPx] wide. */
    fun limits(viewPx: Int): MotionArtLimits = when (this) {
        OFF -> MotionArtLimits(maxSidePx = 0, maxBitrate = 0)
        DATA_SAVER -> MotionArtLimits(maxSidePx = 486, maxBitrate = 1_200_000)
        AUTO -> MotionArtLimits(maxSidePx = rungAtLeast(viewPx), maxBitrate = 6_000_000)
        HIGH -> MotionArtLimits(maxSidePx = 1080, maxBitrate = Int.MAX_VALUE)
        MAXIMUM -> MotionArtLimits(maxSidePx = Int.MAX_VALUE, maxBitrate = Int.MAX_VALUE)
    }

    /** Rough first-play data use in MB per minute, for the picker's description. */
    val megabytesPerMinute: Int
        get() = when (this) {
            OFF -> 0
            DATA_SAVER -> 9
            AUTO -> 45
            HIGH -> 80
            MAXIMUM -> 190
        }

    companion object {
        val DEFAULT_WIFI = AUTO
        val DEFAULT_CELLULAR = OFF

        /** The sides Apple's motion art is encoded at. */
        val RUNGS = intArrayOf(360, 408, 456, 486, 768, 960, 1080, 1920, 2160)

        /** The smallest rung that fills [viewPx]; the largest when none does. */
        fun rungAtLeast(viewPx: Int): Int = RUNGS.firstOrNull { it >= viewPx } ?: RUNGS.last()

        /** A stored name, or [default] for a missing or unknown one. */
        fun fromStored(stored: String?, default: MotionArtQuality): MotionArtQuality =
            entries.firstOrNull { it.name == stored } ?: default

        /**
         * The level for the connection in use: metered (or unknown while
         * offline) takes [cellular]; unmetered takes [wifi]. Unknown counts as
         * metered so a connection Shift cannot see never spends data by mistake.
         */
        fun forConnection(metered: Boolean?, wifi: MotionArtQuality, cellular: MotionArtQuality): MotionArtQuality =
            if (metered == false) wifi else cellular
    }
}

/** Caps for the video player's track selection. */
data class MotionArtLimits(val maxSidePx: Int, val maxBitrate: Int)

/**
 * Whether an animated cover may play at all right now. Pure, so every
 * condition is covered by a test.
 */
object MotionArtGate {
    fun shouldPlay(
        infoEnabled: Boolean,
        quality: MotionArtQuality,
        batterySaver: Boolean,
        reduceAnimation: Boolean,
        exclusiveOutput: Boolean,
    ): Boolean = infoEnabled &&
        quality != MotionArtQuality.OFF &&
        !batterySaver &&
        !reduceAnimation &&
        !exclusiveOutput
}
