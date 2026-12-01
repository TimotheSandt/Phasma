package com.phasma.launcher.widgets

import android.util.Log
import com.phasma.launcher.core.data.entity.WidgetEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.takeWhile

/**
 * WebSocket event mode of one JSON widget (T-54, T-55): reads its configuration, opens the socket
 * with [open] ([WidgetWebSocketClient.open] in the app) and writes each message with [store]
 * ([WidgetDataRefresher.applyMessage]: same `widget_data` fields and timestamps as polling, so the
 * Screen State engine sees the values through its Room flow).
 *
 * [run] returns only when the socket cannot go on: configuration unavailable, connection refused
 * (missing or unbound token, `ws://`, …), message flow ended (token removed before a reconnection),
 * [WidgetWebSocketClient.ConnectionsFailed] (3 failed connections in a row, Q-28), or widget removed. [EventPollingLoop] then picks the fallback (Q-28). Cancelling [run] cancels the
 * collector, which closes the socket (code 1000).
 *
 * WakeLock: none while waiting (a message received over the network wakes the process); a partial
 * one is held only while a message is written, at most [WRITE_TIMEOUT_MILLIS], then released.
 */
/** Configuration of one session: the file it was read from ([path], `WidgetEntity.jsonConfigPath`) and its content. */
data class SessionConfig(val path: String?, val config: ApiWidgetConfig)

/** Result of writing one WebSocket message ([WidgetDataRefresher.applyMessage]). */
enum class MessageWrite { STORED, WIDGET_GONE, CONFIG_CHANGED }

class WebSocketEventSession(
    private val wakeLocks: PollingWakeLockFactory,
    private val loadConfig: suspend (widgetId: String) -> SessionConfig?,
    @Suppress("unused") private val watchWidget: (widgetId: String) -> Flow<WidgetEntity?>,
    private val open: suspend (ApiWidgetConfig) -> WidgetWebSocketClient.Opening,
    private val store: suspend (widgetId: String, session: SessionConfig, message: String) -> MessageWrite,
) {
    /** Warning log (android.util.Log by default; JVM tests replace it). */
    internal var warn: (String, Throwable) -> Unit = { message, e -> Log.w(TAG, message, e) }

    /** Debug log of each stored message (R-32 reads it in logcat). */
    internal var debug: (String) -> Unit = { message -> Log.d(TAG, message) }

    suspend fun run(widgetId: String): WebSocketEnd {
        val session = loadConfig(widgetId) ?: return WebSocketEnd("configuration unavailable")
        val messages = when (val opening = open(session.config)) {
            // The client's refusal messages name token keys and origins, never token values.
            is WidgetWebSocketClient.Opening.Refused -> return WebSocketEnd("refused: ${opening.message}")
            is WidgetWebSocketClient.Opening.Ready -> opening.messages
        }
        debug("WebSocket opened for $widgetId")
        val wakeLock = guarded(widgetId, "create") { wakeLocks.create("websocket-$widgetId") }
        var removed = false
        try {
            messages.takeWhile { message ->
                wakeLock?.let { lock -> guarded(widgetId, "acquire") { lock.acquire(WRITE_TIMEOUT_MILLIS) } }
                try {
                    if (store(widgetId, session, message) != MessageWrite.WIDGET_GONE) debug("WebSocket message stored for $widgetId") else removed = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    warn("WebSocket message of $widgetId not stored", e)
                } finally {
                    wakeLock?.let { lock -> guarded(widgetId, "release") { lock.release() } }
                }
                !removed
            }.collect()
        } catch (e: WidgetWebSocketClient.ConnectionsFailed) {
            // Not retried while the state lasts: the loop falls back (Q-28).
            return WebSocketEnd(e.message.orEmpty())
        }
        return if (removed) WebSocketEnd("widget removed", fallback = false) else WebSocketEnd("message stream ended")
    }

    /** Runs a WakeLock call; an exception is logged and gives null (the message is still written). */
    private inline fun <T> guarded(widgetId: String, action: String, block: () -> T): T? = try {
        block()
    } catch (e: RuntimeException) {
        warn("WakeLock $action failed for WebSocket of $widgetId, writing without it", e)
        null
    }

    companion object {
        /** Upper bound of the WakeLock held while one message is written (a Room write takes milliseconds). */
        const val WRITE_TIMEOUT_MILLIS = 10_000L
        private const val TAG = "WidgetPolling"
    }
}
