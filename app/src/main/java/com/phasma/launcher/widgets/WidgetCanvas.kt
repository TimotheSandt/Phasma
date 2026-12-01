package com.phasma.launcher.widgets

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.wallpaper.DepthAnchor
import com.phasma.launcher.wallpaper.WallpaperDepthScene
import com.phasma.launcher.wallpaper.WidgetDepth
import com.phasma.launcher.wallpaper.wallpaperDepth
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Composable canvas for placing and arranging widgets.
 * Supports drag & drop with magnetic grid snapping.
 *
 * Widgets are rendered with Z-order based on depthLayerIndex:
 *  - Index 0: foreground (in front of all wallpaper layers)
 *  - Index N: behind wallpaper layer N
 */
@Composable
fun WidgetCanvas(
    widgets: List<WidgetPlacement>,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        widgets
            .sortedBy { it.depthLayerIndex }
            .forEach { widget ->
                // TODO: Render each widget at its position
                //  - System widgets: AndroidView wrapping AppWidgetHostView
                //  - System and JSON widgets: drawn by HomeWidgetGrid (magnetic grid, T-33)
                //  - SDK widgets: Bridge to external APK rendering
            }
    }
}

/**
 * Widget placement on the canvas.
 */
data class WidgetPlacement(
    val widgetId: String,
    val depthLayerIndex: Int,  // 0 = foreground, N = behind layer N
    val x: Float,
    val y: Float,
    val width: Int,   // Grid units
    val height: Int,  // Grid units
)

private val CELL_HEIGHT = WidgetGrid.CELL_HEIGHT_DP.dp
private const val REMOVE_LABEL = "Retirer le widget"
private const val RESIZE_LABEL = "Redimensionner le widget"
private const val EDIT_LABEL = "Déplacer ou redimensionner le widget"
private const val DEPTH_LABEL = "Changer la profondeur du widget"

/**
 * Grid of this device's home pages. Rows come from the screen height (not the measured page),
 * so the add flows, which have no layout at hand, and the display use the same grid.
 */
internal fun widgetGridSize(context: Context): GridSize {
    val metrics = context.resources.displayMetrics
    return WidgetGrid.sizeFor(metrics.heightPixels / metrics.density)
}

/**
 * Widget zone of one home page (T-33): Android system widgets and imported JSON widgets on a
 * magnetic grid of [WidgetGrid.COLUMNS] columns, at the top of the page; the app grid uses the
 * rest of the page below (Q-10). Outside edit mode the zone is as high as its lowest widget;
 * in edit mode it shows every row of the grid.
 *
 * Long-press on a widget selects it (edit mode) and the same gesture can drag it; at the end of
 * the drag it snaps to the nearest cell ([WidgetGrid.drop]). A valid position is shown at once
 * and saved off the main thread; an invalid one (out of the grid, overlap) or a failed save
 * goes back to the last valid position. Remove, resize (sizes that fit, [WidgetGrid.validSizes])
 * and moves by one cell are also TalkBack custom actions.
 *
 * Depth (T-30): with [depthScene] (wallpaper cut into at least two layers), a widget can be put
 * behind the nearest layers ("Profondeur" in the edit bar, or a TalkBack action); those layers
 * are then drawn again over it ([wallpaperDepth]) and it follows the tilt of its layer. Without
 * it, every widget stays in front of the wallpaper.
 */
@Composable
fun HomeWidgetGrid(
    pageIndex: Int,
    modifier: Modifier = Modifier,
    depthScene: WallpaperDepthScene? = null,
    viewModel: SystemWidgetsViewModel = hiltViewModel(),
    jsonViewModel: JsonWidgetsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    LaunchedEffect(jsonViewModel) {
        jsonViewModel.errors.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
    val flow = remember(viewModel, pageIndex) { viewModel.widgetsForPage(pageIndex) }
    val widgets by flow.collectAsStateWithLifecycle(initialValue = emptyList())
    val grid = remember(context) { widgetGridSize(context) }
    // Positions chosen by the user, shown until the database confirms them (or the save fails).
    val pending = remember { PendingPlacements(mutableStateMapOf()) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var resizeMenuFor by remember { mutableStateOf<String?>(null) }
    var depthMenuFor by remember { mutableStateOf<String?>(null) }
    val depthChoices = WidgetDepth.choices(depthScene?.layerCount ?: 0)
    val canChangeDepth = depthChoices.size > 1

    LaunchedEffect(widgets) {
        val stored = widgets.associate { it.widgetId to WidgetGrid.rectOf(it) }
        pending.confirm(stored)
        if (editingId != null && editingId !in stored) editingId = null
    }
    if (widgets.isEmpty()) return

    val layout = remember(widgets, grid) { WidgetGrid.resolve(widgets, grid) }
    val shown = layout.placed + pending.areas().filterKeys { it in layout.placed }
    val editing = editingId != null
    val rows = if (editing) grid.rows else shown.values.maxOfOrNull { it.bottom } ?: 0

    fun remove(widget: WidgetEntity) {
        if (editingId == widget.widgetId) editingId = null
        resizeMenuFor = null
        depthMenuFor = null
        if (widget.type == WidgetType.JSON) jsonViewModel.remove(widget) else viewModel.remove(widget)
    }

    Column(modifier = modifier.padding(horizontal = 8.dp)) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(CELL_HEIGHT * rows)
                .then(if (editing) Modifier.cellGuides(grid.columns) else Modifier)
        ) {
            val cellWidth = maxWidth / grid.columns
            widgets.forEach { widget ->
                val id = widget.widgetId
                val rect = shown[id] ?: return@forEach
                key(id) {
                    GridWidget(
                        rect = rect,
                        cellWidth = cellWidth,
                        selected = editingId == id,
                        others = shown.filterKeys { it != id }.values.toList(),
                        grid = grid,
                        onSelect = { editingId = id },
                        onPlace = { target ->
                            val token = pending.put(id, target)
                            viewModel.updatePlacement(widget, target, grid) { pending.failed(id, token) }
                        },
                        onRemove = { remove(widget) },
                        showResizeMenu = resizeMenuFor == id,
                        onResizeRequest = { resizeMenuFor = id },
                        onResizeDismiss = { resizeMenuFor = null },
                        depth = DepthSetting(
                            scene = depthScene,
                            stored = widget.depthLayerIndex,
                            choices = if (canChangeDepth) depthChoices else emptyList(),
                            showMenu = depthMenuFor == id,
                            onRequest = { depthMenuFor = id },
                            onDismiss = { depthMenuFor = null },
                            onChoose = { depth -> viewModel.updateDepth(widget, depth) },
                        ),
                    ) {
                        when (widget.type) {
                            WidgetType.JSON -> JsonWidgetItem(widget = widget, viewModel = jsonViewModel)
                            else -> SystemWidgetItem(widget = widget, viewModel = viewModel)
                        }
                    }
                }
            }
        }
        if (layout.overflow.isNotEmpty()) {
            OverflowNotice(
                widgets = widgets.filter { it.widgetId in layout.overflow },
                onRemove = ::remove,
            )
        }
        if (editing) {
            EditToolbar(
                onResize = { resizeMenuFor = editingId },
                onDepth = if (canChangeDepth) ({ depthMenuFor = editingId }) else null,
                onRemove = { widgets.firstOrNull { it.widgetId == editingId }?.let(::remove) },
                onDone = {
                    editingId = null
                    resizeMenuFor = null
                    depthMenuFor = null
                },
            )
        }
    }
}

/** One widget at its cell, with the drag, the resize menu and the TalkBack actions. */
@Composable
private fun GridWidget(
    rect: GridRect,
    cellWidth: Dp,
    selected: Boolean,
    others: List<GridRect>,
    grid: GridSize,
    onSelect: () -> Unit,
    onPlace: (GridRect) -> Unit,
    onRemove: () -> Unit,
    showResizeMenu: Boolean,
    onResizeRequest: () -> Unit,
    onResizeDismiss: () -> Unit,
    depth: DepthSetting,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    // Read only in graphicsLayer {}: dragging redraws without recomposing.
    var drag by remember { mutableStateOf(Offset.Zero) }
    var returning by remember { mutableStateOf<Job?>(null) }
    // The gesture coroutine lives as long as the widget: it reads the latest values through these.
    val current by rememberUpdatedState(DragContext(rect, others, grid, selected, onSelect, onPlace))
    val cellWidthPx by rememberUpdatedState(with(density) { cellWidth.toPx() })
    val cellHeightPx = with(density) { CELL_HEIGHT.toPx() }
    val anchor = remember { DepthAnchor() }
    val moves = listOf(
        Triple("Déplacer le widget vers la gauche", -1, 0),
        Triple("Déplacer le widget vers la droite", 1, 0),
        Triple("Déplacer le widget vers le haut", 0, -1),
        Triple("Déplacer le widget vers le bas", 0, 1),
    )
    Box(
        modifier = Modifier
            .offset(x = cellWidth * rect.x, y = CELL_HEIGHT * rect.y)
            .size(width = cellWidth * rect.width, height = CELL_HEIGHT * rect.height)
            .zIndex(if (selected) 1f else 0f)
            .semantics {
                onLongClick(label = EDIT_LABEL) { onSelect(); true }
                customActions = buildList {
                    add(CustomAccessibilityAction(REMOVE_LABEL) { onRemove(); true })
                    add(CustomAccessibilityAction(RESIZE_LABEL) { onSelect(); onResizeRequest(); true })
                    if (depth.choices.isNotEmpty()) {
                        add(CustomAccessibilityAction(DEPTH_LABEL) { onSelect(); depth.onRequest(); true })
                    }
                    moves.forEach { (label, dx, dy) ->
                        WidgetGrid.moveBy(rect, dx, dy, others, grid)?.let { target ->
                            add(CustomAccessibilityAction(label) { onPlace(target); true })
                        }
                    }
                }
            }
            .widgetGestures(
                isSelected = { current.selected },
                onLongPress = { current.onSelect() },
                // Both ways into a drag (long press, or a selected widget picked up again):
                // a return animation still running would otherwise keep writing `drag`.
                onDragStart = {
                    returning?.cancel()
                    returning = null
                },
                onDrag = { delta -> drag += delta },
                onDragEnd = {
                    val ctx = current
                    val target = WidgetGrid.drop(ctx.rect, drag.x, drag.y, cellWidthPx, cellHeightPx, ctx.others, ctx.grid)
                    if (target != ctx.rect) {
                        ctx.onPlace(target)
                        drag = Offset.Zero
                    } else {
                        returning = scope.launch {
                            animate(Offset.VectorConverter, drag, Offset.Zero) { value, _ -> drag = value }
                        }
                    }
                },
            )
            // Drag and parallax through a graphicsLayer; nearer wallpaper layers drawn over it (T-30).
            .wallpaperDepth(depth.scene, depth.stored, anchor) { drag }
            .padding(4.dp)
            .then(
                if (selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(12.dp)) else Modifier
            )
    ) {
        content()
        DropdownMenu(expanded = showResizeMenu, onDismissRequest = onResizeDismiss) {
            WidgetGrid.validSizes(rect, others, grid).forEach { size ->
                DropdownMenuItem(
                    text = {
                        Text("${size.width} × ${size.height}" + if (size == rect) " (taille actuelle)" else "")
                    },
                    onClick = {
                        onResizeDismiss()
                        if (size != rect) onPlace(size)
                    },
                )
            }
        }
        DropdownMenu(expanded = depth.showMenu, onDismissRequest = depth.onDismiss) {
            val current = WidgetDepth.effectiveDepth(depth.stored, depth.scene?.layerCount ?: 0)
            depth.choices.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(WidgetDepth.label(choice) + if (choice == current) " (actuelle)" else "") },
                    onClick = {
                        depth.onDismiss()
                        if (choice != depth.stored) depth.onChoose(choice)
                    },
                )
            }
        }
    }
}

/**
 * Depth of one grid widget (T-30): the wallpaper's layers, the stored `depthLayerIndex`, the
 * depths offered (empty when the wallpaper has fewer than two layers) and the menu state.
 */
private class DepthSetting(
    val scene: WallpaperDepthScene?,
    val stored: Int,
    val choices: List<Int>,
    val showMenu: Boolean,
    val onRequest: () -> Unit,
    val onDismiss: () -> Unit,
    val onChoose: (Int) -> Unit,
)

/** Values read by a running drag gesture. */
private class DragContext(
    val rect: GridRect,
    val others: List<GridRect>,
    val grid: GridSize,
    val selected: Boolean,
    val onSelect: () -> Unit,
    val onPlace: (GridRect) -> Unit,
)

/** Faint outline of every cell, shown in edit mode. */
private fun Modifier.cellGuides(columns: Int): Modifier = drawBehind {
    val cellWidth = size.width / columns
    val cellHeight = CELL_HEIGHT.toPx()
    val inset = 4.dp.toPx()
    val rows = (size.height / cellHeight).toInt()
    for (row in 0 until rows) {
        for (column in 0 until columns) {
            drawRoundRect(
                color = Color.White.copy(alpha = 0.25f),
                topLeft = Offset(column * cellWidth + inset, row * cellHeight + inset),
                size = Size(cellWidth - 2 * inset, cellHeight - 2 * inset),
                cornerRadius = CornerRadius(12.dp.toPx()),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
    }
}

@Composable
private fun EditToolbar(onResize: () -> Unit, onDepth: (() -> Unit)?, onRemove: () -> Unit, onDone: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        color = Color.Black.copy(alpha = 0.6f),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onResize) { Text("Redimensionner", color = Color.White) }
            if (onDepth != null) TextButton(onClick = onDepth) { Text("Profondeur", color = Color.White) }
            TextButton(onClick = onRemove) { Text("Retirer", color = Color.White) }
            TextButton(onClick = onDone) { Text("Terminé", color = Color.White) }
        }
    }
}

/** Widgets with no room left on the grid (e.g. stacked by an older version): listed so they can be removed. */
@Composable
private fun OverflowNotice(widgets: List<WidgetEntity>, onRemove: (WidgetEntity) -> Unit) {
    var showMenu by remember { mutableStateOf(false) }
    Box {
        Text(
            "${widgets.size} widget(s) hors de la grille",
            color = Color.White,
            fontSize = 12.sp,
            modifier = Modifier
                .clickable { showMenu = true }
                .padding(8.dp),
        )
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            widgets.forEach { widget ->
                DropdownMenuItem(
                    text = { Text("Retirer « ${widget.widgetId} »") },
                    onClick = {
                        showMenu = false
                        onRemove(widget)
                    },
                )
            }
        }
    }
}

/** Imported JSON widget: label, fields of `layouts.full`, then last update, waiting state or error. */
@Composable
private fun JsonWidgetItem(widget: WidgetEntity, viewModel: JsonWidgetsViewModel) {
    val flow = remember(viewModel, widget) { viewModel.display(widget) }
    val ui by flow.collectAsStateWithLifecycle(initialValue = null)
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Black.copy(alpha = 0.4f),
        shape = RoundedCornerShape(12.dp),
    ) {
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

/** Content of a JSON widget card; also used by the Screen State pages (T-44). */
@Composable
internal fun JsonWidgetContent(ui: JsonWidgetUi) {
    Text(ui.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    ui.rows.forEach { row ->
        Text(
            row.label,
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            row.value,
            color = Color(row.colorArgb.toInt()),
            fontSize = row.fontSizeSp.sp,
            fontWeight = if (row.bold) FontWeight.Bold else FontWeight.Normal,
        )
    }
    val (statusText, statusColor) = when (val status = ui.status) {
        JsonWidgetStatus.Waiting -> "En attente de données" to Color.White.copy(alpha = 0.6f)
        is JsonWidgetStatus.Updated -> "Mis à jour à ${status.time}" to Color.White.copy(alpha = 0.6f)
        is JsonWidgetStatus.Failed -> buildString {
            append("Erreur : ").append(status.message)
            status.lastUpdate?.let { append(" (données de ").append(it).append(")") }
        } to Color(0xFFFFB4AB)
    }
    Text(
        statusText,
        color = statusColor,
        fontSize = 11.sp,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun SystemWidgetItem(widget: WidgetEntity, viewModel: SystemWidgetsViewModel) {
    val available = remember(widget.appWidgetId) { viewModel.widgetInfo(widget.appWidgetId) != null }
    if (available) {
        AndroidView(
            factory = { ctx -> viewModel.createHostView(ctx, widget.appWidgetId) },
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black.copy(alpha = 0.4f),
            shape = RoundedCornerShape(12.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("Widget indisponible", color = Color.White)
            }
        }
    }
}

/**
 * Gestures of a grid widget, seen before the hosted AppWidgetHostView (Initial pass): a plain
 * detector would never fire because the View consumes the touches.
 * - Not selected: a long press calls [onLongPress], then the rest of the same gesture drags.
 * - Selected: the gesture drags at once.
 * [onDragStart] runs at the start of every drag, in both cases.
 * Drag events are consumed, which sends ACTION_CANCEL to the View and keeps the pager and the
 * drawer swipe out of it. Deltas are in the widget's untranslated frame (this modifier sits
 * before the graphicsLayer that moves it), so they are plain finger movements.
 */
private fun Modifier.widgetGestures(
    isSelected: () -> Boolean,
    onLongPress: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val dragging = if (isSelected()) {
            down.consume()
            true
        } else {
            val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes
                        .firstOrNull { it.id == down.id } ?: break
                    val moved = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                    if (!change.pressed || change.isConsumed || moved) break
                }
                true
            }
            if (released == null) onLongPress() // timeout: still pressed and not moved
            released == null
        }
        if (dragging) {
            onDragStart()
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change != null && change.pressed) onDrag(change.position - change.previousPosition)
                event.changes.forEach { it.consume() }
                if (change == null || !change.pressed) break
            }
            onDragEnd()
        }
    }
}
