package app.shift.player.data.lyrics

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Reads the lyrics Cider, the desktop player, shows for its song. Asking for
 * them is the app's, which is what knows the computer: this only reads answers.
 *
 * The TTML it hands on is Apple's own, with the syllables, voices and backing
 * vocals its list of lines has lost, so that is read where there is one.
 */
object CiderLyrics {

    /** Empty where Cider has none. Throws [IllegalArgumentException] for what is not an answer of its. */
    fun parse(json: String): List<LyricLine> {
        val data = requireNotNull(format.decodeFromString<Answer>(json).data) { "not lyrics" }
        val lines = data.ttml?.let(TtmlLyrics::parse)?.takeIf { it.isLyric() } ?: fromLines(data)
        return if (lines.isLyric()) lines.stripVoiceAgentPrefixes().withBackgroundVocals() else emptyList()
    }

    private fun List<LyricLine>.isLyric() = any { !it.isGap }

    private fun fromLines(data: Lyrics): List<LyricLine> {
        val timed = data.source?.timingType != "None"
        val sung = ArrayList<LyricLine>(data.lines.size)
        data.lines.forEach { line ->
            val text = line.text.trim()
            if (text.isEmpty()) return@forEach
            val read = LyricLine(
                timeMs = if (timed) line.start.toMs() else 0L,
                text = text,
                words = if (timed) line.words.mapNotNull { it.toWord() } else emptyList(),
                sungUntilMs = line.end.toMs().takeIf { timed && line.end > line.start },
                alignment = if (line.isDuet) LyricAlignment.End else LyricAlignment.Start,
            )
            val lead = sung.lastOrNull()
            if (line.isBackground && lead != null && lead.background == null) {
                sung[sung.lastIndex] = lead.copy(background = read)
            } else {
                sung += read
            }
        }
        return if (timed) sung.sortedBy { it.timeMs }.withInstrumentalGaps() else sung
    }

    private fun Word.toWord(): LyricWord? =
        text.trim().takeIf { it.isNotEmpty() }?.let { LyricWord(start.toMs(), end.toMs(), it) }

    /** Cider counts in seconds. */
    private fun Double.toMs(): Long = (this * 1_000).toLong().coerceAtLeast(0)

    private val format = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Serializable
    private data class Answer(val data: Lyrics? = null)

    @Serializable
    private data class Lyrics(val source: Source? = null, val lines: List<Line> = emptyList(), val ttml: String? = null)

    @Serializable
    private data class Source(val timingType: String? = null)

    @Serializable
    private data class Line(
        val start: Double = 0.0,
        val end: Double = 0.0,
        val text: String = "",
        val isDuet: Boolean = false,
        val isBackground: Boolean = false,
        val words: List<Word> = emptyList(),
    )

    @Serializable
    private data class Word(val start: Double = 0.0, val end: Double = 0.0, val text: String = "")
}
