package com.phasma.launcher.settings

import androidx.compose.ui.unit.sp
import com.phasma.launcher.core.theme.LocalLauncherTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * True on the page of a group holding one section (T-115, RE1): the bar already names it, so its
 * section title is not repeated.
 */
internal val LocalSingleSectionPage = androidx.compose.runtime.compositionLocalOf { false }

/** Title of a settings section (a TalkBack heading). */
@Composable
internal fun SectionHeader(title: String) {
    if (LocalSingleSectionPage.current) return
    // T-105 (UI audit P2-12): more air between sections, no rule; the title carries the grouping.
    // "Matrice" (T-106): small monospace capitals, as a caption over the section.
    val dot = LocalLauncherTheme.current.capsCaptions
    Text(
        if (dot) title.uppercase() else title,
        style = MaterialTheme.typography.titleSmall.let { if (dot) it.copy(fontFamily = LocalLauncherTheme.current.captionFamily, letterSpacing = 1.5.sp) else it },
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 6.dp)
            .semantics { heading() },
    )
}

/** Row with a title, an optional summary, and an action on tap (a link, a dialog). */
@Composable
internal fun ActionRow(title: String, summary: String? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(title, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        summary?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Information only (no action). */
@Composable
internal fun InfoRow(title: String, summary: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(title)
        Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Switch row: the whole row toggles (one TalkBack switch). */
@Composable
internal fun SwitchRow(title: String, summary: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            summary?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/**
 * Whole-number slider: [onPreview] follows the finger (live preview), [onCommit] saves once the
 * finger is lifted (one write per gesture, not one per step).
 */
@Composable
internal fun IntSliderRow(
    title: String,
    value: Int,
    range: IntRange,
    unit: String,
    enabled: Boolean = true,
    onPreview: (Int) -> Unit = {},
    onCommit: (Int) -> Unit,
) {
    var current by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("$title : ${current.roundToInt()} $unit", color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = current,
            onValueChange = {
                current = it
                onPreview(it.roundToInt())
            },
            onValueChangeFinished = { onCommit(current.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceAtLeast(0),
            enabled = enabled,
        )
    }
}

/** Radio list inline (few choices). */
@Composable
internal fun <T> RadioGroup(choices: List<T>, selected: T?, label: (T) -> String, summary: (T) -> String? = { null }, onSelect: (T) -> Unit) {
    Column(modifier = Modifier.selectableGroup()) {
        choices.forEach { choice ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = choice == selected, role = Role.RadioButton, onClick = { onSelect(choice) })
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                RadioButton(selected = choice == selected, onClick = null)
                Column(modifier = Modifier.padding(start = 12.dp)) {
                    Text(label(choice))
                    summary(choice)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

/** Dialog with a radio list; a choice closes it. */
@Composable
internal fun ChoiceDialog(
    title: String,
    choices: List<SettingChoice>,
    selectedId: String?,
    onChoose: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            RadioGroup(choices, choices.firstOrNull { it.id == selectedId }, label = { it.label }) { onChoose(it.id) }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
