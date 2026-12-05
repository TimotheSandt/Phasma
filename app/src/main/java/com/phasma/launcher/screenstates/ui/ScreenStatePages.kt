package com.phasma.launcher.screenstates.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import com.phasma.launcher.core.theme.LauncherSurface
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.core.theme.OnWallpaper
import com.phasma.launcher.core.theme.PhasmaIcons
import com.phasma.launcher.core.theme.Scrim
import com.phasma.launcher.core.theme.Spacing
import com.phasma.launcher.core.theme.homeGridMargins
import com.phasma.launcher.screenstates.StateButtonStyle
import com.phasma.launcher.widgets.WidgetGrid
import com.phasma.launcher.widgets.homeCellGuides
import com.phasma.launcher.widgets.homeGridSize
import kotlinx.coroutines.withTimeoutOrNull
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
 * Name page of a Screen State (T-81, Q-37 point 6; T-86, Q-38 point 7), drawn like a home page,
 * without a card: its name and its buttons where the user put them, on the cells of the home
 * grid, in the styles chosen. Left of home while the state is active ([active]: "Changer d'état",
 * "Suspendre", "Quitter"; the pages to the right are then the state's own), and the same page
 * left of the Default State's home while it is suspended (T-44: "Réactiver", "Fermer", whether
 * its event still runs, the pulsing badge T-48).
 *
 * The name and the button block move with a long press then a drag: they follow the finger, the
 * cells show, and on release they snap to the nearest cell ([StatePages.snapToGrid]) and are
 * saved. A tap on the name lists its styles ([StateTitleStyle]); a long press on the buttons
 * without moving lists theirs ([StateButtonStyle]). TalkBack has the same actions.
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
    val savedLayout = remember(state?.pagesJson) { StatePages.decode(state?.pagesJson ?: "[]") }
    var title by remember(savedLayout.title) { mutableStateOf(savedLayout.title) }
    var buttons by remember(savedLayout.buttons) { mutableStateOf(savedLayout.buttons) }
    var showStyles by remember { mutableStateOf(false) }
    var showButtonStyles by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val grid = remember(context, configuration) { homeGridSize(context) }

    Box(modifier = modifier.fillMaxSize()) {
        // The same area and cells as the home grid (T-86): the name lines up with the apps.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                // T-129: 16 dp from the sides at least, and the bottom reserve above the navigation bar.
                .padding(homeGridMargins(WidgetGrid.BOTTOM_RESERVE_DP.dp))
                .then(if (moving) Modifier.homeCellGuides(grid.columns, grid.rows) else Modifier),
        ) {
            val widthPx = constraints.maxWidth.toFloat()
            val heightPx = constraints.maxHeight.toFloat()
            GridPlaced(
                x = title.x,
                y = title.y,
                widthPx = widthPx,
                heightPx = heightPx,
                onMoving = { moving = it },
                onMoved = { x, y ->
                    val (sx, sy) = StatePages.snapToGrid(x, y, grid.columns, grid.rows)
                    title = title.copy(x = sx, y = sy)
                    viewModel.setTitle(stateId, title)
                },
                onTap = { showStyles = true },
                modifier = Modifier.semantics(mergeDescendants = true) {
                    contentDescription = "Screen State $name"
                    customActions = buildList {
                        StateTitleStyle.entries.filter { it != title.style }.forEach { style ->
                            add(CustomAccessibilityAction("Style ${style.label}") { viewModel.setTitle(stateId, title.copy(style = style)); true })
                        }
                        nudges("le nom").forEach { (label, dx, dy) ->
                            add(CustomAccessibilityAction(label) {
                                val (sx, sy) = StatePages.snapToGrid(title.x + dx, title.y + dy, grid.columns, grid.rows)
                                viewModel.setTitle(stateId, title.copy(x = sx, y = sy)); true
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
                                title = title.copy(style = style)
                                viewModel.setTitle(stateId, title)
                            },
                        )
                    }
                }
            }

            GridPlaced(
                x = buttons.x,
                y = buttons.y,
                widthPx = widthPx,
                heightPx = heightPx,
                onMoving = { moving = it },
                onMoved = { x, y ->
                    val (sx, sy) = StatePages.snapToGrid(x, y, grid.columns, grid.rows)
                    buttons = buttons.copy(x = sx, y = sy)
                    viewModel.setButtons(stateId, buttons)
                },
                onLongPressStill = { showButtonStyles = true },
                modifier = Modifier.semantics {
                    customActions = buildList {
                        StateButtonStyle.entries.filter { it != buttons.style }.forEach { style ->
                            add(CustomAccessibilityAction("Boutons : style ${style.label}") { viewModel.setButtons(stateId, buttons.copy(style = style)); true })
                        }
                        nudges("les boutons").forEach { (label, dx, dy) ->
                            add(CustomAccessibilityAction(label) {
                                val (sx, sy) = StatePages.snapToGrid(buttons.x + dx, buttons.y + dy, grid.columns, grid.rows)
                                viewModel.setButtons(stateId, buttons.copy(x = sx, y = sy)); true
                            })
                        }
                    }
                },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        when {
                            active -> "Screen State actif : ses pages sont à droite"
                            entry?.eventStillActive == true -> "Suspendu, événement en cours"
                            else -> "Suspendu, événement interrompu"
                        },
                        color = Color.White.copy(alpha = OnWallpaper.SECONDARY),
                        fontSize = 13.sp,
                        style = TextStyle(shadow = OnWallpaper.labelShadow),
                        modifier = Modifier.padding(bottom = Spacing.s),
                    )
                    val actions = if (active) {
                        listOf(
                            StateAction("Changer d'état", Icons.Filled.Refresh, main = true) { showPicker = true },
                            StateAction("Suspendre", PhasmaIcons.Pause) { viewModel.suspendActive() },
                            StateAction("Quitter", Icons.Filled.Close) { viewModel.quitActive() },
                        )
                    } else {
                        listOf(
                            StateAction("Réactiver", Icons.Filled.PlayArrow, main = true) { viewModel.reactivate(stateId) },
                            StateAction("Fermer", Icons.Filled.Close) { viewModel.dismiss(stateId) },
                        )
                    }
                    StateButtonsRow(actions, buttons.style, accent)
                }
                DropdownMenu(expanded = showButtonStyles, onDismissRequest = { showButtonStyles = false }) {
                    StateButtonStyle.entries.forEach { style ->
                        DropdownMenuItem(
                            text = { Text(if (style == buttons.style) "✓ ${style.label}" else style.label) },
                            onClick = {
                                showButtonStyles = false
                                buttons = buttons.copy(style = style)
                                viewModel.setButtons(stateId, buttons)
                            },
                        )
                    }
                }
            }
        }
        Text(
            if (moving) "Lâchez pour poser sur la case la plus proche"
            else "Appui long sur le nom ou les boutons pour les déplacer · appui sur le nom, ou appui long sur les boutons, pour leur style",
            color = Color.White.copy(alpha = OnWallpaper.TERTIARY),
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            style = TextStyle(shadow = OnWallpaper.labelShadow),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = Spacing.xl, end = Spacing.xl, bottom = 96.dp),
        )
        if (!active && stateId in badges) {
            PulsingBadge(color = accent, modifier = Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.statusBars).padding(Spacing.s))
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

/** TalkBack moves of the name or the buttons by about one cell. */
private fun nudges(what: String) = listOf(
    Triple("Déplacer $what vers la gauche", -StatePages.NUDGE, 0f),
    Triple("Déplacer $what vers la droite", StatePages.NUDGE, 0f),
    Triple("Déplacer $what vers le haut", 0f, -StatePages.NUDGE),
    Triple("Déplacer $what vers le bas", 0f, StatePages.NUDGE),
)

/** One button of a state's name page. */
private class StateAction(val label: String, val icon: ImageVector, val main: Boolean = false, val onClick: () -> Unit)

/**
 * Content centred at ([x], [y]) (fractions of a [widthPx] × [heightPx] area), kept inside it
 * (T-86). A long press then a drag moves it with the finger ([onMoving] true meanwhile) and
 * [onMoved] gets the new centre on release; a long press released without moving calls
 * [onLongPressStill]; a tap calls [onTap]. Seen before the content (Initial pass): a button inside
 * still gets its taps, and never the end of a drag.
 */
@Composable
private fun GridPlaced(
    x: Float,
    y: Float,
    widthPx: Float,
    heightPx: Float,
    onMoving: (Boolean) -> Unit,
    onMoved: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
    onTap: (() -> Unit)? = null,
    onLongPressStill: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var drag by remember { mutableStateOf<Offset?>(null) }
    val current by rememberUpdatedState(GridPlacedContext(x, y, widthPx, heightPx, size, onMoving, onMoved, onTap, onLongPressStill))
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .offset {
                val center = Offset(x * widthPx, y * heightPx) + (drag ?: Offset.Zero)
                val left = (center.x - size.width / 2f).coerceIn(0f, (widthPx - size.width).coerceAtLeast(0f))
                val top = (center.y - size.height / 2f).coerceIn(0f, (heightPx - size.height).coerceAtLeast(0f))
                IntOffset(left.roundToInt(), top.roundToInt())
            }
            .onSizeChanged { size = it }
            .graphicsLayer {
                val lifted = drag != null
                scaleX = if (lifted) 1.06f else 1f
                scaleY = if (lifted) 1.06f else 1f
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var tapped = false
                    val held = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                tapped = !change.isConsumed
                                break
                            }
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                        }
                    } == null
                    if (tapped) current.onTap?.invoke()
                    if (!held) return@awaitEachGesture
                    // Held: from now on the gesture is the move (the content never sees the release).
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    drag = Offset.Zero
                    current.onMoving(true)
                    var moved = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        event.changes.forEach { it.consume() }
                        if (change == null || !change.pressed) break
                        val total = change.position - down.position
                        if (total.getDistance() > viewConfiguration.touchSlop) moved = true
                        drag = total
                    }
                    val ctx = current
                    val end = drag ?: Offset.Zero
                    drag = null
                    ctx.onMoving(false)
                    if (moved) {
                        val half = Offset(ctx.size.width / 2f, ctx.size.height / 2f)
                        // The centre where it was drawn (kept inside the area), as fractions.
                        val cx = (ctx.x * ctx.widthPx + end.x).coerceIn(half.x, (ctx.widthPx - half.x).coerceAtLeast(half.x))
                        val cy = (ctx.y * ctx.heightPx + end.y).coerceIn(half.y, (ctx.heightPx - half.y).coerceAtLeast(half.y))
                        if (ctx.widthPx > 0f && ctx.heightPx > 0f) ctx.onMoved(cx / ctx.widthPx, cy / ctx.heightPx)
                    } else {
                        ctx.onLongPressStill?.invoke()
                    }
                }
            },
    ) {
        content()
    }
}

/** Values read by a running [GridPlaced] gesture. */
private class GridPlacedContext(
    val x: Float,
    val y: Float,
    val widthPx: Float,
    val heightPx: Float,
    val size: IntSize,
    val onMoving: (Boolean) -> Unit,
    val onMoved: (Float, Float) -> Unit,
    val onTap: (() -> Unit)?,
    val onLongPressStill: (() -> Unit)?,
)

/** Readable content on [background] (UI audit P1-11): black on a light accent, white otherwise. */
private fun contentOn(background: Color): Color = if (background.luminance() > 0.5f) Color.Black else Color.White

/** The buttons of a state's name page in [style] (T-86). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StateButtonsRow(actions: List<StateAction>, style: StateButtonStyle, accent: Color) {
    val outline = BorderStroke(1.dp, Color.White.copy(alpha = 0.7f))
    when (style) {
        StateButtonStyle.PILLS, StateButtonStyle.OUTLINED -> FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            actions.forEach { action ->
                if (action.main && style == StateButtonStyle.PILLS) {
                    Button(
                        onClick = action.onClick,
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = contentOn(accent)),
                    ) { Text(action.label) }
                } else {
                    OutlinedButton(
                        onClick = action.onClick,
                        border = outline,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White, containerColor = Color.Black.copy(alpha = 0.25f)),
                    ) { Text(action.label) }
                }
            }
        }
        StateButtonStyle.ICONS -> Row(horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
            actions.forEach { action ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val container = if (action.main) accent else Color.Black.copy(alpha = Scrim.BAR)
                    FilledIconButton(
                        onClick = action.onClick,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = container, contentColor = contentOn(container)),
                        modifier = Modifier.size(56.dp),
                    ) { Icon(action.icon, contentDescription = action.label) }
                    Text(
                        action.label,
                        color = Color.White,
                        fontSize = 12.sp,
                        style = TextStyle(shadow = OnWallpaper.labelShadow),
                        modifier = Modifier.padding(top = Spacing.xs),
                    )
                }
            }
        }
        StateButtonStyle.GLASS -> LauncherSurface {
            Row(modifier = Modifier.padding(Spacing.xs)) {
                actions.forEach { action ->
                    TextButton(onClick = action.onClick) {
                        Text(action.label, color = if (action.main) accent else LocalLauncherTheme.current.surfaceContent, fontWeight = if (action.main) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

/** The name of a state in [style] (T-81). */
@Composable
private fun StateTitleText(name: String, style: StateTitleStyle, accent: Color) {
    val shadow = TextStyle(shadow = OnWallpaper.labelShadow)
    when (style) {
        // Dot font (T-106): the large title in the launcher's display face.
        StateTitleStyle.LARGE -> Text(name, color = accent, fontSize = 34.sp, fontWeight = FontWeight.Bold, fontFamily = LocalLauncherTheme.current.displayFamily, textAlign = TextAlign.Center, style = shadow)
        StateTitleStyle.DISCREET -> Text(name, color = Color.White.copy(alpha = 0.9f), fontSize = 20.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center, style = shadow)
        StateTitleStyle.BANNER -> Text(
            name,
            color = contentOn(accent),
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.background(accent, RoundedCornerShape(50)).padding(horizontal = 20.dp, vertical = 8.dp),
        )
        StateTitleStyle.CAPITALS -> Text(
            name.uppercase(),
            color = Color.White,
            fontFamily = LocalLauncherTheme.current.captionFamily,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 4.sp,
            textAlign = TextAlign.Center,
            style = shadow,
        )
    }
}

/** "Changer d'état" (T-81): the other states; the one picked becomes active. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatePickerSheet(states: List<ScreenState>, onPick: (ScreenState) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = Spacing.l)) {
            Text("Changer d'état", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s))
            if (states.isEmpty()) {
                Text("Aucun autre Screen State : créez-en un depuis le mode édition.", modifier = Modifier.padding(horizontal = Spacing.l))
            }
            states.forEach { state ->
                ListItem(
                    headlineContent = { Text(state.name) },
                    leadingContent = { Box(Modifier.size(14.dp).background(Color(state.accentColor.toInt()), CircleShape)) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(role = Role.Button) { onPick(state) },
                )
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
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = Spacing.l)) {
            Text(stateName, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s))
            actions.forEach { action ->
                ListItem(
                    headlineContent = { Text(action.label) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(role = Role.Button) { onAction(action) },
                )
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
