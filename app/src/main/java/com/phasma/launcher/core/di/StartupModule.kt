package com.phasma.launcher.core.di

import com.phasma.launcher.core.AppStartupTask
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

/** Declares the (possibly empty) set of [AppStartupTask] injected into `PhasmaApp`. */
@Module
@InstallIn(SingletonComponent::class)
abstract class StartupModule {
    @Multibinds
    abstract fun startupTasks(): Set<AppStartupTask>
}
