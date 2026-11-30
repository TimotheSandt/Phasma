package com.phasma.launcher.wallpaper

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Device performance score used to pick the inpainting quality (T-23).
 *
 * The score is the measured duration of the first real MiDaS inference (256×256, same TFLite/GPU
 * stack as LaMa would use) rather than a synthetic render: no extra work at first launch, and it
 * reflects what the device actually does (docs/QUESTIONS.md Q-05). Persisted in DataStore.
 *
 * Thresholds:
 *  - < 200ms  → InpaintingLevel.HIGH
 *  - 200-800ms → InpaintingLevel.LOW
 *  - > 800ms  → InpaintingLevel.EDGE_BLUR
 */
@Singleton
class GpuBenchmark @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {

    companion object {
        // New key: the former "gpu_benchmark_score_ms" could hold the old fixed 500 ms placeholder,
        // which must never be read as a measurement.
        private val KEY_BENCHMARK_SCORE = longPreferencesKey("gpu_inference_score_ms")
        private val LEGACY_PLACEHOLDER_KEY = longPreferencesKey("gpu_benchmark_score_ms")
    }

    /**
     * Get the recorded score, or null before the first depth inference.
     */
    suspend fun getCachedScore(): Long? {
        return dataStore.data.map { it[KEY_BENCHMARK_SCORE] }.first()
    }

    /** Record the duration of the first depth inference; later calls keep the first value. */
    suspend fun recordInferenceDuration(durationMs: Long) {
        dataStore.edit { prefs ->
            prefs.remove(LEGACY_PLACEHOLDER_KEY)
            if (prefs[KEY_BENCHMARK_SCORE] == null) prefs[KEY_BENCHMARK_SCORE] = durationMs
        }
    }

    /**
     * Determine the inpainting level based on benchmark score.
     */
    fun scoreToInpaintingLevel(scoreMs: Long): InpaintingLevel = when {
        scoreMs < 200 -> InpaintingLevel.HIGH
        scoreMs <= 800 -> InpaintingLevel.LOW
        else -> InpaintingLevel.EDGE_BLUR
    }
}
