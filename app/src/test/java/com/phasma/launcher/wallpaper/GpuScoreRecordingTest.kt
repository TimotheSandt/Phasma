package com.phasma.launcher.wallpaper

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Q-05: the score is the first real inference duration, recorded once. */
class GpuScoreRecordingTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") }
    }
    private val benchmark by lazy { GpuBenchmark(dataStore) }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `no score before the first inference`() = runBlocking {
        assertNull(benchmark.getCachedScore())
    }

    @Test
    fun `old fixed placeholder is never read as a measurement`() = runBlocking {
        dataStore.edit { it[longPreferencesKey("gpu_benchmark_score_ms")] = 500L }
        assertNull(benchmark.getCachedScore())
        benchmark.recordInferenceDuration(1200)
        assertEquals(1200L, benchmark.getCachedScore())
    }

    @Test
    fun `first duration is kept, later ones ignored`() = runBlocking {
        benchmark.recordInferenceDuration(640)
        benchmark.recordInferenceDuration(90)
        assertEquals(640L, benchmark.getCachedScore())
        assertEquals(InpaintingLevel.LOW, benchmark.scoreToInpaintingLevel(benchmark.getCachedScore()!!))
    }
}
