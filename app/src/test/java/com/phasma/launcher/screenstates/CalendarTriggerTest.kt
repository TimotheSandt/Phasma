package com.phasma.launcher.screenstates

import com.phasma.launcher.core.calendar.CalendarEvent
import com.phasma.launcher.core.calendar.CalendarEventSource
import com.phasma.launcher.core.calendar.CalendarRules
import com.phasma.launcher.screenstates.di.ElapsedRealtime
import com.phasma.launcher.screenstates.editor.FormField
import com.phasma.launcher.screenstates.editor.FormResult
import com.phasma.launcher.screenstates.editor.ScreenStateForm
import com.phasma.launcher.screenstates.editor.ScreenStateForms
import com.phasma.launcher.screenstates.editor.TriggerKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** T-93: calendar condition of Screen States, calendar rules, codec, form, evaluator. */
class CalendarTriggerTest {

    private val t0 = Instant.parse("2026-12-02T09:00:00Z").toEpochMilli()
    private fun event(title: String, beginMin: Int, endMin: Int, allDay: Boolean = false, location: String = "") =
        CalendarEvent(1, title, location, t0 + beginMin * 60_000L, t0 + endMin * 60_000L, allDay)

    @Test
    fun `keywords match the title or the location, without case or accents`() {
        val e = event("Réunion d'équipe", 0, 60, location = "Salle Méduse")
        assertTrue(CalendarRules.matches(e, ""))
        assertTrue(CalendarRules.matches(e, "REUNION"))
        assertTrue(CalendarRules.matches(e, "cours, meduse"))
        assertFalse(CalendarRules.matches(e, "cours, sport"))
        assertTrue(CalendarRules.matches(e, " , "))
    }

    @Test
    fun `calendar condition is open during a matching event, or from its lead time`() {
        val events = listOf(event("Réunion", 30, 90), event("Congés", -600, 2_000, allDay = true))
        val meeting = CalendarCondition("réunion")
        assertFalse(TriggerConditions.calendarOpen(meeting, events, t0))
        assertTrue(TriggerConditions.calendarOpen(meeting.copy(leadMinutes = 30), events, t0))
        assertTrue(TriggerConditions.calendarOpen(meeting, events, t0 + 30 * 60_000L))
        assertFalse(TriggerConditions.calendarOpen(meeting, events, t0 + 90 * 60_000L)) // end excluded
        // All-day events only when asked.
        assertFalse(TriggerConditions.calendarOpen(CalendarCondition("congés"), events, t0))
        assertTrue(TriggerConditions.calendarOpen(CalendarCondition("congés", includeAllDay = true), events, t0))
        val signal = TriggerConditions.signal(StateTrigger.Calendar(meeting), emptyMap(), LocalDateTime.ofInstant(Instant.ofEpochMilli(t0 + 45 * 60_000L), ZoneOffset.UTC), events, ZoneOffset.UTC)
        assertEquals(RawSignal(met = true, windowOpen = true), signal)
    }

    @Test
    fun `calendar trigger round trip and broken values`() {
        val trigger = StateTrigger.Calendar(CalendarCondition("cours, sport", 15, includeAllDay = true))
        val json = StateTriggerCodec.encode(trigger)
        assertEquals("""{"type":"calendar","calendar":{"keyword":"cours, sport","lead":15,"allDay":true}}""", json)
        assertEquals(trigger, StateTriggerCodec.decode(json))
        assertEquals(StateTrigger.Calendar(CalendarCondition()), StateTriggerCodec.decode("""{"type":"calendar","calendar":{}}"""))
        assertTrue(StateTriggerCodec.decode("""{"type":"calendar"}""") is StateTrigger.Invalid)
        assertTrue(StateTriggerCodec.decode("""{"type":"calendar","calendar":{"lead":999}}""") is StateTrigger.Invalid)
        assertTrue(trigger.isAutomatic)
        assertTrue(trigger.hasWindow)
        assertNull(trigger.scheduleOrNull)
    }

    @Test
    fun `form validates the lead time and round-trips the calendar trigger`() {
        val form = ScreenStateForm(name = "Réunion", kind = TriggerKind.CALENDAR, calendarKeyword = " réunion ", calendarLead = "10")
        val state = (ScreenStateForms.validate(form, emptyList()) { "id1" } as FormResult.Valid).state
        assertEquals(StateTrigger.Calendar(CalendarCondition("réunion", 10)), state.trigger)
        val back = ScreenStateForms.fromState(state, emptySet())
        assertEquals(TriggerKind.CALENDAR, back.kind)
        assertEquals("10", back.calendarLead)
        assertEquals("Pendant un événement « réunion » (10 min avant)", ScreenStateForms.describe(state.trigger, emptyList()))
        assertEquals("Pendant un événement de l'agenda", ScreenStateForms.describe(StateTrigger.Calendar(CalendarCondition()), emptyList()))
        val bad = ScreenStateForms.validate(form.copy(calendarLead = "trois"), emptyList()) { "id1" } as FormResult.Invalid
        assertTrue(FormField.CalendarLead in bad.errors)
        val tooFar = ScreenStateForms.validate(form.copy(calendarLead = "500"), emptyList()) { "id1" } as FormResult.Invalid
        assertTrue(FormField.CalendarLead in tooFar.errors)
        assertTrue(ScreenStateForms.validate(form.copy(calendarLead = " "), emptyList()) { "id1" } is FormResult.Valid)
    }

    @Test
    fun `all-day events are placed on their local day`() {
        val paris = ZoneId.of("Europe/Paris")
        val begin = Instant.parse("2026-12-24T00:00:00Z").toEpochMilli()
        val (b, e) = CalendarRules.localAllDay(begin, begin + 86_400_000L, paris)
        assertEquals(Instant.parse("2026-12-23T23:00:00Z").toEpochMilli(), b)
        assertEquals(Instant.parse("2026-12-24T23:00:00Z").toEpochMilli(), e)
    }

    @Test
    fun `upcoming events skip finished ones and day labels`() {
        val events = listOf(event("Fini", -60, -1), event("B", 30, 60), event("Journée", 0, 1_440, allDay = true), event("A", 30, 40))
        assertEquals(listOf("Journée", "A", "B"), CalendarRules.upcoming(events, t0, t0 + 86_400_000L).map { it.title })
        val today = LocalDate.of(2026, 12, 2)
        assertEquals("Aujourd'hui", CalendarRules.dayLabel(today, today))
        assertEquals("Demain", CalendarRules.dayLabel(today.plusDays(1), today))
        assertEquals("ven. 4 déc.", CalendarRules.dayLabel(today.plusDays(2), today))
    }

    @Test
    fun `evaluator activates a calendar state during its event and reads the calendar only when needed`() = runBlocking {
        val dao = FakeScreenStateDao()
        val clock = MutableClock(Instant.ofEpochMilli(t0))
        val repository = ScreenStateRepository(dao)
        val manager = ScreenStateManager(repository, clock)
        var elapsed = 0L
        var reads = 0
        val calendar = object : CalendarEventSource {
            override fun permitted() = true
            override suspend fun events(fromMillis: Long, toMillis: Long): List<CalendarEvent> {
                reads++
                return listOf(event("Cours de maths", 0, 60)).filter { it.end > fromMillis && it.begin < toMillis }
            }
        }
        val evaluator = ScreenStateTriggerEvaluator(repository, FakeWidgetDataDao(), manager, clock, ElapsedRealtime { elapsed }, calendar).apply {
            debouncer = TriggerDebouncer(debounceMillis = 30_000)
        }
        val manual = ScreenState("m", "Manuel", StateTrigger.Manual)
        evaluator.evaluate(listOf(manual), emptyMap())
        assertEquals(0, reads)

        val school = ScreenState("cours", "Cours", StateTrigger.Calendar(CalendarCondition("cours")), priority = 1)
        repository.save(school)
        evaluator.evaluate(listOf(school), emptyMap())
        elapsed += 30_000
        clock.advance(30_000)
        evaluator.evaluate(listOf(school), emptyMap())
        assertEquals("cours", manager.activeState.value?.id)
        assertTrue(reads >= 2)

        // After the event the state goes away once the debounce delay has passed.
        elapsed += 60 * 60_000L
        clock.advance(60 * 60_000L)
        evaluator.evaluate(listOf(school), emptyMap())
        elapsed += 30_000
        clock.advance(30_000)
        evaluator.evaluate(listOf(school), emptyMap())
        assertNull(manager.activeState.value)
    }
}
