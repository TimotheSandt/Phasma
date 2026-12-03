package com.phasma.launcher.screenstates.editor

import com.phasma.launcher.core.data.entity.DisplayMode
import com.phasma.launcher.core.data.entity.LockScreenSuspendBehavior
import com.phasma.launcher.screenstates.ApiCondition
import com.phasma.launcher.screenstates.Schedule
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.StateTrigger
import com.phasma.launcher.screenstates.StateTriggerCodec
import com.phasma.launcher.screenstates.TimeSlot
import com.phasma.launcher.core.theme.LauncherStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY

class ScreenStateFormTest {

    private val meteo = WidgetChoice(
        widgetId = "json-meteo-1",
        label = "Météo Paris",
        fields = listOf(FieldChoice("temp", "Température"), FieldChoice("desc", "Ciel")),
    )
    private val widgets = listOf(meteo)

    private fun valid(form: ScreenStateForm): ScreenState =
        (ScreenStateForms.validate(form, widgets) { "new-id" } as FormResult.Valid).state

    private fun errors(form: ScreenStateForm): Map<FormField, String> =
        (ScreenStateForms.validate(form, widgets) { "new-id" } as FormResult.Invalid).errors

    @Test
    fun `a manual state needs only a name, priority and display mode`() {
        val state = valid(ScreenStateForm(name = "  Concentration  ", priority = "5"))
        assertEquals(ScreenState(id = "new-id", name = "Concentration", priority = 5), state)
        assertEquals(StateTrigger.Manual, state.trigger)
    }

    @Test
    fun `empty name, bad priority and overlay mode are refused with a message each`() {
        val e = errors(ScreenStateForm(name = " ", priority = "abc", displayMode = DisplayMode.OVERLAY_LEFT))
        assertEquals(setOf(FormField.Name, FormField.Priority, FormField.DisplayMode), e.keys)
        assertEquals("Donnez un nom à l'état", e[FormField.Name])
        assertTrue(e.getValue(FormField.DisplayMode).contains("pas encore disponible"))
        assertTrue(FormField.Priority in errors(ScreenStateForm(name = "x", priority = "101")))
        assertTrue(FormField.Name in errors(ScreenStateForm(name = "x".repeat(41))))
    }

    @Test
    fun `api condition needs an existing widget, one of its fields and a value`() {
        val base = ScreenStateForm(name = "Pluie", kind = TriggerKind.API)
        assertEquals("Choisissez un widget", errors(base)[FormField.Widget])
        assertEquals(
            "Aucun widget JSON sur l'accueil : importez-en un d'abord",
            (ScreenStateForms.validate(base, emptyList()) { "x" } as FormResult.Invalid).errors[FormField.Widget],
        )
        assertEquals("Ce widget n'a pas de champ « vent »", errors(base.copy(widgetId = meteo.widgetId, field = "vent"))[FormField.Field])
        assertEquals(
            "Indiquez la valeur à comparer",
            errors(base.copy(widgetId = meteo.widgetId, field = "desc", value = " "))[FormField.Value],
        )
    }

    @Test
    fun `gt and lt need a number, a comma is read as a decimal point`() {
        val form = ScreenStateForm(name = "Chaud", kind = TriggerKind.API, widgetId = meteo.widgetId, field = "temp", operator = ConditionOperator.GT)
        assertTrue(errors(form.copy(value = "chaud")).getValue(FormField.Value).contains("nombre"))
        assertEquals(
            StateTrigger.Api(ApiCondition(meteo.widgetId, "temp", "gt", "25.5")),
            valid(form.copy(value = "25,5")).trigger,
        )
        // contains / eq keep the text as typed (trimmed).
        assertEquals(
            StateTrigger.Api(ApiCondition(meteo.widgetId, "desc", "contains", "pluie")),
            valid(form.copy(field = "desc", operator = ConditionOperator.CONTAINS, value = " pluie ")).trigger,
        )
    }

    @Test
    fun `schedule slots are checked one by one`() {
        val form = ScreenStateForm(
            name = "Week-end",
            kind = TriggerKind.SCHEDULE,
            slots = listOf(SlotForm(setOf(SATURDAY), "13:30", "16:00"), SlotForm(emptySet(), "25:00", "9h")),
        )
        assertEquals(setOf(FormField.SlotDays(1), FormField.SlotStart(1), FormField.SlotEnd(1)), errors(form).keys)
        assertEquals(setOf(FormField.Slots), errors(form.copy(slots = emptyList())).keys)
        assertEquals(
            StateTrigger.Scheduled(Schedule(listOf(TimeSlot(setOf(SATURDAY), 13 * 60 + 30, 16 * 60)))),
            valid(form.copy(slots = form.slots.take(1))).trigger,
        )
    }

    @Test
    fun `combined trigger checks both parts`() {
        val form = ScreenStateForm(name = "Course", kind = TriggerKind.COMBINED, slots = listOf(SlotForm(setOf(SUNDAY), "", "16:00")))
        assertEquals(setOf(FormField.Widget, FormField.SlotStart(0)), errors(form).keys)
        val ok = form.copy(widgetId = meteo.widgetId, field = "desc", value = "live", slots = listOf(SlotForm(setOf(SUNDAY), "9:05", "16:00")))
        assertEquals(
            StateTrigger.Combined(
                Schedule(listOf(TimeSlot(setOf(SUNDAY), 9 * 60 + 5, 16 * 60))),
                ApiCondition(meteo.widgetId, "desc", "eq", "live"),
            ),
            valid(ok).trigger,
        )
    }

    @Test
    fun `form to trigger to form keeps every trigger kind`() {
        val triggers = listOf(
            StateTrigger.Manual,
            StateTrigger.Api(ApiCondition(meteo.widgetId, "temp", "lt", "3")),
            StateTrigger.Scheduled(Schedule(listOf(TimeSlot(setOf(FRIDAY, SATURDAY), 22 * 60, 2 * 60)))),
            StateTrigger.Combined(
                Schedule(listOf(TimeSlot(setOf(SUNDAY), 0, 0), TimeSlot(setOf(SATURDAY), 60, 120))),
                ApiCondition(meteo.widgetId, "desc", "contains", "neige"),
            ),
        )
        for (trigger in triggers) {
            val stored = ScreenState(id = "s", name = "S", trigger = trigger, priority = 7, widgetIds = listOf(meteo.widgetId))
            val form = ScreenStateForms.fromState(stored, setOf(meteo.widgetId))
            assertEquals(trigger, ScreenStateForms.toTrigger(form, widgets))
            // And through the stored JSON, as the engine reads it.
            assertEquals(trigger, StateTriggerCodec.decode(StateTriggerCodec.encode(valid(form).trigger)))
            assertEquals(stored, valid(form))
        }
    }

    @Test
    fun `editing keeps the other settings and drops widgets that are gone`() {
        val stored = ScreenState(
            id = "s", name = "S", wallpaperId = 4, accentColor = 0xFF00FF00, pagesJson = "[1]",
            widgetIds = listOf("gone", meteo.widgetId),
            lockScreenOnSuspend = LockScreenSuspendBehavior.KEEP_SCREEN_STATE,
        )
        val form = ScreenStateForms.fromState(stored, setOf(meteo.widgetId))
        assertEquals(setOf(meteo.widgetId), form.widgetIds)
        val saved = valid(form.copy(name = "Nouveau nom"))
        assertEquals(stored.copy(name = "Nouveau nom", widgetIds = listOf(meteo.widgetId)), saved)
        // A widget removed while the form was open is dropped: "Widgets affichés" is no longer edited (T-82).
        assertEquals(emptyList<String>(), valid(form.copy(widgetIds = setOf("gone"))).widgetIds)
        // The colour chosen is saved.
        assertEquals(0xFF2196F3, valid(form.copy(accentColor = 0xFF2196F3)).accentColor)
    }

    @Test
    fun `the style of a state is edited, null meaning the global style`() {
        val stored = ScreenState(id = "s", name = "S", launcherStyle = LauncherStyle.STRATA)
        val form = ScreenStateForms.fromState(stored, emptySet())
        assertEquals(LauncherStyle.STRATA, form.launcherStyle)
        assertEquals(LauncherStyle.STRATA, valid(form).launcherStyle)
        assertEquals(LauncherStyle.INSTRUMENT, valid(form.copy(launcherStyle = LauncherStyle.INSTRUMENT)).launcherStyle)
        assertNull(valid(form.copy(launcherStyle = null)).launcherStyle)
        // A new state follows the global style.
        assertNull(valid(ScreenStateForm(name = "Neuf")).launcherStyle)
    }

    @Test
    fun `an unreadable stored trigger opens as manual with its reason`() {
        val form = ScreenStateForms.fromState(ScreenState(id = "s", name = "S", trigger = StateTrigger.Invalid("missing slots")), emptySet())
        assertEquals(TriggerKind.MANUAL, form.kind)
        assertEquals("missing slots", form.invalidTrigger)
        assertEquals(StateTrigger.Manual, valid(form).trigger)
    }

    @Test
    fun `a widget screenStateTrigger becomes a condition on that widget`() {
        val form = ScreenStateForms.fromWidgetTrigger("orage", meteo.widgetId, "desc", "contains", "orage")
        val state = valid(form)
        assertEquals("orage", state.id)
        assertEquals("orage", state.name)
        assertEquals(StateTrigger.Api(ApiCondition(meteo.widgetId, "desc", "contains", "orage")), state.trigger)
        assertEquals(listOf(meteo.widgetId), state.widgetIds)
        // A field the widget does not have must be fixed in the form before saving.
        assertTrue(FormField.Field in errors(ScreenStateForms.fromWidgetTrigger("x", meteo.widgetId, "status", "eq", "on")))
    }

    @Test
    fun `times and descriptions`() {
        assertEquals(9 * 60 + 5, ScreenStateForms.parseTime(" 9:05 "))
        assertNull(ScreenStateForms.parseTime("24:00"))
        assertNull(ScreenStateForms.parseTime("12:60"))
        assertEquals("Manuel", ScreenStateForms.describe(StateTrigger.Manual, widgets))
        assertEquals(
            "Météo Paris : Température supérieur à « 25 »",
            ScreenStateForms.describe(StateTrigger.Api(ApiCondition(meteo.widgetId, "temp", "gt", "25")), widgets),
        )
        assertEquals(
            "ven sam 22:00–02:00",
            ScreenStateForms.describe(StateTrigger.Scheduled(Schedule(listOf(TimeSlot(setOf(SATURDAY, FRIDAY), 22 * 60, 120)))), widgets),
        )
    }
}
