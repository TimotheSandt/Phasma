package com.phasma.launcher.widgets

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schedules API polling for JSON-imported widgets.
 *
 * Standby mode (T-38, done): one unique periodic WorkManager job every 15 min (Android minimum,
 * Doze compatible), network required, that refreshes every JSON widget ([WidgetPollingWorker]).
 *
 * Event mode (coroutines + WakeLock at 1–60 s while a Screen State is active) and WebSocket
 * are planned for v0.6: see docs/GAPS.md.
 */
@Singleton
class ApiPollingManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val workManager by lazy { WorkManager.getInstance(context) }

    /** Idempotent: keeps the existing schedule if it is already enqueued. */
    fun startStandbyPolling() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<WidgetPollingWorker>(STANDBY_INTERVAL_MINUTES, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()

        workManager.enqueueUniquePeriodicWork(STANDBY_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun stopStandbyPolling() {
        workManager.cancelUniqueWork(STANDBY_WORK_NAME)
    }

    companion object {
        const val STANDBY_WORK_NAME = "widget_polling_standby"
        const val STANDBY_INTERVAL_MINUTES = 15L
    }
}
