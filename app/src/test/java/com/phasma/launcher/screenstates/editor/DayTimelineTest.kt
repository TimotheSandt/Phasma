package com.phasma.launcher.screenstates.editor

import com.phasma.launcher.screenstates.ApiCondition
import com.phasma.launcher.screenstates.CalendarCondition
import com.phasma.launcher.screenstates.Schedule
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.StateTrigger
import com.phasma.launcher.screenstates.TimeSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.TUESDAY

class DayTimelineTest {

    private fun scheduled(id: String, priority: Int, vararg slots: TimeSlot) =
        ScreenState(id = id, name = id, trigger = StateTrigger.Scheduled(Schedule(slots.toList())), priority = priority)

    private val api = ApiCondition("w", "f", "eq", "1")

    @Test
    fun `a slot past midnight covers the end of its day and the start of the next`() {
        val night = TimeSlot(setOf(MONDAY), 23 * 60, 7 * 60)
        assertTrue(DayTimeline.covers(night, MONDAY, 23 * 60 + 30))
        assertFalse(DayTimeline.covers(night, MONDAY, 6 * 60))
        assertTrue(DayTimeline.covers(night, TUESDAY, 6 * 60 + 59))
        assertFalse(DayTimeline.covers(night, TUESDAY, 7 * 60))
        // Sunday's slot runs into Monday.
        assertTrue(DayTimeline.covers(TimeSlot(setOf(SUNDAY), 22 * 60, 2 * 60), MONDAY, 60))
    }

    @Test
    fun `the higher priority wins where two schedules overlap`() {
        val work = scheduled("work", 1, TimeSlot(setOf(MONDAY), 9 * 60, 18 * 60))
        val sport = scheduled("sport", 5, TimeSlot(setOf(MONDAY), 17 * 60, 19 * 60))
        val bands = DayTimeline.bands(listOf(work, sport), MONDAY)
        assertEquals(listOf("work" to (540 to 1020), "sport" to (1020 to 1140)), bands.map { it.state.id to (it.startMinute to it.endMinute) })
    }

    @Test
    fun `equal priorities go to the first id, as the evaluator does`() {
        val b = scheduled("b", 0, TimeSlot(setOf(MONDAY), 600, 700))
        val a = scheduled("a", 0, TimeSlot(setOf(MONDAY), 600, 700))
        assertEquals(listOf("a"), DayTimeline.bands(listOf(b, a), MONDAY).map { it.state.id })
    }

    @Test
    fun `a full day slot fills the day to 24 h`() {
        val all = scheduled("all", 0, TimeSlot(setOf(MONDAY), 0, 0))
        val bands = DayTimeline.bands(listOf(all), MONDAY)
        assertEquals(1, bands.size)
        assertEquals(0, bands[0].startMinute)
        assertEquals(1440, bands[0].endMinute)
    }

    @Test
    fun `schedules of an OU group are planned, live conditions go over the day`() {
        val slot = TimeSlot(setOf(MONDAY), 600, 660)
        val or = ScreenState("or", "or", StateTrigger.Conditions(false, listOf(StateTrigger.Scheduled(Schedule(listOf(slot))), StateTrigger.Api(api))))
        val and = ScreenState("and", "and", StateTrigger.Conditions(true, listOf(StateTrigger.Scheduled(Schedule(listOf(slot))), StateTrigger.Api(api))))
        val agenda = ScreenState("agenda", "agenda", StateTrigger.Calendar(CalendarCondition()), priority = 3)
        val manual = ScreenState("manual", "manual")
        val states = listOf(or, and, agenda, manual)
        assertEquals(listOf("or"), DayTimeline.bands(states, MONDAY).map { it.state.id })
        assertEquals(listOf("agenda", "and", "or"), DayTimeline.live(states).map { it.id })
    }

    @Test
    fun `hour labels`() {
        assertEquals("7 h", DayTimeline.hourLabel(420))
        assertEquals("19 h 30", DayTimeline.hourLabel(1170))
        assertEquals("24 h", DayTimeline.hourLabel(1440))
    }
}
