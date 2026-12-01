package com.phasma.launcher.widgets

import android.content.Context
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Partial WakeLock as the event loop sees it; replaced by a counting fake in JVM tests. */
interface PollingWakeLock {
    /** Holds the CPU awake for at most [timeoutMillis] (a new call restarts the delay). */
    fun acquire(timeoutMillis: Long)

    /** Releases it if held; safe to call more than once. */
    fun release()
}

fun interface PollingWakeLockFactory {
    fun create(tag: String): PollingWakeLock
}

/** `PowerManager.PARTIAL_WAKE_LOCK`, not reference counted: one [PollingWakeLock.release] frees it. */
class AndroidPollingWakeLockFactory(private val context: Context) : PollingWakeLockFactory {
    override fun create(tag: String): PollingWakeLock {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val lock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "phasma:$tag").apply {
            setReferenceCounted(false)
        }
        return object : PollingWakeLock {
            override fun acquire(timeoutMillis: Long) = lock.acquire(timeoutMillis)
            override fun release() {
                if (lock.isHeld) lock.release()
            }
        }
    }
}

/**
 * Event mode of JSON widget polling (T-53): one coroutine per [EventPollingTarget], which refreshes
 * the widget, then waits `intervalSec`, until the caller cancels [run] (state no longer active, T-56).
 *
 * Each widget holds a partial WakeLock, re-acquired before every round with a timeout of the interval
 * plus [REFRESH_MARGIN_MILLIS] (so it expires by itself if the loop is stuck or the process frozen), and
 * always released when the loop ends (cancellation included). Under Doze the system ignores it and
 * cuts the network: the loop then only progresses in maintenance windows (docs/GAPS.md, T-57).
 *
 * [refresh] writes through the same path as standby polling (`widget_data`); its errors are logged,
 * never stop the loop.
 */
class EventPollingLoop(
    private val wakeLocks: PollingWakeLockFactory,
    private val refresh: suspend (widgetId: String) -> Unit,
) {
    /** Warning log (android.util.Log by default; JVM tests replace it). */
    internal var warn: (String, Throwable) -> Unit = { message, e -> Log.w(TAG, message, e) }

    /** Debug log of each round (R-31 reads it in logcat). */
    internal var debug: (String) -> Unit = { message -> Log.d(TAG, message) }

    /** Runs until cancelled; returns at once when [targets] is empty. */
    suspend fun run(targets: List<EventPollingTarget>) = coroutineScope {
        targets.distinctBy { it.widgetId }.forEach { target -> launch { loop(target) } }
    }

    private suspend fun loop(target: EventPollingTarget) {
        val intervalMillis = target.intervalSec * 1000L
        val wakeLock = wakeLocks.create("event-poll-${target.widgetId}")
        try {
            while (true) {
                wakeLock.acquire(intervalMillis + REFRESH_MARGIN_MILLIS)
                try {
                    refresh(target.widgetId)
                    debug("Event refresh ${target.widgetId} (every ${target.intervalSec} s)")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    warn("Event refresh of ${target.widgetId} failed", e)
                }
                delay(intervalMillis)
            }
        } finally {
            wakeLock.release()
            debug("Event polling stopped for ${target.widgetId}")
        }
    }

    companion object {
        /** Time allowed for one refresh on top of the interval (OkHttp default timeouts are 10 s each). */
        const val REFRESH_MARGIN_MILLIS = 60_000L
        private const val TAG = "WidgetPolling"
    }
}
