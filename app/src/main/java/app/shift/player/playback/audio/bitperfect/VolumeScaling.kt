package app.shift.player.playback.audio.bitperfect

/** Who sets the loudness of a DAC on Direct USB, and so whether its samples are changed. Saved per DAC. */
enum class VolumeScaling {
    /**
     * No gain and no curve on the samples, ever: only volume commands are sent, and a DAC
     * without a volume of its own plays at a fixed level, which is full scale.
     */
    NONE,

    /** The samples are scaled to the phone's media volume. */
    SYSTEM,

    /** The samples are scaled to Shift's own volume. */
    APP,
    ;

    companion object {
        /** The scaling in force: the listener's choice, else the DAC's own volume where it has one. */
        fun resolve(chosen: VolumeScaling?, hardware: Boolean): VolumeScaling =
            chosen ?: if (hardware) NONE else APP
    }
}
