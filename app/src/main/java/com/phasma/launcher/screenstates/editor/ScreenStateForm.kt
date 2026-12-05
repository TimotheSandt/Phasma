package com.phasma.launcher.screenstates.editor

import com.phasma.launcher.core.theme.LauncherStyle
import com.phasma.launcher.core.data.entity.DisplayMode
import com.phasma.launcher.core.data.entity.LockScreenSuspendBehavior
import com.phasma.launcher.screenstates.ApiCondition
import com.phasma.launcher.screenstates.CalendarCondition
import com.phasma.launcher.screenstates.Schedule
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.StateTrigger
import com.phasma.launcher.screenstates.TimeSlot
import com.phasma.launcher.widgets.FieldValueType
import java.time.DayOfWeek
import java.util.Locale

/** Trigger kinds offered by the editor (spec 01 §2.5). */
enum class TriggerKind(val label: String) {
    MANUAL("Manuel"),
    API("Condition sur un widget"),
    SCHEDULE("Planning"),
    COMBINED("Planning + condition"),
    CALENDAR("Agenda"),
}

/** Kind of an additional condition (T-102). */
enum class ConditionKind(val label: String) {
    WIDGET("Widget"),
    SCHEDULE("Planning"),
    CALENDAR("Agenda"),
}

/** One additional condition as typed (T-102): the fields of its [kind] only are used. */
data class ConditionForm(
    val kind: ConditionKind = ConditionKind.WIDGET,
    val widgetId: String = "",
    val field: String = "",
    val operator: ConditionOperator = ConditionOperator.EQ,
    val value: String = "",
    val slots: List<SlotForm> = listOf(SlotForm()),
    val calendarKeyword: String = "",
    val calendarLead: String = "0",
    val calendarAllDay: Boolean = false,
    val calendarIds: Set<Long> = emptySet(),
)

/** Operators of [ApiCondition], with their label. */
enum class ConditionOperator(val code: String, val label: String) {
    EQ("eq", "égal à"),
    GT("gt", "supérieur à"),
    LT("lt", "inférieur à"),
    CONTAINS("contains", "contient");

    companion object {
        fun of(code: String): ConditionOperator? = entries.firstOrNull { it.code == code }
    }
}

/** A JSON widget the condition can read, and its fields (id → label), as the editor lists them. */
data class WidgetChoice(
    val widgetId: String,
    val label: String,
    val fields: List<FieldChoice>,
)

/** A field a condition can read, with its kind of value (T-101) to offer the right input. */
data class FieldChoice(val id: String, val label: String, val type: FieldValueType = FieldValueType.Text())

/** One weekly slot as typed: days and `HH:mm` texts. */
data class SlotForm(
    val days: Set<DayOfWeek> = emptySet(),
    val start: String = "",
    val end: String = "",
)

/** The fields of the form that can carry an error message. */
sealed interface FormField {
    data object Name : FormField
    data object Priority : FormField
    data object Widget : FormField
    data object Field : FormField
    data object Value : FormField
    data object Slots : FormField
    data class SlotDays(val index: Int) : FormField
    data class SlotStart(val index: Int) : FormField
    data class SlotEnd(val index: Int) : FormField
    data object DisplayMode : FormField
    data object CalendarLead : FormField
    /** An additional condition (T-102): one message for the whole card. */
    data class Extra(val index: Int) : FormField
}

/**
 * Everything the Screen State editor edits, as typed (texts stay texts until [ScreenStateForms.validate]).
 * [base] is the state being edited (null for a new one): its other settings (wallpaper, colour,
 * pages) are kept as they are. [invalidTrigger] is set when the stored trigger could not be read.
 */
data class ScreenStateForm(
    val id: String? = null,
    val name: String = "",
    val kind: TriggerKind = TriggerKind.MANUAL,
    val widgetId: String = "",
    val field: String = "",
    val operator: ConditionOperator = ConditionOperator.EQ,
    val value: String = "",
    val slots: List<SlotForm> = listOf(SlotForm()),
    /** Calendar trigger (T-93): keywords, minutes before the event, all-day events included. */
    val calendarKeyword: String = "",
    val calendarLead: String = "0",
    val calendarAllDay: Boolean = false,
    /** Calendars of the agenda condition (T-103); empty = all. */
    val calendarIds: Set<Long> = emptySet(),
    /** Conditions added after the first one (T-102), combined with it by [allConditions]. */
    val extra: List<ConditionForm> = emptyList(),
    /** True: every condition (ET); false: at least one (OU). */
    val allConditions: Boolean = true,
    val priority: String = "0",
    /** Widgets chosen before T-82 ("Widgets affichés", no longer edited): kept as they were. */
    val widgetIds: Set<String> = emptySet(),
    val displayMode: DisplayMode = DisplayMode.FULL_REPLACE,
    /** Colour of the state (name page, buttons, T-82); null keeps [base]'s, or the default for a new state. */
    val accentColor: Long? = null,
    val lockScreenOnSuspend: LockScreenSuspendBehavior = LockScreenSuspendBehavior.REVERT_TO_DEFAULT,
    /** Look of the launcher while the state is shown (T-110); null: the global style. */
    val launcherStyle: LauncherStyle? = null,
    val base: ScreenState? = null,
    val invalidTrigger: String? = null,
)

sealed interface FormResult {
    data class Valid(val state: ScreenState) : FormResult

    /** One message per field in error, in the form's order. */
    data class Invalid(val errors: Map<FormField, String>) : FormResult
}

/**
 * Pure rules of the Screen State editor: form ↔ [ScreenState] / [StateTrigger], validation with
 * messages in French, and the state proposed from a JSON widget's `screenStateTrigger`.
 */
object ScreenStateForms {

    const val MAX_NAME_LENGTH = 40
    const val MIN_PRIORITY = 0
    const val MAX_PRIORITY = 100

    private val TIME = Regex("""^(\d{1,2}):(\d{2})$""")

    /** Form for editing [state]; widgets that no longer exist are dropped from its list. */
    fun fromState(state: ScreenState, knownWidgetIds: Set<String>): ScreenStateForm {
        val base = ScreenStateForm(
            id = state.id,
            name = state.name,
            priority = state.priority.toString(),
            widgetIds = state.widgetIds.filterTo(LinkedHashSet()) { it in knownWidgetIds },
            displayMode = state.displayMode,
            lockScreenOnSuspend = state.lockScreenOnSuspend,
            accentColor = state.accentColor,
            launcherStyle = state.launcherStyle,
            base = state,
        )
        val trigger = state.trigger
        if (trigger is StateTrigger.Conditions) {
            val first = fromTrigger(base, trigger.parts.first())
            val more = trigger.parts.drop(1).flatMap(::conditionForms)
            return first.copy(extra = more, allConditions = trigger.all)
        }
        return fromTrigger(base, trigger)
    }

    private fun fromTrigger(base: ScreenStateForm, trigger: StateTrigger): ScreenStateForm =
        when (trigger) {
            StateTrigger.Manual -> base
            is StateTrigger.Api -> base.withCondition(trigger.condition).copy(kind = TriggerKind.API)
            is StateTrigger.Scheduled -> base.copy(kind = TriggerKind.SCHEDULE, slots = trigger.schedule.toForms())
            is StateTrigger.Combined -> base.withCondition(trigger.condition)
                .copy(kind = TriggerKind.COMBINED, slots = trigger.schedule.toForms())
            is StateTrigger.Calendar -> base.copy(
                kind = TriggerKind.CALENDAR,
                calendarKeyword = trigger.condition.keyword,
                calendarLead = trigger.condition.leadMinutes.toString(),
                calendarAllDay = trigger.condition.includeAllDay,
                calendarIds = trigger.condition.calendarIds,
            )
            is StateTrigger.Invalid -> base.copy(invalidTrigger = trigger.reason)
            is StateTrigger.Conditions -> base.copy(invalidTrigger = "conditions imbriquées")
        }

    /** Additional condition cards of a stored part (a « Planning + condition » gives two cards). */
    private fun conditionForms(part: StateTrigger): List<ConditionForm> = when (part) {
        is StateTrigger.Api -> listOf(part.condition.toForm())
        is StateTrigger.Scheduled -> listOf(ConditionForm(ConditionKind.SCHEDULE, slots = part.schedule.toForms()))
        is StateTrigger.Combined -> listOf(ConditionForm(ConditionKind.SCHEDULE, slots = part.schedule.toForms()), part.condition.toForm())
        is StateTrigger.Calendar -> listOf(
            ConditionForm(
                ConditionKind.CALENDAR,
                calendarKeyword = part.condition.keyword,
                calendarLead = part.condition.leadMinutes.toString(),
                calendarAllDay = part.condition.includeAllDay,
                calendarIds = part.condition.calendarIds,
            ),
        )
        else -> emptyList()
    }

    private fun ApiCondition.toForm() = ConditionForm(
        ConditionKind.WIDGET, widgetId, field, ConditionOperator.of(operator) ?: ConditionOperator.EQ, value,
    )

    /** The additional condition [c] as a one-condition form, to reuse the checks of the first one. */
    private fun asForm(c: ConditionForm) = ScreenStateForm(
        name = "x",
        kind = when (c.kind) {
            ConditionKind.WIDGET -> TriggerKind.API
            ConditionKind.SCHEDULE -> TriggerKind.SCHEDULE
            ConditionKind.CALENDAR -> TriggerKind.CALENDAR
        },
        widgetId = c.widgetId, field = c.field, operator = c.operator, value = c.value, slots = c.slots,
        calendarKeyword = c.calendarKeyword, calendarLead = c.calendarLead, calendarAllDay = c.calendarAllDay, calendarIds = c.calendarIds,
    )

    /** Trigger of the form, or null if it is not valid (see [validate]). */
    fun toTrigger(form: ScreenStateForm, widgets: List<WidgetChoice>): StateTrigger? =
        (validate(form, widgets, newId = { "" }) as? FormResult.Valid)?.state?.trigger

    /**
     * Checks [form] against the JSON widgets that exist ([widgets]) and builds the state to save.
     * [newId] gives the id of a new state.
     */
    fun validate(form: ScreenStateForm, widgets: List<WidgetChoice>, newId: () -> String): FormResult {
        val errors = linkedMapOf<FormField, String>()
        val name = form.name.trim()
        when {
            name.isEmpty() -> errors[FormField.Name] = "Donnez un nom à l'état"
            name.length > MAX_NAME_LENGTH -> errors[FormField.Name] = "Nom trop long ($MAX_NAME_LENGTH caractères au plus)"
        }
        val priority = form.priority.trim().toIntOrNull()
        if (priority == null || priority !in MIN_PRIORITY..MAX_PRIORITY) {
            errors[FormField.Priority] = "La priorité est un nombre entier de $MIN_PRIORITY à $MAX_PRIORITY"
        }

        val needsCondition = form.kind == TriggerKind.API || form.kind == TriggerKind.COMBINED
        val needsSchedule = form.kind == TriggerKind.SCHEDULE || form.kind == TriggerKind.COMBINED
        val condition = if (needsCondition) condition(form, widgets, errors) else null
        val schedule = if (needsSchedule) schedule(form.slots, errors) else null
        val calendar = if (form.kind == TriggerKind.CALENDAR) calendar(form, errors) else null

        if (form.displayMode != DisplayMode.FULL_REPLACE) {
            errors[FormField.DisplayMode] = "Le mode « page à gauche » n'est pas encore disponible"
        }
        // T-82: the widgets chosen before are no longer edited; one removed meanwhile is dropped below.

        // T-102: the additional conditions, each checked as a one-condition form.
        val extraParts = if (form.kind == TriggerKind.MANUAL) emptyList() else form.extra.mapIndexedNotNull { i, c ->
            when (val r = validate(asForm(c), widgets, newId)) {
                is FormResult.Valid -> r.state.trigger
                is FormResult.Invalid -> {
                    errors[FormField.Extra(i)] = r.errors.values.first()
                    null
                }
            }
        }

        if (errors.isNotEmpty()) return FormResult.Invalid(errors)
        val first = when (form.kind) {
            TriggerKind.MANUAL -> StateTrigger.Manual
            TriggerKind.API -> StateTrigger.Api(condition!!)
            TriggerKind.SCHEDULE -> StateTrigger.Scheduled(schedule!!)
            TriggerKind.COMBINED -> StateTrigger.Combined(schedule!!, condition!!)
            TriggerKind.CALENDAR -> StateTrigger.Calendar(calendar!!)
        }
        val trigger = if (extraParts.isEmpty()) first else StateTrigger.Conditions(form.allConditions, listOf(first) + extraParts)
        val base = form.base ?: ScreenState(id = form.id ?: newId(), name = name)
        return FormResult.Valid(
            base.copy(
                id = form.id ?: base.id,
                name = name,
                trigger = trigger,
                priority = priority!!,
                displayMode = form.displayMode,
                lockScreenOnSuspend = form.lockScreenOnSuspend,
                accentColor = form.accentColor ?: base.accentColor,
                launcherStyle = form.launcherStyle,
                // Kept in the order of the widget list, the order the home shows them.
                widgetIds = widgets.map { it.widgetId }.filter { it in form.widgetIds },
            ),
        )
    }

    /**
     * Form proposed for a widget's `screenStateTrigger` ([stateId] + condition, T-36): a state with
     * the same id, named after it, with the condition bound to [widgetId] and that widget shown.
     */
    fun fromWidgetTrigger(
        stateId: String,
        widgetId: String,
        field: String,
        operator: String,
        value: String,
    ): ScreenStateForm = ScreenStateForm(
        id = stateId,
        name = stateId.take(MAX_NAME_LENGTH),
        kind = TriggerKind.API,
        widgetId = widgetId,
        field = field,
        operator = ConditionOperator.of(operator) ?: ConditionOperator.EQ,
        value = value,
        widgetIds = setOf(widgetId),
    )

    /** `HH:mm` (or `H:mm`) to minutes since midnight; null if it is not a time. */
    fun parseTime(text: String): Int? {
        val match = TIME.matchEntire(text.trim()) ?: return null
        val (h, m) = match.destructured
        val hours = h.toInt()
        val minutes = m.toInt()
        if (hours > 23 || minutes > 59) return null
        return hours * 60 + minutes
    }

    fun formatTime(minutes: Int): String = String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60)

    /** One line describing [trigger] for the list of states. */
    fun describe(trigger: StateTrigger, widgets: List<WidgetChoice>): String = when (trigger) {
        StateTrigger.Manual -> "Manuel"
        is StateTrigger.Api -> describe(trigger.condition, widgets)
        is StateTrigger.Scheduled -> describe(trigger.schedule)
        is StateTrigger.Combined -> "${describe(trigger.schedule)}, si ${describe(trigger.condition, widgets)}"
        is StateTrigger.Calendar -> describe(trigger.condition)
        is StateTrigger.Conditions -> trigger.parts.joinToString(if (trigger.all) " ; et " else " ; ou ") { describe(it, widgets) }
        is StateTrigger.Invalid -> "Déclencheur illisible"
    }

    private fun describe(c: CalendarCondition): String {
        val what = if (c.keyword.isBlank()) "un événement de l'agenda" else "un événement « ${c.keyword.trim()} »"
        val calendars = if (c.calendarIds.isEmpty()) "" else " (${c.calendarIds.size} agenda${if (c.calendarIds.size > 1) "s" else ""})"
        val lead = if (c.leadMinutes > 0) " (${c.leadMinutes} min avant)" else ""
        return "Pendant $what$calendars$lead"
    }

    private fun describe(condition: ApiCondition, widgets: List<WidgetChoice>): String {
        val widget = widgets.firstOrNull { it.widgetId == condition.widgetId }
        val field = widget?.fields?.firstOrNull { it.id == condition.field }?.label ?: condition.field
        val operator = ConditionOperator.of(condition.operator)?.label ?: condition.operator
        return "${widget?.label ?: "widget retiré"} : $field $operator « ${condition.value} »"
    }

    private fun describe(schedule: Schedule): String = schedule.slots.joinToString(" ; ") { slot ->
        val days = slot.days.sorted().joinToString(" ") { DAY_SHORT.getValue(it) }
        "$days ${formatTime(slot.startMinute)}–${formatTime(slot.endMinute)}"
    }

    val DAY_SHORT: Map<DayOfWeek, String> = mapOf(
        DayOfWeek.MONDAY to "lun", DayOfWeek.TUESDAY to "mar", DayOfWeek.WEDNESDAY to "mer",
        DayOfWeek.THURSDAY to "jeu", DayOfWeek.FRIDAY to "ven", DayOfWeek.SATURDAY to "sam",
        DayOfWeek.SUNDAY to "dim",
    )

    private fun condition(form: ScreenStateForm, widgets: List<WidgetChoice>, errors: MutableMap<FormField, String>): ApiCondition? {
        val widget = widgets.firstOrNull { it.widgetId == form.widgetId }
        if (widget == null) {
            errors[FormField.Widget] =
                if (widgets.isEmpty()) "Aucun widget JSON sur l'accueil : importez-en un d'abord" else "Choisissez un widget"
            return null
        }
        if (widget.fields.none { it.id == form.field }) {
            errors[FormField.Field] = if (form.field.isBlank()) "Choisissez un champ du widget" else "Ce widget n'a pas de champ « ${form.field} »"
            return null
        }
        val value = form.value.trim()
        when {
            value.isEmpty() -> errors[FormField.Value] = "Indiquez la valeur à comparer"
            (form.operator == ConditionOperator.GT || form.operator == ConditionOperator.LT) && value.replace(',', '.').toDoubleOrNull() == null ->
                errors[FormField.Value] = "« ${form.operator.label} » compare des nombres : indiquez un nombre (ex. 12.5)"
        }
        if (errors.containsKey(FormField.Value)) return null
        val stored = if (form.operator == ConditionOperator.GT || form.operator == ConditionOperator.LT) value.replace(',', '.') else value
        return ApiCondition(widget.widgetId, form.field, form.operator.code, stored)
    }

    private fun calendar(form: ScreenStateForm, errors: MutableMap<FormField, String>): CalendarCondition? {
        val lead = form.calendarLead.trim().ifEmpty { "0" }.toIntOrNull()
        if (lead == null || lead !in 0..CalendarCondition.MAX_LEAD_MINUTES) {
            errors[FormField.CalendarLead] = "Minutes avant l'événement : un nombre de 0 à ${CalendarCondition.MAX_LEAD_MINUTES}"
            return null
        }
        return CalendarCondition(form.calendarKeyword.trim(), lead, form.calendarAllDay, form.calendarIds)
    }

    private fun schedule(slots: List<SlotForm>, errors: MutableMap<FormField, String>): Schedule? {
        if (slots.isEmpty()) {
            errors[FormField.Slots] = "Ajoutez au moins un créneau"
            return null
        }
        val result = mutableListOf<TimeSlot>()
        slots.forEachIndexed { index, slot ->
            val start = parseTime(slot.start)
            val end = parseTime(slot.end)
            if (slot.days.isEmpty()) errors[FormField.SlotDays(index)] = "Choisissez au moins un jour"
            if (start == null) errors[FormField.SlotStart(index)] = "Heure de début au format HH:mm (ex. 13:30)"
            if (end == null) errors[FormField.SlotEnd(index)] = "Heure de fin au format HH:mm (ex. 16:00)"
            if (slot.days.isNotEmpty() && start != null && end != null) result += TimeSlot(slot.days, start, end)
        }
        return if (result.size == slots.size) Schedule(result) else null
    }

    private fun ScreenStateForm.withCondition(condition: ApiCondition) = copy(
        widgetId = condition.widgetId,
        field = condition.field,
        operator = ConditionOperator.of(condition.operator) ?: ConditionOperator.EQ,
        value = condition.value,
    )

    private fun Schedule.toForms(): List<SlotForm> =
        slots.map { SlotForm(it.days, formatTime(it.startMinute), formatTime(it.endMinute)) }.ifEmpty { listOf(SlotForm()) }
}

/** Inputs of a condition value by kind of field (T-101). Pure. */
object ConditionInputs {
    val NUMBER_OPERATORS = listOf(ConditionOperator.GT, ConditionOperator.LT, ConditionOperator.EQ)
    val TEXT_OPERATORS = listOf(ConditionOperator.EQ, ConditionOperator.CONTAINS)

    fun numberLabel(op: ConditionOperator): String = when (op) {
        ConditionOperator.GT -> "plus de"
        ConditionOperator.LT -> "moins de"
        ConditionOperator.EQ -> "égal à"
        ConditionOperator.CONTAINS -> op.label
    }

    /** Operator and value set when a field of [type] is picked: no value to guess for a switch or a list. */
    fun defaults(type: FieldValueType): Pair<ConditionOperator, String> = when (type) {
        is FieldValueType.Bool -> ConditionOperator.EQ to type.yes
        is FieldValueType.Number -> ConditionOperator.GT to ""
        is FieldValueType.Choice -> ConditionOperator.EQ to type.options.firstOrNull().orEmpty()
        is FieldValueType.Text -> ConditionOperator.EQ to ""
    }
}
