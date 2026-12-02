package com.phasma.launcher.core.theme

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** T-71: the launcher theme in a real DataStore (temporary file). */
class ThemeSettingsRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") }
    }
    private val repository by lazy { ThemeSettingsRepository(dataStore) }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `defaults before any change`() = runBlocking {
        val settings = repository.settings.first()
        assertEquals(PhasmaThemeSettings.DEFAULT, settings)
        // T-106: the "Matrice" look, red accent, dot font and monochrome icons.
        assertEquals(LauncherStyle.MATRIX, settings.style)
        assertEquals(20, settings.cornerRadiusDp)
        assertEquals(PhasmaThemeSettings.DEFAULT_ACCENT, settings.accentArgb)
        assertTrue(settings.dotFont)
        assertTrue(settings.monochromeIcons)
    }

    @Test
    fun `written values are read back`() = runBlocking {
        assertTrue(repository.setStyle(LauncherStyle.OPAQUE))
        assertTrue(repository.setCornerRadius(8))
        assertTrue(repository.setAccent(0xFF64B5F6.toInt()))
        assertTrue(repository.setDotFont(false))
        assertTrue(repository.setMonochromeIcons(false))
        assertEquals(PhasmaThemeSettings(LauncherStyle.OPAQUE, 8, 0xFF64B5F6.toInt(), dotFont = false, monochromeIcons = false), repository.settings.first())
    }

    @Test
    fun `a fresh repository on the same file reads the saved theme`() = runBlocking {
        repository.setStyle(LauncherStyle.OPAQUE)
        repository.setAccent(0xFFFFC107.toInt())
        val again = ThemeSettingsRepository(dataStore)
        assertEquals(LauncherStyle.OPAQUE, again.settings.first().style)
        assertEquals(0xFFFFC107.toInt(), again.settings.first().accentArgb)
    }

    @Test
    fun `radius is saved within its bounds`() = runBlocking {
        repository.setCornerRadius(500)
        assertEquals(PhasmaThemeSettings.MAX_RADIUS_DP, repository.settings.first().cornerRadiusDp)
        assertEquals(PhasmaThemeSettings.MAX_RADIUS_DP, dataStore.data.first()[intPreferencesKey("theme_corner_radius_dp")])
        repository.setCornerRadius(-3)
        assertEquals(PhasmaThemeSettings.MIN_RADIUS_DP, repository.settings.first().cornerRadiusDp)
    }

    @Test
    fun `out of range or unknown stored values are repaired on read`() = runBlocking {
        dataStore.edit {
            it[intPreferencesKey("theme_corner_radius_dp")] = 99
            it[stringPreferencesKey("theme_style")] = "NEON"
            it[stringPreferencesKey("theme_accent")] = "#XYZ"
        }
        assertEquals(PhasmaThemeSettings(LauncherStyle.MATRIX, 32, null), repository.settings.first())
    }

    @Test
    fun `system colours are stored and read back as null`() = runBlocking {
        repository.setAccent(0xFF81C784.toInt())
        repository.setAccent(null)
        assertEquals(null, repository.settings.first().accentArgb)
        assertEquals("system", dataStore.data.first()[stringPreferencesKey("theme_accent")])
    }

    @Test
    fun `reset goes back to the defaults`() = runBlocking {
        repository.setStyle(LauncherStyle.OPAQUE)
        repository.setCornerRadius(4)
        repository.setAccent(0xFFFFFFFF.toInt())
        repository.setDotFont(false)
        repository.setMonochromeIcons(false)
        assertTrue(repository.reset())
        assertEquals(PhasmaThemeSettings.DEFAULT, repository.settings.first())
    }
}
