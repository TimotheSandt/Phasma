package com.phasma.launcher.screenstates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.LocalDateTime

/** Operators and schedules of T-45, with the non-numeric rule of Q-16. */
class TriggerConditionsTest {

    private fun eval(op: String, actual: String?, expected: String) = TriggerConditions.evaluate(op, actual, expected)

    @Test
    fun `eq is an exact, case-sensitive string match`() {
        assertTrue(eval("eq", "LIVE", "LIVE"))
        assertFalse(eval("eq", "live", "LIVE"))
        assertFalse(eval("eq", "1.0", "1"))
    }

    @Test
    fun `gt and lt compare numerically`() {
        assertTrue(eval("gt", "10", "9.5"))
        assertFalse(eval("gt", "9.5", "9.5"))
        assertTrue(eval("lt", "-2", "0"))
        assertFalse(eval("lt", "3", "2"))
        assertTrue(eval("gt", " 12 ", "1e1"))
    }

    @Test
    fun `gt and lt are false when either side is not a finite number (Q-16)`() {
        // Formerly "abc" counted as 0.0, so "abc" > -1 was true (docs/GAPS.md).
        assertFalse(eval("gt", "abc", "-1"))
        assertFalse(eval("lt", "abc", "1"))
        assertFalse(eval("gt", "5", "abc"))
        assertFalse(eval("gt", "", "-1"))
        assertFalse(eval("gt", "NaN", "-1"))
        assertFalse(eval("gt", "Infinity", "1"))
        assertFalse(eval("lt", "12,5", "13"))
    }

    @Test
    fun `contains ignores case`() {
        assertTrue(eval("contains", "Safety Car deployed", "safety car"))
        assertFalse(eval("contains", "Green flag", "safety"))
    }

    @Test
    fun `missing value is false for every operator`() {
        for (op in listOf("eq", "gt", "lt", "contains")) assertFalse(op, eval(op, null, ""))
    }

    @Test
    fun `unknown operator is false`() {
        assertFalse(eval("gte", "5", "1"))
        assertFalse(eval("", "5", "5"))
    }

    @Test
    fun `api condition reads the field of its widget`() {
        val condition = ApiCondition("w1", "status", "eq", "active")
        assertTrue(TriggerConditions.evaluate(condition, mapOf("w1" to mapOf("status" to "active"))))
        assertFalse(TriggerConditions.evaluate(condition, mapOf("w2" to mapOf("status" to "active"))))
        assertFalse(TriggerConditions.evaluate(condition, mapOf("w1" to mapOf("lap" to "3"))))
        assertFalse(TriggerConditions.evaluate(condition, emptyMap()))
    }

    // 2026-11-30 is a Monday.
    private fun at(day: Long, hour: Int, minute: Int) = LocalDateTime.of(2026, 11, 30, hour, minute).plusDays(day)

    @Test
    fun `a slot is open from its start included to its end excluded, on its days only`() {
        val schedule = Schedule(listOf(TimeSlot(setOf(MONDAY), 20 * 60, 22 * 60)))
        assertFalse(TriggerConditions.isOpen(schedule, at(0, 19, 59)))
        assertTrue(TriggerConditions.isOpen(schedule, at(0, 20, 0)))
        assertTrue(TriggerConditions.isOpen(schedule, at(0, 21, 59)))
        assertFalse(TriggerConditions.isOpen(schedule, at(0, 22, 0)))
        assertFalse(TriggerConditions.isOpen(schedule, at(1, 21, 0)))
    }

    @Test
    fun `a slot ending before its start crosses midnight into the next day`() {
        val schedule = Schedule(listOf(TimeSlot(setOf(FRIDAY), 23 * 60, 2 * 60)))
        assertTrue(TriggerConditions.isOpen(schedule, at(4, 23, 30)))
        assertTrue(TriggerConditions.isOpen(schedule, at(5, 1, 59)))
        assertFalse(TriggerConditions.isOpen(schedule, at(5, 2, 0)))
        assertFalse(TriggerConditions.isOpen(schedule, at(5, 23, 30)))
        assertFalse(TriggerConditions.isOpen(schedule, at(4, 1, 0)))
    }

    @Test
    fun `equal start and end is the whole day, empty schedule is never open`() {
        val allDay = Schedule(listOf(TimeSlot(setOf(SATURDAY, SUNDAY), 0, 0)))
        assertTrue(TriggerConditions.isOpen(allDay, at(5, 0, 0)))
        assertTrue(TriggerConditions.isOpen(allDay, at(6, 23, 59)))
        assertFalse(TriggerConditions.isOpen(allDay, at(0, 12, 0)))
        assertFalse(TriggerConditions.isOpen(Schedule(emptyList()), at(0, 12, 0)))
    }

    @Test
    fun `signal of each trigger type`() {
        val window = Schedule(listOf(TimeSlot(setOf(MONDAY), 20 * 60, 22 * 60)))
        val condition = ApiCondition("w1", "status", "eq", "active")
        val active = mapOf("w1" to mapOf<String, String?>("status" to "active"))

        assertNull(TriggerConditions.signal(StateTrigger.Manual, active, at(0, 21, 0)))
        assertNull(TriggerConditions.signal(StateTrigger.Invalid("x"), active, at(0, 21, 0)))
        assertEquals(RawSignal(true, null), TriggerConditions.signal(StateTrigger.Api(condition), active, at(0, 1, 0)))
        assertEquals(RawSignal(false, false), TriggerConditions.signal(StateTrigger.Scheduled(window), active, at(0, 1, 0)))
        assertEquals(RawSignal(true, true), TriggerConditions.signal(StateTrigger.Combined(window, condition), active, at(0, 21, 0)))
        assertEquals(RawSignal(false, true), TriggerConditions.signal(StateTrigger.Combined(window, condition), emptyMap(), at(0, 21, 0)))
        assertEquals(RawSignal(false, false), TriggerConditions.signal(StateTrigger.Combined(window, condition), active, at(0, 23, 0)))
    }
}
