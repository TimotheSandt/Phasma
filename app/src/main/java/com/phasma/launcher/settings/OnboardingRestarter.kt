package com.phasma.launcher.settings

/**
 * "Relancer l'accueil de PHASMA" (T-63, from the settings, T-64): the onboarding lives in the
 * `launcher` layer, which `settings` may not import; the launcher binds the implementation
 * (`LauncherOnboardingRestarter`), as for [HomePreferences].
 */
interface OnboardingRestarter {
    /** Resets the onboarding progress; the home shows the onboarding again. False if not saved. */
    suspend fun restart(): Boolean
}
