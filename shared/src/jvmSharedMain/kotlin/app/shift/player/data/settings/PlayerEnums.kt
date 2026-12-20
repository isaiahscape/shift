package app.shift.player.data.settings

/**
 * Stream quality ceiling for the connection in force. [LOSSLESS] asks for a
 * bit-exact stream; below it a lossy one is asked for, capped at [maxKbps].
 *
 * [hourly] is what the ceiling costs in data over an hour of listening, which
 * is the only part of this a user actually cares about on a metered plan.
 */
enum class AudioQuality(
    val maxKbps: Int,
    val label: String,
    val detail: String,
    val hourly: String,
) {
    LOW(64, "Low", "~64 kbps · smallest download", "29 MB/hr"),
    MEDIUM(Int.MAX_VALUE, "Medium", "Best lossy copy available", "77 MB/hr"),
    HIGH(Int.MAX_VALUE, "High", "Up to 320 kbps from your servers", "144 MB/hr"),
    LOSSLESS(Int.MAX_VALUE, "Lossless", "Your servers, bit-exact where available", "300+ MB/hr"),
    ;
}

enum class NowPlayingLayout { DEFAULT, VINYL, POSTER, STAGE }

enum class VinylColorMode { BLACK, ALBUM, CUSTOM }

enum class VinylFinish {
    PLAIN, TRANSLUCENT, SMOKED, MARBLED, SWIRL, GALAXY, SPLATTER, SPLIT, COLOR_IN_COLOR,
    SHIMMER, METALLIC, GLITTER, PICTURE_DISC, PINWHEEL, TRI_COLOR, GOLD_RECORD,
}

data class VinylAppearance(
    val colorMode: VinylColorMode = VinylColorMode.BLACK,
    val finish: VinylFinish = VinylFinish.PLAIN,
    val customColor: Int = 0xFF275C79.toInt(),
    val secondaryColor: Int? = null,
)

enum class LyricsStyle(val rises: Boolean, val blooms: Boolean, val shimmers: Boolean) {
    DEFAULT(rises = true, blooms = true, shimmers = false),
    MOTION(rises = true, blooms = true, shimmers = false),
    WAVE(rises = false, blooms = true, shimmers = true),
    LIFT(rises = true, blooms = false, shimmers = false),
    PLAIN(rises = false, blooms = false, shimmers = false),
}

/** What the phone's main player stands on, below the artwork. */
enum class PlayerTheme {
    /** The artwork's own colours hung off its bottom edge, as a mesh. */
    DEFAULT,

    /** v1.5's four quantised blobs, drifting behind the whole screen. */
    LEGACY,

    /** The cover blurred across the whole screen, as the lyrics and queue are. */
    SIMPLE,
}

/** The surface that was last open inside the expanded player. */
enum class LastPlayerScreen {
    MAIN,
    LYRICS,
    QUEUE,
}

enum class LyricsAlignment { LEFT, CENTER, RIGHT }

enum class LyricsWeight { LIGHT, REGULAR, SEMIBOLD, BOLD, BLACK }

/**
 * Shared appearance and timing configuration for synced lyrics across Default,
 * Vinyl, and Stage (adapted from windiffuse's WallpaperLyricsStyle).
 */
data class WinDiffuseLyricsConfig(
    val textSizeSp: Float = 24f,
    val opacity: Float = 1f,
    val verticalPosition: Float = 0.5f,
    /** Lines shown before and after the active line: 0 (1 line), 1 (3 lines), or 2 (5 lines). */
    val contextLines: Int = 1,
    val alignment: LyricsAlignment = LyricsAlignment.LEFT,
    val wordSweep: Boolean = true,
    val matchAlbumColors: Boolean = false,
    val textShadow: Boolean = true,
    val fontWeight: LyricsWeight = LyricsWeight.BOLD,
    val glowStrength: Float = 0.6f,
    val hideWhenPaused: Boolean = false,
)
