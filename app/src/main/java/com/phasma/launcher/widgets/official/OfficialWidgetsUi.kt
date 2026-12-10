@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.phasma.launcher.widgets.official

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.core.theme.WidgetCardStyle
import com.phasma.launcher.core.theme.LauncherSurface
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import com.phasma.launcher.core.theme.Motion
import com.phasma.launcher.core.theme.OnWallpaper
import com.phasma.launcher.widgets.OfficialWidgetKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Settings of the official widgets (T-90), shared by all of them. */
@HiltViewModel
class OfficialWidgetsViewModel @Inject constructor(private val store: OfficialSettingsStore) : ViewModel() {

    fun settings(widgetId: String): Flow<Map<String, String>> = store.observe(widgetId)

    fun update(widgetId: String, change: (Map<String, String>) -> Map<String, String>) {
        viewModelScope.launch {
            try {
                store.update(widgetId, change)
            } catch (e: java.io.IOException) {
                Log.w(TAG, "Official widget settings not saved", e)
            }
        }
    }

    private companion object {
        const val TAG = "OfficialWidgets"
    }
}

// Colours on the widget card (UI audit, `PhasmaTokens.OnWallpaper`): one scale for every official
// widget, light on the dark cards, dark on the light cards of "Instrument" (T-109).
internal val WidgetText: Color
    @Composable @ReadOnlyComposable get() = LocalLauncherTheme.current.cardContent
internal val WidgetMuted: Color
    @Composable @ReadOnlyComposable get() = LocalLauncherTheme.current.cardMuted
internal val WidgetAccent = Color(0xFF80CBC4)

/**
 * Settings of the widget [widgetId] as Compose state (empty until read), with a setter. The
 * collection stops with the widget's lifecycle.
 */
@Composable
internal fun rememberOfficialSettings(widgetId: String, viewModel: OfficialWidgetsViewModel = hiltViewModel()): OfficialSettingsHandle {
    val flow = remember(viewModel, widgetId) { viewModel.settings(widgetId) }
    val values by flow.collectAsStateWithLifecycle(initialValue = null)
    return OfficialSettingsHandle(values, { change -> viewModel.update(widgetId, change) })
}

internal class OfficialSettingsHandle(
    /** Null while not read yet. */
    val values: Map<String, String>?,
    val update: ((Map<String, String>) -> Map<String, String>) -> Unit,
)

/** Current time in epoch milliseconds, every [periodMillis], aligned on the period. */
internal fun ticker(periodMillis: Long): Flow<Long> = flow {
    while (true) {
        val now = System.currentTimeMillis()
        emit(now)
        delay(periodMillis - now % periodMillis)
    }
}

/** Time ticking while the widget is on screen and the app in the foreground. */
@Composable
internal fun rememberNow(periodMillis: Long): Long {
    val flow = remember(periodMillis) { ticker(periodMillis) }
    val now by flow.collectAsStateWithLifecycle(initialValue = System.currentTimeMillis())
    return now
}

/**
 * Card of an official widget: translucent, rounded like the launcher's tiles (theme, T-71). With
 * [onSettings], a discreet gear in the top-right corner opens the widget's settings.
 */
@Composable
internal fun OfficialCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    clickLabel: String? = null,
    onSettings: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val theme = LocalLauncherTheme.current
    // Veil and hairline shared by every card on the wallpaper (UI audit, second pass, T-105), in
    // the look chosen for the widgets (T-112): solid card, glass (wallpaper blurred behind),
    // module (frame and accent mark) or flat (a light veil only).
    LauncherSurface(
        modifier = modifier.fillMaxSize(),
        shape = theme.tileShape,
        blur = theme.widgetStyle == WidgetCardStyle.GLASS,
        container = theme::widgetCardColor,
        border = theme.widgetCardBorder,
        dots = null,
        contentColor = theme.cardContent,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick) else Modifier),
        ) {
            if (theme.widgetStyle == WidgetCardStyle.MODULE) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 12.dp, top = 6.dp)
                        .size(width = 14.dp, height = 3.dp)
                        .background(theme.accent, androidx.compose.foundation.shape.RoundedCornerShape(2.dp)),
                )
            }
            content()
            if (onSettings != null) {
                // 40 dp of touch area for a 16 dp gear (T-105: easier to hit, still discreet).
                IconButton(onClick = onSettings, modifier = Modifier.align(Alignment.TopEnd).size(40.dp)) {
                    Icon(Icons.Filled.Settings, contentDescription = "Réglages du widget", tint = WidgetMuted.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/**
 * Placeholder while a widget's data loads (T-105, UI audit P3-3): soft bars that pulse, rather
 * than a « chargement… » text.
 */
@Composable
internal fun WidgetSkeleton(modifier: Modifier = Modifier, lines: Int = 3) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.06f,
        targetValue = 0.16f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(Motion.SLOW * 3),
            androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "skeleton-alpha",
    )
    Column(modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(lines) { i ->
            Box(
                Modifier
                    .fillMaxWidth(if (i == 0) 0.5f else if (i % 2 == 0) 0.7f else 0.9f)
                    .height(if (i == 0) 18.dp else 10.dp)
                    .background(Color.White.copy(alpha = alpha), androidx.compose.foundation.shape.RoundedCornerShape(6.dp)),
            )
        }
    }
}

/** A centered message in a widget (missing permission, no data…). */
@Composable
internal fun WidgetMessage(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
        Text(text, color = WidgetMuted, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** Starts [intent], or says it could not ([what] = « l'horloge »…) instead of crashing; true when started. */
internal fun Context.launchOrToast(intent: Intent, what: String): Boolean = try {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) {
    Toast.makeText(this, "Impossible d'ouvrir $what sur ce téléphone", Toast.LENGTH_SHORT).show()
    false
} catch (e: SecurityException) {
    Toast.makeText(this, "Impossible d'ouvrir $what sur ce téléphone", Toast.LENGTH_SHORT).show()
    false
}

/**
 * Settings dialog of an official widget (T-90): the fields of [OfficialSettingsSpec.fieldsFor],
 * validated by [OfficialSettingsSpec.validate] before [onSave]. Keys the dialog does not show
 * (a stopwatch's state…) are kept.
 */
@Composable
internal fun OfficialSettingsDialog(
    kind: OfficialWidgetKind,
    initial: Map<String, String>,
    onSave: (Map<String, String>) -> Unit,
    onDismiss: () -> Unit,
    fields: List<SettingField> = OfficialSettingsSpec.fieldsFor(kind),
) {
    val values = remember { mutableStateMapOf<String, String>().apply { putAll(initial) } }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(kind.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                fields.forEach { field -> SettingFieldEditor(field, values) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val result = values.toMap()
                val message = OfficialSettingsSpec.validate(kind, result)
                if (message != null) error = message else onSave(result)
            }) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun SettingFieldEditor(field: SettingField, values: MutableMap<String, String>) {
    when (field) {
        is SettingField.Text -> OutlinedTextField(
            value = values[field.key].orEmpty(),
            onValueChange = { values[field.key] = it },
            label = { Text(field.label) },
            supportingText = field.hint.takeIf { it.isNotEmpty() }?.let { { Text(it) } },
            singleLine = !field.multiline,
            minLines = if (field.multiline) 4 else 1,
            visualTransformation = if (field.secret) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = if (field.secret) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
            modifier = Modifier.fillMaxWidth(),
        )
        is SettingField.Toggle -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(field.label, modifier = Modifier.weight(1f))
            Switch(
                checked = field.isOn(values),
                onCheckedChange = { on ->
                    val next = field.set(values, on)
                    values.remove(field.key)
                    next[field.key]?.let { values[field.key] = it }
                },
            )
        }
        is SettingField.Choice -> Column {
            Text(field.label, style = MaterialTheme.typography.labelLarge)
            val current = values[field.key] ?: field.options.first().first
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) { // T-123: wraps
                field.options.forEach { (value, label) ->
                    FilterChip(selected = current == value, onClick = { values[field.key] = value }, label = { Text(label, fontSize = 12.sp) })
                }
            }
        }
        is SettingField.Zones -> ZonesEditor(field, values)
        is SettingField.Zone -> ZoneEditor(field, values)
        is SettingField.Durations -> DurationsEditor(field, values)
        is SettingField.DateTime -> DateTimeEditor(field, values)
        is SettingField.Number -> NumberEditor(field, values)
        is SettingField.Picks -> PicksEditor(field, values)
        is SettingField.Names -> NamesEditor(field, values)
        is SettingField.Place -> com.phasma.launcher.widgets.official.weather.PlaceEditor(field.label, values)
    }
}

@Composable
private fun ZonesEditor(field: SettingField.Zones, values: MutableMap<String, String>) {
    val chosen = WorldClocks.parse(values[field.key]).map { it.id }
    var query by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(field.label, style = MaterialTheme.typography.labelLarge)
        chosen.forEach { id ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(id.replace('_', ' '), modifier = Modifier.weight(1f))
                IconButton(onClick = { values[field.key] = (chosen - id).joinToString(",") }) {
                    Icon(Icons.Filled.Close, contentDescription = "Retirer $id")
                }
            }
        }
        if (chosen.size < WorldClocks.MAX_ZONES) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Ajouter une ville") },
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
                                    values[field.key] = (chosen + id).distinct().joinToString(",")
                                    query = ""
                                }
                                .padding(vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}
