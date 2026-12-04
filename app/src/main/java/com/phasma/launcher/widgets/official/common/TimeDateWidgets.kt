package com.phasma.launcher.widgets.official.common

import android.Manifest
import android.content.Intent
import android.provider.AlarmClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.widgets.official.OfficialCard
import com.phasma.launcher.widgets.official.OfficialSettingsHandle
import com.phasma.launcher.widgets.official.OfficialSettingsSpec
import com.phasma.launcher.widgets.official.SmallButton
import com.phasma.launcher.widgets.official.WeatherPlaceSetting
import com.phasma.launcher.widgets.official.WidgetMessage
import com.phasma.launcher.widgets.official.WidgetMuted
import com.phasma.launcher.widgets.official.WidgetSkeleton
import com.phasma.launcher.widgets.official.WidgetText
import com.phasma.launcher.widgets.official.launchOrToast
import com.phasma.launcher.widgets.official.rememberNow
import com.phasma.launcher.widgets.official.weather.DeviceLocation
import com.phasma.launcher.widgets.official.weather.GeoPlace
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import javax.inject.Inject

private val FR = Locale.FRENCH

/** Text in the theme's caption face, in capitals where the style wants them ("Matrice"). */
@Composable
internal fun Caption(text: String, modifier: Modifier = Modifier, color: Color = WidgetMuted) {
    val theme = LocalLauncherTheme.current
    Text(
        if (theme.capsCaptions) text.uppercase(FR) else text,
        color = color,
        fontSize = 10.sp,
        fontFamily = theme.captionFamily,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** Big figure in the theme's display face (dots in "Matrice"). */
@Composable
internal fun Figure(text: String, size: Float, modifier: Modifier = Modifier, color: Color = WidgetText) {
    Text(text, color = color, fontSize = size.sp, style = LocalLauncherTheme.current.displayStyle, maxLines = 1, modifier = modifier)
}

internal fun calendarIntent(): Intent = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)

/** « Date » (T-130): the day's sheet, its week and the next public holiday. */
@Composable
internal fun DateWidget(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val now = rememberNow(60_000)
    val date = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
    val facts = DateFacts.of(date)
    val (nextDate, nextName) = FrenchHolidays.next(date)
    val days = ChronoUnit.DAYS.between(date, nextDate)
    val footer = when {
        facts.holiday != null -> facts.holiday
        days == 1L -> "$nextName demain"
        else -> "$nextName dans $days jours"
    }
    OfficialCard(modifier, onClick = { context.launchOrToast(calendarIntent(), "l'agenda") }, clickLabel = "Ouvrir l'agenda") {
        BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
            val tall = maxHeight >= 110.dp
            val big = (maxHeight.value * 0.38f).coerceIn(28f, 72f)
            Column(Modifier.fillMaxSize().semantics { contentDescription = "${facts.weekday} ${date.dayOfMonth} ${facts.month}, $footer" }) {
                Caption("${facts.weekday} · S${facts.week}")
                if (tall) {
                    Figure("%02d".format(date.dayOfMonth), big, Modifier.padding(top = 4.dp))
                    Text(facts.month, color = WidgetText, fontSize = 15.sp)
                    Spacer(Modifier.weight(1f))
                    Text(footer, color = if (facts.holiday != null) LocalLauncherTheme.current.accent else WidgetMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Figure("%02d".format(date.dayOfMonth), 28f)
                        Column {
                            Text(facts.month, color = WidgetText, fontSize = 13.sp)
                            Text(footer, color = WidgetMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** « Calendrier du mois » (T-130): the month in a grid, today and the public holidays marked. */
@Composable
internal fun MonthWidget(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val now = rememberNow(60_000)
    val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val month = YearMonth.from(today).plusMonths(offset.toLong())
    val holidays = FrenchHolidays.of(month.year)
    val accent = LocalLauncherTheme.current.accent
    val title = month.atDay(1).format(DateTimeFormatter.ofPattern("MMMM yyyy", FR)).replaceFirstChar { it.titlecase(FR) }
    OfficialCard(modifier) {
        Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title, color = WidgetText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).clickable(onClickLabel = "Ouvrir l'agenda") { context.launchOrToast(calendarIntent(), "l'agenda") },
                )
                // Previous and next month; a tap on « Aujourd'hui » comes back.
                if (offset != 0) Text("Aujourd'hui", color = accent, fontSize = 11.sp, modifier = Modifier.clickable { offset = 0 }.padding(6.dp))
                Text("‹", color = WidgetText, fontSize = 18.sp, modifier = Modifier.clickable(onClickLabel = "Mois précédent") { offset-- }.padding(horizontal = 10.dp))
                Text("›", color = WidgetText, fontSize = 18.sp, modifier = Modifier.clickable(onClickLabel = "Mois suivant") { offset++ }.padding(horizontal = 10.dp))
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                listOf("L", "M", "M", "J", "V", "S", "D").forEach { d ->
                    Caption(d, Modifier.weight(1f), WidgetMuted.copy(alpha = 0.7f))
                }
            }
            val weeks = MonthGrid.weeks(month)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.SpaceEvenly) {
                weeks.forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        week.forEach { day ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                if (day != null) {
                                    val isToday = day == today
                                    val holiday = holidays[day]
                                    Box(
                                        Modifier.size(22.dp).clip(CircleShape).background(if (isToday) accent else Color.Transparent)
                                            .semantics { contentDescription = listOfNotNull("${day.dayOfMonth}", holiday, if (isToday) "aujourd'hui" else null).joinToString(", ") },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            day.dayOfMonth.toString(),
                                            color = when {
                                                isToday -> Color.White
                                                holiday != null -> accent
                                                day.dayOfWeek.value >= 6 -> WidgetMuted
                                                else -> WidgetText
                                            },
                                            fontSize = 11.sp,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** « Progression » (T-130): the year, month, week and day already passed, as rows of dots. */
@Composable
internal fun ProgressWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val now = rememberNow(60_000)
    val time = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault())
    val p = TimeProgress.at(time)
    fun on(key: String) = settings[key] != "false"
    val rows = buildList {
        if (on(OfficialSettingsSpec.SHOW_YEAR)) add(Triple("Année", p.year, 52))
        if (on(OfficialSettingsSpec.SHOW_MONTH)) add(Triple("Mois", p.month, time.toLocalDate().lengthOfMonth()))
        if (on(OfficialSettingsSpec.SHOW_WEEK)) add(Triple("Semaine", p.week, 7))
        if (on(OfficialSettingsSpec.SHOW_DAY)) add(Triple("Jour", p.day, 24))
    }
    val accent = LocalLauncherTheme.current.accent
    OfficialCard(modifier, onSettings = onSettings) {
        Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 30.dp, top = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.SpaceEvenly) {
            rows.forEach { (label, fraction, cells) ->
                val percent = TimeProgress.percent(fraction)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "$label : $percent %" }) {
                    Caption(label, Modifier.width(56.dp))
                    Canvas(Modifier.weight(1f).height(10.dp)) {
                        val step = size.width / cells
                        val r = (minOf(step, size.height) * 0.36f).coerceAtLeast(1f)
                        val filled = (fraction * cells).toInt()
                        for (i in 0 until cells) {
                            val color = when {
                                i < filled -> Color.White.copy(alpha = 0.9f)
                                i == filled -> accent
                                else -> Color.White.copy(alpha = 0.16f)
                            }
                            drawCircle(color, r, Offset(step * (i + 0.5f), size.height / 2))
                        }
                    }
                    Text("$percent %", color = WidgetMuted, fontSize = 11.sp, textAlign = TextAlign.End, modifier = Modifier.width(40.dp))
                }
            }
        }
    }
}

/** « Horloge en mots » (T-130): « Il est dix heures et quart », to the nearest five minutes. */
@Composable
internal fun WordClockWidget(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val now = rememberNow(30_000)
    val text = WordClock.text(LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault()).toLocalTime())
    OfficialCard(modifier, onClick = { context.launchOrToast(Intent(AlarmClock.ACTION_SHOW_ALARMS), "l'horloge") }, clickLabel = "Ouvrir l'horloge") {
        BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.CenterStart) {
            val words = text.removePrefix("Il est ")
            val size = (maxWidth.value / 9f).coerceIn(14f, 30f)
            Column {
                Caption("Il est")
                Text(words, color = WidgetText, fontSize = size.sp, lineHeight = (size * 1.15f).sp, fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Place of the « Soleil » widget, resolved from its setting (T-130). */
sealed interface SunPlace {
    data object Loading : SunPlace
    data object NeedsPermission : SunPlace
    data object Unknown : SunPlace
    data class Ready(val place: GeoPlace) : SunPlace
}

@HiltViewModel
class SunViewModel @Inject constructor(private val location: DeviceLocation) : ViewModel() {
    fun place(choice: WeatherPlaceSetting.Choice): Flow<SunPlace> = flow {
        when (choice) {
            is WeatherPlaceSetting.Choice.Fixed -> emit(SunPlace.Ready(choice.place))
            WeatherPlaceSetting.Choice.Here -> while (true) {
                if (!location.permitted()) {
                    emit(SunPlace.NeedsPermission)
                    return@flow
                }
                emit(location.current()?.let { SunPlace.Ready(it) } ?: SunPlace.Unknown)
                delay(30 * 60_000L)
            }
        }
    }
}

/** « Soleil » (T-130): rise, set, golden hours and length of the day, computed on the phone. */
@Composable
internal fun SunWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: SunViewModel = hiltViewModel()) {
    val choice = WeatherPlaceSetting.read(settings)
    var permissionTick by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionTick++ }
    val flow = remember(viewModel, choice, permissionTick) { choice?.let { viewModel.place(it) } }
    val place by (flow ?: remember { kotlinx.coroutines.flow.flowOf(SunPlace.Loading) }).collectAsStateWithLifecycle(initialValue = SunPlace.Loading)
    val now = rememberNow(60_000)
    OfficialCard(modifier, onSettings = onSettings) {
        if (choice == null) {
            WidgetMessage("Touchez pour choisir une ville", Modifier.clickable(onClick = onSettings))
            return@OfficialCard
        }
        when (val p = place) {
            SunPlace.Loading -> WidgetSkeleton(lines = 2)
            SunPlace.Unknown -> WidgetMessage("Position inconnue pour l'instant")
            SunPlace.NeedsPermission -> Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Le soleil de votre position demande l'accès à la position approximative", color = WidgetMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                TextButton(onClick = { ask.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }) { Text("Autoriser", color = WidgetText) }
            }
            is SunPlace.Ready -> SunBody(p.place, now)
        }
    }
}

@Composable
private fun SunBody(place: GeoPlace, nowMillis: Long) {
    val zone = ZoneId.systemDefault()
    val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
    val today = SunDay.of(now.toLocalDate(), place.latitude, place.longitude, zone)
    val tomorrow = SunDay.of(now.toLocalDate().plusDays(1), place.latitude, place.longitude, zone)
    val fmt = DateTimeFormatter.ofPattern("HH:mm")
    val accent = LocalLauncherTheme.current.accent
    val rise = today.sunrise
    val set = today.sunset
    val line = when {
        rise == null || set == null -> if (today.polarDay) "Le soleil ne se couche pas" else "Le soleil ne se lève pas"
        now.isBefore(rise) -> "Lever dans " + ShortDurations.text(java.time.Duration.between(now, rise))
        now.isBefore(set) -> (if (today.golden(now)) "Heure dorée · " else "") + "coucher dans " + ShortDurations.text(java.time.Duration.between(now, set))
        else -> tomorrow.sunrise?.let { "Lever dans " + ShortDurations.text(java.time.Duration.between(now, it)) } ?: "Nuit"
    }
    val length = today.dayLength?.let { "${it.toHours()} h ${"%02d".format(java.util.Locale.ROOT, it.toMinutes() % 60)} de jour" }
    BoxWithConstraints(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)) {
        val tall = maxHeight >= 110.dp
        Column(Modifier.fillMaxSize().semantics(mergeDescendants = true) {
            contentDescription = "Soleil à ${place.name} : lever ${rise?.format(fmt) ?: "aucun"}, coucher ${set?.format(fmt) ?: "aucun"}, $line"
        }) {
            Row(Modifier.padding(end = 22.dp)) {
                Caption(place.name, Modifier.weight(1f))
                length?.let { Caption(it) }
            }
            if (tall && rise != null && set != null) {
                // The sun's arc between rise and set, the sun where it is now.
                Canvas(Modifier.fillMaxWidth().weight(1f).padding(vertical = 4.dp)) {
                    val base = size.height * 0.92f
                    val left = size.width * 0.04f
                    val right = size.width * 0.96f
                    val top = size.height * 0.08f
                    fun point(t: Float): Offset {
                        val x = left + (right - left) * t
                        val y = base - (base - top) * (1 - (2 * t - 1) * (2 * t - 1))
                        return Offset(x, y)
                    }
                    drawLine(Color.White.copy(alpha = 0.2f), Offset(0f, base), Offset(size.width, base), strokeWidth = 1.dp.toPx())
                    var prev = point(0f)
                    for (i in 1..40) {
                        val next = point(i / 40f)
                        drawLine(Color.White.copy(alpha = 0.25f), prev, next, strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
                        prev = next
                    }
                    val span = java.time.Duration.between(rise, set).toMillis().toFloat()
                    val t = (java.time.Duration.between(rise, now).toMillis() / span).coerceIn(0f, 1f)
                    var walked = point(0f)
                    for (i in 1..40) {
                        val f = t * i / 40f
                        val next = point(f)
                        drawLine(Color.White.copy(alpha = 0.9f), walked, next, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                        walked = next
                    }
                    if (now.isAfter(rise) && now.isBefore(set)) drawCircle(accent, 6.dp.toPx(), point(t))
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Column {
                    Figure(rise?.format(fmt) ?: "--:--", 20f)
                    Caption("Lever")
                }
                Text(line, color = WidgetMuted, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.weight(1f).padding(horizontal = 6.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Figure(set?.format(fmt) ?: "--:--", 20f)
                    Caption("Coucher")
                }
            }
        }
    }
}

/**
 * « Focus » (T-130): Pomodoro. Starting a work run or a break asks the phone's clock to ring at its
 * end (AlarmClock.ACTION_SET_TIMER, without opening it), as the « Minuteur » does; the run starts
 * here only when the clock took the timer. « Arrêt » ends it here and opens the clock's timers to
 * stop the one ringing there (an app cannot cancel it, revue #125).
 */
@Composable
internal fun FocusWidget(handle: OfficialSettingsHandle, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = handle.values.orEmpty()
    val state = FocusState.fromSettings(settings)
    val zone = ZoneId.systemDefault()
    val now = rememberNow(1_000)
    val today = LocalDate.now(zone)
    val view = state.at(now, today)
    val work = FocusState.minutes(settings[OfficialSettingsSpec.FOCUS_WORK], FocusState.DEFAULT_WORK)
    val pause = FocusState.minutes(settings[OfficialSettingsSpec.FOCUS_BREAK], FocusState.DEFAULT_BREAK)
    val accent = LocalLauncherTheme.current.accent
    // From the stored state, not the one of the last drawing (two quick taps, a run just ended).
    fun save(next: (FocusState, Long, LocalDate) -> FocusState) = handle.update { old ->
        old - FocusState.KEYS + next(FocusState.fromSettings(old), System.currentTimeMillis(), LocalDate.now(zone)).toSettings()
    }
    fun begin(phase: FocusState.Phase, minutes: Int) {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, minutes * 60)
            .putExtra(AlarmClock.EXTRA_MESSAGE, if (phase == FocusState.Phase.WORK) "Focus : pause" else "Focus : au travail")
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        if (context.launchOrToast(intent, "l'horloge (minuteur)")) save { s, at, day -> s.start(phase, minutes, at, day) }
    }
    fun end() {
        save { s, at, day -> s.stop(at, day) }
        context.launchOrToast(Intent(AlarmClock.ACTION_SHOW_TIMERS), "les minuteurs")
    }
    val total = (if (view.phase == FocusState.Phase.BREAK) pause else work) * 60_000L
    val left = view.leftMillis
    val text = "%02d:%02d".format(left / 60_000, (left / 1000) % 60)
    OfficialCard(modifier, onSettings = onSettings) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row(Modifier.padding(end = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                Caption(
                    when {
                        view.justFinished == FocusState.Phase.WORK -> "Séance finie"
                        view.phase == FocusState.Phase.IDLE -> "Focus"
                        else -> view.phase.label
                    },
                    Modifier.weight(1f),
                )
                Caption("${view.sessionsToday} auj.", color = accent)
            }
            Spacer(Modifier.weight(1f))
            Figure(if (view.phase == FocusState.Phase.IDLE) "%02d:00".format(work) else text, 34f,
                Modifier.semantics { contentDescription = "Focus, ${view.phase.label}, ${left / 60_000} minutes restantes" })
            if (view.phase != FocusState.Phase.IDLE) {
                val progress = if (total > 0) 1f - left.toFloat() / total else 0f
                Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(accent))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                when {
                    view.phase == FocusState.Phase.IDLE && view.justFinished == FocusState.Phase.WORK -> {
                        SmallButton("Pause $pause min") { begin(FocusState.Phase.BREAK, pause) }
                    }
                    view.phase == FocusState.Phase.IDLE -> SmallButton("Démarrer") { begin(FocusState.Phase.WORK, work) }
                    else -> SmallButton("Arrêt", outlined = true) { end() }
                }
            }
        }
    }
}

/** « Respiration » (T-130): a breathing guide, started by a tap; it stops after five minutes. */
@Composable
internal fun BreathWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val pattern = BreathPattern.of(settings[OfficialSettingsSpec.PATTERN])
    var startedAt by rememberSaveable { mutableLongStateOf(0L) }
    val running = startedAt > 0
    val now = rememberNow(if (running) 100 else 60_000)
    if (running && now - startedAt > 5 * 60_000L) startedAt = 0L
    val moment = if (running) pattern.at((now - startedAt).coerceAtLeast(0L)) else null
    OfficialCard(modifier, onClick = { startedAt = if (running) 0L else System.currentTimeMillis() }, clickLabel = if (running) "Arrêter" else "Commencer", onSettings = onSettings) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Caption(pattern.label, Modifier.padding(end = 22.dp))
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val scale = 0.45f + 0.55f * (moment?.fullness ?: 0f)
                Box(
                    Modifier.fillMaxSize(0.8f).aspectRatio(1f).scale(scale).clip(CircleShape)
                        .background(Color.White.copy(alpha = if (running) 0.85f else 0.25f)),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(moment?.word ?: "Touchez pour commencer", color = WidgetText, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1)
                moment?.let { Figure(it.secondsLeft.toString(), 18f) }
            }
        }
    }
}

