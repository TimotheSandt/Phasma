package com.phasma.launcher.widgets.custom

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.phasma.launcher.core.theme.LocalLauncherTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Gives the F1 widget its frames ([F1Repository], shared by every F1 widget). */
@HiltViewModel
class F1WidgetViewModel @Inject constructor(private val repository: F1Repository) : ViewModel() {
    fun frames(fast: Boolean): Flow<F1UiState> = repository.frames(fast)
}

private val ReplayColor = Color(0xFFFFB300)
private val LiveColor = Color(0xFFE53935)
private val TrackColor = Color.White.copy(alpha = 0.55f)
private val Muted = Color.White.copy(alpha = 0.7f)

/**
 * Official PHASMA widget « F1 en direct » (T-74): circuit outline, the cars as dots in their team
 * colour with their acronym, and a compact classification. Data from OpenF1 (free tier): a finished
 * race is replayed and always labelled « Relecture »; « Direct » only appears for a live session,
 * which needs a paid access PHASMA does not have (Q-29, docs/GAPS.md).
 *
 * [fast]: a Screen State showing this widget is active, so the replay runs continuously; otherwise
 * one snapshot a minute ([F1Cadence]). Collection stops when the widget leaves the screen or the
 * app goes to the background ([collectAsStateWithLifecycle]): no network then.
 */
@Composable
fun F1Widget(
    fast: Boolean,
    modifier: Modifier = Modifier,
    viewModel: F1WidgetViewModel = hiltViewModel(),
) {
    val flow = remember(viewModel, fast) { viewModel.frames(fast) }
    val state by flow.collectAsStateWithLifecycle(initialValue = F1UiState.Loading)
    Surface(
        modifier = modifier.fillMaxSize(),
        color = Color.Black.copy(alpha = 0.55f),
        // Rounded like the other launcher tiles (theme, T-71).
        shape = LocalLauncherTheme.current.tileShape,
    ) {
        when (val current = state) {
            F1UiState.Loading -> Message("F1 · chargement…")
            is F1UiState.Unavailable -> Message("F1 · ${current.message}")
            is F1UiState.Ready -> F1FrameContent(current.frame)
        }
    }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Muted, fontSize = 13.sp)
    }
}

@Composable
private fun F1FrameContent(frame: F1Frame) {
    val description = buildString {
        append(if (frame.live) "F1 en direct, " else "F1, relecture, ")
        append(frame.title)
        if (frame.standings.isNotEmpty()) {
            append(". En tête : ")
            append(frame.standings.take(3).joinToString(", ") { it.acronym })
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp).semantics { contentDescription = description }) {
        val wide = maxWidth >= 220.dp && maxWidth > maxHeight
        val rows = ((maxHeight.value - 40f) / 15f).toInt().coerceIn(3, 10)
        Column(Modifier.fillMaxSize()) {
            Header(frame)
            Row(Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp)) {
                TrackCanvas(frame, Modifier.weight(1f).fillMaxHeight())
                if (wide) Standings(frame, rows)
            }
            if (!wide && frame.standings.isNotEmpty()) {
                Text(
                    frame.standings.take(5).withIndex().joinToString("  ") { (i, d) -> "${i + 1} ${d.acronym}" },
                    color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            // Track status (flag, safety car) first; the "session running" note never hides it.
            listOfNotNull(frame.status, frame.inProgress).forEach {
                Text(it, color = Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Header(frame: F1Frame) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            if (frame.live) "DIRECT" else "RELECTURE",
            color = Color.Black,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .background(if (frame.live) LiveColor else ReplayColor, RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp),
        )
        Text(
            frame.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        Text(frame.elapsed, color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun Standings(frame: F1Frame, rows: Int) {
    Column(Modifier.width(64.dp).padding(start = 6.dp)) {
        frame.standings.take(rows).forEachIndexed { i, driver ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = Muted, fontSize = 10.sp, modifier = Modifier.width(16.dp))
                Box(Modifier.size(6.dp).background(Color(driver.teamColour), CircleShape))
                Text(" ${driver.acronym}", color = Color.White, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun TrackCanvas(frame: F1Frame, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val track = frame.track
    if (track == null) {
        Box(modifier, contentAlignment = Alignment.Center) { Text("Tracé indisponible", color = Muted, fontSize = 11.sp) }
        return
    }
    Canvas(modifier) {
        val dot = 4.dp.toPx()
        val projection = track.frame(size.width, size.height, paddingPx = dot * 2)
        val path = Path()
        track.points.forEachIndexed { i, p ->
            val q = projection.project(p)
            if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y)
        }
        if (CircuitTracks.isClosed(track)) path.close()
        drawPath(path, TrackColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val labels = size.minDimension >= 120.dp.toPx()
        frame.cars.forEach { car ->
            val q = projection.project(car.point)
            val center = Offset(q.x, q.y)
            drawCircle(Color.Black, radius = dot + 1.dp.toPx(), center = center)
            drawCircle(Color(car.driver.teamColour), radius = dot, center = center)
            if (labels && (car.position ?: Int.MAX_VALUE) <= LABELLED_CARS) {
                drawText(
                    measurer,
                    car.driver.acronym,
                    topLeft = Offset(q.x + dot + 1.dp.toPx(), q.y - dot * 2),
                    style = TextStyle(color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

/** Cars whose acronym is written next to their dot (the others: dot only, to stay readable). */
private const val LABELLED_CARS = 5
