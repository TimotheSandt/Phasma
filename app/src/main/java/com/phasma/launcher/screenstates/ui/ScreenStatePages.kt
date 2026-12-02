package com.phasma.launcher.screenstates.ui

import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.StatePages
import com.phasma.launcher.screenstates.StateTitleStyle
import kotlin.math.roundToInt

/** Accent of a state whose configuration is not loaded (same as the `ScreenState` default). */
private const val DEFAULT_ACCENT = 0xFFBB86FC

/**
 * Name page of a Screen State (T-81, Q-37 point 6), drawn like a home page, without a card: its
 * name where the user put it, in the style chosen, and its buttons. Left of home while the state is
 * active ([active]: "Changer d'état", "Suspendre", "Quitter"; home is then the state's normal
 * page), and the same page left of the Default State's home while it is suspended (T-44:
 * "Réactiver", "Fermer", whether its event still runs, the pulsing badge T-48).
 *
 * The name moves with a long press then a drag (saved on release) and a tap on it lists the
 * styles ([StateTitleStyle]); TalkBack has the same actions.
 */
@Composable
fun StateNamePage(
    stateId: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    viewModel: ScreenStatePagesViewModel = hiltViewModel(),
) {
    ShowErrors(viewModel)
    val states by viewModel.states.collectAsStateWithLifecycle()
    val badges by viewModel.badges.collectAsStateWithLifecycle()
    val suspended by viewModel.suspended.collectAsStateWithLifecycle()
    val entry = suspended.firstOrNull { it.stateId == stateId }
    if (!active && entry == null) return
    val state = states[stateId]
    val accent = Color((state?.accentColor ?: DEFAULT_ACCENT).toInt())
    val name = state?.name ?: stateId
    val saved = remember(state?.pagesJson) { StatePages.decode(state?.pagesJson ?: "[]").title }
    var title by remember(saved) { mutableStateOf(saved) }
    var showStyles by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    val currentTitle by rememberUpdatedState(title)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 120.dp),
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        var titleSize by remember { mutableStateOf(IntSize.Zero) }
        Box(
            modifier = Modifier
                .offset {
                    val x = (title.x * widthPx - titleSize.width / 2f).coerceIn(0f, (widthPx - titleSize.width).coerceAtLeast(0f))
                    val y = (title.y * heightPx - titleSize.height / 2f).coerceIn(0f, (heightPx - titleSize.height).coerceAtLeast(0f))
                    IntOffset(x.roundToInt(), y.roundToInt())
                }
                .onSizeChanged { titleSize = it }
                .pointerInput(stateId, widthPx, heightPx) {
                    detectDragGesturesAfterLongPress(
                        onDrag = { change, drag ->
                            change.consume()
                            title = StatePages.moveTitle(currentTitle, currentTitle.x + drag.x / widthPx, currentTitle.y + drag.y / heightPx)
                        },
                        onDragEnd = { viewModel.setTitle(stateId, currentTitle) },
                        onDragCancel = { viewModel.setTitle(stateId, currentTitle) },
                    )
                }
                .pointerInput(stateId) { detectTapGestures(onTap = { showStyles = true }) }
                .semantics(mergeDescendants = true) {
                    contentDescription = "Screen State $name"
                    customActions = buildList {
                        StateTitleStyle.entries.filter { it != title.style }.forEach { style ->
                            add(CustomAccessibilityAction("Style ${style.label}") { viewModel.setTitle(stateId, title.copy(style = style)); true })
                        }
                        listOf(
                            Triple("Déplacer le nom vers la gauche", -StatePages.NUDGE, 0f),
                            Triple("Déplacer le nom vers la droite", StatePages.NUDGE, 0f),
                            Triple("Déplacer le nom vers le haut", 0f, -StatePages.NUDGE),
                            Triple("Déplacer le nom vers le bas", 0f, StatePages.NUDGE),
                        ).forEach { (label, dx, dy) ->
                            add(CustomAccessibilityAction(label) {
                                viewModel.setTitle(stateId, StatePages.moveTitle(title, title.x + dx, title.y + dy)); true
                            })
                        }
                    }
                },
        ) {
            StateTitleText(name, title.style, accent)
            DropdownMenu(expanded = showStyles, onDismissRequest = { showStyles = false }) {
                StateTitleStyle.entries.forEach { style ->
                    DropdownMenuItem(
                        text = { Text(if (style == title.style) "✓ ${style.label}" else style.label) },
                        onClick = {
                            showStyles = false
                            viewModel.setTitle(stateId, title.copy(style = style))
                        },
                    )
                }
            }
        }

        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                when {
                    active -> "Screen State actif : sa page est à droite"
                    entry?.eventStillActive == true -> "Suspendu, événement en cours"
                    else -> "Suspendu, événement interrompu"
                },
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 13.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (active) {
                    Button(
                        onClick = { showPicker = true },
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                    ) { Text("Changer d'état") }
                    OutlinedButton(onClick = viewModel::suspendActive) { Text("Suspendre", color = Color.White) }
                    OutlinedButton(onClick = viewModel::quitActive) { Text("Quitter", color = Color.White) }
                } else {
                    Button(
                        onClick = { viewModel.reactivate(stateId) },
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                    ) { Text("Réactiver") }
                    OutlinedButton(onClick = { viewModel.dismiss(stateId) }) { Text("Fermer", color = Color.White) }
                }
            }
            Text(
                "Appui long sur le nom pour le déplacer, appui pour changer son style",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
            )
        }
        if (!active && stateId in badges) {
            PulsingBadge(color = accent, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
        }
    }
    if (showPicker) {
        StatePickerSheet(
            states = states.values.filter { it.id != stateId }.sortedBy { it.name.lowercase() },
            onPick = { picked ->
                showPicker = false
                viewModel.activate(picked.id)
            },
            onDismiss = { showPicker = false },
        )
    }
}

/** The name of a state in [style] (T-81). */
@Composable
private fun StateTitleText(name: String, style: StateTitleStyle, accent: Color) {
    when (style) {
        StateTitleStyle.LARGE -> Text(name, color = accent, fontSize = 34.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        StateTitleStyle.DISCREET -> Text(name, color = Color.White.copy(alpha = 0.85f), fontSize = 20.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center)
        StateTitleStyle.BANNER -> Text(
            name,
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.background(accent, RoundedCornerShape(50)).padding(horizontal = 20.dp, vertical = 8.dp),
        )
        StateTitleStyle.CAPITALS -> Text(
            name.uppercase(),
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 4.sp,
            textAlign = TextAlign.Center,
        )
    }
}

/** "Changer d'état" (T-81): the other states; the one picked becomes active. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatePickerSheet(states: List<ScreenState>, onPick: (ScreenState) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            Text("Changer d'état", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            if (states.isEmpty()) Text("Aucun autre Screen State : créez-en un depuis le mode édition.")
            states.forEach { state ->
                TextButton(onClick = { onPick(state) }, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Box(Modifier.size(12.dp).background(Color(state.accentColor.toInt()), CircleShape))
                        Text(state.name, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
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

@Composable
private fun ShowErrors(viewModel: ScreenStatePagesViewModel) {
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.errors.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
}
