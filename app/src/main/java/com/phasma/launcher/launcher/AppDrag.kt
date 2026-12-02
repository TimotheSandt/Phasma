package com.phasma.launcher.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import com.phasma.launcher.core.theme.Elevation
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.core.theme.Motion
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridSize
import com.phasma.launcher.widgets.WidgetGrid
import kotlin.math.roundToInt

/** Where a dragged app comes from (T-78). */
sealed interface DragSource {
    /** The drawer (any view): the app is not on home yet. */
    data object Drawer : DragSource

    /** A pinned app of a home page. */
    data class Home(val entity: HomeAppEntity) : DragSource

    /** The dock. */
    data object Dock : DragSource

    /** An app inside home folder [folderId] (T-79). */
    data class Folder(val folderId: Long) : DragSource
}

/** One drag: [app] from [source], started at [start] (root coordinates). [onNoMove] runs when it is released without moving. */
class AppDrag(val app: AppInfo, val source: DragSource, val start: Offset, val onNoMove: () -> Unit)

/** Edge of the screen a dragged app is held against (T-78). */
enum class DragEdge { LEFT, RIGHT, TOP, BOTTOM }

/** A home page grid as drawn, for the drop (T-78): [bounds] in root coordinates, [items] = what it shows ([com.phasma.launcher.widgets.WidgetGrid.resolveHome]). */
class HomeGridTarget(val page: Int, val bounds: Rect, val grid: GridSize, val rtl: Boolean, val items: Map<String, GridRect>)

/** The dock as drawn: [bounds] of its row and the centre x of each app, in root coordinates and on-screen order. */
class DockTarget(val bounds: Rect, val centers: List<Float>)

/** Pure geometry of a drag (T-78), unit tested. */
object DragGeometry {

    /**
     * Edge under ([x], [y]) in a [width] × [height] screen: within [edgePx] of the left or right side,
     * or of the top or bottom when [vertical] (in the drawer). Corners count as left / right.
     */
    fun edgeAt(x: Float, y: Float, width: Float, height: Float, edgePx: Float, vertical: Boolean): DragEdge? = when {
        width <= 0f || height <= 0f -> null
        x <= edgePx -> DragEdge.LEFT
        x >= width - edgePx -> DragEdge.RIGHT
        vertical && y <= edgePx -> DragEdge.TOP
        vertical && y >= height - edgePx -> DragEdge.BOTTOM
        else -> null
    }

    /**
     * Cell (column, row) of [grid] under ([x], [y]) for a grid drawn in [bounds]; null outside it.
     * With [rtl] the columns are mirrored (the grid is laid out right to left).
     */
    fun cellAt(x: Float, y: Float, bounds: Rect, grid: GridSize, rtl: Boolean): Pair<Int, Int>? {
        if (!bounds.contains(Offset(x, y)) || grid.columns <= 0 || grid.rows <= 0) return null
        val column = ((x - bounds.left) / (bounds.width / grid.columns)).toInt().coerceIn(0, grid.columns - 1)
        val row = ((y - bounds.top) / (bounds.height / grid.rows)).toInt().coerceIn(0, grid.rows - 1)
        return (if (rtl) grid.columns - 1 - column else column) to row
    }

    /** Key of the item of [items] covering cell ([column], [row]), or null when the cell is free. */
    fun itemAt(column: Int, row: Int, items: Map<String, GridRect>): String? =
        items.entries.firstOrNull { (_, r) -> column in r.x until r.right && row in r.y until r.bottom }?.key

    /** Id of the pinned app (or folder, T-79) covering cell ([column], [row]); null for a free cell or a widget. */
    fun pinnedIdAt(column: Int, row: Int, items: Map<String, GridRect>): Long? =
        itemAt(column, row, items)?.let(WidgetGrid::appIdOf)

    /**
     * Index at which an app dropped at [x] goes in a dock whose apps are centred at [centers]
     * (screen order, left to right): the number of apps to its left. With [rtl] the dock's list
     * order is right to left, so the index counts the apps to its right.
     */
    fun insertionIndex(x: Float, centers: List<Float>, rtl: Boolean = false): Int {
        val left = centers.count { it < x }
        return if (rtl) centers.size - left else left
    }

    /** Whether an app from [source] can be removed by dropping it on the "Retirer" zone (T-84): not one from the drawer. */
    fun canRemove(source: DragSource): Boolean = source !is DragSource.Drawer

    /** True when an app from [source] let go at [at] lands on the "Retirer" [zone] (T-84). */
    fun isRemoveDrop(source: DragSource, at: Offset, zone: Rect?): Boolean =
        canRemove(source) && zone != null && zone.contains(at)
}

/**
 * State of the app being dragged (T-78), shared by the whole home screen ([LocalAppDrag]). A
 * source calls [start] on a long press; [appDragTracker], on the root of the home screen,
 * follows the finger from then on (even when the source leaves the screen, e.g. the drawer
 * closing) and calls [onDrop] on release, or the drag's `onNoMove` when the finger did not move.
 * Drop targets register where they are drawn ([homeGrids], [dock], [categoryTiles]).
 */
@Stable
class AppDragController {
    var drag by mutableStateOf<AppDrag?>(null)
        private set

    /** Finger position, root coordinates. */
    var position by mutableStateOf(Offset.Zero)
        private set

    /** True once the finger moved beyond the touch slop: a release is then a drop. */
    var moved by mutableStateOf(false)
        private set

    /** Edge the finger is held against, if any ([DragGeometry.edgeAt]). */
    var edge by mutableStateOf<DragEdge?>(null)
        private set

    /** Category tile under the finger in the drawer, highlighted. */
    var hoveredCategory by mutableStateOf<Long?>(null)
        private set

    /** Finger over the "Retirer" zone (T-84), highlighted. */
    var overRemoveZone by mutableStateOf(false)
        private set

    /** The "Retirer" zone as drawn (root coordinates) while it shows; null otherwise. */
    var removeZone: Rect? = null

    /** In the drawer, the top and bottom edges count too. */
    var verticalEdges = false

    /** Width of the edge zones, in px. */
    var edgePx = 0f

    internal var trackerOrigin = Offset.Zero
    internal var rootSize = Size.Zero

    val homeGrids = HashMap<Int, HomeGridTarget>()
    var dock: DockTarget? = null
    val categoryTiles = HashMap<Long, Rect>()

    /** Set by the drawer while it shows its categories: a drop on tile `id` moves the app there (T-78). */
    var onCategoryDrop: ((AppInfo, Long) -> Unit)? = null

    /** Called on a release after a move: the drag and the root position. */
    var onDrop: (AppDrag, Offset) -> Unit = { _, _ -> }

    val isDragging: Boolean get() = drag != null

    fun start(app: AppInfo, source: DragSource, rootPosition: Offset, onNoMove: () -> Unit = {}) {
        drag = AppDrag(app, source, rootPosition, onNoMove)
        position = rootPosition
        moved = false
        edge = null
        hoveredCategory = null
    }

    internal fun moveTo(rootPosition: Offset, slopPx: Float) {
        val current = drag ?: return
        position = rootPosition
        if (!moved && (rootPosition - current.start).getDistance() > slopPx) moved = true
        if (!moved) return
        val local = rootPosition - trackerOrigin
        edge = DragGeometry.edgeAt(local.x, local.y, rootSize.width, rootSize.height, edgePx, verticalEdges)
        hoveredCategory = categoryTiles.entries.firstOrNull { it.value.contains(rootPosition) }?.key
        overRemoveZone = DragGeometry.isRemoveDrop(current.source, rootPosition, removeZone)
    }

    internal fun release(rootPosition: Offset) {
        val current = drag ?: return
        val wasMoved = moved
        clear()
        if (wasMoved) onDrop(current, rootPosition) else current.onNoMove()
    }

    /** Ends the drag without dropping (screen left, gesture lost). */
    fun cancel() = clear()

    private fun clear() {
        drag = null
        moved = false
        edge = null
        hoveredCategory = null
        overRemoveZone = false
    }

    /** True when the app from [source] is the one being dragged (drawn faded at its place). */
    fun isDraggingFrom(source: DragSource): Boolean = drag?.source == source && moved

    /** True when pinned app [id] is the one being dragged. */
    fun isDraggingHome(id: Long): Boolean = moved && (drag?.source as? DragSource.Home)?.entity?.id == id
}

/** The home screen's [AppDragController]; null outside it (previews, tests): no drag then. */
val LocalAppDrag = staticCompositionLocalOf<AppDragController?> { null }

/**
 * On the root of the home screen: while [controller] drags, every pointer event is taken here
 * first ([PointerEventPass.Initial]) and consumed, so neither the pager nor a list scrolls under the
 * finger; the release drops (T-78).
 */
fun Modifier.appDragTracker(controller: AppDragController): Modifier = this
    .onGloballyPositioned {
        controller.trackerOrigin = it.positionInRoot()
        controller.rootSize = it.size.toSize()
    }
    .pointerInput(controller) {
        controller.edgePx = EDGE_ZONE_DP.dp.toPx()
        awaitPointerEventScope {
            // The finger that drags: the first one pressed once the drag has started; other fingers are ignored.
            var finger: PointerId? = null
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (!controller.isDragging) {
                    finger = null
                    continue
                }
                val change = finger?.let { id -> event.changes.firstOrNull { it.id == id } }
                    ?: (event.changes.firstOrNull { it.pressed } ?: event.changes.firstOrNull()).takeIf { finger == null }
                if (finger == null) finger = change?.id ?: continue
                // Read before consuming: a consumed release is how Compose cancels a gesture (ACTION_CANCEL).
                val step = HomeAppGrid.dragStep(present = change != null, pressed = change?.pressed == true, consumed = change?.isConsumed == true)
                change?.consume()
                val root = (change?.position ?: Offset.Zero) + controller.trackerOrigin
                when (step) {
                    DragStep.Move -> controller.moveTo(root, viewConfiguration.touchSlop)
                    DragStep.Drop -> controller.release(root)
                    DragStep.Cancel -> controller.cancel()
                }
                if (step != DragStep.Move) finger = null
            }
        }
    }

/** Width of the screen edges that turn the page or leave the drawer during a drag (T-78). */
const val EDGE_ZONE_DP = 28

/** Time an app must be held against an edge before it acts, in ms (450 until T-85: too slow). */
const val EDGE_DWELL_MS = 250L

/** Then, while still held there, the next page every [EDGE_REPEAT_MS] (home only). */
const val EDGE_REPEAT_MS = 600L

/**
 * What holding a dragged app against an edge does, shown on that edge during the drag (T-85,
 * Timothe's feedback of 2026-12-02). Pure, unit tested; null = nothing (no hint shown).
 */
object DragEdgeHints {

    /** In the drawer, every edge goes up one level: out of the category, then out of the drawer. */
    fun drawer(inCategory: Boolean): String = if (inCategory) "Sortir de la catégorie" else "Fermer le tiroir"

    /**
     * On home, the side towards the next pages ([forward]) or the previous ones, from home page
     * [homePage] of [homeCount] (null: not on a home page); after the last page, a new page when
     * [canAdd].
     */
    fun home(forward: Boolean, homePage: Int?, homeCount: Int, canAdd: Boolean): String? = when {
        homePage == null -> null
        !forward -> if (homePage > 0) "Page précédente" else null
        homePage < homeCount - 1 -> "Page suivante"
        canAdd -> "Nouvelle page"
        else -> null
    }
}

/**
 * Glowing strips on the edges where a dragged app can act (T-85): [hints] maps each edge to its
 * label; the edge under the finger ([active]) lights up and shows its label.
 */
@Composable
fun DragEdgeIndicators(hints: Map<DragEdge, String>, active: DragEdge?, modifier: Modifier = Modifier) {
    val accent = LocalLauncherTheme.current.accent
    Box(modifier = modifier.fillMaxSize()) {
        hints.forEach { (edge, label) ->
            val on = edge == active
            val glow by animateFloatAsState(if (on) 0.75f else 0.28f, tween(Motion.FAST), label = "edgeGlow")
            val vertical = edge == DragEdge.LEFT || edge == DragEdge.RIGHT
            val (alignment, brush) = when (edge) {
                DragEdge.LEFT -> Alignment.CenterStart to Brush.horizontalGradient(listOf(accent.copy(alpha = glow), Color.Transparent))
                DragEdge.RIGHT -> Alignment.CenterEnd to Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(alpha = glow)))
                DragEdge.TOP -> Alignment.TopCenter to Brush.verticalGradient(listOf(accent.copy(alpha = glow), Color.Transparent))
                DragEdge.BOTTOM -> Alignment.BottomCenter to Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = glow)))
            }
            Box(
                modifier = Modifier
                    .align(alignment)
                    .then(if (vertical) Modifier.fillMaxHeight().width(EDGE_ZONE_DP.dp) else Modifier.fillMaxWidth().height(EDGE_ZONE_DP.dp))
                    .background(brush),
            )
            if (on) {
                Text(
                    label,
                    color = Color.White,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .align(if (vertical) Alignment.Center else alignment)
                        .padding(vertical = (EDGE_ZONE_DP + 8).dp)
                        .shadow(Elevation.bar, RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(50))
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

/** The dragged app's icon under the finger, drawn above everything; a folder (T-79) shows its apps from [appsByKey]. */
@Composable
fun AppDragOverlay(controller: AppDragController, appsByKey: Map<ComponentKey, AppInfo> = emptyMap()) {
    val drag = controller.drag ?: return
    val half = with(LocalDensity.current) { (DRAG_ICON_DP / 2).dp.roundToPx() }
    // Picked up with a little bounce and a shadow (UI audit P1-6); a tick when it is picked up (P1-5).
    val lift = remember(drag) { Animatable(1f) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(drag) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        lift.animateTo(LIFT_SCALE, Motion.lift())
    }
    Box(
        modifier = Modifier
            .offset {
                val p = controller.position - controller.trackerOrigin
                IntOffset(p.x.roundToInt() - half, p.y.roundToInt() - half)
            }
            .size(DRAG_ICON_DP.dp)
            .graphicsLayer {
                scaleX = lift.value
                scaleY = lift.value
                alpha = 0.95f
                shadowElevation = Elevation.lifted.toPx()
                shape = RoundedCornerShape(28)
                clip = false
            },
    ) {
        DraggedIcon(drag.app, DRAG_ICON_DP.dp, appsByKey)
    }
}

private const val DRAG_ICON_DP = 56

/** Scale of the app under the finger once picked up. */
private const val LIFT_SCALE = 1.12f
