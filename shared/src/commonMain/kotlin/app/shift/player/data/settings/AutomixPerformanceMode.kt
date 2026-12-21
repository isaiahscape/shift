package app.shift.player.data.settings

/** CPU budget for Automix's background analysis, not its audible mix algorithm. */
enum class AutomixPerformanceMode(val inferenceThreads: Int) {
    EFFICIENT(1),
    BALANCED(2),
    PERFORMANCE(4),
    ;

    /** Whether analysis should yield to playback rather than compete with it. */
    val yieldsToPlayback: Boolean get() = this == EFFICIENT

    /**
     * How many songs past the next one are analysed ahead, one at a time and only
     * while nothing else is, so their mixes are ready before they come up.
     */
    val lookahead: Int
        get() = when (this) {
            EFFICIENT -> 0
            BALANCED -> 3
            PERFORMANCE -> 6
        }
}
