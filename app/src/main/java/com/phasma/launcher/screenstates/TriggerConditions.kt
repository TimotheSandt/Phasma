package com.phasma.launcher.screenstates

import com.phasma.launcher.core.calendar.CalendarEvent
import com.phasma.launcher.core.calendar.CalendarRules
import java.time.ZoneId

import java.time.LocalDateTime

/**
 * Pure evaluation of trigger conditions (T-45). Rules decided in docs/QUESTIONS.md Q-16:
 * - `eq`: exact, case-sensitive string match.
 * - `gt` / `lt`: both sides must be finite numbers (`Double`, dot as decimal separator, spaces around
 *   ignored); otherwise the condition is **false** (formerly a non-numeric value counted as 0.0).
 * - `contains`: substring, case ignored.
 * - A missing value (no data yet, unknown field, JSON null) makes every operator false.
 * - Unknown operator: false.
 */
object TriggerConditions {

    fun evaluate(operator: String, actualValue: String?, expectedValue: String): Boolean {
        if (actualValue == null) return false
        return when (operator) {
            "eq" -> actualValue == expectedValue
            "gt" -> compareNumbers(actualValue, expectedValue) { a, b -> a > b }
            "lt" -> compareNumbers(actualValue, expectedValue) { a, b -> a < b }
            "contains" -> actualValue.contains(expectedValue, ignoreCase = true)
            else -> false
        }
    }

    /** [condition] against the decoded values of every widget (widgetId → field id → value). */
    fun evaluate(condition: ApiCondition, values: Map<String, Map<String, String?>>): Boolean =
        evaluate(condition.operator, values[condition.widgetId]?.get(condition.field), condition.value)

    /** True if [at] (local time) falls in one of the slots of [schedule]. */
    fun isOpen(schedule: Schedule, at: LocalDateTime): Boolean {
        val minute = at.hour * 60 + at.minute
        val today = at.dayOfWeek
        val yesterday = today.minus(1)
        return schedule.slots.any { slot ->
            when {
                slot.startMinute == slot.endMinute -> today in slot.days
                slot.startMinute < slot.endMinute ->
                    today in slot.days && minute >= slot.startMinute && minute < slot.endMinute
                // Crosses midnight: evening part on the start day, morning part the day after.
                else -> (today in slot.days && minute >= slot.startMinute) ||
                    (yesterday in slot.days && minute < slot.endMinute)
            }
        }
    }

    /**
     * Raw (not debounced) state of [trigger] at [at]: null for a trigger the evaluator ignores
     * (manual, invalid).
     */
    fun signal(
        trigger: StateTrigger,
        values: Map<String, Map<String, String?>>,
        at: LocalDateTime,
        events: List<CalendarEvent> = emptyList(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): RawSignal? =
        when (trigger) {
            is StateTrigger.Api -> RawSignal(met = evaluate(trigger.condition, values), windowOpen = null)
            is StateTrigger.Scheduled -> isOpen(trigger.schedule, at).let { RawSignal(met = it, windowOpen = it) }
            is StateTrigger.Combined -> {
                val open = isOpen(trigger.schedule, at)
                RawSignal(met = open && evaluate(trigger.condition, values), windowOpen = open)
            }
            is StateTrigger.Calendar -> calendarOpen(trigger.condition, events, at.atZone(zone).toInstant().toEpochMilli())
                .let { RawSignal(met = it, windowOpen = it) }
            is StateTrigger.Conditions -> combine(trigger.all, trigger.parts.mapNotNull { signal(it, values, at, events, zone) })
            StateTrigger.Manual, is StateTrigger.Invalid -> null
        }

    /**
     * Signal of several conditions (T-102). ET: met when every part is, window = every part with a
     * window open; OU: met when one is, window = met (the event of a suspended state ends when no
     * condition holds any more).
     */
    fun combine(all: Boolean, parts: List<RawSignal>): RawSignal? {
        if (parts.isEmpty()) return null
        val met = if (all) parts.all { it.met } else parts.any { it.met }
        val windows = parts.mapNotNull { it.windowOpen }
        val window = when {
            windows.isEmpty() -> null
            all -> windows.all { it }
            else -> met
        }
        return RawSignal(met, window)
    }

    /** True when an event of [events] matching [condition] is in progress at [now] (or starts within its lead time). */
    fun calendarOpen(condition: CalendarCondition, events: List<CalendarEvent>, now: Long): Boolean = events.any { e ->
        (condition.includeAllDay || !e.allDay) &&
            (condition.calendarIds.isEmpty() || e.calendarId in condition.calendarIds) &&
            e.begin - condition.leadMinutes * 60_000L <= now && now < e.end &&
            CalendarRules.matches(e, condition.keyword)
    }

    /** How far around now the evaluator reads the calendar (leads and the longest timed events). */
    const val CALENDAR_LOOKAHEAD_MS = (CalendarCondition.MAX_LEAD_MINUTES + 1) * 60_000L

    private inline fun compareNumbers(actual: String, expected: String, op: (Double, Double) -> Boolean): Boolean {
        val a = actual.trim().toDoubleOrNull()?.takeIf(Double::isFinite) ?: return false
        val b = expected.trim().toDoubleOrNull()?.takeIf(Double::isFinite) ?: return false
        return op(a, b)
    }
}

/**
 * Raw state of a trigger at one instant: [met] is the whole trigger, [windowOpen] its schedule part
 * (null if it has none).
 */
data class RawSignal(val met: Boolean, val windowOpen: Boolean?)
