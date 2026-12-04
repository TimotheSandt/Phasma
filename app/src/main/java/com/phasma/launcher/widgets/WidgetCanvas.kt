package com.phasma.launcher.widgets

import androidx.compose.material.icons.filled.Edit
import android.widget.Toast
import android.view.ViewGroup
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import com.phasma.launcher.core.theme.ItemActionBar
import com.phasma.launcher.core.theme.ItemActionButton
import com.phasma.launcher.widgets.official.rememberOfficialSettings
import com.phasma.launcher.core.theme.ItemActionDivider
import com.phasma.launcher.core.theme.OnWallpaper
import com.phasma.launcher.core.theme.PhasmaIcons
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.core.theme.Scrim
import com.phasma.launcher.core.theme.selectionOutline
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.movableContentOf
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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
import com.phasma.launcher.widgets.official.OfficialWidgetContent
import com.phasma.launcher.widgets.dsl.render.DslRenderer
import com.phasma.launcher.widgets.favorites.AddToFavoritesDialog
import com.phasma.launcher.widgets.favorites.WidgetFavoritesViewModel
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
                //  - System and JSON widgets: drawn by HomeWidgetLayer (shared page grid, T-33, Q-10)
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

private const val REMOVE_LABEL = "Retirer le widget"
private const val EDIT_LABEL = "Modifier le widget"
private const val DEPTH_LABEL = "Changer la profondeur du widget"
private const val SETTINGS_LABEL = "Paramètres du widget"
private const val CONFIGURE_LABEL = "Configurer le widget"
private const val FAVORITE_LABEL = "Ajouter aux favoris"
private const val TUNE_LABEL = "Régler le widget sur place"

/**
 * Icons of a selected widget (T-84, Timothe's feedback of 2026-12-02), right under it, or right
 * above it when it ends on one of the last two rows: "Profondeur" (with depth layers), "Paramètres"
 * ([settings]: label to action, in a menu) and "Retirer". Leaving the selection is a tap elsewhere.
 */
@Composable
private fun WidgetActionBar(
    rect: GridRect,
    cellHeight: Dp,
    grid: GridSize,
    canChangeDepth: Boolean,
    onDepth: () -> Unit,
    settings: List<Pair<String, () -> Unit>>,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
    onTune: () -> Unit,
) {
    var settingsOpen by remember { mutableStateOf(false) }
    ItemActionBar(itemHeight = cellHeight * rect.height, above = WidgetActionBarPlacement.above(rect, grid), onDismiss = onDismiss) {
        // T-115 (SW2): size, look and depth in one sheet, the widget staying in place.
        ItemActionButton(Icons.Filled.Edit, TUNE_LABEL, onClick = onTune)
        if (canChangeDepth) ItemActionButton(PhasmaIcons.Layers, DEPTH_LABEL, onClick = onDepth)
        Box {
            ItemActionButton(Icons.Filled.Settings, SETTINGS_LABEL) { settingsOpen = true }
            DropdownMenu(expanded = settingsOpen, onDismissRequest = { settingsOpen = false }) {
                settings.forEach { (label, run) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = { settingsOpen = false; run() })
                }
            }
        }
        ItemActionDivider()
        ItemActionButton(Icons.Filled.Close, REMOVE_LABEL, tint = OnWallpaper.error, onClick = onRemove)
    }
}

/** Where the icons of a selected widget go (T-84). Pure, unit tested. */
object WidgetActionBarPlacement {
    /** Above the widget when it ends on one of the last two rows (the bar would cover the dock), else under it. */
    fun above(rect: GridRect, grid: GridSize): Boolean = rect.bottom >= grid.rows - 1 && rect.y > 0
}

/** The activity of [this] context, if any (needed to open a widget's settings screen). */
private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Widgets of one home page (T-33), drawn in the page's grid shared with the pinned apps (Q-10):
 * Android system widgets and imported JSON widgets at the areas of [layout] (the whole page,
 * [WidgetGrid.resolveHome]), on cells of [cellWidth] × [cellHeight]. Called inside the page's
 * grid box, which draws the pinned apps too.
 *
 * Long-press on a widget selects it ([selectedId], [onSelect]) and the same gesture can drag it;
 * at the end of the drag it snaps to the nearest cell ([WidgetGrid.drop]). A selected widget
 * shows a corner handle ([ResizeHandle]): dragging it resizes the widget, snapped to the sizes
 * the provider accepts ([WidgetSizing.minSpans]; past its largest accepted size the widget is
 * drawn larger, [WidgetSizing.renderFor]). A valid position is shown at once and saved off the
 * main thread; an invalid one (out of the grid, over another widget or an app) or a failed save
 * goes back to the last valid position. Remove, "Agrandir" / "Réduire" and moves by one cell are
 * also TalkBack custom actions.
 *
 * Depth (T-30): with [depthScene] (wallpaper cut into at least two layers), a widget can be put
 * behind the nearest layers ("Profondeur" in the edit bar, or a TalkBack action); those layers
 * are then drawn again over it ([wallpaperDepth]) and it follows the tilt of its layer. Without
 * it, every widget stays in front of the wallpaper.
 *
 * Official widgets (T-74) are drawn natively; [fastWidgetIds] are those an active Screen State
 * shows, which refresh at their fast cadence (the launcher gives them, widgets never read states).
 */
@Composable
fun BoxScope.HomeWidgetLayer(
    widgets: List<WidgetEntity>,
    layout: GridLayout,
    grid: GridSize,
    cellWidth: Dp,
    cellHeight: Dp,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    depthScene: WallpaperDepthScene? = null,
    onEditJson: ((String) -> Unit)? = null,
    fastWidgetIds: Set<String> = emptySet(),
    /** A widget moved or resized over others, which make room (T-84): its id, the area, `onFailed`. */
    onArrange: ((String, GridRect, () -> Unit) -> Unit)? = null,
    viewModel: SystemWidgetsViewModel = hiltViewModel(),
    jsonViewModel: JsonWidgetsViewModel = hiltViewModel(),
    favoritesViewModel: WidgetFavoritesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    LaunchedEffect(jsonViewModel) {
        jsonViewModel.errors.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
    // Positions chosen by the user, shown until the database confirms them (or the save fails).
    val pending = remember { PendingPlacements(mutableStateMapOf()) }
    val currentOnSelect by rememberUpdatedState(onSelect)
    var depthMenuFor by remember { mutableStateOf<String?>(null) }
    var favoriteFor by remember { mutableStateOf<WidgetEntity?>(null) }
    var tuneFor by remember { mutableStateOf<String?>(null) }
    val depthChoices = WidgetDepth.choices(depthScene?.layerCount ?: 0)
    val canChangeDepth = depthChoices.size > 1
    LaunchedEffect(widgets) {
        val stored = widgets.associate { it.widgetId to WidgetGrid.rectOf(it) }
        pending.confirm(stored)
        if (selectedId != null && selectedId !in stored) currentOnSelect(null)
    }
    if (widgets.isEmpty()) return

    val widgetAreas = layout.placed.filterKeys { !WidgetGrid.isAppKey(it) }
    val appAreas = layout.placed.filterKeys(WidgetGrid::isAppKey).values.toList()
    val shown = widgetAreas + pending.areas().filterKeys { it in widgetAreas }

    fun remove(widget: WidgetEntity) {
        if (selectedId == widget.widgetId) onSelect(null)
        depthMenuFor = null
        if (widget.type == WidgetType.JSON) jsonViewModel.remove(widget) else viewModel.remove(widget)
    }

    widgets.forEach { widget ->
        val id = widget.widgetId
        val rect = shown[id] ?: return@forEach
        key(id) {
            val spec = remember(widget.appWidgetId, widget.type) {
                if (widget.type == WidgetType.SYSTEM) viewModel.sizeSpec(widget.appWidgetId) else null
            }
            val limits = spec?.let { WidgetSizing.minSpans(it, cellWidth.value, cellHeight.value) } ?: SpanLimits()
            val othersByKey = shown.filterKeys { it != id } + layout.placed.filterKeys(WidgetGrid::isAppKey)
            val others = othersByKey.values.toList()
            val place: (GridRect) -> Unit = { target ->
                val token = pending.put(id, target)
                viewModel.updatePlacement(widget, target, grid) { pending.failed(id, token) }
            }
            // T-84: over other items, they make room if they can (null: not offered).
            val arrange: ((GridRect) -> Unit)? = onArrange?.let { push ->
                { target ->
                    val token = pending.put(id, target)
                    push(id, target) { pending.failed(id, token) }
                }
            }
            val canArrange: (GridRect) -> Boolean = { target -> arrange != null && GridPush.canArrange(target, othersByKey, grid) }
            GridWidget(
                rect = rect,
                cellWidth = cellWidth,
                cellHeight = cellHeight,
                selected = selectedId == id,
                others = others,
                grid = grid,
                limits = limits,
                onSelect = { onSelect(id) },
                onPlace = place,
                canArrange = canArrange,
                onArrange = { target -> arrange?.invoke(target) },
                onRemove = { remove(widget) },
                actionBar = {
                    // T-84: icons right under the widget (above it on the last rows).
                    WidgetActionBar(
                        rect = rect,
                        cellHeight = cellHeight,
                        grid = grid,
                        canChangeDepth = canChangeDepth,
                        onDepth = { depthMenuFor = id },
                        settings = buildList {
                            if (onEditJson != null && widget.type == WidgetType.JSON) {
                                add(EDIT_LABEL to { onSelect(null); onEditJson(id) })
                            }
                            if (widget.type == WidgetType.SYSTEM && activity != null && viewModel.canReconfigure(widget.appWidgetId)) {
                                add(CONFIGURE_LABEL to { viewModel.reconfigure(activity, widget.appWidgetId) })
                            }
                            add(FAVORITE_LABEL to { depthMenuFor = null; favoriteFor = widget })
                        },
                        onRemove = { remove(widget) },
                        onDismiss = { depthMenuFor = null },
                        onTune = { depthMenuFor = null; tuneFor = id },
                    )
                },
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
                    WidgetType.JSON -> JsonWidgetItem(widget = widget, rect = rect, grid = grid, viewModel = jsonViewModel)
                    WidgetType.OFFICIAL -> OfficialWidgetItem(widget, fast = id in fastWidgetIds)
                    else -> SystemWidgetItem(
                        widget = widget,
                        spec = spec,
                        rect = rect,
                        cellWidth = cellWidth,
                        cellHeight = cellHeight,
                        viewModel = viewModel,
                    )
                }
            }
            if (tuneFor == id) {
                val kind = if (widget.type == WidgetType.OFFICIAL) OfficialWidgets.kindOf(widget) else null
                val official = if (kind != null) rememberOfficialSettings(id) else null
                val sizes = WidgetTune.sizes(kind?.sizes, limits, grid)
                WidgetTuneSheet(
                    title = kind?.label ?: "Widget",
                    rect = rect,
                    sizes = sizes,
                    canTake = { size ->
                        val target = WidgetTune.target(rect, size, grid)
                        WidgetTune.isFree(target, others, grid) || canArrange(target)
                    },
                    onSize = { size ->
                        val target = WidgetTune.target(rect, size, grid)
                        if (WidgetTune.isFree(target, others, grid)) place(target) else if (canArrange(target)) arrange?.invoke(target)
                    },
                    look = WidgetTune.lookOf(official?.values),
                    onLook = official?.let { handle ->
                        { look: com.phasma.launcher.core.theme.WidgetCardStyle? ->
                            handle.update { old -> if (look == null) old - WidgetTune.LOOK_KEY else old + (WidgetTune.LOOK_KEY to look.name) }
                        }
                    },
                    depthChoices = if (canChangeDepth) depthChoices else emptyList(),
                    depth = WidgetDepth.effectiveDepth(widget.depthLayerIndex, depthScene?.layerCount ?: 0),
                    onDepth = { depth -> if (depth != widget.depthLayerIndex) viewModel.updateDepth(widget, depth) },
                    onDismiss = { tuneFor = null },
                )
            }
            if (selectedId == id) {
                val density = LocalDensity.current
                val cellWidthPx = with(density) { cellWidth.toPx() }
                val cellHeightPx = with(density) { cellHeight.toPx() }
                ResizeHandle(
                    rect = rect,
                    cellWidth = cellWidth,
                    cellHeight = cellHeight,
                    others = others,
                    grid = grid,
                    resize = { dx, dy -> GridResize.resize(rect, dx, dy, cellWidthPx, cellHeightPx, limits, grid) },
                    onResize = place,
                    grow = GridResize.grow(rect, limits, others, grid),
                    shrink = GridResize.shrink(rect, limits),
                    canArrange = canArrange,
                    onArrange = { target -> arrange?.invoke(target) },
                )
            }
        }
    }
    val overflow = layout.overflow.filterNot(WidgetGrid::isAppKey)
    if (overflow.isNotEmpty()) {
        OverflowNotice(
            widgets = widgets.filter { it.widgetId in overflow },
            onRemove = ::remove,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
    // T-73: the selected widget goes to a favorite group (a template of it, not the placed widget).
    favoriteFor?.let { widget ->
        val groups by favoritesViewModel.groups.collectAsStateWithLifecycle()
        AddToFavoritesDialog(
            label = favoriteLabel(widget),
            groups = groups,
            onDismiss = { favoriteFor = null },
            onChoose = { groupId, newName ->
                favoriteFor = null
                favoritesViewModel.addPlacedToGroup(groupId, newName, widget)
            },
        )
    }
}

/** Name of a placed widget in the "add to favorites" dialog (the stored name is read when added). */
private fun favoriteLabel(widget: WidgetEntity): String = when (widget.type) {
    WidgetType.OFFICIAL -> OfficialWidgets.kindOf(widget)?.label ?: "ce widget"
    else -> "ce widget"
}

/** One widget at its area, with the drag and the TalkBack actions. */
@Composable
private fun GridWidget(
    rect: GridRect,
    cellWidth: Dp,
    cellHeight: Dp,
    selected: Boolean,
    others: List<GridRect>,
    grid: GridSize,
    limits: SpanLimits,
    onSelect: () -> Unit,
    onPlace: (GridRect) -> Unit,
    canArrange: (GridRect) -> Boolean,
    onArrange: (GridRect) -> Unit,
    onRemove: () -> Unit,
    actionBar: @Composable () -> Unit,
    depth: DepthSetting,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    // Read only in graphicsLayer {}: dragging redraws without recomposing.
    var drag by remember { mutableStateOf(Offset.Zero) }
    var returning by remember { mutableStateOf<Job?>(null) }
    // The gesture coroutine lives as long as the widget: it reads the latest values through these.
    val current by rememberUpdatedState(DragContext(rect, others, grid, selected, onSelect, onPlace, canArrange, onArrange))
    val cellWidthPx by rememberUpdatedState(with(density) { cellWidth.toPx() })
    val cellHeightPx by rememberUpdatedState(with(density) { cellHeight.toPx() })
    val rtl by rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Rtl)
    val anchor = remember { DepthAnchor() }
    val haptics = LocalHapticFeedback.current
    val moves = WIDGET_MOVES
    Box(
        modifier = Modifier
            .offset(x = cellWidth * rect.x, y = cellHeight * rect.y)
            .size(width = cellWidth * rect.width, height = cellHeight * rect.height)
            .zIndex(if (selected) 1f else 0f)
            .semantics {
                onLongClick(label = EDIT_LABEL) { onSelect(); true }
                customActions = buildList {
                    add(CustomAccessibilityAction(REMOVE_LABEL) { onRemove(); true })
                    if (depth.choices.isNotEmpty()) {
                        add(CustomAccessibilityAction(DEPTH_LABEL) { onSelect(); depth.onRequest(); true })
                    }
                    GridResize.grow(rect, limits, others, grid)?.let { target ->
                        add(CustomAccessibilityAction(GROW_LABEL) { onPlace(target); true })
                    }
                    GridResize.shrink(rect, limits)?.let { target ->
                        add(CustomAccessibilityAction(SHRINK_LABEL) { onPlace(target); true })
                    }
                    moves.forEach { (label, dx, dy) ->
                        // Left/right are on screen: the grid is mirrored in RTL, as for the drag.
                        val column = GridResize.alongLayout(dx.toFloat(), rtl).toInt()
                        WidgetGrid.moveBy(rect, column, dy, others, grid)?.let { target ->
                            add(CustomAccessibilityAction(label) { onPlace(target); true })
                        }
                    }
                }
            }
            .widgetGestures(
                isSelected = { current.selected },
                onLongPress = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress) // UI audit P1-5
                    current.onSelect()
                },
                // Both ways into a drag (long press, or a selected widget picked up again):
                // a return animation still running would otherwise keep writing `drag`.
                onDragStart = {
                    returning?.cancel()
                    returning = null
                },
                onDrag = { delta -> drag += delta },
                onDragEnd = {
                    val ctx = current
                    val dx = GridResize.alongLayout(drag.x, rtl)
                    val target = WidgetGrid.drop(ctx.rect, dx, drag.y, cellWidthPx, cellHeightPx, ctx.others, ctx.grid)
                    // Over other items: they make room if they can (T-84).
                    val wanted = WidgetGrid.snap(ctx.rect, dx, drag.y, cellWidthPx, cellHeightPx)
                    if (target != ctx.rect) {
                        ctx.onPlace(target)
                        drag = Offset.Zero
                    } else if (wanted != ctx.rect && ctx.canArrange(wanted)) {
                        ctx.onArrange(wanted)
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
            .selectionOutline(selected)
    ) {
        content()
        if (selected) actionBar()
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
    val canArrange: (GridRect) -> Boolean,
    val onArrange: (GridRect) -> Unit,
)

/** Widgets with no room left on the grid (e.g. stacked by an older version): listed so they can be removed. */
@Composable
private fun OverflowNotice(widgets: List<WidgetEntity>, onRemove: (WidgetEntity) -> Unit, modifier: Modifier = Modifier) {
    var showMenu by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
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

/**
 * Imported JSON widget: label, fields of `layouts.full`, then last update, waiting state or
 * error. The card fills its area; its content grows or shrinks with it ([WidgetSizing.jsonCardScale]).
 */
@Composable
private fun JsonWidgetItem(widget: WidgetEntity, rect: GridRect, grid: GridSize, viewModel: JsonWidgetsViewModel) {
    val flow = remember(viewModel, widget.widgetId, widget.jsonConfigPath) { viewModel.display(widget) }
    val ui by flow.collectAsStateWithLifecycle(initialValue = null)
    val current = ui
    // A DSL widget (T-76) lays itself out in the whole card: not scaled.
    val scale = if (current == null || current.dsl != null) 1f else WidgetSizing.jsonCardScale(rect, current.rows.size, grid)
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Black.copy(alpha = Scrim.CARD),
        shape = LocalLauncherTheme.current.shape,
    ) {
        ScaledContent(scale = scale, modifier = Modifier.fillMaxSize().clipToBounds()) {
            Column(modifier = Modifier.clipToBounds().padding(12.dp)) {
                if (current == null) {
                    Text("Chargement…", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                } else {
                    JsonWidgetContent(current)
                }
            }
        }
    }
}

/** An official PHASMA widget (T-74, T-90, `widgets/official/`); an unknown kind (newer version's row) says so instead of crashing. */
@Composable
fun OfficialWidgetItem(widget: WidgetEntity, fast: Boolean, modifier: Modifier = Modifier) {
    when (val kind = OfficialWidgets.kindOf(widget)) {
        null -> Surface(modifier = modifier.fillMaxSize(), color = Color.Black.copy(alpha = 0.4f), shape = RoundedCornerShape(12.dp)) {
            Text("Widget inconnu", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
        }
        else -> OfficialWidgetContent(kind, widget.widgetId, fast, modifier)
    }
}

/**
 * Content of a JSON widget card; also used by the Screen State pages (T-44). A widget with a DSL
 * (T-76) draws it instead of its title and fields, under a status line shown only while waiting
 * or on error.
 */
@Composable
internal fun JsonWidgetContent(ui: JsonWidgetUi) {
    val dsl = ui.dsl
    if (dsl != null) {
        if (ui.status !is JsonWidgetStatus.Updated) JsonWidgetStatusLine(ui.status, Modifier.padding(bottom = 4.dp))
        DslRenderer(dsl, Modifier.fillMaxWidth())
        return
    }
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
    JsonWidgetStatusLine(ui.status, Modifier.padding(top = 8.dp))
}

@Composable
private fun JsonWidgetStatusLine(status: JsonWidgetStatus, modifier: Modifier) {
    val (statusText, statusColor) = when (status) {
        JsonWidgetStatus.Waiting -> "En attente de données" to Color.White.copy(alpha = 0.6f)
        is JsonWidgetStatus.Updated -> "Mis à jour à ${status.time}" to Color.White.copy(alpha = 0.6f)
        is JsonWidgetStatus.Failed -> buildString {
            append("Erreur : ").append(status.message)
            status.lastUpdate?.let { append(" (données de ").append(it).append(")") }
        } to OnWallpaper.error
    }
    Text(
        statusText,
        color = statusColor,
        fontSize = 11.sp,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * Android widget: its host view laid out at the size given to the provider, told to it through
 * `updateAppWidgetSize` ([SystemWidgetsViewModel.reportSize]); past its largest accepted size,
 * that size is drawn larger ([WidgetSizing.renderFor], Q-22), centred. It fills its area only
 * when that size is the area ([WidgetSizing.fillsArea]).
 */
@Composable
private fun SystemWidgetItem(
    widget: WidgetEntity,
    spec: WidgetSizeSpec?,
    rect: GridRect,
    cellWidth: Dp,
    cellHeight: Dp,
    viewModel: SystemWidgetsViewModel,
) {
    if (spec != null) {
        val context = LocalContext.current
        val hostView = remember(widget.appWidgetId) { viewModel.createHostView(context, widget.appWidgetId) }
        // One AndroidView node, moved (not rebuilt) between the scaled and the direct branch: two
        // nodes would attach the same host view twice when the widget is resized across them.
        val hosted = remember(hostView) {
            movableContentOf {
                AndroidView(
                    factory = {
                        // Never two parents, whatever composition does.
                        (hostView.parent as? ViewGroup)?.removeView(hostView)
                        hostView
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        val render = WidgetSizing.renderFor(spec, rect, cellWidth.value, cellHeight.value)
        LaunchedEffect(hostView, render.widthDp, render.heightDp) {
            viewModel.reportSize(hostView, render.widthDp, render.heightDp)
        }
        // Measured at the size told to the provider whenever it differs from the area, scaled or not.
        if (render.scaled || !WidgetSizing.fillsArea(render, rect, cellWidth.value, cellHeight.value)) {
            ScaledContent(
                scale = render.scale,
                baseWidth = render.widthDp.dp,
                baseHeight = render.heightDp.dp,
                modifier = Modifier.fillMaxSize(),
            ) {
                hosted()
            }
        } else {
            hosted()
        }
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

/** Accessibility moves of a widget by one cell: label, dx, dy (built once, not per recomposition). */
private val WIDGET_MOVES = listOf(
    Triple("Déplacer le widget vers la gauche", -1, 0),
    Triple("Déplacer le widget vers la droite", 1, 0),
    Triple("Déplacer le widget vers le haut", 0, -1),
    Triple("Déplacer le widget vers le bas", 0, 1),
)
