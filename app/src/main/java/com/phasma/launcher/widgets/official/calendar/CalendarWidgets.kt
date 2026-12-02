package com.phasma.launcher.widgets.official.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.calendar.CalendarEvent
import com.phasma.launcher.core.calendar.CalendarRepository
import com.phasma.launcher.core.calendar.CalendarRules
import com.phasma.launcher.widgets.official.NextAlarmText
import com.phasma.launcher.widgets.official.OfficialCard
import com.phasma.launcher.widgets.official.OfficialSettingsSpec
import com.phasma.launcher.widgets.official.WidgetAccent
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

/** Agenda of the calendar widgets (T-93): null = calendar permission missing. */
@HiltViewModel
class CalendarWidgetViewModel @Inject constructor(private val repository: CalendarRepository) : ViewModel() {

    /** Upcoming events of the next [days] days, re-read every minute while shown. */
    fun upcoming(days: Int): Flow<List<CalendarEvent>?> = flow {
        while (true) {
            if (!repository.permitted()) {
                emit(null)
            } else {
                val now = System.currentTimeMillis()
                val until = LocalDate.now().plusDays(days.toLong()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                emit(CalendarRules.upcoming(repository.events(now, until), now, until))
            }
            delay(60_000)
        }
    }
}

private val HM = DateTimeFormatter.ofPattern("HH:mm")

private fun eventIntent(e: CalendarEvent) = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.eventId))
    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin)
    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end)

private fun calendarIntent(at: Long) = Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").also { ContentUris.appendId(it, at) }.build())

/** Events of the calendar, refreshed when the provider changes and after the permission answer. */
@Composable
private fun rememberAgenda(days: Int, viewModel: CalendarWidgetViewModel): Pair<List<CalendarEvent>?, () -> Unit> {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                tick++
            }
        }
        val registered = runCatching { context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer) }.isSuccess
        onDispose { if (registered) context.contentResolver.unregisterContentObserver(observer) }
    }
    val source = remember(viewModel, days, tick) { viewModel.upcoming(days) }
    val events by source.collectAsStateWithLifecycle(initialValue = emptyList())
    return events to { request.launch(Manifest.permission.READ_CALENDAR) }
}

@Composable
private fun PermissionMessage(onAllow: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Autorisez PHASMA à lire l'agenda du téléphone", color = WidgetMuted, fontSize = 11.sp, textAlign = TextAlign.Center)
        TextButton(onClick = onAllow) { Text("Autoriser", color = WidgetText) }
    }
}

/** « Agenda » (T-93): the events of the coming days, grouped by day; a tap opens the event. */
@Composable
fun AgendaWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: CalendarWidgetViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val days = settings[OfficialSettingsSpec.DAYS]?.toIntOrNull()?.coerceIn(1, 30) ?: 7
    val (events, askPermission) = rememberAgenda(days, viewModel)
    val now = rememberNow(60_000)
    OfficialCard(modifier, onSettings = onSettings) {
        when {
            events == null -> PermissionMessage(askPermission)
            else -> Column(Modifier.fillMaxSize().padding(start = 10.dp, end = 28.dp, top = 8.dp, bottom = 8.dp)) {
                Text(
                    "Agenda",
                    color = WidgetMuted, fontSize = 11.sp,
                    modifier = Modifier.clickable { context.launchOrToast(calendarIntent(now), "l'agenda") },
                )
                if (events.isEmpty()) {
                    Text("Rien de prévu", color = WidgetText, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                }
                val zone = ZoneId.systemDefault()
                val today = LocalDate.now()
                var lastDay: LocalDate? = null
                events.take(MAX_ROWS).forEach { e ->
                    val day = Instant.ofEpochMilli(maxOf(e.begin, now)).atZone(zone).toLocalDate()
                    if (day != lastDay) {
                        Text(CalendarRules.dayLabel(day, today), color = WidgetAccent, fontSize = 10.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp))
                        lastDay = day
                    }
                    EventRow(e, now) { context.launchOrToast(eventIntent(e), "l'événement") }
                }
            }
        }
    }
}

@Composable
private fun EventRow(e: CalendarEvent, now: Long, onClick: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val time = when {
        e.allDay -> "Journée"
        e.begin <= now -> "jusqu'à " + Instant.ofEpochMilli(e.end).atZone(zone).format(HM)
        else -> Instant.ofEpochMilli(e.begin).atZone(zone).format(HM)
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(3.dp).height(14.dp).background(if (e.color != 0) Color(e.color) else WidgetAccent, RoundedCornerShape(2.dp)))
        Text(time, color = WidgetMuted, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp).width(if (e.begin <= now && !e.allDay) 78.dp else 48.dp), maxLines = 1)
        Text(e.title, color = WidgetText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** « Prochain événement » (T-93): the next (or current) event, with the time left. */
@Composable
fun NextEventWidget(modifier: Modifier = Modifier, viewModel: CalendarWidgetViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val (events, askPermission) = rememberAgenda(7, viewModel)
    val now = rememberNow(60_000)
    val next = events?.firstOrNull { !it.allDay } ?: events?.firstOrNull()
    OfficialCard(modifier, onClick = next?.let { e -> { context.launchOrToast(eventIntent(e), "l'événement") } }, clickLabel = "Ouvrir l'événement") {
        when {
            events == null -> PermissionMessage(askPermission)
            next == null -> WidgetMessage("Aucun événement dans les 7 jours")
            else -> Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center) {
                val zone = ZoneId.systemDefault()
                val status = when {
                    next.begin <= now -> "En cours, fin à " + Instant.ofEpochMilli(next.end).atZone(zone).format(HM)
                    else -> NextAlarmText.until(next.begin, now)?.replaceFirstChar { it.uppercase() } ?: ""
                }
                Text(status, color = WidgetAccent, fontSize = 11.sp)
                Text(next.title, color = WidgetText, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val begin = Instant.ofEpochMilli(next.begin).atZone(zone)
                val line = if (next.allDay) CalendarRules.dayLabel(begin.toLocalDate(), LocalDate.now()) + " · journée"
                else CalendarRules.dayLabel(begin.toLocalDate(), LocalDate.now()) + " · " + begin.format(HM) + "–" + Instant.ofEpochMilli(next.end).atZone(zone).format(HM)
                Text(line, color = WidgetMuted, fontSize = 11.sp, maxLines = 1)
                if (next.location.isNotBlank()) Text(next.location, color = WidgetMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private const val MAX_ROWS = 12
