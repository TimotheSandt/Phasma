package com.phasma.launcher.screenstates

import com.phasma.launcher.core.calendar.CalendarEvent
import com.phasma.launcher.screenstates.editor.ConditionForm
import com.phasma.launcher.screenstates.editor.ConditionInputs
import com.phasma.launcher.screenstates.editor.ConditionKind
import com.phasma.launcher.screenstates.editor.ConditionOperator
import com.phasma.launcher.screenstates.editor.FieldChoice
import com.phasma.launcher.screenstates.editor.FormField
import com.phasma.launcher.screenstates.editor.FormResult
import com.phasma.launcher.screenstates.editor.ScreenStateForm
import com.phasma.launcher.screenstates.editor.ScreenStateForms
import com.phasma.launcher.screenstates.editor.TriggerKind
import com.phasma.launcher.screenstates.editor.WidgetChoice
import com.phasma.launcher.widgets.FieldValueType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneOffset

/** T-101 / T-102 / T-103: typed values, several conditions in ET / OU, calendars of an agenda condition. */
class MultiConditionsTest {

    private val battery = StateTrigger.Api(ApiCondition("official-battery-1", "charging", "eq", "oui"))
    private val weekend = StateTrigger.Scheduled(Schedule(listOf(TimeSlot(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), 0, 0))))
    private val work = StateTrigger.Calendar(CalendarCondition("", 0, false, setOf(3L, 7L)))

    @Test
    fun `conditions round trip through the stored JSON`() {
        val t = StateTrigger.Conditions(all = false, parts = listOf(battery, weekend, work))
        val json = StateTriggerCodec.encode(t)
        assertTrue(json.startsWith("""{"type":"any","conditions":["""))
        assertTrue(json.contains(""""calendars":[3,7]"""))
        assertEquals(t, StateTriggerCodec.decode(json))
        assertTrue(t.isAutomatic)
        assertTrue(t.hasWindow)
        assertFalse(StateTrigger.Conditions(true, listOf(battery)).hasWindow)
        // Nested or manual parts are refused.
        assertTrue(StateTriggerCodec.decode("""{"type":"all","conditions":[{"type":"manual"}]}""") is StateTrigger.Invalid)
        assertTrue(StateTriggerCodec.decode("""{"type":"all","conditions":[]}""") is StateTrigger.Invalid)
        assertTrue(StateTriggerCodec.decode("""{"type":"all","conditions":[$json]}""") is StateTrigger.Invalid)
    }

    @Test
    fun `ET needs every part, OU one of them`() {
        val saturday = LocalDateTime.of(2026, 12, 5, 10, 0)
        val monday = LocalDateTime.of(2026, 11, 30, 10, 0)
        val charging = mapOf("official-battery-1" to mapOf<String, String?>("charging" to "oui"))
        val and = StateTrigger.Conditions(true, listOf(battery, weekend))
        val or = StateTrigger.Conditions(false, listOf(battery, weekend))
        assertEquals(RawSignal(true, true), TriggerConditions.signal(and, charging, saturday))
        assertEquals(RawSignal(false, false), TriggerConditions.signal(and, charging, monday))
        assertEquals(RawSignal(false, true), TriggerConditions.signal(and, emptyMap(), saturday))
        assertEquals(RawSignal(true, true), TriggerConditions.signal(or, charging, monday))
        assertEquals(RawSignal(false, false), TriggerConditions.signal(or, emptyMap(), monday))
        assertNull(TriggerConditions.combine(true, emptyList()))
    }

    @Test
    fun `agenda condition counts only the chosen calendars`() {
        val now = 1_000_000L
        val events = listOf(CalendarEvent(1, "Réunion", begin = now - 1, end = now + 1, calendarId = 5))
        assertFalse(TriggerConditions.calendarOpen(work.condition, events, now))
        assertTrue(TriggerConditions.calendarOpen(work.condition, events.map { it.copy(calendarId = 7) }, now))
        assertTrue(TriggerConditions.calendarOpen(CalendarCondition(), events, now))
        val signal = TriggerConditions.signal(work, emptyMap(), LocalDateTime.ofEpochSecond(now / 1_000, 0, ZoneOffset.UTC), events.map { it.copy(calendarId = 3) }, ZoneOffset.UTC)
        assertEquals(true, signal?.met)
    }

    private val widgets = listOf(
        WidgetChoice("official-battery-1", "Batterie", listOf(FieldChoice("charging", "En charge", FieldValueType.Bool("oui", "non")))),
    )

    @Test
    fun `the form adds conditions and reads them back`() {
        val form = ScreenStateForm(
            name = "Recharge du week-end",
            kind = TriggerKind.API, widgetId = "official-battery-1", field = "charging", value = "oui",
            extra = listOf(
                ConditionForm(ConditionKind.SCHEDULE, slots = listOf(com.phasma.launcher.screenstates.editor.SlotForm(setOf(DayOfWeek.SATURDAY), "08:00", "20:00"))),
                ConditionForm(ConditionKind.CALENDAR, calendarIds = setOf(7L)),
            ),
            allConditions = false,
        )
        val state = (ScreenStateForms.validate(form, widgets) { "id" } as FormResult.Valid).state
        val t = state.trigger as StateTrigger.Conditions
        assertFalse(t.all)
        assertEquals(3, t.parts.size)
        assertEquals(setOf(7L), (t.parts[2] as StateTrigger.Calendar).condition.calendarIds)
        val back = ScreenStateForms.fromState(state, setOf("official-battery-1"))
        assertEquals(TriggerKind.API, back.kind)
        assertEquals(listOf(ConditionKind.SCHEDULE, ConditionKind.CALENDAR), back.extra.map { it.kind })
        assertFalse(back.allConditions)
        assertTrue(ScreenStateForms.describe(t, widgets).contains(" ; ou "))
        // A form without extra conditions keeps the single trigger as before.
        assertEquals(battery, (ScreenStateForms.validate(form.copy(extra = emptyList()), widgets) { "id" } as FormResult.Valid).state.trigger)
        // Manual ignores the extra conditions.
        assertEquals(StateTrigger.Manual, (ScreenStateForms.validate(form.copy(kind = TriggerKind.MANUAL), widgets) { "id" } as FormResult.Valid).state.trigger)
    }

    @Test
    fun `an invalid added condition is reported on its card`() {
        val form = ScreenStateForm(
            name = "X", kind = TriggerKind.API, widgetId = "official-battery-1", field = "charging", value = "oui",
            extra = listOf(ConditionForm(ConditionKind.WIDGET), ConditionForm(ConditionKind.CALENDAR, calendarLead = "999")),
        )
        val errors = (ScreenStateForms.validate(form, widgets) { "id" } as FormResult.Invalid).errors
        assertEquals(setOf<FormField>(FormField.Extra(0), FormField.Extra(1)), errors.keys)
    }

    @Test
    fun `value kinds are guessed and their inputs preset`() {
        assertEquals(FieldValueType.Bool("true", "false"), FieldValueType.infer("false"))
        assertEquals(FieldValueType.Bool("Oui", "Non"), FieldValueType.infer("Oui"))
        assertEquals(FieldValueType.Bool("YES", "NO"), FieldValueType.infer("YES"))
        assertEquals(FieldValueType.Number(), FieldValueType.infer("12,5"))
        assertEquals(FieldValueType.Number(), FieldValueType.infer("1"))
        assertEquals(FieldValueType.Text("En course"), FieldValueType.infer("En course"))
        assertEquals(FieldValueType.Text(null), FieldValueType.infer(null))
        assertEquals(ConditionOperator.EQ to "oui", ConditionInputs.defaults(FieldValueType.Bool("oui", "non")))
        assertEquals(ConditionOperator.GT to "", ConditionInputs.defaults(FieldValueType.Number("%")))
        assertEquals(ConditionOperator.EQ to "a", ConditionInputs.defaults(FieldValueType.Choice(listOf("a", "b"))))
        assertEquals("plus de", ConditionInputs.numberLabel(ConditionOperator.GT))
    }
}
