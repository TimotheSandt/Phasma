package com.phasma.launcher.launcher.di

import com.phasma.launcher.launcher.HomePageSettings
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
}
