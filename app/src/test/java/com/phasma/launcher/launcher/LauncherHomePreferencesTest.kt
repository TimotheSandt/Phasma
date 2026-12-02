package com.phasma.launcher.launcher

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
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

/** T-64: the settings screen reads and writes the home settings the launcher uses. */
class LauncherHomePreferencesTest {

    private val stateDao = com.phasma.launcher.screenstates.FakeScreenStateDao()

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") }
    }
    private val homePageSettings by lazy { HomePageSettings(dataStore, stateDao) }
    private val transitions by lazy { PageTransitionSettings(dataStore) }
    private val preferences by lazy { LauncherHomePreferences(homePageSettings, transitions) }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `defaults are those of the launcher`() = runBlocking {
        assertFalse(preferences.hideAppLabels.first())
        assertEquals(PageTransition.DEFAULT.name, preferences.pageTransition.first())
        assertEquals(PageTransition.entries.map { it.name }, preferences.pageTransitionChoices.map { it.id })
    }

    @Test
    fun `changes reach the launcher settings`() = runBlocking {
        assertTrue(preferences.setHideAppLabels(true))
        assertTrue(homePageSettings.hideAppLabels.first())
        assertTrue(preferences.setPageTransition(PageTransition.FADE.name))
        assertEquals(PageTransition.FADE, transitions.transition.first())
        assertEquals("FADE", preferences.pageTransition.first())
    }

    @Test
    fun `unknown transition id is refused and changes nothing`() = runBlocking {
        preferences.setPageTransition(PageTransition.DEPTH.name)
        assertFalse(preferences.setPageTransition("SPIN"))
        assertEquals(PageTransition.DEPTH, transitions.transition.first())
    }
}
