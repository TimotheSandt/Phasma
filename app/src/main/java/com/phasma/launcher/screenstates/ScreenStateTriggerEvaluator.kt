package com.phasma.launcher.screenstates

import com.phasma.launcher.core.calendar.CalendarEventSource

import android.util.Log
import com.phasma.launcher.core.data.dao.WidgetDataDao
import com.phasma.launcher.screenstates.di.ElapsedRealtime
import com.phasma.launcher.screenstates.di.ScreenStatesClock
import com.phasma.launcher.widgets.WidgetValuesCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Evaluates the triggers of every Screen State (T-45) and drives [ScreenStateManager].
 *
 * Inputs: the configured states, the values of `widget_data` (written by widget polling), and a tick
 * every [tickMillis] for schedules and the debounce delay. A data or configuration change is evaluated
 * at once (Room `Flow`); without changes the tick re-evaluates in memory, no database read.
 *
 * Trigger types:
 *  - API condition: field reaches a threshold (eq, gt, lt, contains), see [TriggerConditions]
 *  - Calendar schedule: weekly time slots
 *  - Combined: schedule opens a window, API confirms activation
 *  - Calendar: a matching event of the phone's calendar is in progress (T-93)
 *  - Manual: user-initiated (no evaluation needed)
 *
 * Delays are measured with [ElapsedRealtime] (monotonic); [clock] only gives the local time of the
 * schedule slots, so changing the device time cannot shorten the debounce.
 *
 * Each evaluation: raw signals → [TriggerDebouncer] → [TriggerDecider] → manager commands. Suspended
 * states are never re-activated automatically: their `eventStillActive` follows the trigger (badge,
 * T-48), and their page goes away when the event ends (rules in docs/QUESTIONS.md Q-16).
 */
@Singleton
class ScreenStateTriggerEvaluator @Inject constructor(
    private val repository: ScreenStateRepository,
    private val widgetDataDao: WidgetDataDao,
    private val manager: ScreenStateManager,
    @ScreenStatesClock private val clock: Clock,
    private val elapsed: ElapsedRealtime,
    /** Phone calendar, read only when a state has a calendar trigger (T-93). */
    private val calendar: CalendarEventSource = CalendarEventSource.NONE,
) {
    /** Changed by tests only. */
    internal var tickMillis: Long = TICK_MILLIS
    internal var debouncer = TriggerDebouncer(DEBOUNCE_MILLIS)
    internal var suspendedEndGraceMillis: Long = SUSPENDED_END_GRACE_MILLIS

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    /** Starts the loop once (later calls do nothing). Returns immediately. */
    @Synchronized
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            Log.i(TAG, "Screen State evaluator started")
            run()
        }
    }

    /** The evaluation loop; runs until cancelled. A failed round is logged and the loop goes on. */
    suspend fun run() {
        manager.initialize()
        val values: Flow<Map<String, Map<String, String?>>> = widgetDataDao.observeAll()
            .map { rows -> rows.associate { it.widgetId to WidgetValuesCodec.decode(it.valuesJson) } }
            .distinctUntilChanged()
        combine(repository.observeAll().distinctUntilChanged(), values, ticks()) { states, data, _ -> states to data }
            .collect { (states, data) ->
                try {
                    evaluate(states, data)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Screen State evaluation failed", e)
                }
            }
    }

    /** One evaluation round; [values] is widgetId → field id → value. */
    suspend fun evaluate(states: List<ScreenState>, values: Map<String, Map<String, String?>>) {
        manager.refreshConfigurations(states)
        // Durations (debounce, grace) on monotonic time; the wall clock only places the schedule slots.
        val now = elapsed.millis()
        val local = LocalDateTime.now(clock)
        debouncer.retain(states.mapTo(HashSet(), ScreenState::id))
        val usesCalendar = states.any { s -> s.trigger is StateTrigger.Calendar || (s.trigger as? StateTrigger.Conditions)?.parts?.any { it is StateTrigger.Calendar } == true }
        val events = if (usesCalendar) {
            val wall = clock.millis()
            calendar.events(wall - TriggerConditions.CALENDAR_LOOKAHEAD_MS, wall + TriggerConditions.CALENDAR_LOOKAHEAD_MS)
        } else {
            emptyList()
        }
        val signals = buildMap {
            for (state in states) {
                val raw = TriggerConditions.signal(state.trigger, values, local, events, clock.zone)
                debouncer.update(state.id, state.trigger, raw, now)?.let { put(state.id, it) }
            }
        }
        val commands = TriggerDecider.decide(states, signals, manager.engineState.value, now, suspendedEndGraceMillis)
        for (command in commands) manager.command(command)
    }

    private fun ticks(): Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(tickMillis)
        }
    }

    companion object {
        private const val TAG = "ScreenStates"

        /** Re-evaluation without data change (schedule boundaries, debounce). */
        const val TICK_MILLIS = 30_000L

        /** A trigger value must hold this long before it counts (Q-16). */
        const val DEBOUNCE_MILLIS = 30_000L

        /** An API-only suspended state whose condition stays false this long is over (Q-16). */
        const val SUSPENDED_END_GRACE_MILLIS = 30 * 60_000L
    }
}
