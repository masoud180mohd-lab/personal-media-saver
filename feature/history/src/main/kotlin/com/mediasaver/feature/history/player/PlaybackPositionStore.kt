package com.mediasaver.feature.history.player

import android.content.Context
import android.content.SharedPreferences
import com.mediasaver.core.model.AudioEqPreset
import com.mediasaver.core.model.SUPPORTED_PLAYBACK_SPEEDS
import com.mediasaver.core.model.shouldResetSavedPosition
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists resume positions and preferred speed for in-app playback.
 */
interface PlaybackPositionStore {
    fun getPositionMs(itemId: String): Long
    fun savePositionMs(itemId: String, positionMs: Long, durationMs: Long)
    fun clearPosition(itemId: String)
    fun getMostRecentEntry(): Pair<String, Long>? = null
    fun getPlaybackSpeed(): Float
    fun savePlaybackSpeed(speed: Float)
    fun getEqPreset(): AudioEqPreset = AudioEqPreset.FLAT
    fun saveEqPreset(preset: AudioEqPreset) {}
}

@Singleton
class SharedPreferencesPlaybackPositionStore(
    private val prefs: SharedPreferences,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val maxEntries: Int = MAX_ENTRIES
) : PlaybackPositionStore {

    @Inject
    constructor(
        @ApplicationContext context: Context
    ) : this(
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    override fun getPositionMs(itemId: String): Long {
        if (itemId.isBlank()) return 0L
        return prefs.getLong("$POS_PREFIX$itemId", 0L).coerceAtLeast(0L)
    }

    override fun savePositionMs(itemId: String, positionMs: Long, durationMs: Long) {
        if (itemId.isBlank()) return
        if (positionMs < MIN_RESUME_MS || shouldResetSavedPosition(positionMs, durationMs)) {
            clearPosition(itemId)
            return
        }

        val editor = prefs.edit()
            .putLong("$POS_PREFIX$itemId", positionMs)
            .putLong("$TS_PREFIX$itemId", nowProvider())

        trimOldestIfNeeded(editor, keepId = itemId)
        editor.apply()
    }

    override fun clearPosition(itemId: String) {
        if (itemId.isBlank()) return
        prefs.edit()
            .remove("$POS_PREFIX$itemId")
            .remove("$TS_PREFIX$itemId")
            .apply()
    }

    override fun getMostRecentEntry(): Pair<String, Long>? {
        return prefs.all.entries
            .asSequence()
            .filter { it.key.startsWith(TS_PREFIX) }
            .mapNotNull { entry ->
                val id = entry.key.removePrefix(TS_PREFIX).takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val ts = (entry.value as? Number)?.toLong() ?: return@mapNotNull null
                val pos = prefs.getLong("$POS_PREFIX$id", 0L).coerceAtLeast(0L)
                if (pos < MIN_RESUME_MS) return@mapNotNull null
                Triple(id, pos, ts)
            }
            .maxByOrNull { it.third }
            ?.let { it.first to it.second }
    }

    override fun getPlaybackSpeed(): Float {
        val raw = prefs.getFloat(KEY_SPEED, 1.0f)
        return SUPPORTED_PLAYBACK_SPEEDS.minByOrNull { kotlin.math.abs(it - raw) } ?: 1.0f
    }

    override fun savePlaybackSpeed(speed: Float) {
        val normalized = SUPPORTED_PLAYBACK_SPEEDS.minByOrNull { kotlin.math.abs(it - speed) } ?: 1.0f
        prefs.edit().putFloat(KEY_SPEED, normalized).apply()
    }

    override fun getEqPreset(): AudioEqPreset {
        val raw = prefs.getString(KEY_EQ_PRESET, null) ?: return AudioEqPreset.FLAT
        return runCatching { AudioEqPreset.valueOf(raw) }.getOrDefault(AudioEqPreset.FLAT)
    }

    override fun saveEqPreset(preset: AudioEqPreset) {
        prefs.edit().putString(KEY_EQ_PRESET, preset.name).apply()
    }

    private fun trimOldestIfNeeded(editor: SharedPreferences.Editor, keepId: String) {
        val timestamps = prefs.all.entries
            .asSequence()
            .filter { it.key.startsWith(TS_PREFIX) }
            .mapNotNull { entry ->
                val id = entry.key.removePrefix(TS_PREFIX)
                val ts = (entry.value as? Number)?.toLong() ?: return@mapNotNull null
                if (id == keepId) null else id to ts
            }
            .sortedBy { it.second }
            .toList()

        val overflow = (timestamps.size + 1) - maxEntries
        if (overflow > 0) {
            for ((evictId, _) in timestamps.take(overflow)) {
                editor.remove("$POS_PREFIX$evictId")
                editor.remove("$TS_PREFIX$evictId")
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "playback_positions"
        private const val POS_PREFIX = "pos_"
        private const val TS_PREFIX = "ts_"
        private const val KEY_SPEED = "playback_speed"
        private const val KEY_EQ_PRESET = "audio_eq_preset"
        const val MIN_RESUME_MS = 3_000L
        const val MAX_ENTRIES = 200
    }
}
