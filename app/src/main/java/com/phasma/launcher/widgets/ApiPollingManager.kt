package com.phasma.launcher.widgets

import android.content.Context
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages API polling for JSON-imported widgets.
 *
 * Decision tree:
 *  1. Is there an active event window?
 *     YES → Does the API support WebSocket?
 *       YES → WebSocket (push, no polling)
 *       NO  → Coroutine loop at eventIntervalSec (1-60s)
 *     NO  → WorkManager at pollingIntervalSec (min 15min, Doze compatible)
 *
 * Note: Android imposes 15min minimum for PeriodicWorkRequest.
 * More frequent polling requires a foreground service or active coroutine.
 */
@Singleton
class ApiPollingManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tokenRepository: TokenRepository,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activePollingJobs = mutableMapOf<String, Job>()
    private val workManager = WorkManager.getInstance(context)

    /**
     * Start standby (sleep) mode polling for a widget.
     * Uses WorkManager with minimum 15-minute intervals.
     */
    fun startStandbyPolling(widgetId: String, intervalMinutes: Long = 15) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<WidgetPollingWorker>(
            intervalMinutes.coerceAtLeast(15), TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .addTag("widget_poll_$widgetId")
            .build()

        workManager.enqueue(request)
    }

    /**
     * Start event mode polling for a widget.
     * Uses coroutine loop at the specified interval (1-60 seconds).
     */
    fun startEventPolling(widgetId: String, intervalSec: Int) {
        stopEventPolling(widgetId)

        val job = scope.launch {
            while (true) {
                // TODO: Execute API call, resolve tokens, update widget data
                delay(intervalSec.toLong() * 1000)
            }
        }

        activePollingJobs[widgetId] = job
    }

    /**
     * Stop event mode polling for a widget.
     */
    fun stopEventPolling(widgetId: String) {
        activePollingJobs.remove(widgetId)?.cancel()
    }

    /**
     * Stop all polling for a widget (both standby and event).
     */
    fun stopAllPolling(widgetId: String) {
        stopEventPolling(widgetId)
        workManager.cancelAllWorkByTag("widget_poll_$widgetId")
    }
}
