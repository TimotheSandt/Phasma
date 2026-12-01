package com.phasma.launcher.launcher.onboarding

import com.phasma.launcher.settings.OnboardingRestarter
import javax.inject.Inject
import javax.inject.Singleton

/** The settings' "Relancer l'accueil de PHASMA": same reset as the edit bar entry ([OnboardingViewModel.restart]). */
@Singleton
class LauncherOnboardingRestarter @Inject constructor(
    private val settings: OnboardingSettings,
) : OnboardingRestarter {
    override suspend fun restart(): Boolean = settings.update { OnboardingFlow.restart() }
}
