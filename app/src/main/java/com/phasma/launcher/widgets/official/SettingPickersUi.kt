@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.phasma.launcher.widgets.official

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.phasma.launcher.core.theme.PickerValues
import com.phasma.launcher.core.theme.TimePickerDialog
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * Pickers of the official widgets' settings (T-125): nothing to type in a given format any more.
 * They write the texts the widgets already read ([SettingPickers]).
 */

/** One time zone, searched by city; « Celui du téléphone » clears it. */
@Composable
internal fun ZoneEditor(field: SettingField.Zone, values: MutableMap<String, String>) {
    val chosen = values[field.key]?.trim().orEmpty()
    var query by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(field.label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(selected = chosen.isEmpty(), onClick = { values[field.key] = "" }, label = { Text("Celui du téléphone") })
            // A touch on the chosen zone gives it back to the phone, like « Celui du téléphone ».
            if (chosen.isNotEmpty()) FilterChip(selected = true, onClick = { values[field.key] = "" }, label = { Text(chosen.replace('_', ' ')) })
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Chercher une ville") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (query.isNotBlank()) {
            LazyColumn(Modifier.heightIn(max = 180.dp)) {
                items(WorldClocks.search(query, limit = 30)) { id ->
                    Text(
                        id.replace('_', ' '),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                values[field.key] = id
                                query = ""
                            }
                            .padding(vertical = 8.dp),
                    )
                }
            }
        }
    }
}

/** Timer durations as chips: a touch adds or removes one. */
@Composable
internal fun DurationsEditor(field: SettingField.Durations, values: MutableMap<String, String>) {
    val chosen = SettingPickers.presets(values[field.key])
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(field.label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            (SettingPickers.DURATIONS + chosen).distinct().sorted().forEach { seconds ->
                FilterChip(
                    selected = seconds in chosen,
                    onClick = { values[field.key] = SettingPickers.togglePreset(values[field.key], seconds) },
                    label = { Text(SettingPickers.durationLabel(seconds)) },
                )
            }
        }
    }
}

/** A date in a calendar, then an optional time on a clock face. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateTimeEditor(field: SettingField.DateTime, values: MutableMap<String, String>) {
    val current = SettingPickers.readDateTime(values[field.key])
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(field.label, style = MaterialTheme.typography.labelLarge)
        OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.fillMaxWidth()) {
            Text(current?.let { (d, t) -> SettingPickers.describeDateTime(d, t) } ?: "Choisir une date")
        }
        if (current != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { pickTime = true }) { Text(if (current.second == null) "Ajouter une heure" else "Changer l'heure") }
                if (current.second != null) {
                    TextButton(onClick = { values[field.key] = SettingPickers.writeDateTime(current.first, null) }) { Text("Sans heure") }
                }
            }
        }
    }
    if (pickDate) {
        val start = (current?.first ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val state = rememberDatePickerState(initialSelectedDateMillis = start)
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { millis ->
                        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        values[field.key] = SettingPickers.writeDateTime(date, current?.second)
                    }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Annuler") } },
        ) { DatePicker(state = state) }
    }
    if (pickTime && current != null) {
        val time = current.second ?: LocalTime.of(9, 0)
        TimePickerDialog(
            title = field.label,
            hour = time.hour,
            minute = time.minute,
            onPick = { h, m ->
                values[field.key] = SettingPickers.writeDateTime(current.first, LocalTime.of(h, m))
                pickTime = false
            },
            onDismiss = { pickTime = false },
        )
    }
}

/** A whole number with − / + and a slider. */
@Composable
internal fun NumberEditor(field: SettingField.Number, values: MutableMap<String, String>) {
    val value = values[field.key]?.trim()?.replace(" ", "")?.toLongOrNull()?.coerceIn(field.min, field.max) ?: field.default
    fun set(next: Long) {
        values[field.key] = next.toString()
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(field.label, style = MaterialTheme.typography.labelLarge)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalIconButton(
                onClick = { set(PickerValues.stepNumber(value, -1, field.min, field.max, field.step)) },
                enabled = value > field.min,
                modifier = Modifier.semantics { contentDescription = "Moins" },
            ) { Text("−") }
            Text(
                "${PickerValues.formatNumber(value)} ${field.unit}".trim(),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            FilledTonalIconButton(
                onClick = { set(PickerValues.stepNumber(value, 1, field.min, field.max, field.step)) },
                enabled = value < field.max,
                modifier = Modifier.semantics { contentDescription = "Plus" },
            ) { Text("+") }
        }
        // Continuous (no tick per step: there may be hundreds), rounded to the step.
        Slider(
            value = value.toFloat(),
            onValueChange = { v -> set(field.min + Math.round((v - field.min) / field.step) * field.step) },
            valueRange = field.min.toFloat()..field.max.toFloat(),
        )
    }
}
