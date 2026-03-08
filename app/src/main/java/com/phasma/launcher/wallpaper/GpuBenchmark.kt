package com.phasma.launcher.wallpaper

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One-time GPU benchmark run at first launch.
 * Renders a 256x256 test image and measures time to determine
 * the appropriate inpainting quality level.
 *
 * Results are persisted in DataStore.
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
        private val KEY_BENCHMARK_SCORE = longPreferencesKey("gpu_benchmark_score_ms")
    }

    /**
     * Get the cached benchmark score, or null if not yet run.
     */
    suspend fun getCachedScore(): Long? {
        return dataStore.data.map { it[KEY_BENCHMARK_SCORE] }.first()
    }

    /**
     * Run the benchmark and persist the result.
     * Returns the score in milliseconds.
     */
    suspend fun runBenchmark(): Long = withContext(Dispatchers.IO) {
        // TODO: Implement actual GPU render benchmark
        //  1. Create a 256x256 test texture
        //  2. Run a representative GPU operation
        //  3. Measure elapsed time
        val score = 500L // Placeholder: mid-range

        dataStore.edit { prefs ->
            prefs[KEY_BENCHMARK_SCORE] = score
        }

        score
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
