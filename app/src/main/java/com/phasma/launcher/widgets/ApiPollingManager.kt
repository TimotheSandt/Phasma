package com.phasma.launcher.widgets

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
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
        val request = PeriodicWorkRequestBuilder<WidgetPollingWorker>(STANDBY_INTERVAL_MINUTES, TimeUnit.MINUTES)
            .setConstraints(networkConstraints())
            .build()

        workManager.enqueueUniquePeriodicWork(STANDBY_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /**
     * One refresh round as soon as the network allows (T-37: right after an import, instead of
     * waiting for the next periodic run). REPLACE: a round already queued or running may have
     * listed the widgets before the new one was inserted.
     */
    fun refreshNow() {
        val request = OneTimeWorkRequestBuilder<WidgetPollingWorker>()
            .setConstraints(networkConstraints())
            .build()
        workManager.enqueueUniqueWork(REFRESH_NOW_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    private fun networkConstraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun stopStandbyPolling() {
        workManager.cancelUniqueWork(STANDBY_WORK_NAME)
    }

    companion object {
        const val STANDBY_WORK_NAME = "widget_polling_standby"
        const val STANDBY_INTERVAL_MINUTES = 15L
        const val REFRESH_NOW_WORK_NAME = "widget_polling_now"
    }
}
