package com.example.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.util.Log

private const val EQ_TAG = "HariEqualizer"

data class EqualizerState(
    val presetName: String = "Normal",
    val bandLevelsDb: List<Int> = listOf(0, 0, 0, 0, 0),
    val bassBoostStrength: Int = 0,
    val hardwareAttached: Boolean = false,
    val capabilityNotice: String = "Flat studio output active (adjust EQ or preset to enable DSP)"
)

/**
 * Manages hardware AudioFX Equalizer & BassBoost while keeping AudioFlinger on its
 * fast low-latency path whenever EQ is flat ("Normal" with 0dB bands and 0 bass boost)
 * to avoid software DSP stutter or lag during normal playback.
 */
class HariEqualizerManager {

    companion object {
        val BAND_LABELS = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")

        val PRESETS: Map<String, List<Int>> = linkedMapOf(
            "Normal" to listOf(0, 0, 0, 0, 0),
            "Bass Boost" to listOf(6, 4, 0, 0, 1),
            "Treble Boost" to listOf(0, 0, 1, 4, 6),
            "Pop" to listOf(-1, 2, 4, 2, -1),
            "Rock" to listOf(4, 2, -1, 3, 5),
            "Jazz" to listOf(3, 2, -1, 2, 4),
            "Classical" to listOf(4, 3, -1, 3, 4),
            "Dance" to listOf(5, 3, 1, 3, 4),
            "Electronic" to listOf(5, 2, 0, 3, 5),
            "Hip-Hop" to listOf(6, 4, 0, 1, 3),
            "Vocal" to listOf(-2, 0, 4, 4, 1)
        )
    }

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var currentSessionId: Int = 0
    private var attachedSessionId: Int = 0

    var state: EqualizerState = EqualizerState()
        private set

    private fun hasActiveEffects(bandsDb: List<Int> = state.bandLevelsDb, bass: Int = state.bassBoostStrength): Boolean {
        return bandsDb.any { it != 0 } || bass > 0
    }

    fun attachToAudioSession(audioSessionId: Int): EqualizerState {
        if (audioSessionId == 0) {
            state = state.copy(
                hardwareAttached = false,
                capabilityNotice = "Waiting for active audio session..."
            )
            return state
        }
        currentSessionId = audioSessionId

        // Keep AudioFlinger on its fast path when EQ is flat (Normal / all zeros)
        if (!hasActiveEffects()) {
            if (equalizer != null || bassBoost != null) {
                try { equalizer?.enabled = false } catch (_: Exception) {}
                try { bassBoost?.enabled = false } catch (_: Exception) {}
            }
            state = state.copy(
                hardwareAttached = false,
                capabilityNotice = "Flat studio output active (fast audio path)"
            )
            return state
        }

        if (attachedSessionId == audioSessionId && equalizer != null) {
            applyBandsToHardware(state.bandLevelsDb)
            applyBassBoostToHardware(state.bassBoostStrength)
            return state
        }

        return ensureHardwareEffectsAttached(audioSessionId)
    }

    private fun ensureHardwareEffectsAttached(audioSessionId: Int): EqualizerState {
        if (audioSessionId == 0) return state
        releaseEffectsOnly()
        attachedSessionId = audioSessionId
        try {
            val eq = Equalizer(0, audioSessionId).apply {
                enabled = state.bandLevelsDb.any { it != 0 }
            }
            equalizer = eq
            val bb = try {
                BassBoost(0, audioSessionId).apply { enabled = state.bassBoostStrength > 0 }
            } catch (_: Exception) {
                null
            }
            bassBoost = bb

            applyBandsToHardware(state.bandLevelsDb)
            applyBassBoostToHardware(state.bassBoostStrength)

            state = state.copy(
                hardwareAttached = true,
                capabilityNotice = "Hardware AudioFX Equalizer active (${eq.numberOfBands} bands)"
            )
        } catch (e: Exception) {
            Log.w(EQ_TAG, "Hardware Equalizer unavailable on this device: ${e.message}")
            state = state.copy(
                hardwareAttached = false,
                capabilityNotice = "Device audio mixer does not expose hardware AudioFX EQ"
            )
        }
        return state
    }

    fun applyPreset(presetName: String): EqualizerState {
        val bands = PRESETS[presetName] ?: listOf(0, 0, 0, 0, 0)
        val bass = when (presetName) {
            "Normal" -> 0
            "Bass Boost" -> 650
            "Hip-Hop", "Electronic", "Dance" -> 400
            else -> state.bassBoostStrength
        }
        state = state.copy(presetName = presetName, bandLevelsDb = bands, bassBoostStrength = bass)
        syncEffectsWithCurrentState()
        return state
    }

    fun setBandLevel(bandIndex: Int, dbValue: Int): EqualizerState {
        val clamped = dbValue.coerceIn(-12, 12)
        val mutable = state.bandLevelsDb.toMutableList()
        if (bandIndex in mutable.indices) {
            mutable[bandIndex] = clamped
        }
        state = state.copy(presetName = "Custom", bandLevelsDb = mutable)
        syncEffectsWithCurrentState()
        return state
    }

    fun setBassBoost(strength: Int): EqualizerState {
        val clamped = strength.coerceIn(0, 1000)
        state = state.copy(bassBoostStrength = clamped)
        syncEffectsWithCurrentState()
        return state
    }

    private fun syncEffectsWithCurrentState() {
        if (!hasActiveEffects()) {
            // Bypass hardware DSP completely when back to flat output
            try { equalizer?.enabled = false } catch (_: Exception) {}
            try { bassBoost?.enabled = false } catch (_: Exception) {}
            state = state.copy(
                hardwareAttached = false,
                capabilityNotice = "Flat studio output active (fast audio path)"
            )
            return
        }
        if (currentSessionId != 0 && (equalizer == null || attachedSessionId != currentSessionId)) {
            ensureHardwareEffectsAttached(currentSessionId)
        } else {
            applyBandsToHardware(state.bandLevelsDb)
            applyBassBoostToHardware(state.bassBoostStrength)
        }
    }

    private fun applyBandsToHardware(bandsDb: List<Int>) {
        val eq = equalizer ?: return
        try {
            val active = bandsDb.any { it != 0 }
            eq.enabled = active
            if (active) {
                val numBands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val minMb = range[0].toInt()
                val maxMb = range[1].toInt()
                for (i in 0 until minOf(numBands, bandsDb.size)) {
                    val targetMb = (bandsDb[i] * 100).coerceIn(minMb, maxMb).toShort()
                    eq.setBandLevel(i.toShort(), targetMb)
                }
            }
        } catch (e: Exception) {
            Log.w(EQ_TAG, "Failed applying EQ bands: ${e.message}")
        }
    }

    private fun applyBassBoostToHardware(strength: Int) {
        val bb = bassBoost ?: return
        try {
            bb.enabled = strength > 0
            if (strength > 0 && bb.strengthSupported) {
                bb.setStrength(strength.coerceIn(0, 1000).toShort())
            }
        } catch (e: Exception) {
            Log.w(EQ_TAG, "Failed applying BassBoost: ${e.message}")
        }
    }

    private fun releaseEffectsOnly() {
        try { equalizer?.release() } catch (_: Exception) {}
        try { bassBoost?.release() } catch (_: Exception) {}
        equalizer = null
        bassBoost = null
        attachedSessionId = 0
    }

    fun release() {
        releaseEffectsOnly()
        currentSessionId = 0
    }
}
