package com.phasma.launcher.launcher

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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** T-16: the page transition is kept in DataStore. */
class PageTransitionSettingsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") }
    }
    private val settings by lazy { PageTransitionSettings(dataStore) }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `slide until the user changes it`() = runBlocking {
        assertEquals(PageTransition.SLIDE, settings.transition.first())
    }

    @Test
    fun `choice is saved and read back`() = runBlocking {
        settings.setTransition(PageTransition.DEPTH)
        assertEquals(PageTransition.DEPTH, settings.transition.first())
        settings.setTransition(PageTransition.FADE)
        assertEquals(PageTransition.FADE, settings.transition.first())
    }

    @Test
    fun `unknown stored value falls back to slide`() = runBlocking {
        dataStore.edit { it[stringPreferencesKey("home_page_transition")] = "ZOOM" }
        assertEquals(PageTransition.SLIDE, settings.transition.first())
    }
}
