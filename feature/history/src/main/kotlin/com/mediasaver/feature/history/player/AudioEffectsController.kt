package com.mediasaver.feature.history.player

import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.mediasaver.core.model.AudioEqPreset

/**
 * Wraps Android platform [Equalizer] and [LoudnessEnhancer] bound to an ExoPlayer audio session.
 * Gracefully degrades to a no-op if a device HAL or test environment does not support audio effects.
 */
@UnstableApi
internal class AudioEffectsController {
    private var attachedSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var equalizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    fun attachAndApply(audioSessionId: Int, preset: AudioEqPreset) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) {
            return
        }
        if (attachedSessionId != audioSessionId) {
            release()
            attachedSessionId = audioSessionId
            equalizer = runCatching { Equalizer(0, audioSessionId) }.getOrNull()
            loudnessEnhancer = runCatching { LoudnessEnhancer(audioSessionId) }.getOrNull()
        }
        applyPreset(preset)
    }

    fun applyPreset(preset: AudioEqPreset) {
        val eq = equalizer
        val loudness = loudnessEnhancer
        if (eq == null && loudness == null) return

        runCatching {
            if (eq != null) {
                val range = eq.bandLevelRange
                val minLevel = range.getOrNull(0)?.toInt() ?: -1500
                val maxLevel = range.getOrNull(1)?.toInt() ?: 1500
                val numBands = eq.numberOfBands.toInt()
                when (preset) {
                    AudioEqPreset.FLAT -> {
                        for (band in 0 until numBands) {
                            eq.setBandLevel(band.toShort(), 0.toShort())
                        }
                        eq.enabled = false
                    }
                    AudioEqPreset.VOICE_CLARITY -> {
                        for (band in 0 until numBands) {
                            val freqHz = eq.getCenterFreq(band.toShort()) / 1000
                            val targetMb = voiceClarityGainMb(freqHz).coerceIn(minLevel, maxLevel)
                            eq.setBandLevel(band.toShort(), targetMb.toShort())
                        }
                        eq.enabled = true
                    }
                    AudioEqPreset.BASS_BOOST -> {
                        for (band in 0 until numBands) {
                            val freqHz = eq.getCenterFreq(band.toShort()) / 1000
                            val targetMb = bassBoostGainMb(freqHz).coerceIn(minLevel, maxLevel)
                            eq.setBandLevel(band.toShort(), targetMb.toShort())
                        }
                        eq.enabled = true
                    }
                }
            }
        }

        runCatching {
            if (loudness != null) {
                if (preset == AudioEqPreset.VOICE_CLARITY) {
                    loudness.setTargetGain(VOICE_LOUDNESS_BOOST_MB)
                    loudness.enabled = true
                } else {
                    loudness.setTargetGain(0)
                    loudness.enabled = false
                }
            }
        }
    }

    fun release() {
        runCatching { equalizer?.release() }
        equalizer = null
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        attachedSessionId = C.AUDIO_SESSION_ID_UNSET
    }

    companion object {
        internal const val VOICE_LOUDNESS_BOOST_MB = 250

        internal fun voiceClarityGainMb(freqHz: Int): Int = when {
            freqHz < 200 -> -400
            freqHz < 800 -> 0
            freqHz <= 4_500 -> 450
            else -> 150
        }

        internal fun bassBoostGainMb(freqHz: Int): Int = when {
            freqHz < 150 -> 500
            freqHz <= 350 -> 300
            else -> 0
        }
    }
}
