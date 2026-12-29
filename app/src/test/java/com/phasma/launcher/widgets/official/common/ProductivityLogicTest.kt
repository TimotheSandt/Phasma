package com.phasma.launcher.widgets.official.common

import com.phasma.launcher.core.calendar.CalendarEvent
import com.phasma.launcher.widgets.OfficialWidgetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** T-134: pure logic of the productivity widgets. */
class ProductivityLogicTest {
    private val day = LocalDate.of(2026, 12, 4)

    @Test
    fun `tasks are added before the done ones, ticked, cleared and stored`() {
        var items = TodoList.add(emptyList(), "  Courses ")
        items = TodoList.add(items, "Appeler Léa")
        items = TodoList.toggle(items, 0) // Courses done, goes last
        assertEquals(listOf(TodoItem("Appeler Léa", false), TodoItem("Courses", true)), items)
        items = TodoList.add(items, "Sport")
        assertEquals(listOf("Appeler Léa", "Sport", "Courses"), items.map { it.text })
        assertEquals(items, TodoList.parse(TodoList.join(items)))
        assertEquals(items, TodoList.add(items, "   "))
        // Unticking puts it back with the tasks to do.
        assertEquals(TodoItem("Courses", false), TodoList.toggle(items, 2)[2])
        assertEquals(2, TodoList.clearDone(items).size)
        assertEquals(listOf(TodoItem("a|b", false)), TodoList.parse("-|a|b\nbad line\nx|  "))
        val values = CommonFields.todo(items)
        assertEquals("2", values["todo_left"])
        assertEquals("non", values["todo_all_done"])
        assertEquals("oui", CommonFields.todo(listOf(TodoItem("x", true)))["todo_all_done"])
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.TODO).map { it.id }.toSet(), values.keys)
    }

    @Test
    fun `habits are ticked per day with their streak`() {
        assertEquals(listOf("Sport", "Lecture", "Eau", "Yoga"), HabitLog.names("Sport, Lecture;Eau\n Sport , Yoga, Piano"))
        var log = emptyMap<String, Set<LocalDate>>()
        for (back in 0L..3L) log = HabitLog.toggle(log, "Sport", day.minusDays(back))
        log = HabitLog.toggle(log, "Lecture", day.minusDays(1))
        assertEquals(4, HabitLog.streak(log["Sport"]!!, day))
        assertEquals(1, HabitLog.streak(log["Lecture"]!!, day)) // yesterday counts while today is open
        log = HabitLog.toggle(log, "Sport", day)
        assertEquals(3, HabitLog.streak(log["Sport"]!!, day)) // today unticked again: up to yesterday
        assertEquals(log, HabitLog.parse(HabitLog.join(log)))
        // Days older than 60 days are dropped.
        val old = HabitLog.toggle(mapOf("Eau" to setOf(day.minusDays(90))), "Eau", day)
        assertEquals(setOf(day), old["Eau"])
        val values = CommonFields.habits(listOf("Sport", "Lecture"), log, day.minusDays(1))
        assertEquals("2", values["habits_done_today"])
        assertEquals("oui", values["habits_all_done"])
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.HABITS).map { it.id }.toSet(), values.keys)
    }

    @Test
    fun `counter goes back to zero each day when asked`() {
        val c = CounterState().plus(1, day, daily = true).plus(1, day, daily = true)
        assertEquals(2, c.at(day, daily = true))
        assertEquals(0, c.at(day.plusDays(1), daily = true))
        assertEquals(2, c.at(day.plusDays(1), daily = false))
        assertEquals(1, c.plus(1, day.plusDays(1), daily = true).value)
        assertEquals(0, c.plus(-5, day, daily = true).value)
        assertEquals(c, CounterState.fromSettings(c.toSettings()))
        assertNull(CounterState.number("0", null))
        assertEquals(8, CounterState.number(" 8 ", null))
        assertEquals(mapOf("count" to "8", "goal_reached" to "oui"), CommonFields.counter(8, 8))
        assertFalse("goal_reached" in CommonFields.counter(3, null))
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.COUNTER).map { it.id }.toSet(), CommonFields.counter(1, 2).keys)
    }

    @Test
    fun `days since a date`() {
        assertEquals(142, DaysSince.days(day.minusDays(142), day))
        assertEquals(0, DaysSince.days(day.plusDays(3), day))
        assertEquals("aujourd'hui", DaysSince.text(0))
        assertEquals("1 jour", DaysSince.text(1))
        assertEquals("12 jours", DaysSince.text(12))
        assertEquals(mapOf("days_since" to "12"), CommonFields.daysSince(12))
    }

    @Test
    fun `events on the 24 hour dial`() {
        val zone = ZoneId.of("Europe/Paris")
        fun at(h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
        val events = listOf(
            CalendarEvent(2, "Réunion", begin = at(14), end = at(15), color = 0xFF00FF00.toInt()),
            CalendarEvent(1, "Nuit", begin = at(0) - 3_600_000, end = at(6)), // started yesterday
            CalendarEvent(3, "Férié", begin = at(0), end = at(0) + 86_400_000, allDay = true),
            CalendarEvent(4, "Demain", begin = at(0) + 90_000_000, end = at(0) + 93_600_000),
        )
        val arcs = DayDial.arcs(events, day, zone)
        assertEquals(listOf("Nuit", "Réunion"), arcs.map { it.title })
        assertEquals(0f, arcs[0].start, 0.0001f)
        assertEquals(0.25f, arcs[0].end, 0.0001f)
        assertEquals(14f / 24f, arcs[1].start, 0.0001f)
        assertTrue(arcs[1].color != 0)
        assertEquals(0.5f, DayDial.fraction(at(12), day, zone), 0.0001f)
    }

    @Test
    fun `a habit name with a bar keeps its days (revue de #131)`() {
        val names = HabitLog.names("Lire|écrire, Sport")
        assertEquals(listOf("Lire/écrire", "Sport"), names)
        val log = HabitLog.toggle(emptyMap(), names[0], day)
        assertEquals(setOf(day), HabitLog.parse(HabitLog.join(log))[names[0]])
    }
}
