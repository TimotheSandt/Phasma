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
import com.phasma.launcher.core.data.entity.LockScreenSuspendBehavior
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
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Screen States", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Fermer") }
        }
        Text(
            "Un Screen State remplace l'accueil par sa propre page quand son déclencheur est rempli (ou quand " +
                "vous l'activez), avec à sa gauche une page à son nom. La plus haute priorité gagne. Ses widgets et ses " +
                "apps se posent sur sa page, comme sur une page d'accueil.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(onClick = onNew) { Text("Nouvel état") }

        suggestions.forEach { suggestion ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Proposé par le widget « ${suggestion.widgetLabel} »", style = MaterialTheme.typography.labelMedium)
                    Text("État « ${suggestion.form.name} » : ${suggestion.form.field} ${suggestion.form.operator.label} « ${suggestion.form.value} »")
                    TextButton(onClick = { onSuggestion(suggestion) }) { Text("Créer cet état") }
                }
            }
        }

        if (states.isEmpty()) {
            Text("Aucun état pour l'instant.", style = MaterialTheme.typography.bodyMedium)
        }
        states.forEach { state ->
            val active = state.id == activeId
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ColorDot(state.accentColor, 14.dp)
                        Text(
                            state.name,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(start = 8.dp).weight(1f),
                        )
                        if (active) Text("Actif", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    }
                    Text(
                        "${ScreenStateForms.describe(state.trigger, widgets)} · priorité ${state.priority}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        when {
                            active -> TextButton(onClick = onDeactivate) { Text("Désactiver") }
                            state.trigger == StateTrigger.Manual ->
                                TextButton(onClick = { onActivate(state) }) { Text("Activer maintenant") }
                        }
                        TextButton(onClick = { onEdit(state) }) { Text("Modifier") }
                        TextButton(onClick = { toDelete = state }) { Text("Supprimer") }
                    }
                }
            }
        }
    }

    toDelete?.let { state ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Supprimer « ${state.name} » ?") },
            text = { Text("L'état, sa page et sa page suspendue éventuelle sont supprimés. Les apps restent dans le tiroir.") },
            confirmButton = {
                TextButton(onClick = { onDelete(state); toDelete = null }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun StateForm(
    page: EditorPage.Edit,
    widgets: List<WidgetChoice>,
    saving: Boolean,
    onChange: (ScreenStateForm) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val form = page.form
    val errors = page.errors
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(if (page.isNew) "Nouvel état" else "Modifier « ${form.base?.name ?: form.name} »", style = MaterialTheme.typography.headlineSmall)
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

        FormCard("Quand s'active-t-il ?", TRIGGER_HELP.getValue(form.kind)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                TriggerKind.entries.forEach { kind ->
                    FilterChip(selected = form.kind == kind, onClick = { onChange(form.copy(kind = kind)) }, label = { Text(kind.label) })
                }
            }
            if (form.kind == TriggerKind.API || form.kind == TriggerKind.COMBINED) {
                ConditionEditor(form, widgets, errors, onChange)
            }
            if (form.kind == TriggerKind.SCHEDULE || form.kind == TriggerKind.COMBINED) {
                ScheduleEditor(form, errors, onChange)
            }
            if (form.kind == TriggerKind.CALENDAR) {
                CalendarTriggerEditor(form, errors, onChange)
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

        HorizontalDivider()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCancel) { Text("Annuler") }
            Button(onClick = onSave, enabled = !saving) { Text(if (saving) "Enregistrement…" else "Enregistrer") }
        }
        Spacer(Modifier.padding(bottom = 24.dp))
    }
}

@Composable
private fun ConditionEditor(
    form: ScreenStateForm,
    widgets: List<WidgetChoice>,
    errors: Map<FormField, String>,
    onChange: (ScreenStateForm) -> Unit,
) {
    val widget = widgets.firstOrNull { it.widgetId == form.widgetId }
    Picker(
        label = "Widget",
        current = widget?.label ?: if (form.widgetId.isBlank()) "Choisir…" else "Widget retiré",
        // Widgets without fields (official widgets, T-74) cannot carry a condition.
        options = widgets.filter { it.fields.isNotEmpty() || it.widgetId == form.widgetId }.map { it.widgetId to it.label },
        error = errors[FormField.Widget],
        onPick = { id -> onChange(form.copy(widgetId = id, field = if (id == form.widgetId) form.field else "")) },
    )
    Picker(
        label = "Champ",
        current = widget?.fields?.firstOrNull { it.id == form.field }?.label ?: form.field.ifBlank { "Choisir…" },
        options = widget?.fields.orEmpty().map { it.id to "${it.label} (${it.id})" },
        error = errors[FormField.Field],
        onPick = { id -> onChange(form.copy(field = id)) },
    )
    Picker(
        label = "Opérateur",
        current = form.operator.label,
        options = ConditionOperator.entries.map { it.name to it.label },
        error = null,
        onPick = { name -> ConditionOperator.entries.firstOrNull { it.name == name }?.let { onChange(form.copy(operator = it)) } },
    )
    ErrorTextField(
        label = "Valeur",
        value = form.value,
        onValueChange = { onChange(form.copy(value = it)) },
        error = errors[FormField.Value],
    )
}

@Composable
private fun ScheduleEditor(form: ScreenStateForm, errors: Map<FormField, String>, onChange: (ScreenStateForm) -> Unit) {
    Text("Créneaux (heure locale ; une fin avant le début passe minuit)", style = MaterialTheme.typography.labelLarge)
    form.slots.forEachIndexed { index, slot ->
        fun set(updated: SlotForm) = onChange(form.copy(slots = form.slots.toMutableList().also { it[index] = updated }))
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(8.dp)) {
                DayOfWeek.entries.chunked(4).forEach { row ->
                    Row {
                        row.forEach { day ->
                            CheckRow(ScreenStateForms.DAY_SHORT.getValue(day), checked = day in slot.days, modifier = Modifier.width(80.dp), fullWidth = false) { checked ->
                                set(slot.copy(days = if (checked) slot.days + day else slot.days - day))
                            }
                        }
                    }
                }
                errors[FormField.SlotDays(index)]?.let { ErrorText(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErrorTextField("Début", slot.start, { set(slot.copy(start = it)) }, errors[FormField.SlotStart(index)], Modifier.weight(1f), fullWidth = false)
                    ErrorTextField("Fin", slot.end, { set(slot.copy(end = it)) }, errors[FormField.SlotEnd(index)], Modifier.weight(1f), fullWidth = false)
                }
                if (form.slots.size > 1) {
                    TextButton(onClick = { onChange(form.copy(slots = form.slots.filterIndexed { i, _ -> i != index })) }) {
                        Text("Retirer ce créneau")
                    }
                }
            }
        }
    }
    errors[FormField.Slots]?.let { ErrorText(it) }
    TextButton(onClick = { onChange(form.copy(slots = form.slots + SlotForm())) }) { Text("Ajouter un créneau") }
}

/** One part of the form (T-82): a card with its [title] and a line of [help]. */
@Composable
private fun FormCard(title: String, help: String?, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            help?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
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

/** Calendar trigger (T-93): keywords, minutes before, all-day events; asks the calendar permission. */
@Composable
private fun CalendarTriggerEditor(form: ScreenStateForm, errors: Map<FormField, String>, onChange: (ScreenStateForm) -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED)
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    if (!granted) {
        Text("PHASMA doit pouvoir lire l'agenda du téléphone pour ce déclencheur.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { request.launch(Manifest.permission.READ_CALENDAR) }) { Text("Autoriser l'agenda") }
    }
    ErrorTextField(
        label = "Mots dans le titre ou le lieu (vide : tout événement)",
        value = form.calendarKeyword,
        onValueChange = { onChange(form.copy(calendarKeyword = it)) },
        error = null,
    )
    Text("Plusieurs mots séparés par des virgules : l'un d'eux suffit (ex. réunion, cours).", style = MaterialTheme.typography.bodySmall)
    ErrorTextField(
        label = "Minutes avant le début",
        value = form.calendarLead,
        onValueChange = { onChange(form.copy(calendarLead = it)) },
        error = errors[FormField.CalendarLead],
        keyboardType = KeyboardType.Number,
    )
    CheckRow("Compter les événements « toute la journée »", checked = form.calendarAllDay) { onChange(form.copy(calendarAllDay = it)) }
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
        Text(label, style = MaterialTheme.typography.labelLarge)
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
