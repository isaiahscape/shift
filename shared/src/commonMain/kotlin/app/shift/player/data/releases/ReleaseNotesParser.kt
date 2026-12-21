package app.shift.player.data.releases

/** One feature of a release: "**Home.** The app opens on…" with its "Where to find it" line. */
data class ReleaseFeature(
    val title: String,
    val text: String,
    val whereToFind: String?,
)

/** A release's notes, read out of the format `docs/releases/v<version>.md` is written in. */
data class ReleaseNotes(
    val version: String?,
    val summary: String?,
    val features: List<ReleaseFeature>,
    val fixes: List<String>,
)

/**
 * Reads Shift's own release notes:
 *
 *     # Shift v1.1.0
 *
 *     A summary paragraph.
 *
 *     ## What's New
 *     - **Title.** What it does.
 *       *Where to find it:* **Settings → Appearance**
 *
 *     ## Improvements & Fixes
 *     - A plain line.
 *
 * Any other `##` section (such as the licence footer CI appends) ends what is
 * read. Pure, so the profile sheet's What's new page and its tests share it.
 * Null when the body is not in this format at all: the caller then shows it as
 * plain Markdown.
 */
object ReleaseNotesParser {

    private val featureBullet = Regex("""^[-*]\s+\*\*(.+?)\*\*\s*(.*)$""")
    private val plainBullet = Regex("""^[-*]\s+(.+)$""")
    private val whereToFind = Regex("""^\*Where to find it:\*\s*(.*)$""", RegexOption.IGNORE_CASE)

    private enum class Section { Head, WhatsNew, Fixes, Other }

    fun parse(body: String?): ReleaseNotes? {
        if (body.isNullOrBlank()) return null
        var version: String? = null
        val summary = StringBuilder()
        var summaryDone = false
        val features = mutableListOf<ReleaseFeature>()
        val fixes = mutableListOf<String>()
        var section = Section.Head

        for (raw in body.lineSequence()) {
            val line = raw.trimEnd('\r')
            val trimmed = line.trim()
            when {
                trimmed.startsWith("# ") && !trimmed.startsWith("## ") -> {
                    if (version == null) {
                        version = trimmed.removePrefix("# ").trim()
                            .substringAfterLast(' ')
                            .removePrefix("v")
                            .takeIf { it.isNotEmpty() && it.first().isDigit() }
                    }
                }
                trimmed.startsWith("## ") -> {
                    val name = trimmed.removePrefix("## ").lowercase()
                    section = when {
                        name.startsWith("what") -> Section.WhatsNew
                        "fix" in name || "improve" in name -> Section.Fixes
                        else -> Section.Other
                    }
                    summaryDone = true
                }
                section == Section.Head -> {
                    if (trimmed.isEmpty()) {
                        if (summary.isNotEmpty()) summaryDone = true
                    } else if (!summaryDone) {
                        if (summary.isNotEmpty()) summary.append(' ')
                        summary.append(trimmed)
                    }
                }
                section == Section.WhatsNew -> {
                    // Written under its feature, or now and then as a bullet of its own.
                    val where = whereToFind.find(trimmed.removePrefix("- ").removePrefix("* ").trim())
                    val bold = featureBullet.find(trimmed)
                    val plain = plainBullet.find(trimmed)
                    when {
                        where != null && features.isNotEmpty() -> {
                            val last = features.removeAt(features.lastIndex)
                            features += last.copy(whereToFind = stripMarkdown(where.groupValues[1]).ifBlank { null })
                        }
                        bold != null -> features += ReleaseFeature(
                            title = stripMarkdown(bold.groupValues[1]).trimEnd('.', ' '),
                            text = stripMarkdown(bold.groupValues[2]),
                            whereToFind = null,
                        )
                        plain != null -> features += ReleaseFeature("", stripMarkdown(plain.groupValues[1]), null)
                        trimmed.isNotEmpty() && features.isNotEmpty() && line.startsWith(" ") -> {
                            val last = features.removeAt(features.lastIndex)
                            features += last.copy(text = (last.text + " " + stripMarkdown(trimmed)).trim())
                        }
                    }
                }
                section == Section.Fixes -> {
                    plainBullet.find(trimmed)?.let { fixes += stripMarkdown(it.groupValues[1]) }
                }
                else -> Unit
            }
        }
        val summaryText = summary.toString().let(::stripMarkdown).ifBlank { null }
        if (version == null && features.isEmpty() && fixes.isEmpty()) return null
        return ReleaseNotes(version, summaryText, features, fixes)
    }

    /** Bold, italics, code and links down to their words. */
    fun stripMarkdown(text: String): String = text
        .replace(Regex("""\[([^\]]+)]\([^)]*\)"""), "$1")
        .replace("**", "")
        .replace("__", "")
        .replace(Regex("""(?<![\w*])\*(?!\s)([^*]+?)\*(?![\w*])"""), "$1")
        .replace("`", "")
        .trim()

    /**
     * The headline over a release: its own name when that says more than its
     * tag, else the summary's first sentence.
     */
    fun headline(name: String?, tag: String?, summary: String?): String? {
        val cleanName = name?.trim().orEmpty()
        val cleanTag = tag?.trim()?.removePrefix("v").orEmpty()
        val onlyTheTag = cleanTag.isNotEmpty() && (cleanName.endsWith(cleanTag) || cleanName == tag)
        if (cleanName.isNotEmpty() && !onlyTheTag) return cleanName
        val text = summary?.trim().orEmpty()
        if (text.isEmpty()) return cleanName.ifEmpty { null }
        // A sentence ends at punctuation followed by a space: "Shift 1.2 brings…" is not cut at "1.".
        val end = text.indices.firstOrNull { i ->
            text[i] in ".!?" && i > 0 && i < text.lastIndex && text[i + 1].isWhitespace()
        }
        return if (end != null) text.substring(0, end + 1) else text
    }

    /**
     * What a release's summary still has to say under its [headline]: the summary
     * without the sentence the headline was taken from, or null when that was all of
     * it. So a one-line summary is not shown twice, once as the title and again below.
     */
    fun summaryBelow(headline: String?, summary: String?): String? {
        val text = summary?.trim().orEmpty()
        if (text.isEmpty()) return null
        val title = headline?.trim().orEmpty()
        if (title.isEmpty() || !text.startsWith(title)) return text
        return text.removePrefix(title).trim().ifEmpty { null }
    }
}
