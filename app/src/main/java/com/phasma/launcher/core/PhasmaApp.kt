package com.phasma.launcher.core

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.phasma.launcher.widgets.ApiPollingManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * PHASMA Application class.
 * Entry point for Hilt dependency injection, and WorkManager configuration: workers are built by
 * [HiltWorkerFactory] (the default initializer is removed in the manifest).
 */
@HiltAndroidApp
class PhasmaApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var apiPollingManager: ApiPollingManager

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Standby polling of JSON widgets (T-38). Unique work with KEEP: re-enqueueing is a no-op.
        apiPollingManager.startStandbyPolling()
    }
}
