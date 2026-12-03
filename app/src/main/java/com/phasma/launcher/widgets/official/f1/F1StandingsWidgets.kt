package com.phasma.launcher.widgets.official.f1

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.widgets.official.OfficialCard
import com.phasma.launcher.widgets.official.WidgetMessage
import com.phasma.launcher.widgets.official.WidgetMuted
import com.phasma.launcher.widgets.official.WidgetText
import com.phasma.launcher.widgets.official.rememberNow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

/** Result of an F1 read: data, or the message of the last failure (with the previous data, if any). */
data class F1Ui<T>(val value: T?, val error: String? = null)

/** F1 data without an account (T-94): Jolpica, every 30 min while a widget is shown. */
@HiltViewModel
class F1StandingsViewModel @Inject constructor(private val source: JolpicaClient) : ViewModel() {

    fun drivers(): Flow<F1Ui<Standings<DriverStanding>>> = poll { source.drivers() }
    fun teams(): Flow<F1Ui<Standings<TeamStanding>>> = poll { source.teams() }
    fun next(): Flow<F1Ui<F1Race>> = poll { source.next() }
    fun last(): Flow<F1Ui<LastRace>> = poll { source.last() }

    private fun <T : Any> poll(read: suspend () -> T?): Flow<F1Ui<T>> = flow {
        var last: T? = null
        while (true) {
            val ok = try {
                last = read() ?: last
                emit(F1Ui(last, if (last == null) "Pas de données pour l'instant" else null))
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: F1DataException) {
                Log.w("F1Standings", "F1 read failed: ${e.message}")
                emit(F1Ui(last, e.message))
                false
            }
            delay(if (ok) JolpicaClient.TTL_MILLIS else 120_000)
        }
    }
}

/** Pure formats of the F1 widgets (T-94). */
object F1Format {
    /** `427`, `12,5`. */
    fun points(value: Double): String = if (value % 1.0 == 0.0) value.toLong().toString() else "%.1f".format(Locale.FRENCH, value)

    /** `J-3`, `dans 5 h 20`, `dans 12 min`, `en cours`. */
    fun until(start: Instant, now: Instant): String {
        val minutes = java.time.Duration.between(now, start).toMinutes()
        return when {
            minutes < 0 -> "en cours"
            minutes < 60 -> "dans $minutes min"
            minutes < 24 * 60 -> "dans ${minutes / 60} h ${"%02d".format(Locale.ROOT, minutes % 60)}"
            else -> "J-${(minutes + 24 * 60 - 1) / (24 * 60)}"
        }
    }

    /** Gap to the leader: `—` for the leader, else `-111`. */
    fun gap(points: Double, leader: Double): String = if (points >= leader) "—" else "-" + points(leader - points)
}

@Composable
private fun TeamBar(teamId: String) {
    Box(Modifier.width(3.dp).height(12.dp).background(Color(F1Teams.colour(teamId)), RoundedCornerShape(1.dp)))
}

@Composable
private fun Header(title: String, detail: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = WidgetText, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        detail?.let { Text(it, color = WidgetMuted, fontSize = 10.sp) }
    }
}

/** « F1 · Pilotes » (T-94): drivers' standings, as many rows as fit. */
@Composable
fun F1DriversWidget(modifier: Modifier = Modifier, viewModel: F1StandingsViewModel = hiltViewModel()) {
    val flow = remember(viewModel) { viewModel.drivers() }
    val ui by flow.collectAsStateWithLifecycle(initialValue = F1Ui(null))
    OfficialCard(modifier) {
        val s = ui.value
        if (s == null) {
            ui.error?.let { WidgetMessage(it) } ?: com.phasma.launcher.widgets.official.WidgetSkeleton(lines = 4)
            return@OfficialCard
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp)) {
            val rows = ((maxHeight.value - 22f) / 17f).toInt().coerceIn(1, s.rows.size.coerceAtLeast(1))
            val wide = maxWidth >= 200.dp
            Column(Modifier.fillMaxSize()) {
                Header("Pilotes ${s.season}", "après ${s.round} GP" + (ui.error?.let { " · hors ligne" } ?: ""))
                val leader = s.rows.firstOrNull()?.points ?: 0.0
                s.rows.take(rows).forEach { d ->
                    Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${d.position}", color = WidgetMuted, fontSize = 11.sp, modifier = Modifier.width(20.dp))
                        TeamBar(d.teamId)
                        Text(
                            if (wide) " ${d.name}" else " ${d.code}", color = WidgetText, fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                        )
                        if (wide) Text(F1Format.gap(d.points, leader), color = WidgetMuted, fontSize = 10.sp, modifier = Modifier.padding(end = 8.dp))
                        Text(F1Format.points(d.points), color = WidgetText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

/** « F1 · Constructeurs » (T-94). */
@Composable
fun F1TeamsWidget(modifier: Modifier = Modifier, viewModel: F1StandingsViewModel = hiltViewModel()) {
    val flow = remember(viewModel) { viewModel.teams() }
    val ui by flow.collectAsStateWithLifecycle(initialValue = F1Ui(null))
    OfficialCard(modifier) {
        val s = ui.value
        if (s == null) {
            ui.error?.let { WidgetMessage(it) } ?: com.phasma.launcher.widgets.official.WidgetSkeleton(lines = 4)
            return@OfficialCard
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp)) {
            val rows = ((maxHeight.value - 22f) / 17f).toInt().coerceIn(1, s.rows.size.coerceAtLeast(1))
            Column(Modifier.fillMaxSize()) {
                Header("Constructeurs ${s.season}", "après ${s.round} GP" + (ui.error?.let { " · hors ligne" } ?: ""))
                val leader = s.rows.firstOrNull()?.points ?: 0.0
                s.rows.take(rows).forEach { t ->
                    Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${t.position}", color = WidgetMuted, fontSize = 11.sp, modifier = Modifier.width(20.dp))
                        TeamBar(t.teamId)
                        Text(" ${t.name}", color = WidgetText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(F1Format.gap(t.points, leader), color = WidgetMuted, fontSize = 10.sp, modifier = Modifier.padding(end = 8.dp))
                        Text(F1Format.points(t.points), color = WidgetText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

/** « F1 · Prochain GP » (T-94): name, countdown to the next session, the weekend's sessions in local time. */
@Composable
fun F1NextRaceWidget(modifier: Modifier = Modifier, viewModel: F1StandingsViewModel = hiltViewModel()) {
    val flow = remember(viewModel) { viewModel.next() }
    val ui by flow.collectAsStateWithLifecycle(initialValue = F1Ui(null))
    val now = Instant.ofEpochMilli(rememberNow(60_000))
    OfficialCard(modifier) {
        val race = ui.value
        if (race == null) {
            ui.error?.let { WidgetMessage(it) } ?: com.phasma.launcher.widgets.official.WidgetSkeleton(lines = 4)
            return@OfficialCard
        }
        val zone = ZoneId.systemDefault()
        val upcoming = race.sessions.firstOrNull { it.start.plusSeconds(2 * 3_600) > now }
        val fmt = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.FRENCH)
        BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp)) {
            val showSessions = maxHeight >= 110.dp
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Manche ${race.round} · ${race.locality}", color = WidgetMuted, fontSize = 10.sp, maxLines = 1)
                Text(race.name, color = WidgetText, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                upcoming?.let { s ->
                    Text("${s.name} ${F1Format.until(s.start, now)}", color = Color(0xFFE53935), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                if (showSessions) {
                    race.sessions.forEach { s ->
                        val past = s.start.plusSeconds(2 * 3_600) <= now
                        Row(Modifier.fillMaxWidth()) {
                            Text(s.name, color = if (past) WidgetMuted.copy(alpha = 0.4f) else WidgetMuted, fontSize = 10.sp, modifier = Modifier.weight(1f))
                            Text(s.start.atZone(zone).format(fmt), color = if (past) WidgetMuted.copy(alpha = 0.4f) else WidgetText, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }
}

/** « F1 · Dernier GP » (T-94): podium and points of the last race, fastest lap marked. */
@Composable
fun F1LastRaceWidget(modifier: Modifier = Modifier, viewModel: F1StandingsViewModel = hiltViewModel()) {
    val flow = remember(viewModel) { viewModel.last() }
    val ui by flow.collectAsStateWithLifecycle(initialValue = F1Ui(null))
    OfficialCard(modifier) {
        val last = ui.value
        if (last == null) {
            ui.error?.let { WidgetMessage(it) } ?: com.phasma.launcher.widgets.official.WidgetSkeleton(lines = 4)
            return@OfficialCard
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp)) {
            val rows = ((maxHeight.value - 22f) / 17f).toInt().coerceIn(1, 10)
            Column(Modifier.fillMaxSize()) {
                Header(last.race.name, "manche ${last.race.round}")
                last.results.take(rows).forEach { r ->
                    Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${r.position}", color = WidgetMuted, fontSize = 11.sp, modifier = Modifier.width(20.dp))
                        TeamBar(r.teamId)
                        Text(" ${r.code}" + if (r.fastestLap) " ⏱" else "", color = WidgetText, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(r.time ?: r.status, color = WidgetMuted, fontSize = 10.sp, maxLines = 1, modifier = Modifier.padding(end = 8.dp))
                        Text("+" + F1Format.points(r.points), color = WidgetText, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
