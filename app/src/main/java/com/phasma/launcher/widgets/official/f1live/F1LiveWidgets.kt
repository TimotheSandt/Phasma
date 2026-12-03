package com.phasma.launcher.widgets.official.f1live

import android.content.Intent
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.widgets.official.OfficialCard
import com.phasma.launcher.widgets.official.OfficialSettingsSpec
import com.phasma.launcher.widgets.official.WidgetMessage
import com.phasma.launcher.widgets.official.WidgetMuted
import com.phasma.launcher.widgets.official.WidgetText
import com.phasma.launcher.widgets.official.f1.F1Format
import com.phasma.launcher.widgets.official.rememberNow
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class F1LiveViewModel @Inject constructor(repository: LiveTimingRepository) : ViewModel() {
    val state = repository.state
}

private val Live = Color(0xFFE53935)
private val Purple = Color(0xFFB388FF)
private val Green = Color(0xFF66BB6A)
private val Yellow = Color(0xFFFFD54F)

private fun SegmentColor.color(): Color = when (this) {
    SegmentColor.PURPLE -> Purple
    SegmentColor.GREEN -> Green
    SegmentColor.YELLOW -> Yellow
    SegmentColor.PIT -> Color(0xFF4FC3F7)
    SegmentColor.NONE -> Color.White.copy(alpha = 0.15f)
}

/** Header line with the « DIRECT » badge, the session, the lap and the track status. */
@Composable
private fun LiveHeader(s: LiveSession) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "DIRECT", color = Color.Black, fontSize = 9.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.background(Live, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
        )
        Text(s.title, color = WidgetText, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (s.lap != null) Text("Tour ${s.lap}" + (s.totalLaps?.let { "/$it" } ?: ""), color = WidgetMuted, fontSize = 10.sp)
    }
    s.trackStatus?.let { Text(it, color = Yellow, fontSize = 10.sp, maxLines = 1) }
}

/**
 * Card of a live widget: the setup and waiting states (no account, expired token, no session) are
 * drawn here, a tap then opens the F1 TV account screen; [content] gets the live session.
 */
@Composable
private fun LiveCard(modifier: Modifier, onSettings: (() -> Unit)?, viewModel: F1LiveViewModel, content: @Composable (LiveSession) -> Unit) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle(initialValue = LiveUi.Connecting)
    val openAccount = { context.startActivity(Intent(context, F1AccountActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    OfficialCard(modifier, onClick = if (state !is LiveUi.Live) openAccount else null, clickLabel = "Compte F1 TV", onSettings = onSettings) {
        when (val s = state) {
            LiveUi.NeedsLogin -> WidgetMessage("F1 TV · touchez pour vous connecter à votre compte F1 (abonnement F1 TV)")
            is LiveUi.Expired -> WidgetMessage("F1 TV · connexion expirée, touchez pour vous reconnecter")
            LiveUi.Refused -> WidgetMessage("F1 TV · jeton refusé par F1, touchez pour vous reconnecter ou tester le direct")
            LiveUi.Connecting -> WidgetMessage("F1 TV · connexion au direct…")
            is LiveUi.Failed -> WidgetMessage("F1 TV · ${s.message}")
            is LiveUi.Waiting -> {
                val next = s.session
                Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("F1 TV · en attente de séance", color = WidgetMuted, fontSize = 11.sp)
                    if (next != null) {
                        val at = next.start.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE d MMM HH:mm", Locale.FRENCH))
                        Text("${s.race ?: ""} · ${next.name}", color = WidgetText, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 2)
                        Text("$at (${F1Format.until(next.start, Instant.now())})", color = WidgetMuted, fontSize = 10.sp)
                    }
                }
            }
            is LiveUi.Live -> Box(Modifier.fillMaxSize().padding(8.dp)) { content(s.session) }
        }
    }
}

/** « F1 TV · Classement en direct » (T-95): order, gap or interval, best lap, tyre. */
@Composable
fun F1LiveTimingWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: F1LiveViewModel = hiltViewModel()) {
    val column = settings[OfficialSettingsSpec.COLUMN] ?: "interval"
    LiveCard(modifier, onSettings, viewModel) { s ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val rows = ((maxHeight.value - 26f) / 15f).toInt().coerceIn(1, 22)
            val wide = maxWidth >= 220.dp
            Column(Modifier.fillMaxSize()) {
                LiveHeader(s)
                s.drivers.take(rows).forEach { d ->
                    Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${d.position ?: "–"}", color = WidgetMuted, fontSize = 10.sp, modifier = Modifier.width(18.dp))
                        Box(Modifier.width(3.dp).height(11.dp).background(Color(d.teamColour), RoundedCornerShape(1.dp)))
                        Text(" ${d.code}", color = if (d.retired) WidgetMuted else WidgetText, fontSize = 11.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(40.dp))
                        val value = when {
                            d.retired -> "abandon"
                            d.inPit -> "stand"
                            column == "leader" -> d.gapToLeader
                            column == "best" -> d.bestLap
                            else -> d.interval
                        }
                        Text(value ?: "", color = WidgetText, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1, modifier = Modifier.weight(1f))
                        if (wide && column != "best") Text(d.bestLap ?: "", color = WidgetMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(end = 6.dp))
                        LiveModel.tyreLetter(d.tyre)?.let { Text(it, color = tyreColor(it), fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}

private fun tyreColor(letter: String): Color = when (letter) {
    "S" -> Color(0xFFE53935)
    "M" -> Color(0xFFFFD54F)
    "H" -> Color.White
    "I" -> Color(0xFF66BB6A)
    else -> Color(0xFF42A5F5)
}

/** « F1 TV · Points provisoires » (T-95): championship as it would be if the race ended now. */
@Composable
fun F1LivePointsWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: F1LiveViewModel = hiltViewModel()) {
    val teams = settings[OfficialSettingsSpec.COLUMN] == "teams"
    LiveCard(modifier, onSettings, viewModel) { s ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val rows = ((maxHeight.value - 26f) / 15f).toInt().coerceIn(1, 22)
            Column(Modifier.fillMaxSize()) {
                LiveHeader(s)
                if (s.prediction.isEmpty()) {
                    Text("Points provisoires disponibles pendant la course", color = WidgetMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                }
                if (teams) {
                    s.teamPrediction.take(rows).forEach { t ->
                        PredictionLine(t.predictedPosition, t.position, null, t.name, t.points, t.predictedPoints)
                    }
                } else {
                    s.prediction.take(rows).forEach { p ->
                        PredictionLine(p.predictedPosition, p.position, p.teamColour, p.code, p.points, p.predictedPoints)
                    }
                }
            }
        }
    }
}

@Composable
private fun PredictionLine(predicted: Int, current: Int, colour: Long?, name: String, points: Double, predictedPoints: Double) {
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$predicted", color = WidgetMuted, fontSize = 10.sp, modifier = Modifier.width(18.dp))
        val move = current - predicted
        Text(if (move > 0) "▲" else if (move < 0) "▼" else " ", color = if (move > 0) Green else Live, fontSize = 8.sp, modifier = Modifier.width(10.dp))
        colour?.let { Box(Modifier.width(3.dp).height(11.dp).background(Color(it), RoundedCornerShape(1.dp))) }
        Text(" $name", color = WidgetText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(F1Format.points(predictedPoints), color = WidgetText, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        val gain = predictedPoints - points
        Text(if (gain > 0) " +" + F1Format.points(gain) else "", color = Green, fontSize = 9.sp, modifier = Modifier.width(30.dp))
    }
}

/**
 * « F1 TV · Pilote en direct » (T-95): one driver's running lap, its sectors with their colour,
 * the mini-sectors, last and best lap, gap ahead and behind.
 */
@Composable
fun F1LiveDriverWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: F1LiveViewModel = hiltViewModel()) {
    val wanted = settings[OfficialSettingsSpec.DRIVER]?.trim()?.uppercase().orEmpty()
    val now = rememberNow(100)
    LiveCard(modifier, onSettings, viewModel) { s ->
        val d = s.drivers.firstOrNull { it.code == wanted || it.number == wanted } ?: s.drivers.firstOrNull()
        if (d == null) {
            WidgetMessage("Aucun pilote")
            return@LiveCard
        }
        val behind = s.drivers.getOrNull(s.drivers.indexOf(d) + 1)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(4.dp).height(16.dp).background(Color(d.teamColour), RoundedCornerShape(1.dp)))
                Text(" P${d.position ?: "–"} ${d.code}", color = WidgetText, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                LiveModel.tyreLetter(d.tyre)?.let { Text(it, color = tyreColor(it), fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }
            // Running lap: from the feed time of the last lap change, moved forward with the phone's clock.
            val running = d.lapStartedAt?.let { start -> s.at?.let { at -> (at.toEpochMilli() - start.toEpochMilli()) + (now - s.receivedAt) } }
            Text(
                when {
                    d.retired -> "Abandon"
                    d.inPit -> "Au stand"
                    running != null && running in 0..(6 * 60_000L) -> LiveModel.lapClock(running)
                    else -> d.lastLap ?: "—"
                },
                color = WidgetText, fontSize = 26.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Light,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                d.sectors.forEachIndexed { i, sector ->
                    Column(Modifier.weight(1f)) {
                        Text("S${i + 1} ${sector.time ?: ""}", color = sector.color.color().takeIf { sector.color != SegmentColor.NONE } ?: WidgetMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
                        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                            val n = sector.segments.size.coerceAtLeast(1)
                            val gap = 1.dp.toPx()
                            val w = (size.width - gap * (n - 1)) / n
                            sector.segments.forEachIndexed { j, seg ->
                                drawRoundRect(seg.color(), Offset(j * (w + gap), 0f), Size(w, size.height), CornerRadius(1.dp.toPx()))
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth()) {
                Text("Dernier ${d.lastLap ?: "—"}", color = d.lastLapColor.color().takeIf { d.lastLapColor != SegmentColor.NONE } ?: WidgetMuted, fontSize = 10.sp, modifier = Modifier.weight(1f))
                Text("Meilleur ${d.bestLap ?: "—"}", color = WidgetMuted, fontSize = 10.sp)
            }
            Row(Modifier.fillMaxWidth()) {
                Text("Devant ${d.interval ?: "—"}", color = WidgetMuted, fontSize = 10.sp, modifier = Modifier.weight(1f))
                Text("Derrière ${behind?.interval ?: "—"}", color = WidgetMuted, fontSize = 10.sp)
            }
        }
    }
}
