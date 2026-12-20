package app.shift.player.data.settings

/**
 * Which of Library's categories are listed. Library opens on Playlists,
 * Artists, Albums and Songs; the rest are there to be switched on.
 *
 * Two sets are kept, both of `LocalFolderTab` names: what the listener switched
 * off, and which of [DEFAULT_HIDDEN] they switched on. Home's shortcuts follow
 * the first alone, so the short list Library starts with takes none of them away.
 */
internal object HubCategories {
    /** Off until switched on. */
    val DEFAULT_HIDDEN: Set<String> = setOf(
        "HI_RES",
        "ALBUM_ARTISTS",
        "GENRES",
        "YEARS",
        "FOLDERS",
        "RECENTLY_ADDED",
        "RECENTLY_PLAYED",
        "MOST_PLAYED",
    )

    /** What Library leaves out: its own defaults less what was switched [on], and what was switched [off]. */
    fun hidden(off: Set<String>, on: Set<String>): Set<String> = (DEFAULT_HIDDEN - on) + off

    /**
     * [off] and [on] after [tab] is switched. The last category of [total]
     * showing stays: the two come back as they were.
     */
    fun switched(
        off: Set<String>,
        on: Set<String>,
        tab: String,
        visible: Boolean,
        total: Int,
    ): Pair<Set<String>, Set<String>> {
        if (visible) return (off - tab) to (if (tab in DEFAULT_HIDDEN) on + tab else on)
        val nextOff = off + tab
        val nextOn = on - tab
        return if (total > 0 && hidden(nextOff, nextOn).size >= total) off to on else nextOff to nextOn
    }
}
