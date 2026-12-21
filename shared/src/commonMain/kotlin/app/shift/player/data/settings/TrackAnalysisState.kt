package app.shift.player.data.settings

/*
 * Shared between the Android and desktop players: both run the same analyser
 * and both report the same states from it, so the vocabulary lives in one
 * place. The package is unchanged, so neither side needed a new import.
 */

/** Where one track stands in Automix's analysis. */
enum class TrackAnalysisState {
    /** Nothing in flight and no result — usually waiting on bytes to arrive. */
    WAITING,

    /** Decode and inference running now; a result is a few seconds away. */
    ANALYSING,

    /** Measured, with a tempo the planner can actually use. */
    ANALYSED,

    /**
     * Measured off the track's opening, with the whole-track pass running now to replace those
     * numbers with better ones.
     */
    REFINING,

    /** Tried and came back with nothing usable — a decode error, or audio that yielded no tempo. */
    FAILED,
}

/** Both sides of the next transition, for stats for nerds. */
data class SmartAnalysis(
    val current: TrackAnalysisState = TrackAnalysisState.WAITING,
    val next: TrackAnalysisState = TrackAnalysisState.WAITING,
)

/**
 * A span of the playing track, in fractions of its duration, that the next transition is planned to
 * occupy.
 */
data class TransitionWindow(val start: Float, val end: Float)

/**
 * An Automix blend in flight, as the scrubber draws it: the beat it is running
 * on, and whether it is moving. Only republished when one of those changes.
 */
data class MixBlend(
    /**
     * Wall-clock length of one beat at the tempo the blend is actually playing
     * — after any beatmatch stretch and the listener's own speed — or 0 when
     * neither track's tempo is known.
     */
    val beatMs: Float,
    /** A `System.nanoTime()` at which a beat landed; with [beatMs], places every other one. */
    val beatAnchorNanos: Long,
    /** Whether the blend is playing rather than paused; a paused blend holds still. */
    val playing: Boolean,
)

/**
 * One side of an Automix blend as the mix popup draws it: the track's card and
 * a three-band waveform of the stretch of it around the blend.
 */
class MixDeck(
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    /** The analysed tempo, or 0 when there is none. */
    val bpm: Double,
    /** As the analyzer names it — "A♭ minor" — or blank. */
    val key: String,
    val durationMs: Long,
    /**
     * The span of this track's own timeline, in seconds, the waveform covers. Usually wider
     * than what the popup shows: it is decoded ahead of the blend, padded either side.
     */
    val waveStart: Double,
    val waveEnd: Double,
    /**
     * Peak level per band, 0..1, in evenly spaced bins over [waveStart]..[waveEnd]: below
     * ~200 Hz, the middle, and above ~2.5 kHz. Empty until the region has been decoded.
     */
    val low: FloatArray = FloatArray(0),
    val mid: FloatArray = FloatArray(0),
    val high: FloatArray = FloatArray(0),
    /** Still being measured: [bpm] and [key] are not in yet, and the popup draws a skeleton for them. */
    val analysing: Boolean = false,
    /** Its waveform is being decoded: the popup draws a skeleton where it will be. */
    val decoding: Boolean = false,
    /**
     * The whole song's loudness, 0..1, in evenly spaced points from 0 to [durationMs], for
     * the Mix it editor's whole-song strip. Empty until the song is analysed.
     */
    val overview: FloatArray = FloatArray(0),
    /**
     * This song's own beat grid, for the editor's lines across its whole deck: seconds per
     * beat and the first beat (0 when the tempo is not known), and its bar starts in seconds.
     */
    val beatSeconds: Double = 0.0,
    val firstBeat: Double = 0.0,
    val downbeats: FloatArray = FloatArray(0),
) {
    fun withWave(low: FloatArray, mid: FloatArray, high: FloatArray, start: Double, end: Double) = MixDeck(
        title, artist, artworkUrl, bpm, key, durationMs, start, end, low, mid, high, analysing, decoding, overview,
        beatSeconds, firstBeat, downbeats,
    )

    fun withDecoding(decoding: Boolean) = if (decoding == this.decoding) this else MixDeck(
        title, artist, artworkUrl, bpm, key, durationMs, waveStart, waveEnd, low, mid, high, analysing, decoding, overview,
        beatSeconds, firstBeat, downbeats,
    )
}

/** The most bar lines a deck carries for a song: enough for a long one, never unbounded. */
const val MIX_DECK_MAX_DOWNBEATS = 4_000

/**
 * The beat times, in seconds, that fall in [from]..[to] on a grid of [beatSeconds] from
 * [firstBeat]; at most [limit] of them, none when the tempo is not known.
 */
fun gridLines(firstBeat: Double, beatSeconds: Double, from: Double, to: Double, limit: Int = 2_000): DoubleArray {
    val beats = gridBeats(firstBeat, beatSeconds, from, to, limit)
    return DoubleArray(beats.count()) { firstBeat + (beats.first + it) * beatSeconds }
}

/**
 * The beat numbers on the grid that fall in [from]..[to] — beat `n` at `firstBeat + n * beatSeconds` —
 * at most [limit] of them. A range, not a list, so a deck can draw them every frame without allocating.
 */
fun gridBeats(firstBeat: Double, beatSeconds: Double, from: Double, to: Double, limit: Int = 2_000): LongRange {
    if (!(beatSeconds > 0.0) || !from.isFinite() || !to.isFinite() || to <= from) return LongRange.EMPTY
    val first = kotlin.math.ceil((from - firstBeat) / beatSeconds).toLong()
    val last = kotlin.math.floor((to - firstBeat) / beatSeconds).toLong()
    if (last < first) return LongRange.EMPTY
    return first..minOf(last, first + limit - 1)
}

/**
 * An Automix blend laid out for the mix popup. Times are in each track's own
 * seconds; the blend runs [outStart]..[outEnd] on the outgoing track while the
 * incoming one covers [inStart]..[inEnd].
 */
class MixTransitionView(
    val outgoing: MixDeck,
    val incoming: MixDeck,
    val outStart: Double,
    val outEnd: Double,
    val inStart: Double,
    val inEnd: Double,
    /** The overlap's length in beats of the outgoing grid; 0 when the grid is not trusted. */
    val beats: Int,
    /** Beats inside the blend, as fractions 0..1 of it, for the grid lines. */
    val beatMarks: FloatArray,
    /** The faders the blend actually rides, sampled evenly over its progress, 0..1. */
    val fadeOut: FloatArray,
    val fadeIn: FloatArray,
    /** Where in the blend, 0..1, the low end changes hands; negative when it does not. */
    val bassSwapAt: Float = -1f,
    /** The two songs' media ids, which name the pair the Mix it editor saves to; blank when unknown. */
    val outId: String = "",
    val inId: String = "",
    /** Song 1's playhead, in its own seconds, when this was laid out. */
    val nowSeconds: Double = 0.0,
    /** The speeds the two songs play at through the blend; 1 is their own. */
    val outRate: Double = 1.0,
    val inRate: Double = 1.0,
    /** False while this blend is playing: it can no longer be changed. */
    val editable: Boolean = true,
    /**
     * Where across the window, 0..1, Song 2 comes in and the blend starts: above 0 when it
     * was placed partway into the mix. [fadeOut], [fadeIn] and [bassSwapAt] already span
     * the whole window; the fade handles and the playhead are drawn through it.
     */
    val leadIn: Float = 0f,
) {
    fun withDecks(outgoing: MixDeck, incoming: MixDeck) = MixTransitionView(
        outgoing, incoming, outStart, outEnd, inStart, inEnd, beats, beatMarks, fadeOut, fadeIn, bassSwapAt,
        outId, inId, nowSeconds, outRate, inRate, editable, leadIn,
    )
}

/** An energy curve ([times], [energies]) resampled to [points] evenly spaced values over 0..[duration], scaled to 0..1. */
fun loudnessOverview(times: DoubleArray, energies: DoubleArray, duration: Double, points: Int = 160): FloatArray {
    if (times.isEmpty() || times.size != energies.size || duration <= 0.0 || points <= 0) return FloatArray(0)
    val peak = energies.maxOrNull()?.takeIf { it > 0.0 } ?: return FloatArray(0)
    val out = FloatArray(points)
    var j = 0
    for (i in 0 until points) {
        val t = duration * (i + 0.5) / points
        while (j < times.size - 1 && times[j + 1] <= t) j++
        out[i] = (energies[j] / peak).toFloat().coerceIn(0f, 1f)
    }
    return out
}
