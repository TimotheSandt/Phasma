package com.phasma.launcher.screenstates.editor

import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.StateTrigger
import com.phasma.launcher.screenstates.TimeSlot
import java.time.DayOfWeek

/**
 * The day of the Screen States (T-114, choice EE2 of Q-52): which state the schedule shows at each
 * minute of a day, and the states that come in live over it. Pure, tested on the JVM.
 */
object DayTimeline {

    private const val DAY = TimeSlot.MINUTES_PER_DAY

    /** A run of minutes [startMinute] (included) to [endMinute] (excluded, up to 1440) given to [state]. */
    data class Band(val state: ScreenState, val startMinute: Int, val endMinute: Int)

    /**
     * Slots that put [trigger] on the timeline: a schedule, or the schedules of an OU group (each of
     * them is enough). A schedule mixed with a widget or agenda condition depends on live data:
     * that state is in [live] instead.
     */
    fun plannedSlots(trigger: StateTrigger): List<TimeSlot> = when (trigger) {
        is StateTrigger.Scheduled -> trigger.schedule.slots
        is StateTrigger.Conditions -> if (trigger.all) {
            emptyList()
        } else {
            trigger.parts.filterIsInstance<StateTrigger.Scheduled>().flatMap { it.schedule.slots }
        }
        else -> emptyList()
    }

    /** Automatic states driven by live data (widgets, agenda): they take over the schedule when they fire. */
    fun live(states: List<ScreenState>): List<ScreenState> = states.filter { state ->
        when (val t = state.trigger) {
            is StateTrigger.Api, is StateTrigger.Combined, is StateTrigger.Calendar -> true
            is StateTrigger.Conditions -> t.parts.any { it !is StateTrigger.Scheduled }
            else -> false
        }
    }.sortedWith(ORDER)

    /** True when [slot] (or the end of yesterday's slot running past midnight) covers [minute] of [day]. */
    fun covers(slot: TimeSlot, day: DayOfWeek, minute: Int): Boolean {
        val crosses = slot.endMinute <= slot.startMinute
        if (day in slot.days) {
            val inToday = if (crosses) minute >= slot.startMinute else minute in slot.startMinute until slot.endMinute
            if (inToday) return true
        }
        return crosses && day.minus(1) in slot.days && minute < slot.endMinute
    }

    /**
     * The bands of [day], in order: at each minute the highest priority state whose schedule covers
     * it (the evaluator's rule; equal priorities: the first by id). Minutes without one are left out.
     */
    fun bands(states: List<ScreenState>, day: DayOfWeek): List<Band> {
        val planned = states.map { it to plannedSlots(it.trigger) }.filter { it.second.isNotEmpty() }.sortedWith(compareBy(ORDER) { it.first })
        if (planned.isEmpty()) return emptyList()
        val owner = arrayOfNulls<ScreenState>(DAY)
        for (minute in 0 until DAY) {
            owner[minute] = planned.firstOrNull { (_, slots) -> slots.any { covers(it, day, minute) } }?.first
        }
        val bands = mutableListOf<Band>()
        var start = 0
        for (minute in 1..DAY) {
            if (minute == DAY || owner[minute]?.id != owner[start]?.id) {
                owner[start]?.let { bands += Band(it, start, minute) }
                start = minute
            }
        }
        return bands
    }

    /** "7 h", "7 h 30", "24 h". */
    fun hourLabel(minute: Int): String {
        val h = minute / 60
        val m = minute % 60
        return if (m == 0) "$h h" else "$h h ${m.toString().padStart(2, '0')}"
    }

    private val ORDER: Comparator<ScreenState> = compareByDescending<ScreenState> { it.priority }.thenBy { it.id }
}
