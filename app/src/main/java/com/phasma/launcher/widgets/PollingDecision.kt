package com.phasma.launcher.widgets

/** How a JSON widget's data is refreshed (spec 02 §5.4, T-54). */
enum class PollingMode {
    /** Standby: the shared periodic WorkManager job, `pollingIntervalSec` with a 15 min minimum. */
    WORK_MANAGER,

    /** Event mode: coroutine loop every `eventIntervalSec` (1–60 s) while the Screen State is active. */
    COROUTINE,

    /** Event mode by push: [WebSocketTarget], run by [EventPollingLoop] with the T-55 client. */
    WEBSOCKET,
}

/** A widget run by [EventPollingLoop] while its Screen State is active. */
sealed interface EventTarget {
    val widgetId: String
}

/** One widget refreshed by the event loop every [intervalSec] seconds. */
data class EventPollingTarget(override val widgetId: String, val intervalSec: Int) : EventTarget

/**
 * One widget fed by its `webSocketUrl` (T-54, T-55). If the socket is refused or ends, the loop
 * falls back to [fallback] (the coroutine loop, when `eventIntervalSec` is valid) or, when null,
 * leaves the widget to standby polling (docs/QUESTIONS.md Q-28).
 */
data class WebSocketTarget(override val widgetId: String, val fallback: EventPollingTarget?) : EventTarget

/**
 * Decision tree of spec 02 §5.4 (T-54) and the standby « due » rule (pure, tested on the JVM).
 *
 *  - Screen State not active (or widget not shown by it) → [PollingMode.WORK_MANAGER].
 *  - Active and the widget has a `webSocketUrl` → [PollingMode.WEBSOCKET].
 *  - Active and `eventIntervalSec` in 1..60 → [PollingMode.COROUTINE].
 *  - Otherwise → [PollingMode.WORK_MANAGER]: event mode is explicit, a widget whose file declares no
 *    `eventIntervalSec` (null), or one out of range, stays in standby (docs/QUESTIONS.md Q-26).
 */
object PollingDecision {

    const val MIN_EVENT_INTERVAL_SEC = 1
    const val MAX_EVENT_INTERVAL_SEC = 60

    /** Android minimum for periodic work (spec 02 §5.4): standby never polls more often. */
    const val MIN_STANDBY_INTERVAL_SEC = 15 * 60

    /**
     * The periodic job runs about every 15 min, never exactly: a widget is due when its interval is
     * reached within this margin, so a 15 min widget is not skipped to the next run for a few seconds.
     */
    const val STANDBY_SLACK_MILLIS = 5 * 60 * 1000L

    fun hasEventInterval(eventIntervalSec: Int?): Boolean =
        eventIntervalSec != null && eventIntervalSec in MIN_EVENT_INTERVAL_SEC..MAX_EVENT_INTERVAL_SEC

    fun decide(stateActive: Boolean, eventIntervalSec: Int?, webSocketUrl: String?): PollingMode = when {
        !stateActive -> PollingMode.WORK_MANAGER
        !webSocketUrl.isNullOrBlank() -> PollingMode.WEBSOCKET
        hasEventInterval(eventIntervalSec) -> PollingMode.COROUTINE
        else -> PollingMode.WORK_MANAGER
    }

    /**
     * What the event loop runs for this widget, or null when it stays on WorkManager.
     * [PollingMode.WEBSOCKET] gives a [WebSocketTarget] whose fallback is the coroutine loop when
     * `eventIntervalSec` is valid, and null otherwise (standby after the socket, Q-28).
     */
    fun eventTarget(widgetId: String, stateActive: Boolean, api: ApiConfig): EventTarget? {
        val polling = fallbackTarget(widgetId, api)
        return when (decide(stateActive, api.eventIntervalSec, api.webSocketUrl)) {
            PollingMode.WORK_MANAGER -> null
            PollingMode.COROUTINE -> polling
            PollingMode.WEBSOCKET -> WebSocketTarget(widgetId, fallback = polling)
        }
    }

    /** Coroutine loop used when a widget's WebSocket ends: its `eventIntervalSec` if valid, else null (standby, Q-28). */
    fun fallbackTarget(widgetId: String, api: ApiConfig): EventPollingTarget? =
        api.eventIntervalSec?.takeIf(::hasEventInterval)?.let { EventPollingTarget(widgetId, it) }

    /** Standby interval actually applied: `pollingIntervalSec`, at least 15 min. */
    fun standbyIntervalMillis(pollingIntervalSec: Int): Long =
        maxOf(pollingIntervalSec, MIN_STANDBY_INTERVAL_SEC) * 1000L

    /**
     * True when the periodic job should refresh the widget at [now]: never attempted ([lastAttemptAt] 0),
     * a clock set back (attempt in the future), or [standbyIntervalMillis] minus [STANDBY_SLACK_MILLIS] elapsed.
     */
    fun isStandbyDue(lastAttemptAt: Long, pollingIntervalSec: Int, now: Long): Boolean {
        if (lastAttemptAt <= 0L || lastAttemptAt > now) return true
        return now - lastAttemptAt >= standbyIntervalMillis(pollingIntervalSec) - STANDBY_SLACK_MILLIS
    }
}
