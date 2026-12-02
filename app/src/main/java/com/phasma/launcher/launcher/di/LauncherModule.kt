package com.phasma.launcher.launcher.di

import com.phasma.launcher.launcher.HomeAppsRepository
import com.phasma.launcher.launcher.HomePageSettings
import com.phasma.launcher.launcher.LauncherHomePreferences
import com.phasma.launcher.launcher.onboarding.LauncherOnboardingRestarter
import com.phasma.launcher.settings.HomePreferences
import com.phasma.launcher.settings.OnboardingRestarter
import com.phasma.launcher.widgets.PageApps
import com.phasma.launcher.widgets.WidgetPageBounds
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Bindings the launcher layer (composition root, Q-09) provides to the feature packages. */
@Module
@InstallIn(SingletonComponent::class)
abstract class LauncherModule {

    /** Widgets check the page of every add against the home page count. */
    @Binds
    abstract fun widgetPageBounds(settings: HomePageSettings): WidgetPageBounds

    /** Widgets and pinned apps share each page's grid (Q-10): widget placement sees the apps. */
    @Binds
    abstract fun pageApps(repository: HomeAppsRepository): PageApps

    /** The settings screen (T-64) changes the home settings, which live in the launcher. */
    @Binds
    abstract fun homePreferences(preferences: LauncherHomePreferences): HomePreferences

    /** The settings relaunch the onboarding (T-63), which lives in the launcher. */
    @Binds
    abstract fun onboardingRestarter(restarter: LauncherOnboardingRestarter): OnboardingRestarter
}
