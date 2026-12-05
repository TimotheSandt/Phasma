package com.phasma.launcher.screenstates.editor

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.phasma.launcher.core.theme.HomeMirror
import com.phasma.launcher.core.theme.PhasmaThemeSettings
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.StateTrigger
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/** Height of one hour on the day's timeline (EE2). */
private val HOUR = 24.dp

/**
 * « Ma journée » (T-114, choice EE2 of Q-52): the scheduled states laid on a day (the one shown
 * wins where two overlap, as on the phone), a line at the current time, then the states that come
 * in live over the schedule (widget, agenda) and the manual ones. Touching a state opens it.
 */
@Composable
internal fun DayView(states: List<ScreenState>, activeId: String?, onEdit: (ScreenState) -> Unit) {
    val today = remember { LocalDate.now().dayOfWeek }
    var day by rememberSaveable { mutableStateOf(today) }
    val bands = remember(states, day) { DayTimeline.bands(states, day) }
    val live = remember(states) { DayTimeline.live(states) }
    val manual = remember(states) { states.filter { it.trigger == StateTrigger.Manual } }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            DayOfWeek.entries.forEach { d ->
                FilterChip(
                    selected = d == day,
                    onClick = { day = d },
                    label = { Text(d.getDisplayName(TextStyle.SHORT, Locale.FRANCE)) },
                )
            }
        }
        if (bands.isEmpty()) {
            Text(
                "Aucun état planifié ce jour-là : l'accueil habituel s'affiche, sauf déclencheur en direct.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Timeline(bands, activeId, showNow = day == today, onEdit = onEdit)
        }
        if (live.isNotEmpty()) {
            Text("En direct, par-dessus le planning", style = MaterialTheme.typography.titleSmall)
            StateChips(live, onEdit)
        }
        if (manual.isNotEmpty()) {
            Text("À la main", style = MaterialTheme.typography.titleSmall)
            StateChips(manual, onEdit)
        }
    }
}

@Composable
private fun Timeline(bands: List<DayTimeline.Band>, activeId: String?, showNow: Boolean, onEdit: (ScreenState) -> Unit) {
    val line = MaterialTheme.colorScheme.outlineVariant
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.fillMaxWidth().height(HOUR * 24)) {
        for (h in 0..24 step 3) {
            Row(Modifier.offset(y = HOUR * h - 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(DayTimeline.hourLabel(h * 60), style = MaterialTheme.typography.labelSmall, color = muted, modifier = Modifier.width(44.dp))
                Box(Modifier.weight(1f).height(1.dp).background(line))
            }
        }
        bands.forEach { band ->
            val accent = Color(band.state.accentColor.toInt())
            val ink = if (accent.luminance() > 0.45f) Color.Black else Color.White
            val top = HOUR * (band.startMinute / 60f)
            val height = HOUR * ((band.endMinute - band.startMinute) / 60f)
            val span = "${DayTimeline.hourLabel(band.startMinute)} – ${DayTimeline.hourLabel(band.endMinute)}"
            Box(
                Modifier
                    .padding(start = 48.dp)
                    .offset(y = top)
                    .fillMaxWidth()
                    .height(height - 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (band.state.id == activeId) accent else accent.copy(alpha = 0.8f))
                    .clickable(role = Role.Button, onClickLabel = "Modifier ${band.state.name}") { onEdit(band.state) }
                    .semantics { contentDescription = "${band.state.name}, $span" }
                    .padding(horizontal = 10.dp, vertical = 2.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(band.state.name, color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (height >= 18.dp) Text(span, color = ink.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
        if (showNow) {
            var minute by remember { mutableIntStateOf(LocalTime.now().let { it.hour * 60 + it.minute }) }
            LaunchedEffect(Unit) {
                while (true) {
                    delay(60_000)
                    minute = LocalTime.now().let { it.hour * 60 + it.minute }
                }
            }
            Box(
                Modifier
                    .padding(start = 44.dp)
                    .offset(y = HOUR * (minute / 60f) - 1.dp)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(MaterialTheme.colorScheme.error)
                    .semantics { contentDescription = "Maintenant, ${DayTimeline.hourLabel(minute)}" },
            )
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun StateChips(states: List<ScreenState>, onEdit: (ScreenState) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        states.forEach { state ->
            AssistChip(
                onClick = { onEdit(state) },
                label = { Text(state.name) },
                leadingIcon = { Box(Modifier.width(10.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(state.accentColor.toInt()))) },
            )
        }
    }
}

/**
 * Live preview of the state being edited (T-114, choice EE3 of Q-52): the home mirror in the look
 * the state gives the launcher ([PhasmaThemeSettings.forState]), its name in its colour on top.
 */
@Composable
internal fun StatePreview(form: ScreenStateForm, theme: PhasmaThemeSettings, backdrop: Bitmap?) {
    val look = theme.forState(form.launcherStyle)
    val accent = Color(form.shownColor().toInt())
    val name = form.name.ifBlank { "Nouvel état" }
    Box {
        HomeMirror(
            theme = look,
            backdrop = backdrop,
            description = "Aperçu de « $name » : style ${look.style.label}",
        )
        Surface(
            color = accent,
            contentColor = if (accent.luminance() > 0.45f) Color.Black else Color.White,
            shape = RoundedCornerShape(50),
            modifier = Modifier.align(Alignment.TopCenter).padding(10.dp),
        ) {
            Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
        }
    }
}
