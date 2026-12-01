package com.phasma.launcher.screenstates.ui

import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.widgets.JsonWidgetContent
import com.phasma.launcher.widgets.JsonWidgetsViewModel
import com.phasma.launcher.widgets.OfficialWidgetItem

private val CardColor = Color.Black.copy(alpha = 0.45f)

/** Accent of a state whose configuration is not loaded (same as the `ScreenState` default). */
private const val DEFAULT_ACCENT = 0xFFBB86FC

/**
 * Home (axis index 0) while a `FULL_REPLACE` Screen State is active (T-43): its name, its JSON
 * widgets (`layouts.full`), "Suspendre", "Quitter" and, with [onOpenMenu], "Menu de l'état",
 * which opens the menu of the state (T-47; a swipe up always opens the drawer, Q-21).
 */
@Composable
fun ActiveScreenStatePage(
    state: ScreenState,
    modifier: Modifier = Modifier,
    onOpenMenu: (() -> Unit)? = null,
    viewModel: ScreenStatePagesViewModel = hiltViewModel(),
) {
    ShowErrors(viewModel)
    val accent = Color(state.accentColor.toInt())
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 64.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Screen State actif", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        Text(state.name, color = accent, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        StateWidgets(state.widgetIds, compact = false, viewModel = viewModel)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = viewModel::suspendActive,
                colors = ButtonDefaults.buttonColors(containerColor = accent),
            ) { Text("Suspendre") }
            OutlinedButton(onClick = viewModel::quitActive) { Text("Quitter", color = Color.White) }
        }
        if (onOpenMenu != null) {
            TextButton(onClick = onOpenMenu) { Text("Menu de l'état", color = Color.White) }
        }
    }
}

/**
 * Left page of a suspended Screen State (T-44): one card with its name, whether its event is still
 * running, its JSON widgets in compact form (`layouts.compact`), "Réactiver" and "Fermer", and the
 * pulsing badge (T-48) at its top right while its event has resumed and the page was not shown.
 */
@Composable
fun SuspendedStatePage(
    stateId: String,
    modifier: Modifier = Modifier,
    viewModel: ScreenStatePagesViewModel = hiltViewModel(),
) {
    ShowErrors(viewModel)
    val states by viewModel.states.collectAsStateWithLifecycle()
    val badges by viewModel.badges.collectAsStateWithLifecycle()
    val suspended by viewModel.suspended.collectAsStateWithLifecycle()
    val entry = suspended.firstOrNull { it.stateId == stateId } ?: return
    val state = states[entry.stateId]
    val accent = Color((state?.accentColor ?: DEFAULT_ACCENT).toInt())
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 64.dp, bottom = 120.dp),
    ) {
        Surface(color = CardColor, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Screen State suspendu", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                Text(state?.name ?: entry.stateId, color = accent, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (entry.eventStillActive) "Événement en cours" else "Événement interrompu",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 13.sp,
                )
                state?.let { StateWidgets(it.widgetIds, compact = true, viewModel = viewModel) }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { viewModel.reactivate(entry.stateId) },
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                    ) { Text("Réactiver") }
                    OutlinedButton(onClick = { viewModel.dismiss(entry.stateId) }) { Text("Fermer", color = Color.White) }
                }
            }
        }
        if (entry.stateId in badges) {
            PulsingBadge(
                color = accent,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
            )
        }
    }
}

/**
 * Badge on the left edge of home (T-48): shown while a suspended state has a badge, in the accent
 * colour of the most recent one.
 */
@Composable
fun HomeEdgeBadge(modifier: Modifier = Modifier, viewModel: ScreenStatePagesViewModel = hiltViewModel()) {
    val badges by viewModel.badges.collectAsStateWithLifecycle()
    val suspended by viewModel.suspended.collectAsStateWithLifecycle()
    val states by viewModel.states.collectAsStateWithLifecycle()
    val latest = suspended.lastOrNull { it.stateId in badges } ?: return
    val color = Color((states[latest.stateId]?.accentColor ?: DEFAULT_ACCENT).toInt())
    PulsingBadge(color = color, modifier = modifier.padding(start = 6.dp))
}

/** Coloured dot pulsing from scale 1.0 to 1.2 in 1 s, forever (T-48). Scale applied in `graphicsLayer`. */
@Composable
fun PulsingBadge(color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "badge")
    val scale by transition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1_000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "badgeScale",
    )
    Box(
        modifier = modifier
            .size(16.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .background(color, CircleShape)
            .semantics { contentDescription = "L'événement a repris" },
    )
}

/** Menu of the active state (T-47), opened by "Menu de l'état" on its page (Q-21): one entry per [actions], in a bottom sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenStateMenuSheet(
    stateName: String,
    actions: List<ScreenStateMenuAction>,
    onAction: (ScreenStateMenuAction) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            Text(stateName, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            actions.forEach { action ->
                TextButton(onClick = { onAction(action) }, modifier = Modifier.fillMaxWidth()) {
                    Text(action.label, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** JSON widgets of a state: `layouts.compact` on a left page, `layouts.full` on the active page; official widgets (T-74) natively. */
@Composable
private fun StateWidgets(widgetIds: List<String>, compact: Boolean, viewModel: ScreenStatePagesViewModel) {
    if (widgetIds.isEmpty()) return
    val flow = remember(viewModel, widgetIds) { viewModel.jsonWidgets(widgetIds) }
    val widgets by flow.collectAsStateWithLifecycle(initialValue = emptyList())
    val jsonViewModel: JsonWidgetsViewModel = hiltViewModel()
    widgets.forEach { widget ->
        if (widget.type == WidgetType.OFFICIAL) {
            // T-74: shown by the active state, so it refreshes fast; smaller on a left page.
            OfficialWidgetItem(widget, fast = !compact, modifier = Modifier.fillMaxWidth().height(if (compact) 140.dp else 240.dp))
        } else {
            StateWidgetCard(widget, compact, jsonViewModel)
        }
    }
}

@Composable
private fun StateWidgetCard(widget: WidgetEntity, compact: Boolean, viewModel: JsonWidgetsViewModel) {
    val flow = remember(viewModel, widget, compact) { viewModel.display(widget, compact) }
    val ui by flow.collectAsStateWithLifecycle(initialValue = null)
    Surface(color = CardColor, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.clipToBounds().padding(12.dp)) {
            val current = ui
            if (current == null) {
                Text("Chargement…", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
            } else {
                JsonWidgetContent(current)
            }
        }
    }
}

@Composable
private fun ShowErrors(viewModel: ScreenStatePagesViewModel) {
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.errors.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
}
