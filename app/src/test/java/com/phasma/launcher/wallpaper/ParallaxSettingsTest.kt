package com.phasma.launcher.wallpaper

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** T-64: parallax settings in a real DataStore. */
class ParallaxSettingsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") }
    }
    private val settings by lazy { ParallaxSettings(dataStore) }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `on, at the spec amplitude, by default`() = runBlocking {
        assertEquals(ParallaxPreferences(enabled = true, amplitudeDp = 20), settings.preferences.first())
        assertEquals(ParallaxController.MAX_OFFSET_DP.toInt(), ParallaxPreferences.MAX_AMPLITUDE_DP)
    }

    @Test
    fun `written values are read back`() = runBlocking {
        assertTrue(settings.setEnabled(false))
        assertTrue(settings.setAmplitude(12))
        assertEquals(ParallaxPreferences(enabled = false, amplitudeDp = 12), settings.preferences.first())
    }

    @Test
    fun `page glide is on by default and can be turned off`() = runBlocking {
        assertTrue(settings.preferences.first().pageGlide)
        assertTrue(settings.setPageGlide(false))
        assertEquals(ParallaxPreferences(enabled = true, amplitudeDp = 20, pageGlide = false), settings.preferences.first())
    }

    @Test
    fun `amplitude stays within its bounds`() = runBlocking {
        settings.setAmplitude(100)
        assertEquals(ParallaxPreferences.MAX_AMPLITUDE_DP, settings.preferences.first().amplitudeDp)
        settings.setAmplitude(0)
        assertEquals(ParallaxPreferences.MIN_AMPLITUDE_DP, settings.preferences.first().amplitudeDp)
        dataStore.edit { it[intPreferencesKey("parallax_amplitude_dp")] = 400 }
        assertEquals(ParallaxPreferences.MAX_AMPLITUDE_DP, settings.preferences.first().amplitudeDp)
        assertFalse(settings.preferences.first().amplitudeDp > ParallaxController.MAX_OFFSET_DP)
    }
}
