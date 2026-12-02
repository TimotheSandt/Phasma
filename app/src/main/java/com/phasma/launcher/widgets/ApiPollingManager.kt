package com.phasma.launcher.widgets

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schedules standby API polling for JSON-imported widgets ([PollingMode.WORK_MANAGER], spec 02 §5.4).
 *
 * Standby mode (T-38): one unique periodic WorkManager job every 15 min (Android minimum, Doze
 * compatible), network required, shared by every JSON widget ([WidgetPollingWorker]); each run
 * refreshes only the widgets whose `pollingIntervalSec` (15 min minimum) has elapsed.
 *
 * Event mode (coroutine loop at 1–60 s while a Screen State is active, T-53) is run by
 * `screenstates.EventPollingManager` with [EventPollingLoop]; WebSocket (T-55) is not wired yet.
 */
@Singleton
class ApiPollingManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val workManager by lazy { WorkManager.getInstance(context) }

    /** Idempotent: an already enqueued job keeps its schedule (its request is updated). */
    fun startStandbyPolling() {
        val request = PeriodicWorkRequestBuilder<WidgetPollingWorker>(STANDBY_INTERVAL_MINUTES, TimeUnit.MINUTES)
            .setConstraints(networkConstraints())
            .setInputData(workDataOf(WidgetPollingWorker.KEY_ONLY_DUE to true))
            .build()

        // UPDATE (not KEEP): installs the « only due » input on a job enqueued by an older version,
        // without resetting its period.
        workManager.enqueueUniquePeriodicWork(STANDBY_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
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
