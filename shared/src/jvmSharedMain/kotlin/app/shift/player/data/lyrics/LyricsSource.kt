package app.shift.player.data.lyrics

/**
 * The databases [LyricsRepository] can ask, in the order it asks them.
 *
 * Exposed in Settings because the trade-offs are real and personal: one of
 * these is geoblocked in some countries, another runs on volunteer mirrors
 * that come and go, and all of them are third-party services being reached on
 * the user's connection. Anyone who would rather not talk to a given one
 * should be able to say so.
 */
enum class LyricsSource(
    val label: String,
    val detail: String,
    /** Whether it can return per-word timings, or only whole lines. */
    val wordSynced: Boolean,
    /**
     * Kept in code but off the list: not shown in Settings or the provider
     * picker, and never asked — even by someone whose saved choices still name
     * it. For a host that has stopped answering, where deleting the provider
     * outright would only mean writing it again if it comes back.
     */
    val hidden: Boolean = false,
) {
    LRC_RED(
        label = "lrc.red",
        detail = "Apple timings by recording, syllable by syllable",
        wordSynced = true,
    ),
    BINI_LYRICS(
        label = "BiniLyrics",
        detail = "The same Apple timings, matched on the recording itself",
        wordSynced = true,
    ),
    BETTER_LYRICS(
        label = "BetterLyrics",
        detail = "Apple Music timings, word by word",
        wordSynced = true,
    ),
    BETTER_LYRICS_PORTATO(
        label = "BetterLyrics Portato",
        detail = "QQ Music karaoke timings through BetterLyrics",
        wordSynced = true,
    ),
    LYRICS_PLUS(
        label = "YouLyPlus (LyricsPlus)",
        detail = "Syllable by syllable, on community mirrors",
        wordSynced = true,
    ),
    UNISON(
        label = "Unison",
        detail = "Contributed by listeners, so it has what nobody licensed",
        wordSynced = true,
    ),
    MEGALOBIZ(
        label = "Megalobiz",
        detail = "Community-made, whole-line LRC",
        wordSynced = false,
        hidden = true,
    ),
    KUGOU(
        label = "KuGou",
        detail = "Whole lines, strong outside the English catalogue",
        wordSynced = false,
    ),
    LRCLIB(
        label = "LRCLIB",
        detail = "Whole lines only, and always up",
        wordSynced = false,
    ),
    DEEZER(
        label = "Deezer",
        detail = "Word, line, or plain lyrics matched by recording",
        wordSynced = true,
    ),
    NETEASE(
        label = "NetEase",
        detail = "Word and line timings from NetEase Cloud Music",
        wordSynced = true,
    ),
    QQ_MUSIC(
        label = "QQ Music",
        detail = "Line timings from QQ Music",
        wordSynced = false,
    ),
    GENIUS(
        label = "Genius",
        detail = "Plain text fallback, massive web catalogue",
        wordSynced = false,
    ),

    /**
     * What Cider, on the listener's computer, has for the song it is playing.
     * Off the list like any hidden source, as it knows of no other song: the
     * app asks it itself while the player is Cider's. See [choices].
     */
    CIDER(
        label = "Cider",
        detail = "The lyrics Cider shows for its own song",
        wordSynced = true,
        hidden = true,
    ),
    ;

    companion object {
        /** Sources enabled by default, prioritizing word-to-word online sync with LRCLIB fallback. */
        val defaultEnabled: Set<LyricsSource> = setOf(
            LYRICS_PLUS, BETTER_LYRICS, LRC_RED, LRCLIB,
        )

        /** Every source a listener can see and choose, in default priority. */
        internal val standard: List<LyricsSource> = listOf(
            LYRICS_PLUS, BETTER_LYRICS, LRC_RED, LRCLIB, DEEZER,
            NETEASE, QQ_MUSIC, KUGOU,
        )
        val offered: List<LyricsSource> = standard + entries.filterNot { it.hidden || it in standard }

        /**
         * What there is to pick from for one song: [CIDER] first where it is
         * among the [known], which it is for a song of its own, then the
         * sources in the listener's order.
         */
        fun choices(saved: List<LyricsSource>, known: Set<LyricsSource>): List<LyricsSource> =
            listOf(CIDER).filter { it in known } + ordered(saved)

        /**
         * A saved order brought up to date with this build: hidden sources
         * dropped, and any source added since it was saved slotted in right
         * after the one it is declared behind — at the very top if nothing is
         * declared ahead of it. So a new source lands where a fresh install
         * puts it relative to its neighbours, rather than under every
         * line-only fallback where it would never get to answer.
         */
        fun ordered(saved: List<LyricsSource>): List<LyricsSource> {
            val result = saved.filter { it in offered }.distinct().toMutableList()
            offered.forEachIndexed { index, source ->
                if (source in result) return@forEachIndexed
                val before = offered.subList(0, index).lastOrNull { it in result }
                result.add(before?.let { result.indexOf(it) + 1 } ?: 0, source)
            }
            return result
        }
    }
}
