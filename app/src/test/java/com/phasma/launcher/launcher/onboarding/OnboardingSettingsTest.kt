package com.phasma.launcher.launcher.onboarding

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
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

/** T-63: the progress survives a restart (real DataStore on a file). */
class OnboardingSettingsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") }
    }
    private val settings by lazy { OnboardingSettings(dataStore) }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `nothing stored means not finished, nothing put off`() = runBlocking {
        assertEquals(OnboardingProgress(), settings.progress.first())
    }

    @Test
    fun `put off steps and the end are stored`() = runBlocking {
        assertTrue(settings.update { OnboardingFlow.postpone(it, OnboardingStep.OVERLAY) })
        assertTrue(settings.update { OnboardingFlow.postpone(it, OnboardingStep.DEPTH_MODEL) })
        assertEquals(setOf(OnboardingStep.OVERLAY, OnboardingStep.DEPTH_MODEL), settings.progress.first().postponed)

        settings.update(OnboardingFlow::finish)
        assertTrue(settings.progress.first().completed)

        settings.update { OnboardingFlow.restart() }
        assertEquals(OnboardingProgress(), settings.progress.first())
    }

    @Test
    fun `an unknown step name, from another version, is ignored`() = runBlocking {
        dataStore.edit { it[stringSetPreferencesKey("onboarding_postponed")] = setOf("DEVICE_ADMIN", "WIDGETS") }
        assertEquals(setOf(OnboardingStep.WIDGETS), settings.progress.first().postponed)
    }
}
