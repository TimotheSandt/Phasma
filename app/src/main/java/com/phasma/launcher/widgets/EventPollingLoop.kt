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
 * How a WebSocket session of [EventPollingLoop] ended. [reason] never holds a token value (refusal
 * messages of [WidgetWebSocketClient] and exception class names only). [fallback] is false when the
 * coroutine loop would gain nothing (widget removed).
 */
data class WebSocketEnd(val reason: String, val fallback: Boolean = true)

/**
 * Event mode of JSON widget polling (T-53): one coroutine per [EventPollingTarget], which refreshes
 * the widget, then waits `intervalSec`, until the caller cancels [run] (state no longer active, T-56).
 *
 * Each widget holds a partial WakeLock, re-acquired before every round with a timeout of the interval
 * plus [REFRESH_MARGIN_MILLIS] (so it expires by itself if the loop is stuck or the process frozen), and
 * always released when the loop ends (cancellation included). If the WakeLock cannot be created,
 * acquired or released, the error is logged and the loop goes on without it (revue #54).
 * Under Doze the system ignores it and cuts the network: the loop then only progresses in maintenance windows (docs/GAPS.md, T-57).
 *
 * [refresh] writes through the same path as standby polling (`widget_data`); its errors are logged,
 * never stop the loop.
 *
 * A [WebSocketTarget] runs [webSocket] instead (T-54, T-55), which returns only when the socket is
 * refused or its message flow ends for good; the widget then falls back to its
 * [WebSocketTarget.fallback] loop, or to standby polling when there is none (Q-28). The loop holds no
 * WakeLock for a socket: a received message wakes the process, and [webSocket] holds a short one
 * while it writes ([WebSocketEventSession]). Cancelling [run] cancels the session, which closes the socket.
 */
class EventPollingLoop(
    private val wakeLocks: PollingWakeLockFactory,
    private val webSocket: suspend (widgetId: String) -> WebSocketEnd = { WebSocketEnd("no WebSocket session") },
    /**
     * Fallback of a [WebSocketTarget] read when its socket ends (the widget's current
     * `eventIntervalSec`); null uses [WebSocketTarget.fallback], decided when the state started.
     */
    private val fallbackOf: (suspend (widgetId: String) -> EventPollingTarget?)? = null,
    private val refresh: suspend (widgetId: String) -> Unit,
) {
    /** Warning log (android.util.Log by default; JVM tests replace it). */
    internal var warn: (String, Throwable) -> Unit = { message, e -> Log.w(TAG, message, e) }

    /** Debug log of each round (R-31 reads it in logcat). */
    internal var debug: (String) -> Unit = { message -> Log.d(TAG, message) }

    /** Why a WebSocket gave way to a fallback (android.util.Log by default; JVM tests replace it). */
    internal var notice: (String) -> Unit = { message -> Log.w(TAG, message) }

    /** Runs until cancelled; returns at once when [targets] is empty. */
    suspend fun run(targets: List<EventTarget>) = coroutineScope {
        targets.distinctBy { it.widgetId }.forEach { target ->
            launch {
                when (target) {
                    is EventPollingTarget -> loop(target)
                    is WebSocketTarget -> socket(target)
                }
            }
        }
    }

    private suspend fun socket(target: WebSocketTarget) {
        debug("WebSocket started for ${target.widgetId}")
        val end = try {
            webSocket(target.widgetId)
        } catch (e: CancellationException) {
            debug("WebSocket stopped for ${target.widgetId}")
            throw e
        } catch (e: Exception) {
            // Class name only: an exception message could quote a resolved url or header.
            WebSocketEnd("error ${e.javaClass.simpleName}")
        }
        val fallback = when {
            !end.fallback -> null
            fallbackOf == null -> target.fallback
            // Read now: the editor may have changed eventIntervalSec since the state started (revue #56).
            else -> try {
                fallbackOf.invoke(target.widgetId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                warn("Fallback of ${target.widgetId} not read, standby polling only", e)
                null
            }
        }
        if (fallback == null) {
            notice("WebSocket of ${target.widgetId} ended (${end.reason}), standby polling only")
            return
        }
        notice("WebSocket of ${target.widgetId} ended (${end.reason}), event polling every ${fallback.intervalSec} s instead")
        loop(fallback)
    }

    private suspend fun loop(target: EventPollingTarget) {
        val intervalMillis = target.intervalSec * 1000L
        // A WakeLock failure (system service) never stops this loop nor the others: it runs without lock.
        val wakeLock = guarded(target, "create") { wakeLocks.create("event-poll-${target.widgetId}") }
        try {
            while (true) {
                wakeLock?.let { lock -> guarded(target, "acquire") { lock.acquire(intervalMillis + REFRESH_MARGIN_MILLIS) } }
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
            wakeLock?.let { lock -> guarded(target, "release") { lock.release() } }
            debug("Event polling stopped for ${target.widgetId}")
        }
    }

    /** Runs a WakeLock call; an exception is logged and gives null. */
    private inline fun <T> guarded(target: EventPollingTarget, action: String, block: () -> T): T? = try {
        block()
    } catch (e: RuntimeException) {
        warn("WakeLock $action failed for ${target.widgetId}, polling without it", e)
        null
    }

    companion object {
        /** Time allowed for one refresh on top of the interval (OkHttp default timeouts are 10 s each). */
        const val REFRESH_MARGIN_MILLIS = 60_000L
        private const val TAG = "WidgetPolling"
    }
}
