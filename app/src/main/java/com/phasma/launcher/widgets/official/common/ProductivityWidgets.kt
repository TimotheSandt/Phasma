package com.phasma.launcher.widgets.official.common

import android.Manifest
import android.content.Intent
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.calendar.CalendarRepository
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.widgets.official.Countdown
import com.phasma.launcher.widgets.official.OfficialCard
import com.phasma.launcher.widgets.official.OfficialSettingsHandle
import com.phasma.launcher.widgets.official.OfficialSettingsSpec
import com.phasma.launcher.widgets.official.SmallButton
import com.phasma.launcher.widgets.official.WidgetMessage
import com.phasma.launcher.widgets.official.WidgetMuted
import com.phasma.launcher.widgets.official.WidgetText
import com.phasma.launcher.widgets.official.launchOrToast
import com.phasma.launcher.widgets.official.rememberNow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlin.math.cos
import kotlin.math.sin

/** « Liste de tâches » (T-134): tasks typed in the widget, ticked by a tap, kept on the phone. */
@Composable
internal fun TodoWidget(handle: OfficialSettingsHandle, modifier: Modifier = Modifier) {
    val items = TodoList.parse(handle.values?.get(OfficialSettingsSpec.TODO_ITEMS))
    var draft by remember { mutableStateOf("") }
    fun save(change: (List<TodoItem>) -> List<TodoItem>) = handle.update { old -> old + (OfficialSettingsSpec.TODO_ITEMS to TodoList.join(change(TodoList.parse(old[OfficialSettingsSpec.TODO_ITEMS])))) }
    val accent = LocalLauncherTheme.current.accent
    val left = items.count { !it.done }
    OfficialCard(modifier) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Caption(if (left == 0 && items.isNotEmpty()) "Tout est fait" else "À faire · $left", Modifier.weight(1f))
                if (items.any { it.done }) {
                    Text("Effacer les faites", color = WidgetMuted, fontSize = 10.sp,
                        modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { save(TodoList::clearDone) }.padding(4.dp))
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
                items.forEachIndexed { index, item ->
                    Row(
                        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                            .clickable(role = Role.Checkbox, onClickLabel = if (item.done) "Décocher" else "Cocher") { save { TodoList.toggle(it, index) } }
                            .semantics(mergeDescendants = true) { stateDescription = if (item.done) "faite" else "à faire" }
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(16.dp).clip(CircleShape)
                                .then(if (item.done) Modifier.background(accent) else Modifier.border(1.5.dp, WidgetMuted, CircleShape)),
                            contentAlignment = Alignment.Center,
                        ) { if (item.done) Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp)) }
                        Text(
                            item.text, color = if (item.done) WidgetMuted else WidgetText, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            textDecoration = if (item.done) TextDecoration.LineThrough else null, modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(30.dp)) {
                Icon(Icons.Filled.Add, contentDescription = null, tint = WidgetMuted, modifier = Modifier.size(16.dp))
                Box(Modifier.weight(1f).padding(start = 6.dp), contentAlignment = Alignment.CenterStart) {
                    if (draft.isEmpty()) Text("Ajouter une tâche", color = WidgetMuted, fontSize = 13.sp)
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it.take(TodoList.MAX_LENGTH) },
                        singleLine = true,
                        textStyle = TextStyle(color = WidgetText, fontSize = 13.sp),
                        cursorBrush = SolidColor(accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            val text = draft
                            if (text.isNotBlank()) save { TodoList.add(it, text) }
                            draft = ""
                        }),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Ajouter une tâche" },
                    )
                }
            }
        }
    }
}

/** « Habitudes » (T-134): up to four habits, the last seven days, today ticked by a tap. */
@Composable
internal fun HabitsWidget(handle: OfficialSettingsHandle, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val settings = handle.values.orEmpty()
    val names = HabitLog.names(settings[OfficialSettingsSpec.HABITS])
    val log = HabitLog.parse(settings[OfficialSettingsSpec.HABITS_LOG])
    val now = rememberNow(60_000)
    val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
    val accent = LocalLauncherTheme.current.accent
    OfficialCard(modifier, onSettings = onSettings) {
        if (names.isEmpty()) {
            WidgetMessage("Touchez la roue pour nommer vos habitudes")
            return@OfficialCard
        }
        Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp), verticalArrangement = Arrangement.SpaceEvenly) {
            Caption("Habitudes · ${names.count { today in log[it].orEmpty() }}/${names.size}", Modifier.padding(end = 22.dp))
            names.forEach { name ->
                val days = log[name].orEmpty()
                val doneToday = today in days
                Row(
                    Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                        .clickable(role = Role.Checkbox, onClickLabel = if (doneToday) "Décocher aujourd'hui" else "Cocher aujourd'hui") {
                            handle.update { old -> old + (OfficialSettingsSpec.HABITS_LOG to HabitLog.join(HabitLog.toggle(HabitLog.parse(old[OfficialSettingsSpec.HABITS_LOG]), name, today))) }
                        }
                        .semantics(mergeDescendants = true) { stateDescription = if (doneToday) "faite aujourd'hui" else "pas encore faite" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(name, color = WidgetText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    for (back in 6 downTo 0) {
                        val d = today.minusDays(back.toLong())
                        val on = d in days
                        Box(
                            Modifier.padding(start = 3.dp).size(if (back == 0) 12.dp else 9.dp).clip(CircleShape)
                                .then(if (on) Modifier.background(if (back == 0) accent else WidgetText) else Modifier.border(1.dp, WidgetMuted.copy(alpha = 0.6f), CircleShape)),
                        )
                    }
                    Text("${HabitLog.streak(days, today)} j", color = WidgetMuted, fontSize = 10.sp, maxLines = 1, softWrap = false, textAlign = TextAlign.End, modifier = Modifier.padding(start = 6.dp).widthIn(min = 26.dp))
                }
            }
        }
    }
}

/** « Compteur » (T-134): a number to raise or lower (glasses of water, coffees…), with a goal. */
@Composable
internal fun CounterWidget(handle: OfficialSettingsHandle, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val settings = handle.values.orEmpty()
    val title = settings[OfficialSettingsSpec.TITLE]?.takeIf { it.isNotBlank() } ?: "Compteur"
    val step = CounterState.number(settings[OfficialSettingsSpec.COUNTER_STEP], 1) ?: 1
    val goal = CounterState.number(settings[OfficialSettingsSpec.COUNTER_GOAL], null)
    val daily = settings[OfficialSettingsSpec.COUNTER_DAILY] != "false"
    val now = rememberNow(60_000)
    val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
    val value = CounterState.fromSettings(settings).at(today, daily)
    fun change(delta: Int) = handle.update { old ->
        val day = LocalDate.now()
        old - CounterState.KEYS + CounterState.fromSettings(old).plus(delta, day, daily).toSettings()
    }
    val accent = LocalLauncherTheme.current.accent
    OfficialCard(modifier, onSettings = onSettings) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Caption(title + if (daily) " · aujourd'hui" else "", Modifier.padding(end = 22.dp))
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.semantics(mergeDescendants = true) {
                contentDescription = "$title : $value" + (goal?.let { " sur $it" } ?: "")
            }) {
                Figure(value.toString(), 32f, color = if (goal != null && value >= goal) accent else WidgetText)
                goal?.let { Text(" / $it", color = WidgetMuted, fontSize = 13.sp) }
            }
            goal?.let { ShareBar(value.toFloat() / it, Modifier.padding(vertical = 4.dp), color = accent) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                SmallButton("−$step", outlined = true) { change(-step) }
                SmallButton("+$step") { change(step) }
            }
        }
    }
}

/** « Jours depuis » (T-134): days since a date (a habit stopped, a start…), reset by a double check. */
@Composable
internal fun DaysSinceWidget(handle: OfficialSettingsHandle, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val settings = handle.values.orEmpty()
    val zone = ZoneId.systemDefault()
    val from = Countdown.parse(settings[OfficialSettingsSpec.TARGET], zone)?.at?.toLocalDate()
    val title = settings[OfficialSettingsSpec.TITLE]?.takeIf { it.isNotBlank() }
    val now = rememberNow(60_000)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    var confirm by remember { mutableStateOf(false) }
    // « Sûr ? » goes back after a few seconds without a second touch.
    LaunchedEffect(confirm) {
        if (confirm) {
            delay(4_000)
            confirm = false
        }
    }
    OfficialCard(modifier, onClick = if (from == null) onSettings else null, clickLabel = "Choisir la date", onSettings = onSettings) {
        if (from == null) {
            WidgetMessage("Touchez pour choisir une date")
            return@OfficialCard
        }
        val days = DaysSince.days(from, today)
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Caption(title ?: "Depuis le ${from.format(DateTimeFormatter.ofPattern("d/MM/yyyy"))}", Modifier.padding(end = 22.dp))
            Spacer(Modifier.weight(1f))
            Figure(if (days == 0L) "0" else days.toString(), 34f, Modifier.semantics { contentDescription = "${DaysSince.text(days)}${title?.let { " depuis $it" } ?: ""}" })
            Text(if (days <= 1L) "jour" else "jours", color = WidgetMuted, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            SmallButton(if (confirm) "Sûr ? Remettre à 0" else "Remettre à 0", outlined = !confirm) {
                if (confirm) {
                    handle.update { it + (OfficialSettingsSpec.TARGET to LocalDate.now(zone).toString()) }
                    confirm = false
                } else {
                    confirm = true
                }
            }
        }
    }
}

/** Today's events of the calendar for « Journée en cadran »: null = permission missing. */
@HiltViewModel
class DayDialViewModel @Inject constructor(private val calendar: CalendarRepository) : ViewModel() {
    fun today(): Flow<List<DialArc>?> = flow {
        while (true) {
            if (!calendar.permitted()) {
                emit(null)
            } else {
                val zone = ZoneId.systemDefault()
                val day = LocalDate.now(zone)
                val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
                val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                emit(DayDial.arcs(calendar.events(from, to), day, zone))
            }
            delay(60_000)
        }
    }
}

/** « Journée en cadran » (T-134): the 24 hours of today on a dial, the events as arcs, a hand for now. */
@Composable
internal fun DayDialWidget(modifier: Modifier = Modifier, viewModel: DayDialViewModel = hiltViewModel()) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val flow = remember(viewModel, tick) { viewModel.today() }
    val arcs by flow.collectAsStateWithLifecycle(initialValue = emptyList())
    val now = rememberNow(60_000)
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val hand = DayDial.fraction(now, today, zone)
    val accent = LocalLauncherTheme.current.accent
    val ink = WidgetText
    val mute = WidgetMuted
    OfficialCard(
        modifier,
        onClick = { context.launchOrToast(Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()), "l'agenda") },
        clickLabel = "Ouvrir l'agenda",
    ) {
        val list = arcs
        if (list == null) {
            Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Le cadran montre votre agenda : autorisez sa lecture", color = WidgetMuted, fontSize = 11.sp, textAlign = TextAlign.Center)
                TextButton(onClick = { ask.launch(Manifest.permission.READ_CALENDAR) }) { Text("Autoriser", color = WidgetText) }
            }
            return@OfficialCard
        }
        val next = list.firstOrNull { it.end > hand }
        BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().semantics {
                contentDescription = "Journée : ${list.size} évènements" + (next?.let { ", prochain : ${it.title}" } ?: "")
            }) {
                val r = size.minDimension / 2 * 0.9f
                val c = center
                val ring = r * 0.14f
                fun angle(f: Float) = f * 360f - 90f
                // 24 ticks, midnight at the top.
                for (h in 0 until 24) {
                    val a = Math.toRadians(angle(h / 24f).toDouble())
                    val inner = if (h % 6 == 0) r * 0.70f else r * 0.76f
                    drawLine(
                        if (h % 6 == 0) ink else mute.copy(alpha = 0.5f),
                        Offset(c.x + inner * cos(a).toFloat(), c.y + inner * sin(a).toFloat()),
                        Offset(c.x + r * 0.8f * cos(a).toFloat(), c.y + r * 0.8f * sin(a).toFloat()),
                        strokeWidth = (if (h % 6 == 0) 2f else 1f) * density,
                    )
                }
                val box = Size(r * 2 - ring, r * 2 - ring)
                val topLeft = Offset(c.x - box.width / 2, c.y - box.height / 2)
                drawArc(mute.copy(alpha = 0.18f), 0f, 360f, false, topLeft, box, style = Stroke(ring))
                drawArc(ink.copy(alpha = 0.25f), -90f, hand * 360f, false, topLeft, box, style = Stroke(ring))
                list.forEach { arc ->
                    val color = if (arc.color != 0) Color(arc.color) else accent
                    drawArc(color, angle(arc.start), ((arc.end - arc.start) * 360f).coerceAtLeast(2f), false, topLeft, box, style = Stroke(ring * 0.8f, cap = StrokeCap.Butt))
                }
                val a = Math.toRadians(angle(hand).toDouble())
                drawLine(accent, c, Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat()), strokeWidth = 2.5f * density, cap = StrokeCap.Round)
                drawCircle(accent, 3.5f * density, c)
            }
            if (maxHeight >= 120.dp) {
                Text(
                    next?.title ?: "Journée libre", color = WidgetText, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 36.dp).fillMaxWidth(0.42f).background(Color.Transparent),
                )
            }
        }
    }
}
