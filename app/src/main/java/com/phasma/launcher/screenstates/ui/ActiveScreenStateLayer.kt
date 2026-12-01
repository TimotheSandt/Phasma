package com.phasma.launcher.screenstates.ui

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.screenstates.DeactivationReason
import com.phasma.launcher.screenstates.ScreenStateDisplay
import com.phasma.launcher.screenstates.ScreenStateManager
import com.phasma.launcher.screenstates.StateTransitionEngine
import com.phasma.launcher.widgets.JsonWidgetStatus
import com.phasma.launcher.widgets.JsonWidgetUi
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ActiveScreenStateViewModel @Inject constructor(
    engine: StateTransitionEngine,
    private val manager: ScreenStateManager,
) : ViewModel() {

    /** Active state on the home with its widgets (full fields); null = Default State pages. */
    val display: StateFlow<ScreenStateDisplay?> = engine.homeDisplay

    fun deactivate() {
        viewModelScope.launch {
            try {
                manager.deactivate(DeactivationReason.MANUAL)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The state stays shown: the user can try again.
                Log.w("ActiveScreenState", "Screen State not deactivated", e)
            }
        }
    }
}

/** Length of the fade + slide of [ActiveScreenStateLayer] (T-46). */
private const val TRANSITION_MILLIS = 350

/**
 * Active Screen State drawn over the home pages (FULL_REPLACE, T-46): its name and its JSON
 * widgets. Appears and leaves with a fade and a short slide, both in `graphicsLayer` (render
 * thread). While shown it takes the touches, so the pages below cannot be scrolled.
 * The dock and the page indicator, drawn after it, stay usable.
 */
@Composable
fun ActiveScreenStateLayer(
    modifier: Modifier = Modifier,
    viewModel: ActiveScreenStateViewModel = hiltViewModel(),
) {
    val display by viewModel.display.collectAsStateWithLifecycle()
    // Last state shown, kept while it fades out.
    var shown by remember { mutableStateOf<ScreenStateDisplay?>(null) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(display?.state?.id) {
        val target = display
        if (target != null) {
            if (shown?.state?.id != target.state.id && progress.value > 0f) progress.animateTo(0f, tween(TRANSITION_MILLIS / 2))
            shown = target
            progress.animateTo(1f, tween(TRANSITION_MILLIS))
        } else {
            progress.animateTo(0f, tween(TRANSITION_MILLIS))
            shown = null
        }
    }
    // Same state with new values or configuration: drawn at once, no animation.
    val current = display?.takeIf { it.state.id == shown?.state?.id } ?: shown ?: return
    Column(
        modifier = modifier
            .graphicsLayer {
                alpha = progress.value
                translationY = (1f - progress.value) * 48.dp.toPx()
            }
            .background(Color(0xE60A0A1A))
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, top = 64.dp, bottom = 160.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            current.state.name,
            color = Color(current.state.accentColor.toInt()),
            fontSize = 28.sp,
            fontWeight = FontWeight.Light,
        )
        if (current.widgets.isEmpty()) {
            Text("Aucun widget dans cet état.", color = Color.White.copy(alpha = 0.7f))
        }
        current.widgets.forEach { StateWidgetCard(it) }
        Row {
            OutlinedButton(onClick = viewModel::deactivate) { Text("Désactiver") }
        }
    }
}

@Composable
private fun StateWidgetCard(ui: JsonWidgetUi) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(ui.title, color = Color.White, style = MaterialTheme.typography.titleMedium)
        ui.rows.forEach { row ->
            Text(
                "${row.label} : ${row.value}",
                color = Color(row.colorArgb.toInt()),
                fontSize = row.fontSizeSp.sp,
                fontWeight = if (row.bold) FontWeight.Bold else FontWeight.Normal,
            )
        }
        val status = when (val s = ui.status) {
            JsonWidgetStatus.Waiting -> "En attente de données"
            is JsonWidgetStatus.Updated -> "Mis à jour à ${s.time}"
            is JsonWidgetStatus.Failed -> "Erreur : ${s.message}" + (s.lastUpdate?.let { " (données de $it)" } ?: "")
        }
        Text(status, color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
    }
}
