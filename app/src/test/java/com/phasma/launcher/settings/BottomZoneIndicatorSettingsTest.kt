package com.phasma.launcher.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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

/** T-68: mode of the bottom zone indicator (real DataStore) and when it is drawn. */
class BottomZoneIndicatorSettingsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") }
    }
    private val settings by lazy { BottomZoneIndicatorSettings(dataStore) }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `visible by default`() = runBlocking {
        assertEquals(BottomZoneIndicator.VISIBLE, settings.mode.first())
    }

    @Test
    fun `each mode is read back`() = runBlocking {
        BottomZoneIndicator.entries.forEach { mode ->
            assertTrue(settings.setMode(mode))
            assertEquals(mode, settings.mode.first())
        }
    }

    @Test
    fun `unknown stored mode falls back to the default`() = runBlocking {
        dataStore.edit { it[stringPreferencesKey("home_bottom_zone_indicator")] = "BLINKING" }
        assertEquals(BottomZoneIndicator.DEFAULT, settings.mode.first())
    }

    @Test
    fun `shown only while a state is active, outside edit mode and the drawer`() {
        assertTrue(BottomZoneIndicator.isShown(BottomZoneIndicator.VISIBLE, screenStateActive = true, editing = false, drawerOpen = false))
        assertTrue(BottomZoneIndicator.isShown(BottomZoneIndicator.MINIMAL, screenStateActive = true, editing = false, drawerOpen = false))
        assertFalse(BottomZoneIndicator.isShown(BottomZoneIndicator.HIDDEN, screenStateActive = true, editing = false, drawerOpen = false))
        assertFalse(BottomZoneIndicator.isShown(BottomZoneIndicator.VISIBLE, screenStateActive = false, editing = false, drawerOpen = false))
        assertFalse(BottomZoneIndicator.isShown(BottomZoneIndicator.VISIBLE, screenStateActive = true, editing = true, drawerOpen = false))
        assertFalse(BottomZoneIndicator.isShown(BottomZoneIndicator.VISIBLE, screenStateActive = true, editing = false, drawerOpen = true))
    }
}
