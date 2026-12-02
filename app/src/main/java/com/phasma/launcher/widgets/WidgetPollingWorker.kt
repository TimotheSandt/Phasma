package com.phasma.launcher.widgets

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * WorkManager worker for standby (sleep) mode widget polling (T-38).
 * Scheduled every 15 min by [ApiPollingManager]; compatible with Doze.
 * The work itself lives in [WidgetDataRefresher]; errors are stored per widget, never thrown.
 */
@HiltWorker
class WidgetPollingWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val refresher: WidgetDataRefresher,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val summary = refresher.refreshAll()
        Log.d(TAG, "Widget polling: ${summary.succeeded} ok, ${summary.failed} failed")
        // Failures are recorded per widget; the next periodic run retries them.
        return Result.success()
    }

    private companion object {
        const val TAG = "WidgetPolling"
    }
}
