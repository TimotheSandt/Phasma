package com.phasma.launcher.core

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * PHASMA Application class.
 * Entry point for Hilt dependency injection, and WorkManager configuration: workers are built by
 * [HiltWorkerFactory] (the default initializer is removed in the manifest).
 * Feature packages hook into startup through [AppStartupTask] (e.g. widget polling).
 */
@HiltAndroidApp
class PhasmaApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var startupTasks: Set<@JvmSuppressWildcards AppStartupTask>

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        startupTasks.forEach(AppStartupTask::start)
    }
}
