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
 * Scheduled every 15 min by [ApiPollingManager]; compatible with Doze. The periodic run sets
 * [KEY_ONLY_DUE] and refreshes only the widgets whose `pollingIntervalSec` has elapsed
 * ([WidgetDataRefresher.refreshDue]); the run right after an import refreshes them all.
 * The work itself lives in [WidgetDataRefresher]; errors are stored per widget, never thrown.
 */
@HiltWorker
class WidgetPollingWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val refresher: WidgetDataRefresher,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val onlyDue = inputData.getBoolean(KEY_ONLY_DUE, false)
        val summary = if (onlyDue) refresher.refreshDue() else refresher.refreshAll()
        Log.d(TAG, "Widget polling: ${summary.succeeded} ok, ${summary.failed} failed, ${summary.skipped} not due")
        // Failures are recorded per widget; the next periodic run retries them.
        return Result.success()
    }

    companion object {
        /** Input of the periodic job: skip the widgets that are not due yet. */
        const val KEY_ONLY_DUE = "only_due"
        private const val TAG = "WidgetPolling"
    }
}
