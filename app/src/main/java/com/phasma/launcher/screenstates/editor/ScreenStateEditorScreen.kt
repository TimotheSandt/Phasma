package com.phasma.launcher.screenstates.editor

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.theme.LauncherStyle
import com.phasma.launcher.core.data.entity.LockScreenSuspendBehavior
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.phasma.launcher.core.calendar.CalendarInfo
import com.phasma.launcher.widgets.FieldValueType
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.LaunchedEffect
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.StateTrigger
import java.time.DayOfWeek

/**
 * Screen State editor (v0.5), full screen over the home: list of states, then the form of one.
 * Opened from the long-press menu of the home (« Screen States… »).
 */
@Composable
fun ScreenStatesEditorDialog(
    onDismiss: () -> Unit,
    viewModel: ScreenStateEditorViewModel = hiltViewModel(),
) {
    val editor = viewModel.editor
    val states by editor.states.collectAsStateWithLifecycle()
    val activeId by editor.activeId.collectAsStateWithLifecycle()
    val widgets by editor.widgets.collectAsStateWithLifecycle()
    val suggestions by editor.suggestions.collectAsStateWithLifecycle()
    val page by editor.page.collectAsStateWithLifecycle()
    val saving by editor.saving.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(viewModel) {
        editor.backToList()
        editor.refreshWidgets()
        editor.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                when (val current = page) {
                    EditorPage.List -> StateList(
                        states = states,
                        activeId = activeId,
                        widgets = widgets,
                        suggestions = suggestions,
                        onNew = editor::newState,
                        onEdit = editor::edit,
                        onDelete = editor::delete,
                        onActivate = editor::activateNow,
                        onDeactivate = editor::deactivate,
                        onSuggestion = editor::openSuggestion,
                        onClose = onDismiss,
                    )
                    is EditorPage.Edit -> {
                        BackHandler(onBack = editor::backToList)
                        StateForm(
                            page = current,
                            widgets = widgets,
                            loadCalendars = viewModel::calendars,
                            saving = saving,
                            onChange = editor::update,
                            onSave = editor::save,
                            onCancel = editor::backToList,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StateList(
    states: List<ScreenState>,
    activeId: String?,
    widgets: List<WidgetChoice>,
    suggestions: List<TriggerSuggestion>,
    onNew: () -> Unit,
    onEdit: (ScreenState) -> Unit,
    onDelete: (ScreenState) -> Unit,
    onActivate: (ScreenState) -> Unit,
    onDeactivate: () -> Unit,
    onSuggestion: (TriggerSuggestion) -> Unit,
    onClose: () -> Unit,
) {
    var toDelete by remember { mutableStateOf<ScreenState?>(null) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            EditorTopBar(title = "Screen States", onClose = onClose, closeLabel = "Fermer les Screen States")
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Un état remplace l'accueil par ses propres pages quand ses conditions sont remplies, ou quand vous " +
                        "l'activez. Le plus prioritaire gagne.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                suggestions.forEach { suggestion ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Proposé par « ${suggestion.widgetLabel} »", style = MaterialTheme.typography.labelLarge)
                            Text("« ${suggestion.form.name} » : ${suggestion.form.field} ${suggestion.form.operator.label} « ${suggestion.form.value} »")
                            FilledTonalButton(onClick = { onSuggestion(suggestion) }) { Text("Créer cet état") }
                        }
                    }
                }
                if (states.isEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Aucun état pour l'instant", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Créez-en un pour un match, le travail, le sport, la nuit…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                states.forEach { state ->
                    StateCard(
                        state = state,
                        active = state.id == activeId,
                        summary = ScreenStateForms.describe(state.trigger, widgets),
                        onEdit = { onEdit(state) },
                        onActivate = { onActivate(state) },
                        onDeactivate = onDeactivate,
                        onDelete = { toDelete = state },
                    )
                }
                Spacer(Modifier.height(96.dp)) // room for the button over the list
            }
        }
        ExtendedFloatingActionButton(
            onClick = onNew,
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text("Nouvel état") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    toDelete?.let { state ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Supprimer « ${state.name} » ?") },
            text = { Text("L'état et ses pages sont supprimés. Les apps restent dans le tiroir.") },
            confirmButton = {
                TextButton(onClick = { onDelete(state); toDelete = null }) { Text("Supprimer", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Annuler") } },
        )
    }
}

/** Top bar of the editor's screens: a close button and the [title]. */
@Composable
private fun EditorTopBar(title: String, onClose: () -> Unit, closeLabel: String, action: (@Composable () -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = closeLabel) }
        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

/**
 * One state of the list (P2-11 of the UI audit): the whole card opens it; its colour on the
 * left, its kind and priority as chips, a play button for a manual state, the rest in a menu.
 */
@Composable
private fun StateCard(
    state: ScreenState,
    active: Boolean,
    summary: String,
    onEdit: () -> Unit,
    onActivate: () -> Unit,
    onDeactivate: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val accent = Color(state.accentColor.toInt())
    Card(
        onClick = onEdit,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (active) accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(6.dp).fillMaxHeight().background(accent))
            Column(Modifier.weight(1f).padding(start = 14.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(state.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (active) StatusChip("Actif", accent)
                    StatusChip(if (state.trigger.isAutomatic) "Automatique" else "Manuel", MaterialTheme.colorScheme.outline)
                    StatusChip("Priorité ${state.priority}", MaterialTheme.colorScheme.outline)
                }
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(4.dp)) {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Actions de ${state.name}") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Modifier") }, leadingIcon = { Icon(Icons.Filled.Edit, null) }, onClick = { menu = false; onEdit() })
                        DropdownMenuItem(
                            text = { Text("Supprimer", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { menu = false; onDelete() },
                        )
                    }
                }
                when {
                    active -> TextButton(onClick = onDeactivate) { Text("Arrêter") }
                    state.trigger == StateTrigger.Manual -> IconButton(onClick = onActivate) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Activer ${state.name} maintenant", tint = accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier.border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
private fun StateForm(
    page: EditorPage.Edit,
    widgets: List<WidgetChoice>,
    loadCalendars: suspend () -> List<CalendarInfo>,
    saving: Boolean,
    onChange: (ScreenStateForm) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val form = page.form
    val errors = page.errors
    Column(Modifier.fillMaxSize()) {
    EditorTopBar(
        title = if (page.isNew) "Nouvel état" else "Modifier « ${form.base?.name ?: form.name} »",
        onClose = onCancel,
        closeLabel = "Annuler",
    )
    Column(
        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (errors.isNotEmpty()) {
            Text(
                "Corrigez ${errors.size} point(s) signalé(s) en rouge.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        form.invalidTrigger?.let {
            Text(
                "Le déclencheur enregistré est illisible ($it) : choisissez-en un, il sera remplacé à l'enregistrement.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        FormCard("Nom et couleur", "La couleur sert à son nom et à ses boutons.") {
            ErrorTextField(
                label = "Nom",
                value = form.name,
                onValueChange = { onChange(form.copy(name = it)) },
                error = errors[FormField.Name],
            )
            val color = form.accentColor ?: form.base?.accentColor ?: ScreenState(id = "", name = "").accentColor
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                STATE_COLORS.forEach { (value, label) ->
                    ColorSwatch(value, label, selected = value == color) { onChange(form.copy(accentColor = value)) }
                }
            }
        }

        FormCard("Style de l'interface", "Le style du launcher pendant que l'état s'affiche ; « Style global » garde celui des réglages.") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                FilterChip(selected = form.launcherStyle == null, onClick = { onChange(form.copy(launcherStyle = null)) }, label = { Text("Style global") })
                LauncherStyle.entries.forEach { style ->
                    FilterChip(selected = form.launcherStyle == style, onClick = { onChange(form.copy(launcherStyle = style)) }, label = { Text(style.label) })
                }
            }
        }

        FormCard("Quand s'active-t-il ?", TRIGGER_HELP.getValue(form.kind)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                TriggerKind.entries.forEach { kind ->
                    FilterChip(selected = form.kind == kind, onClick = { onChange(form.copy(kind = kind)) }, label = { Text(kind.label) })
                }
            }
            if (form.kind == TriggerKind.API || form.kind == TriggerKind.COMBINED) {
                ConditionEditor(
                    form.primary(ConditionKind.WIDGET), widgets,
                    errors[FormField.Widget], errors[FormField.Field], errors[FormField.Value],
                ) { onChange(form.withPrimary(it)) }
            }
            if (form.kind == TriggerKind.SCHEDULE || form.kind == TriggerKind.COMBINED) {
                ScheduleEditor(form.slots, errors::get) { onChange(form.copy(slots = it)) }
            }
            if (form.kind == TriggerKind.CALENDAR) {
                CalendarTriggerEditor(form.primary(ConditionKind.CALENDAR), errors[FormField.CalendarLead], loadCalendars) { onChange(form.withPrimary(it)) }
            }
            if (form.kind != TriggerKind.MANUAL) {
                ExtraConditions(form, widgets, errors, loadCalendars, onChange)
            }
        }

        FormCard("Priorité", "Quand plusieurs états sont prêts en même temps, le plus prioritaire s'affiche.") {
            ErrorTextField(
                label = "Priorité (${ScreenStateForms.MIN_PRIORITY} à ${ScreenStateForms.MAX_PRIORITY})",
                value = form.priority,
                onValueChange = { onChange(form.copy(priority = it)) },
                error = errors[FormField.Priority],
                keyboardType = KeyboardType.Number,
            )
        }
        errors[FormField.DisplayMode]?.let { ErrorText(it) }

        FormCard("Écran verrouillé quand l'état est suspendu", null) {
            RadioRow("Garder cet état", selected = form.lockScreenOnSuspend == LockScreenSuspendBehavior.KEEP_SCREEN_STATE) {
                onChange(form.copy(lockScreenOnSuspend = LockScreenSuspendBehavior.KEEP_SCREEN_STATE))
            }
            RadioRow("Revenir à l'état par défaut", selected = form.lockScreenOnSuspend == LockScreenSuspendBehavior.REVERT_TO_DEFAULT) {
                onChange(form.copy(lockScreenOnSuspend = LockScreenSuspendBehavior.REVERT_TO_DEFAULT))
            }
        }

        Text(
            "Widgets et apps : activez l'état, puis modifiez sa page comme une page d'accueil (appui long). " +
                "Les widgets s'y mettent à jour à leur propre rythme.",
            style = MaterialTheme.typography.bodySmall,
        )

        Spacer(Modifier.height(8.dp))
    }
    // Always visible (P2-10): no scrolling down to save.
    Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Annuler") }
            Button(onClick = onSave, enabled = !saving, modifier = Modifier.weight(1f)) { Text(if (saving) "Enregistrement…" else "Enregistrer") }
        }
    }
    }
}

/** The first condition's fields as a [ConditionForm], to share the editors with the added ones. */
private fun ScreenStateForm.primary(kind: ConditionKind) = ConditionForm(
    kind, widgetId, field, operator, value, slots, calendarKeyword, calendarLead, calendarAllDay, calendarIds,
)

private fun ScreenStateForm.withPrimary(c: ConditionForm) = copy(
    widgetId = c.widgetId, field = c.field, operator = c.operator, value = c.value, slots = c.slots,
    calendarKeyword = c.calendarKeyword, calendarLead = c.calendarLead, calendarAllDay = c.calendarAllDay, calendarIds = c.calendarIds,
)

/** Condition on a widget field: widget, field, then an input fitted to the field (T-101). */
@Composable
private fun ConditionEditor(
    c: ConditionForm,
    widgets: List<WidgetChoice>,
    widgetError: String?,
    fieldError: String?,
    valueError: String?,
    onChange: (ConditionForm) -> Unit,
) {
    val widget = widgets.firstOrNull { it.widgetId == c.widgetId }
    Picker(
        label = "Widget",
        current = widget?.label ?: if (c.widgetId.isBlank()) "Choisir…" else "Widget retiré",
        // Widgets without fields cannot carry a condition.
        options = widgets.filter { it.fields.isNotEmpty() || it.widgetId == c.widgetId }.map { it.widgetId to it.label },
        error = widgetError,
        onPick = { id -> onChange(c.copy(widgetId = id, field = if (id == c.widgetId) c.field else "", value = if (id == c.widgetId) c.value else "")) },
    )
    val field = widget?.fields?.firstOrNull { it.id == c.field }
    Picker(
        label = "Donnée",
        current = field?.label ?: c.field.ifBlank { "Choisir…" },
        options = widget?.fields.orEmpty().map { it.id to it.label },
        error = fieldError,
        onPick = { id ->
            val picked = widget?.fields?.firstOrNull { it.id == id }
            val (op, value) = ConditionInputs.defaults(picked?.type ?: FieldValueType.Text())
            onChange(c.copy(field = id, operator = op, value = value))
        },
    )
    if (field != null || c.field.isNotBlank()) ValueInput(field, c, valueError, onChange)
}

/** The value of a condition, as fits its field (T-101): switch, number with unit, list or text. */
@Composable
private fun ValueInput(field: FieldChoice?, c: ConditionForm, error: String?, onChange: (ConditionForm) -> Unit) {
    when (val type = field?.type ?: FieldValueType.Text()) {
        is FieldValueType.Bool -> {
            CheckRow("Quand « ${field?.label ?: c.field} » est vrai", checked = c.value != type.no) { checked ->
                onChange(c.copy(operator = ConditionOperator.EQ, value = if (checked) type.yes else type.no))
            }
            Text(
                if (c.value == type.no) "L'état s'active quand ce n'est pas le cas." else "Décochez pour l'inverse.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        is FieldValueType.Number -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Picker(
                label = "",
                current = ConditionInputs.numberLabel(c.operator),
                options = ConditionInputs.NUMBER_OPERATORS.map { it.name to ConditionInputs.numberLabel(it) },
                error = null,
                onPick = { name -> ConditionOperator.entries.firstOrNull { it.name == name }?.let { onChange(c.copy(operator = it)) } },
            )
            ErrorTextField(
                label = "Valeur" + if (type.unit.isNotEmpty()) " (${type.unit})" else "",
                value = c.value,
                onValueChange = { onChange(c.copy(value = it)) },
                error = error,
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal,
                fullWidth = false,
            )
        }
        is FieldValueType.Choice -> Picker(
            label = "Est égal à",
            current = c.value.ifBlank { "Choisir…" },
            options = (type.options + listOfNotNull(c.value.takeIf { it.isNotBlank() && it !in type.options })).map { it to it },
            error = error,
            onPick = { v -> onChange(c.copy(operator = ConditionOperator.EQ, value = v)) },
        )
        is FieldValueType.Text -> {
            Picker(
                label = "",
                current = c.operator.label,
                options = ConditionInputs.TEXT_OPERATORS.map { it.name to it.label },
                error = null,
                onPick = { name -> ConditionOperator.entries.firstOrNull { it.name == name }?.let { onChange(c.copy(operator = it)) } },
            )
            ErrorTextField(
                label = type.sample?.let { "Texte (valeur actuelle : $it)" } ?: "Texte",
                value = c.value,
                onValueChange = { onChange(c.copy(value = it)) },
                error = error,
            )
        }
    }
}

/** Weekly slots: days, start and end; [error] gives the message of a field. */
@Composable
private fun ScheduleEditor(slots: List<SlotForm>, error: (FormField) -> String?, onSlots: (List<SlotForm>) -> Unit) {
    Text("Créneaux (heure locale ; une fin avant le début passe minuit)", style = MaterialTheme.typography.labelLarge)
    slots.forEachIndexed { index, slot ->
        fun set(updated: SlotForm) = onSlots(slots.toMutableList().also { it[index] = updated })
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    DayOfWeek.entries.forEach { day ->
                        FilterChip(
                            selected = day in slot.days,
                            onClick = { set(slot.copy(days = if (day in slot.days) slot.days - day else slot.days + day)) },
                            label = { Text(ScreenStateForms.DAY_SHORT.getValue(day)) },
                        )
                    }
                }
                error(FormField.SlotDays(index))?.let { ErrorText(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErrorTextField("Début (HH:mm)", slot.start, { set(slot.copy(start = it)) }, error(FormField.SlotStart(index)), Modifier.weight(1f), fullWidth = false)
                    ErrorTextField("Fin (HH:mm)", slot.end, { set(slot.copy(end = it)) }, error(FormField.SlotEnd(index)), Modifier.weight(1f), fullWidth = false)
                }
                if (slots.size > 1) {
                    TextButton(onClick = { onSlots(slots.filterIndexed { i, _ -> i != index }) }) { Text("Retirer ce créneau") }
                }
            }
        }
    }
    error(FormField.Slots)?.let { ErrorText(it) }
    TextButton(onClick = { onSlots(slots + SlotForm()) }) { Text("Ajouter un créneau") }
}

/**
 * Conditions added after the first one (T-102), each in its own card, combined with « Toutes
 * (ET) » or « Au moins une (OU) ».
 */
@Composable
private fun ExtraConditions(
    form: ScreenStateForm,
    widgets: List<WidgetChoice>,
    errors: Map<FormField, String>,
    loadCalendars: suspend () -> List<CalendarInfo>,
    onChange: (ScreenStateForm) -> Unit,
) {
    if (form.extra.isNotEmpty()) {
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text("Combiner les conditions", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = form.allConditions, onClick = { onChange(form.copy(allConditions = true)) }, label = { Text("Toutes (ET)") })
            FilterChip(selected = !form.allConditions, onClick = { onChange(form.copy(allConditions = false)) }, label = { Text("Au moins une (OU)") })
        }
    }
    form.extra.forEachIndexed { index, c ->
        fun set(updated: ConditionForm) = onChange(form.copy(extra = form.extra.toMutableList().also { it[index] = updated }))
        Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (form.allConditions) "Et " else "Ou ") + "condition ${index + 2}",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { onChange(form.copy(extra = form.extra.filterIndexed { i, _ -> i != index })) }) { Text("Retirer") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ConditionKind.entries.forEach { kind ->
                        FilterChip(selected = c.kind == kind, onClick = { set(c.copy(kind = kind)) }, label = { Text(kind.label) })
                    }
                }
                when (c.kind) {
                    ConditionKind.WIDGET -> ConditionEditor(c, widgets, null, null, null, ::set)
                    ConditionKind.SCHEDULE -> ScheduleEditor(c.slots, { null }) { set(c.copy(slots = it)) }
                    ConditionKind.CALENDAR -> CalendarTriggerEditor(c, null, loadCalendars, ::set)
                }
                errors[FormField.Extra(index)]?.let { ErrorText(it) }
            }
        }
    }
    OutlinedButton(onClick = { onChange(form.copy(extra = form.extra + ConditionForm())) }) { Text("+ Ajouter une condition") }
}

/** One part of the form (T-82): a card with its [title] and a line of [help]. */
@Composable
private fun FormCard(title: String, help: String?, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            help?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            content()
        }
    }
}

@Composable
private fun ColorDot(color: Long, size: Dp) {
    Box(Modifier.size(size).background(Color(color.toInt()), CircleShape))
}

@Composable
private fun ColorSwatch(color: Long, label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .background(Color(color.toInt()), CircleShape)
            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
    )
}

/** Colours offered for a state (T-82): value and name read by TalkBack. */
private val STATE_COLORS = listOf(
    0xFFBB86FC to "Violet",
    0xFF2196F3 to "Bleu",
    0xFF00BFA5 to "Turquoise",
    0xFF4CAF50 to "Vert",
    0xFFFFC107 to "Jaune",
    0xFFFF7043 to "Orange",
    0xFFE53935 to "Rouge",
    0xFFEC407A to "Rose",
)

/** One line on what each kind of trigger does (T-82). */
private val TRIGGER_HELP = mapOf(
    TriggerKind.MANUAL to "Seulement quand vous l'activez (liste ci-dessus, ou « Changer d'état » sur sa page).",
    TriggerKind.API to "Quand un champ d'un widget remplit la condition (par exemple, un match commence).",
    TriggerKind.SCHEDULE to "Pendant les créneaux choisis, chaque semaine.",
    TriggerKind.COMBINED to "Pendant les créneaux, et seulement si la condition du widget est remplie.",
    TriggerKind.CALENDAR to "Pendant un événement de l'agenda du téléphone (réunion, cours, match…), dès qu'il commence.",
)

/**
 * Calendar condition (T-93): keywords, minutes before, all-day events, and the calendars counted
 * (T-103, « groupes »); asks the calendar permission.
 */
@Composable
private fun CalendarTriggerEditor(
    c: ConditionForm,
    leadError: String?,
    loadCalendars: suspend () -> List<CalendarInfo>,
    onChange: (ConditionForm) -> Unit,
) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED)
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var calendars by remember { mutableStateOf<List<CalendarInfo>>(emptyList()) }
    LaunchedEffect(granted) { if (granted) calendars = loadCalendars() }
    if (!granted) {
        Text("PHASMA doit pouvoir lire l'agenda du téléphone pour ce déclencheur.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { request.launch(Manifest.permission.READ_CALENDAR) }) { Text("Autoriser l'agenda") }
    }
    if (calendars.isNotEmpty()) {
        Text("Agendas (aucun coché : tous)", style = MaterialTheme.typography.labelLarge)
        calendars.forEach { cal ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(Color(cal.color), CircleShape))
                CheckRow(
                    cal.name + if (cal.account.isNotBlank() && cal.account != cal.name) "  ·  ${cal.account}" else "",
                    checked = cal.id in c.calendarIds,
                ) { checked -> onChange(c.copy(calendarIds = if (checked) c.calendarIds + cal.id else c.calendarIds - cal.id)) }
            }
        }
    }
    ErrorTextField(
        label = "Mots dans le titre ou le lieu (vide : tout événement)",
        value = c.calendarKeyword,
        onValueChange = { onChange(c.copy(calendarKeyword = it)) },
        error = null,
    )
    Text("Plusieurs mots séparés par des virgules : l'un d'eux suffit (ex. réunion, cours).", style = MaterialTheme.typography.bodySmall)
    ErrorTextField(
        label = "Minutes avant le début",
        value = c.calendarLead,
        onValueChange = { onChange(c.copy(calendarLead = it)) },
        error = leadError,
        keyboardType = KeyboardType.Number,
    )
    CheckRow("Compter les événements « toute la journée »", checked = c.calendarAllDay) { onChange(c.copy(calendarAllDay = it)) }
}

@Composable
private fun ErrorText(message: String) {
    Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ErrorTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    fullWidth: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = if (fullWidth) modifier.fillMaxWidth() else modifier,
    )
}

@Composable
private fun RadioRow(label: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 2.dp),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Text(
            label,
            modifier = Modifier.padding(start = 8.dp),
            color = if (enabled) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f),
        )
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, modifier: Modifier = Modifier, fullWidth: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = (if (fullWidth) modifier.fillMaxWidth() else modifier).toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(label, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun Picker(
    label: String,
    current: String,
    options: List<Pair<String, String>>,
    error: String?,
    onPick: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Column {
        if (label.isNotEmpty()) Text(label, style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick = { open = true }, enabled = options.isNotEmpty()) { Text(current) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (id, text) ->
                    DropdownMenuItem(text = { Text(text) }, onClick = { onPick(id); open = false })
                }
            }
        }
        error?.let { ErrorText(it) }
    }
}
