package com.phasma.launcher.launcher.onboarding

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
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

/** T-64 / T-63: "Relancer l'accueil de PHASMA" from the settings resets the stored progress. */
class LauncherOnboardingRestarterTest {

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
    fun `restart brings back a finished onboarding with nothing put off`() = runBlocking {
        settings.update { OnboardingFlow.postpone(it, OnboardingStep.OVERLAY) }
        settings.update(OnboardingFlow::finish)

        assertTrue(LauncherOnboardingRestarter(settings).restart())

        assertEquals(OnboardingProgress(), settings.progress.first())
    }
}
