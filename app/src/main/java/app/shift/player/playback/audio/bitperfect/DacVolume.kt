/*
 * Copyright (C) 2026 BitChord Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 */
package app.shift.player.playback.audio.bitperfect

import app.shift.player.playback.audio.bitperfect.usb.UsbVolume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The DAC's hardware volume as one 0..1 level, for everything that is not a
 * settings slider in dB: the player's volume bar, the volume keys, the
 * system's remote-volume panel and the volume HUD.
 *
 * While direct USB output is open this *is* the app's volume: Android's
 * music stream no longer reaches the DAC, and nothing upstream may scale a
 * sample. [level] is null whenever there is no such DAC, and every caller
 * falls back to the system volume then.
 *
 * Mornye maps its slider linearly across the DAC's whole dB range. Many DACs
 * reach -127 dB, which leaves the bottom half of that travel inaudible, so
 * here the travel starts at [FLOOR_DB] and only its very bottom is the DAC's
 * minimum. dB is already logarithmic, so the rest stays linear in dB.
 *
 * The level moves the moment it is asked to, and is corrected to what the
 * DAC actually settled on (it rounds down to its own steps) once the control
 * transfer has been read back.
 */
internal object DacVolume {

    /** Key presses from silent to full (5% per step). */
    const val STEPS = 20

    private const val STEP = 0.05f
    private const val FLOOR_DB = -80.0
    private const val SETTLE_NS = 1_000_000_000L

    private val _level = MutableStateFlow<Float?>(null)
    val level: StateFlow<Float?> = _level.asStateFlow()

    private val _softwareLevel = MutableStateFlow<Float?>(null)
    val softwareLevel = _softwareLevel.asStateFlow()

    @Synchronized
    internal fun onSoftwareLevel(value: Float?) {
        _softwareLevel.value = value
        if (value != null || snapshot == null) _level.value = value
    }

    private var snapshot: UsbVolume.Snapshot? = null

    private val _readDb = MutableStateFlow<Double?>(null)

    /**
     * What the DAC itself says its level is, in dB, read back after every change and when its own
     * knob moves (on a DAC that reports it). Negative infinity is silence. Null without such a DAC.
     */
    val readDb: StateFlow<Double?> = _readDb.asStateFlow()

    private var setAtNs: Long? = null

    /** The DAC plays at full scale and nothing here can turn it down. */
    @Volatile var fixed = false
        private set

    /** Shown at full, and held there, until the DAC's next snapshot. */
    @Synchronized
    internal fun onFixed() {
        fixed = true
        _level.value = 1f
    }

    /** Called by [BitPerfectOutput] whenever the DAC reports its volume, or stops having one. */
    @Synchronized
    internal fun onSnapshot(value: UsbVolume.Snapshot?) {
        snapshot = value
        if (value == null) _readDb.value = null
        fixed = false
        _level.value = value?.takeIf { it.available }?.let(::fractionOf)
    }

    /**
     * The DAC's level was read back. The player's bar follows it too, but not right after a change
     * made here: an answer to an earlier one would pull the bar back under the finger.
     */
    @Synchronized
    internal fun onRead(db: Double, nowNs: Long = System.nanoTime()) {
        _readDb.value = db
        val volume = snapshot?.takeIf { it.available } ?: return
        if (_softwareLevel.value != null || setAtNs?.let { nowNs - it < SETTLE_NS } == true) return
        val now = volume.copy(currentDb = if (db.isFinite()) db.coerceIn(volume.minDb, volume.maxDb) else volume.minDb)
        snapshot = now
        _level.value = fractionOf(now)
    }

    /** Sets the DAC's own volume to [db]. Nothing while something else sets the loudness. */
    @Synchronized
    fun setDb(db: Double) {
        if (fixed || _softwareLevel.value != null) return
        val volume = snapshot?.takeIf { it.available } ?: return
        val target = db.coerceIn(volume.minDb, volume.maxDb)
        val level = fractionOf(volume.copy(currentDb = target))
        setAtNs = System.nanoTime()
        BitPerfectOutput.onManualVolumeChange(level)
        _level.value = level
        BitPerfectOutput.setHardwareVolume(target)
    }

    /** Sets the DAC to [fraction] of its travel. Pass [persist] = false for automated ramps. */
    @Synchronized
    fun set(fraction: Float, persist: Boolean = true) {
        if (fixed) return
        val target = fraction.coerceIn(0f, 1f)
        if (persist) BitPerfectOutput.onManualVolumeChange(target)
        if (_softwareLevel.value != null) {
            BitPerfectOutput.setSoftwareVolume(target, persist = persist)
            onSoftwareLevel(target)
            return
        }
        val volume = snapshot?.takeIf { it.available } ?: return
        _level.value = target
        setAtNs = System.nanoTime()
        BitPerfectOutput.setHardwareVolume(dbOf(volume, target), persist = persist)
    }

    /**
     * One key press up (+1) or down (-1). Returns false when the level was
     * already at that end, which is what the HUD stretches against.
     */
    @Synchronized
    fun step(direction: Int): Boolean {
        val current = _level.value ?: return false
        if (fixed) return false
        val rawNext = (current + direction * STEP).coerceIn(0f, 1f)
        var next = (Math.round(rawNext * 100f) / 100f).coerceIn(0f, 1f)
        if (_softwareLevel.value == null) {
            val volume = snapshot?.takeIf { it.available } ?: return false
            if (direction > 0 && volume.stepDb > 0.0) {
                val targetDb = dbOf(volume, next)
                val minStepDb = minOf(volume.maxDb, volume.currentDb + volume.stepDb)
                if (targetDb < minStepDb) {
                    next = fractionOf(volume.copy(currentDb = minStepDb))
                }
            }
        }
        if (next == current) return false
        set(next)
        return true
    }

    internal fun fractionOf(volume: UsbVolume.Snapshot): Float {
        val floor = maxOf(volume.minDb, FLOOR_DB)
        if (volume.maxDb <= floor || volume.currentDb <= floor) return 0f
        return ((volume.currentDb - floor) / (volume.maxDb - floor)).toFloat().coerceIn(0f, 1f)
    }

    internal fun dbOf(volume: UsbVolume.Snapshot, fraction: Float): Double {
        if (fraction <= 0f) return volume.minDb
        val floor = maxOf(volume.minDb, FLOOR_DB)
        return floor + fraction * (volume.maxDb - floor)
    }
}
