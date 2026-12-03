package com.phasma.launcher.widgets.official

import com.phasma.launcher.core.theme.LocalLauncherTheme
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.AlarmClock
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

private val FRENCH = Locale.FRENCH
private val LONG_DATE = DateTimeFormatter.ofPattern("EEEE d MMMM", FRENCH)
private val SHORT_DATE = DateTimeFormatter.ofPattern("EEE d MMM", FRENCH)

private fun showAlarmsIntent() = Intent(AlarmClock.ACTION_SHOW_ALARMS)

/** « Horloge » (T-90): time and date, sized to the widget; a tap opens the phone's clock. */
@Composable
internal fun ClockWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val seconds = settings[OfficialSettingsSpec.SECONDS] == "true"
    val now = rememberNow(if (seconds) 1_000 else 10_000)
    val zone = OfficialSettingsSpec.zoneOf(settings, ZoneId.systemDefault())
    val time = Instant.ofEpochMilli(now).atZone(zone)
    val is24 = DateFormat.is24HourFormat(context)
    val pattern = (if (is24) "HH:mm" else "h:mm") + if (seconds) ":ss" else ""
    val timeText = time.format(DateTimeFormatter.ofPattern(pattern, FRENCH))
    val dateText = when (settings[OfficialSettingsSpec.DATE_LINE] ?: "long") {
        "none" -> null
        "short" -> time.format(SHORT_DATE)
        else -> time.format(LONG_DATE).replaceFirstChar { it.titlecase(FRENCH) }
    }
    OfficialCard(modifier, onClick = { context.launchOrToast(showAlarmsIntent(), "l'horloge") }, clickLabel = "Ouvrir l'horloge", onSettings = onSettings) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
            val big = (min(maxWidth / (timeText.length * 0.62f), maxHeight * 0.55f).value).coerceIn(14f, 96f)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(timeText, color = WidgetText, fontSize = big.sp, style = LocalLauncherTheme.current.displayStyle, maxLines = 1)
                // "Matrice" (T-106): the date in small monospace capitals under the dotted time.
                if (dateText != null) Text(
                    if (LocalLauncherTheme.current.capsCaptions) dateText.uppercase(FRENCH) else dateText,
                    color = WidgetMuted,
                    fontSize = (big / 4).coerceIn(10f, 20f).sp,
                    fontFamily = LocalLauncherTheme.current.captionFamily,
                    maxLines = 1,
                )
                if (zone != ZoneId.systemDefault()) {
                    Text(WorldClocks.city(zone), color = WidgetMuted, fontSize = 10.sp, maxLines = 1)
                }
            }
        }
    }
}

/** « Horloge à aiguilles » (T-90): dial drawn in a Canvas. */
@Composable
internal fun AnalogClockWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val seconds = settings[OfficialSettingsSpec.SECONDS] == "true"
    val now = rememberNow(if (seconds) 1_000 else 30_000)
    val zone = OfficialSettingsSpec.zoneOf(settings, ZoneId.systemDefault())
    val time = Instant.ofEpochMilli(now).atZone(zone).toLocalTime()
    val angles = ClockHands.of(time)
    val description = "Horloge, ${time.hour} h ${time.minute}"
    OfficialCard(modifier, onClick = { context.launchOrToast(showAlarmsIntent(), "l'horloge") }, clickLabel = "Ouvrir l'horloge", onSettings = onSettings) {
        Canvas(Modifier.fillMaxSize().padding(10.dp).semantics { contentDescription = description }) {
            val r = size.minDimension / 2
            val c = center
            drawCircle(Color.White.copy(alpha = 0.08f), radius = r, center = c)
            drawCircle(Color.White.copy(alpha = 0.35f), radius = r, center = c, style = Stroke(width = 1.5.dp.toPx()))
            for (i in 0 until 12) {
                val a = Math.toRadians(i * 30.0)
                val outer = r * 0.92f
                val inner = if (i % 3 == 0) r * 0.78f else r * 0.85f
                drawLine(
                    Color.White.copy(alpha = if (i % 3 == 0) 0.9f else 0.5f),
                    Offset(c.x + inner * sin(a).toFloat(), c.y - inner * cos(a).toFloat()),
                    Offset(c.x + outer * sin(a).toFloat(), c.y - outer * cos(a).toFloat()),
                    strokeWidth = (if (i % 3 == 0) 2.5f else 1.5f) * density,
                    cap = StrokeCap.Round,
                )
            }
            fun hand(angle: Float, length: Float, width: Float, color: Color) = rotate(angle, c) {
                drawLine(color, Offset(c.x, c.y + r * 0.08f), Offset(c.x, c.y - r * length), strokeWidth = width * density, cap = StrokeCap.Round)
            }
            hand(angles.hour, 0.5f, 4f, Color.White)
            hand(angles.minute, 0.75f, 3f, Color.White)
            if (seconds) hand(angles.second, 0.85f, 1.2f, WidgetAccent)
            drawCircle(Color.White, radius = 3.dp.toPx(), center = c)
        }
    }
}

/** « Horloges du monde » (T-90): one line per city, with the offset from the phone's zone. */
@Composable
internal fun WorldClockWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val now = rememberNow(30_000)
    val home = ZoneId.systemDefault()
    val instant = Instant.ofEpochMilli(now)
    val zones = WorldClocks.parse(settings[OfficialSettingsSpec.ZONES])
    val pattern = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a", FRENCH)
    OfficialCard(modifier, onSettings = onSettings) {
        Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 28.dp, top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.SpaceEvenly) {
            zones.forEach { zone ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(WorldClocks.city(zone), color = WidgetText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val shift = WorldClocks.dayShift(zone, home, instant)
                        Text(
                            listOfNotNull(shift, WorldClocks.offsetLabel(zone, home, instant)).joinToString(" · "),
                            color = WidgetMuted, fontSize = 10.sp, maxLines = 1,
                        )
                    }
                    Text(instant.atZone(zone).format(pattern), color = WidgetText, fontSize = 18.sp, style = LocalLauncherTheme.current.displayStyle)
                }
            }
        }
    }
}

/** « Chronomètre » (T-90): state in the settings, so it keeps running with the launcher closed. */
@Composable
internal fun StopwatchWidget(handle: OfficialSettingsHandle, modifier: Modifier = Modifier) {
    val state = StopwatchState.fromSettings(handle.values.orEmpty())
    val now = rememberNow(if (state.running) 50 else 60_000)
    val elapsed = state.elapsed(now)
    fun save(next: (Long) -> StopwatchState) = handle.update { old ->
        old - StopwatchState.KEYS + next(System.currentTimeMillis()).toSettings()
    }
    OfficialCard(modifier) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp)) {
            val tall = maxHeight >= 120.dp
            val digits = (maxWidth.value / 6.5f).coerceIn(16f, 44f)
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(
                    Durations.stopwatch(elapsed),
                    color = WidgetText,
                    fontSize = digits.sp,
                    fontWeight = FontWeight.Light,
                    maxLines = 1,
                    modifier = Modifier.semantics { contentDescription = "Chronomètre ${Durations.stopwatch(elapsed, hundredths = false)}" },
                )
                if (tall) {
                    state.lapDurations().take(3).forEachIndexed { i, lap ->
                        Text("Tour ${state.laps.size - i} · ${Durations.stopwatch(lap)}", color = WidgetMuted, fontSize = 11.sp, maxLines = 1)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    if (state.running) {
                        SmallButton("Pause") { save { state.pause(it) } }
                        SmallButton("Tour", outlined = true) { save { state.lap(it) } }
                    } else {
                        SmallButton(if (elapsed > 0) "Reprendre" else "Départ") { save { state.start(it) } }
                        if (elapsed > 0) SmallButton("Remettre à zéro", outlined = true) { save { state.reset() } }
                    }
                }
            }
        }
    }
}

/**
 * « Minuteur » (T-90): a tap on a duration starts the countdown here and asks the phone's clock
 * app to ring (AlarmClock.ACTION_SET_TIMER, without opening it); « Arrêter » clears this widget and
 * opens the clock's timers to stop the ringing one.
 */
@Composable
internal fun TimerWidget(handle: OfficialSettingsHandle, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = handle.values.orEmpty()
    val state = TimerState.fromSettings(settings)
    val now = rememberNow(if (state.running(System.currentTimeMillis())) 250 else 30_000)
    val presets = TimerState.parsePresets(settings[OfficialSettingsSpec.PRESETS])
    OfficialCard(modifier, onSettings = onSettings) {
        Column(Modifier.fillMaxSize().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            when {
                state.running(now) -> {
                    Text(Durations.timer(state.remaining(now)), color = WidgetText, fontSize = 32.sp, style = LocalLauncherTheme.current.displayStyle)
                    ProgressBar(state.progress(now))
                    SmallButton("Arrêter", outlined = true) {
                        handle.update { it - TimerState.KEYS }
                        context.launchOrToast(Intent(AlarmClock.ACTION_SHOW_TIMERS), "les minuteurs")
                    }
                }
                state.finished(now) -> {
                    Text("Terminé", color = WidgetAccent, fontSize = 22.sp)
                    SmallButton("OK", outlined = true) { handle.update { it - TimerState.KEYS } }
                }
                else -> {
                    Text("Minuteur", color = WidgetMuted, fontSize = 12.sp)
                    FlowPresets(presets) { seconds ->
                        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
                            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                            .putExtra(AlarmClock.EXTRA_MESSAGE, "PHASMA")
                            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                        // The countdown only starts when the clock app took the timer (it is the one that rings).
                        if (context.launchOrToast(intent, "l'horloge (minuteur)")) {
                            handle.update { it - TimerState.KEYS + TimerState.start(System.currentTimeMillis(), seconds).toSettings() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlowPresets(presets: List<Int>, onPick: (Int) -> Unit) {
    // Two rows at most: the presets are few (8 at most).
    presets.chunked(4).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
            row.forEach { seconds -> SmallButton(Durations.preset(seconds), outlined = true) { onPick(seconds) } }
        }
    }
}

@Composable
private fun ProgressBar(progress: Float) {
    Canvas(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).height(4.dp)) {
        drawRoundRect(Color.White.copy(alpha = 0.2f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height))
        drawRoundRect(WidgetAccent, size = size.copy(width = size.width * (1 - progress)), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height))
    }
}

@Composable
internal fun SmallButton(label: String, outlined: Boolean = false, onClick: () -> Unit) {
    val padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 2.dp)
    if (outlined) {
        OutlinedButton(onClick = onClick, contentPadding = padding, shape = RoundedCornerShape(50), modifier = Modifier.height(30.dp)) {
            Text(label, color = WidgetText, fontSize = 12.sp, maxLines = 1)
        }
    } else {
        Button(
            onClick = onClick, contentPadding = padding, shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(containerColor = WidgetAccent, contentColor = Color.Black),
            modifier = Modifier.height(30.dp),
        ) {
            Text(label, fontSize = 12.sp, maxLines = 1)
        }
    }
}

/** « Compte à rebours » (T-90). */
@Composable
internal fun CountdownWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val now = rememberNow(30_000)
    val zone = ZoneId.systemDefault()
    val target = Countdown.parse(settings[OfficialSettingsSpec.TARGET], zone)
    val title = settings[OfficialSettingsSpec.TITLE]?.takeIf { it.isNotBlank() } ?: "Compte à rebours"
    OfficialCard(modifier, onClick = onSettings, clickLabel = "Changer la date", onSettings = onSettings) {
        if (target == null) {
            WidgetMessage("Touchez pour choisir une date")
            return@OfficialCard
        }
        val nowAt = Instant.ofEpochMilli(now).atZone(zone)
        val r = Countdown.remaining(target.at, nowAt)
        val days = Countdown.daysUntil(target.at, nowAt.toLocalDate())
        Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = WidgetMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            when {
                r.past -> Text(Countdown.pastText(target.at, nowAt.toLocalDate()), color = WidgetText, fontSize = 18.sp)
                !target.hasTime && days > 0 -> Text(if (days == 1L) "Demain" else "J-$days", color = WidgetText, fontSize = 34.sp, style = LocalLauncherTheme.current.displayStyle)
                !target.hasTime -> Text("Aujourd'hui", color = WidgetText, fontSize = 26.sp, style = LocalLauncherTheme.current.displayStyle)
                r.days > 0 -> Text("${r.days} j ${r.hours} h", color = WidgetText, fontSize = 30.sp, style = LocalLauncherTheme.current.displayStyle)
                else -> Text("${r.hours} h ${"%02d".format(Locale.ROOT, r.minutes)}", color = WidgetText, fontSize = 30.sp, style = LocalLauncherTheme.current.displayStyle)
            }
            Text(target.at.format(if (target.hasTime) DateTimeFormatter.ofPattern("d MMM uuuu, HH:mm", FRENCH) else DateTimeFormatter.ofPattern("d MMMM uuuu", FRENCH)), color = WidgetMuted, fontSize = 10.sp)
        }
    }
}

/** « Prochain réveil » (T-90): AlarmManager.getNextAlarmClock, refreshed when it changes. */
@Composable
internal fun NextAlarmWidget(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val alarmManager = remember(context) { context.getSystemService(AlarmManager::class.java) }
    var triggerAt by remember { mutableLongStateOf(alarmManager?.nextAlarmClock?.triggerTime ?: 0L) }
    SystemBroadcast(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED) { triggerAt = alarmManager?.nextAlarmClock?.triggerTime ?: 0L }
    val now = rememberNow(60_000)
    val until = if (triggerAt > 0) NextAlarmText.until(triggerAt, now) else null
    OfficialCard(modifier, onClick = { context.launchOrToast(showAlarmsIntent(), "les réveils") }, clickLabel = "Ouvrir les réveils") {
        Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Prochain réveil", color = WidgetMuted, fontSize = 11.sp)
            if (until == null) {
                Text("Aucun", color = WidgetText, fontSize = 20.sp)
            } else {
                val at = Instant.ofEpochMilli(triggerAt).atZone(ZoneId.systemDefault())
                val pattern = if (DateFormat.is24HourFormat(context)) "EEE HH:mm" else "EEE h:mm a"
                Text(at.format(DateTimeFormatter.ofPattern(pattern, FRENCH)), color = WidgetText, fontSize = 22.sp, style = LocalLauncherTheme.current.displayStyle)
                Text(until, color = WidgetMuted, fontSize = 11.sp)
            }
        }
    }
}

/** Calls [onReceive] for each [action] broadcast while this composable is shown. */
@Composable
internal fun SystemBroadcast(action: String, onReceive: (Intent) -> Unit) {
    val context = LocalContext.current
    var callback by remember { mutableStateOf(onReceive) }
    callback = onReceive
    DisposableEffect(context, action) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = callback(intent)
        }
        val sticky = ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        if (sticky != null) callback(sticky)
        onDispose { context.unregisterReceiver(receiver) }
    }
}
