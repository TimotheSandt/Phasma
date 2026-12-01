package com.phasma.launcher.screenstates.editor

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.data.entity.DisplayMode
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
            "Un Screen State remplace l'accueil quand son déclencheur est rempli (ou quand vous l'activez). " +
                "La plus haute priorité gagne.",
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
                    Text(
                        if (active) "${state.name} · actif" else state.name,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "${ScreenStateForms.describe(state.trigger, widgets)} · priorité ${state.priority} · " +
                            "${state.widgetIds.size} widget(s)",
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
            text = { Text("L'état et sa page suspendue éventuelle sont supprimés. Les widgets restent sur l'accueil.") },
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

        ErrorTextField(
            label = "Nom",
            value = form.name,
            onValueChange = { onChange(form.copy(name = it)) },
            error = errors[FormField.Name],
        )

        Section("Déclencheur")
        TriggerKind.entries.forEach { kind ->
            RadioRow(kind.label, selected = form.kind == kind) { onChange(form.copy(kind = kind)) }
        }
        if (form.kind == TriggerKind.API || form.kind == TriggerKind.COMBINED) {
            ConditionEditor(form, widgets, errors, onChange)
        }
        if (form.kind == TriggerKind.SCHEDULE || form.kind == TriggerKind.COMBINED) {
            ScheduleEditor(form, errors, onChange)
        }

        Section("Priorité")
        ErrorTextField(
            label = "Priorité (${ScreenStateForms.MIN_PRIORITY} à ${ScreenStateForms.MAX_PRIORITY}, la plus haute gagne)",
            value = form.priority,
            onValueChange = { onChange(form.copy(priority = it)) },
            error = errors[FormField.Priority],
            keyboardType = KeyboardType.Number,
        )

        Section("Widgets affichés")
        if (widgets.isEmpty()) {
            Text("Aucun widget JSON ni widget PHASMA sur l'accueil (« Importer un widget JSON » ou « Ajouter un widget »).", style = MaterialTheme.typography.bodySmall)
        }
        widgets.forEach { widget ->
            CheckRow(widget.label, checked = widget.widgetId in form.widgetIds) { checked ->
                onChange(form.copy(widgetIds = if (checked) form.widgetIds + widget.widgetId else form.widgetIds - widget.widgetId))
            }
        }
        errors[FormField.Widgets]?.let { ErrorText(it) }

        Section("Affichage")
        RadioRow("Remplacer l'accueil", selected = form.displayMode == DisplayMode.FULL_REPLACE) {
            onChange(form.copy(displayMode = DisplayMode.FULL_REPLACE))
        }
        RadioRow("Page à gauche (bientôt)", selected = form.displayMode == DisplayMode.OVERLAY_LEFT, enabled = false) {}
        errors[FormField.DisplayMode]?.let { ErrorText(it) }

        Section("Écran verrouillé quand l'état est suspendu")
        RadioRow("Garder cet état", selected = form.lockScreenOnSuspend == LockScreenSuspendBehavior.KEEP_SCREEN_STATE) {
            onChange(form.copy(lockScreenOnSuspend = LockScreenSuspendBehavior.KEEP_SCREEN_STATE))
        }
        RadioRow("Revenir à l'état par défaut", selected = form.lockScreenOnSuspend == LockScreenSuspendBehavior.REVERT_TO_DEFAULT) {
            onChange(form.copy(lockScreenOnSuspend = LockScreenSuspendBehavior.REVERT_TO_DEFAULT))
        }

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
    Text("Opérateur", style = MaterialTheme.typography.labelLarge)
    ConditionOperator.entries.forEach { op ->
        RadioRow(op.label, selected = form.operator == op) { onChange(form.copy(operator = op)) }
    }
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

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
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
