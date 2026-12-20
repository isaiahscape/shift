/*
 * Copyright (C) 2026 BitChord Project
 *
 * Adapted from Mornye (https://github.com/mornyeapp/Mornye),
 * rust_backend/crates/mobile/src/usb_audio/volume.rs,
 * Copyright 2026 zarzet.
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package app.shift.player.playback.audio.bitperfect.usb

/**
 * USB Audio Feature Unit metadata and volume snapshot.
 * Hardware control transfers are owned by `dev.usbdac`.
 */
internal object UsbVolume {

    data class Feature(
        val unit: Int,
        val interface_: Int,
        val uac2: Boolean,
        val channels: List<Int>,
        val muteChannels: List<Int> = emptyList(),
    )

    data class Snapshot(
        val available: Boolean = false,
        val minDb: Double = 0.0,
        val maxDb: Double = 0.0,
        val currentDb: Double = 0.0,
        /**
         * The quietest channel before startup attenuation; restoring an earlier
         * setting must respect a DAC volume knob that was turned down since.
         */
        val restoreLimitDb: Double = 0.0,
        val stepDb: Double = 0.0,
    )

    /**
     * Follows only an unambiguous playback terminal chain. Never changes a
     * capture Feature Unit or guesses which input of a mixer or selector is
     * routed; any doubt means no hardware volume.
     */
    fun feature(raw: ByteArray, interface_: Int, terminal: Int, channels: Int): Feature? {
        var active = false
        var uac2 = false
        val sources = HashMap<Int, Int>()
        val features = HashMap<Int, Feature>()
        val outputs = mutableListOf<Int>()
        var valid = true
        var configurations = 0
        var skipConfig = false
        UsbDescriptors.forEachDescriptor(raw, onMalformed = { valid = false }) { offset, len, type ->
            if (skipConfig) return@forEachDescriptor
            fun u(i: Int) = raw[offset + i].toInt() and 255
            if (type == 2) {
                configurations++
                if (configurations > 1) skipConfig = true
            } else if (type == 4 && len >= 9) {
                active = u(2) == interface_ && u(5) == 1 && u(6) == 1
                uac2 = u(7) == 0x20
            } else if (active && type == 0x24 && len >= 4) {
                when (u(2)) {
                    3 -> if (len >= 9) {
                        sources[u(3)] = u(7)
                        outputs += u(3)
                    }
                    4, 5 -> if (len >= 6 && u(4) == 1) {
                        sources[u(3)] = u(5)
                    }
                    6 -> if (len >= 7) {
                        sources[u(3)] = u(4)
                        val size = if (uac2) 4 else u(5)
                        val start = if (uac2) 5 else 6
                        if (size == 0 || size > 4 || len < start + size + 1) return@forEachDescriptor
                        fun writable(channel: Int): Boolean {
                            val pos = start + channel * size
                            if (pos + size >= len) return false
                            return if (uac2) (u(pos) shr 2) and 3 == 3 else u(pos) and 2 != 0
                        }
                        fun muteWritable(channel: Int): Boolean {
                            val pos = start + channel * size
                            if (pos + size >= len) return false
                            return if (uac2) (u(pos) and 3) == 3 else (u(pos) and 1) != 0
                        }
                        val controlled = when {
                            writable(0) -> listOf(0)
                            (1..channels).all(::writable) -> (1..channels).toList()
                            else -> return@forEachDescriptor
                        }
                        val muteControlled = when {
                            muteWritable(0) -> listOf(0)
                            (1..channels).all(::muteWritable) -> (1..channels).toList()
                            else -> emptyList()
                        }
                        features[u(3)] = Feature(u(3), interface_, uac2, controlled, muteControlled)
                    }
                }
            }
        }
        if (!valid) return null
        val matches = mutableListOf<Feature>()
        for (output in outputs) {
            var id = output
            val seen = mutableListOf<Int>()
            var candidate: Feature? = null
            while (id != terminal && id !in seen) {
                seen += id
                if (candidate == null) candidate = features[id]
                id = sources[id] ?: break
            }
            if (id == terminal && candidate != null) matches += candidate
        }
        val distinct = matches.distinct()
        return distinct.firstOrNull()
    }
}
