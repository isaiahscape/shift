package app.shift.player.playback

import kotlin.math.tan

/**
 * Cascaded second-order sections of a topology-preserving (trapezoidal-integrator)
 * state-variable filter, as a low-pass or a high-pass: one per channel, run a sample
 * at a time on the audio thread. [qs] picks the response — the transition filter's
 * fourth-order Butterworth, or a Linkwitz-Riley crossover for [BandIsolator].
 *
 * Allocates only in [configure]; [setCutoff] and [process] are allocation-free.
 */
internal class SvfCascade(private val highPass: Boolean, private val qs: FloatArray) {
    private val stages = qs.size
    private val a1 = FloatArray(stages)
    private val a2 = FloatArray(stages)
    private val a3 = FloatArray(stages)
    private val k = FloatArray(stages) { 1f / qs[it] }

    /** Two integrator states per section, per channel. */
    private var state = FloatArray(0)

    fun configure(channelCount: Int) {
        val size = channelCount * stages * 2
        if (state.size != size) state = FloatArray(size) else clear()
    }

    fun clear() = state.fill(0f)

    /** The corner, in Hz, at [sampleRate]; the caller keeps it below Nyquist. */
    fun setCutoff(hz: Float, sampleRate: Int) {
        if (sampleRate <= 0) return
        val g = tan(Math.PI * hz / sampleRate).toFloat()
        for (stage in 0 until stages) {
            val c = 1f / (1f + g * (g + k[stage]))
            a1[stage] = c
            a2[stage] = g * c
            a3[stage] = g * (g * c)
        }
    }

    fun process(channel: Int, input: Float): Float {
        var value = input
        for (stage in 0 until stages) {
            val i = (channel * stages + stage) * 2
            val ic1 = state[i]
            val ic2 = state[i + 1]
            val v3 = value - ic2
            val v1 = a1[stage] * ic1 + a2[stage] * v3
            val v2 = ic2 + a2[stage] * ic1 + a3[stage] * v3
            state[i] = 2f * v1 - ic1
            state[i + 1] = 2f * v2 - ic2
            value = if (highPass) value - k[stage] * v1 - v2 else v2
        }
        return value
    }

    companion object {
        /** Section Qs for a maximally flat (Butterworth) fourth-order response. */
        val BUTTERWORTH_4 = floatArrayOf(0.54120f, 1.30656f)

        /** Two Butterworth second-order sections: a Linkwitz-Riley crossover, whose halves sum flat. */
        val LINKWITZ_RILEY_4 = floatArrayOf(0.70711f, 0.70711f)
    }
}

/**
 * A DJ mixer's three kill switches: the signal split into lows, mids and highs by
 * Linkwitz-Riley crossovers at [lowHz] and [highHz], each band at its own level.
 *
 * With every band at 1 the bands sum back to the input through an all-pass, flat in
 * level, so a song can play through the isolator unchanged in sound. It is bypassed
 * until a band is first turned down, then stays engaged until [reset] or [clear] —
 * switching it out mid-song would step the phase — and fades itself in over
 * [ENGAGE_SECONDS] so engaging never clicks either. Levels glide over
 * [GAIN_SECONDS].
 */
internal class BandIsolator(private val lowHz: Float = 250f, private val highHz: Float = 2_500f) {
    private val lowSplit = SvfCascade(highPass = false, SvfCascade.LINKWITZ_RILEY_4)
    private val restSplit = SvfCascade(highPass = true, SvfCascade.LINKWITZ_RILEY_4)
    private val midSplit = SvfCascade(highPass = false, SvfCascade.LINKWITZ_RILEY_4)
    private val highSplit = SvfCascade(highPass = true, SvfCascade.LINKWITZ_RILEY_4)

    /** The lows put through the same all-pass the mids and highs had, so all three line up. */
    private val lowAlignLow = SvfCascade(highPass = false, SvfCascade.LINKWITZ_RILEY_4)
    private val lowAlignHigh = SvfCascade(highPass = true, SvfCascade.LINKWITZ_RILEY_4)
    private val sections = listOf(lowSplit, restSplit, midSplit, highSplit, lowAlignLow, lowAlignHigh)

    @Volatile private var targetLow = 1f
    @Volatile private var targetMid = 1f
    @Volatile private var targetHigh = 1f
    @Volatile private var engaged = false

    private var low = 1f
    private var mid = 1f
    private var high = 1f
    private var wet = 0f
    private var gainStep = 1f
    private var engageStep = 1f
    private var sampleRate = 0

    /** Whether the isolator is processing: once a band has been turned down, until reset. */
    val isEngaged: Boolean get() = engaged

    fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = sampleRate
        sections.forEach { it.configure(channelCount) }
        if (sampleRate <= 0) return
        val top = sampleRate * 0.45f
        lowSplit.setCutoff(lowHz.coerceAtMost(top), sampleRate)
        restSplit.setCutoff(lowHz.coerceAtMost(top), sampleRate)
        midSplit.setCutoff(highHz.coerceAtMost(top), sampleRate)
        highSplit.setCutoff(highHz.coerceAtMost(top), sampleRate)
        lowAlignLow.setCutoff(highHz.coerceAtMost(top), sampleRate)
        lowAlignHigh.setCutoff(highHz.coerceAtMost(top), sampleRate)
        gainStep = (1.0 - kotlin.math.exp(-1.0 / (GAIN_SECONDS * sampleRate))).toFloat()
        engageStep = 1f / (ENGAGE_SECONDS * sampleRate)
    }

    /** Each band's level, 0..1. Turning one down engages the isolator. */
    fun setBands(low: Float, mid: Float, high: Float) {
        targetLow = low.coerceIn(0f, 1f)
        targetMid = mid.coerceIn(0f, 1f)
        targetHigh = high.coerceIn(0f, 1f)
        if (targetLow < 1f || targetMid < 1f || targetHigh < 1f) engaged = true
    }

    /** A seek or a new track: no history, and bypassed again until a band is turned down. */
    fun clear() {
        sections.forEach { it.clear() }
        wet = 0f
        low = targetLow
        mid = targetMid
        high = targetHigh
        engaged = targetLow < 1f || targetMid < 1f || targetHigh < 1f
    }

    /** Back to bypassed with every band at full. */
    fun reset() {
        targetLow = 1f
        targetMid = 1f
        targetHigh = 1f
        engaged = false
        clear()
    }

    /** Moves the levels and the engage fade one frame on. Call once per frame, before [process]. */
    fun stepFrame() {
        low += (targetLow - low) * gainStep
        mid += (targetMid - mid) * gainStep
        high += (targetHigh - high) * gainStep
        if (wet < 1f) wet = (wet + engageStep).coerceAtMost(1f)
    }

    fun process(channel: Int, input: Float): Float {
        val lows = lowSplit.process(channel, input)
        val rest = restSplit.process(channel, input)
        val mids = midSplit.process(channel, rest)
        val highs = highSplit.process(channel, rest)
        val alignedLows = lowAlignLow.process(channel, lows) + lowAlignHigh.process(channel, lows)
        val shaped = low * alignedLows + mid * mids + high * highs
        return input + (shaped - input) * wet
    }

    companion object {
        /** How long a band takes to move to a new level. */
        const val GAIN_SECONDS = 0.01

        /** How long the isolator takes to fade in when it engages. */
        const val ENGAGE_SECONDS = 0.02f
    }
}
