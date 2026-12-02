package com.phasma.launcher.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.core.theme.OnWallpaper
import com.phasma.launcher.core.theme.Elevation
import com.phasma.launcher.core.theme.MinTouchTarget
import androidx.compose.ui.draw.shadow
import kotlin.math.roundToInt

/** TalkBack labels of the resize actions (Q-22). */
const val GROW_LABEL = "Agrandir"
const val SHRINK_LABEL = "Réduire"

/**
 * Draws [content] laid out at its base size and drawn [scale] times larger (or smaller), centred
 * in the available area. The base size is [baseWidth] × [baseHeight] when given, otherwise the
 * area divided by [scale] (the content then fills the area exactly). Touches follow the scale.
 */
@Composable
fun ScaledContent(
    scale: Float,
    modifier: Modifier = Modifier,
    baseWidth: Dp? = null,
    baseHeight: Dp? = null,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val s = scale.coerceAtLeast(0.01f)
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else constraints.minHeight
        val baseW = (baseWidth?.roundToPx() ?: (width / s).roundToInt()).coerceAtLeast(0)
        val baseH = (baseHeight?.roundToPx() ?: (height / s).roundToInt()).coerceAtLeast(0)
        val placeables = measurables.map { it.measure(Constraints.fixed(baseW, baseH)) }
        layout(width, height) {
            val x = ((width - baseW * s) / 2f).roundToInt()
            val y = ((height - baseH * s) / 2f).roundToInt()
            placeables.forEach {
                it.placeWithLayer(x, y) {
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0f, 0f)
                }
            }
        }
    }
}

/** Faint outline of every cell ([columns] × [rows] over the whole area), shown while editing. */
fun Modifier.homeCellGuides(columns: Int, rows: Int): Modifier = drawBehind {
    if (columns <= 0 || rows <= 0) return@drawBehind
    val cellWidth = size.width / columns
    val cellHeight = size.height / rows
    val inset = 4.dp.toPx()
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

private val HANDLE_SIZE = 30.dp
private val HANDLE_TOUCH = MinTouchTarget

/**
 * Corner handle of a selected item at [rect] (Q-22): dragging it shows the size it would take
 * ([resize], from the drag in pixels; snapped to cells) and, on release, [onResize] gets it if it
 * fits among [others] ([GridResize.drop]); otherwise the item keeps its size. [grow] / [shrink]
 * are the TalkBack actions "Agrandir" / "Réduire" (null when not possible).
 * Drawn as a sibling of the item, above it, so the item's own gestures never see the drag.
 */
@Composable
fun BoxScope.ResizeHandle(
    rect: GridRect,
    cellWidth: Dp,
    cellHeight: Dp,
    others: Collection<GridRect>,
    grid: GridSize,
    resize: (dxPx: Float, dyPx: Float) -> GridRect,
    onResize: (GridRect) -> Unit,
    grow: GridRect?,
    shrink: GridRect?,
    canArrange: (GridRect) -> Boolean = { false },
    onArrange: (GridRect) -> Unit = {},
) {
    // Unkeyed: the gesture coroutine below writes this same state for the handle's lifetime.
    var drag by remember { mutableStateOf<Offset?>(null) }
    val current by rememberUpdatedState(ResizeContext(rect, others, grid, resize, onResize, canArrange, onArrange))
    // offset {} below is mirrored in RTL, the finger is not: grid-direction x (GridResize.alongLayout).
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentRtl by rememberUpdatedState(rtl)
    val dragOffset = drag?.let { Offset(GridResize.alongLayout(it.x, rtl), it.y) }
    val preview = dragOffset?.let { resize(it.x, it.y) }
    if (preview != null) {
        // White: it fits; amber: the items under it will make room (T-84); red: refused.
        val fits = WidgetGrid.canPlace(preview, others, grid)
        val pushes = !fits && preview != rect && canArrange(preview)
        val color = when {
            fits -> Color.White
            pushes -> OnWallpaper.warning
            else -> OnWallpaper.error
        }
        Box(
            modifier = Modifier
                .offset(x = cellWidth * preview.x, y = cellHeight * preview.y)
                .size(width = cellWidth * preview.width, height = cellHeight * preview.height)
                .zIndex(2f)
                .background(color.copy(alpha = 0.12f), LocalLauncherTheme.current.shape)
                .border(2.dp, color, LocalLauncherTheme.current.shape),
        )
    }
    val density = LocalDensity.current
    // A 48 dp touch area around a smaller visible disc (UI audit P2-8).
    val half = with(density) { (HANDLE_TOUCH / 2).roundToPx() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .offset {
                IntOffset(
                    (cellWidth * rect.right).roundToPx() - half - 4.dp.roundToPx() + (dragOffset?.x ?: 0f).roundToInt(),
                    (cellHeight * rect.bottom).roundToPx() - half - 4.dp.roundToPx() + (dragOffset?.y ?: 0f).roundToInt(),
                )
            }
            .zIndex(3f)
            .size(HANDLE_TOUCH)
            .semantics {
                contentDescription = "Poignée de redimensionnement"
                customActions = buildList {
                    grow?.let { add(CustomAccessibilityAction(GROW_LABEL) { onResize(it); true }) }
                    shrink?.let { add(CustomAccessibilityAction(SHRINK_LABEL) { onResize(it); true }) }
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { drag = Offset.Zero },
                    onDragEnd = {
                        val ctx = current
                        val end = drag
                        drag = null
                        if (end != null) {
                            val dx = GridResize.alongLayout(end.x, currentRtl)
                            val wanted = ctx.resize(dx, end.y)
                            val target = GridResize.drop(ctx.rect, wanted, ctx.others, ctx.grid)
                            when {
                                target != ctx.rect -> ctx.onResize(target)
                                // Over other items: they make room if they can (T-84).
                                wanted != ctx.rect && ctx.canArrange(wanted) -> ctx.onArrange(wanted)
                            }
                        }
                    },
                    onDragCancel = { drag = null },
                    onDrag = { change, amount ->
                        change.consume()
                        drag = (drag ?: Offset.Zero) + amount
                    },
                )
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(HANDLE_SIZE).shadow(Elevation.handle, CircleShape).background(Color.White, CircleShape),
        ) {
            Icon(GridIcons.Resize, contentDescription = null, tint = Color.Black.copy(alpha = 0.87f), modifier = Modifier.size(18.dp))
        }
    }
}

private class ResizeContext(
    val rect: GridRect,
    val others: Collection<GridRect>,
    val grid: GridSize,
    val resize: (Float, Float) -> GridRect,
    val onResize: (GridRect) -> Unit,
    val canArrange: (GridRect) -> Boolean,
    val onArrange: (GridRect) -> Unit,
)

/** Icons missing from material-icons-core, drawn on the usual 24 × 24 grid. */
object GridIcons {

    /** Four arrows: move. */
    val Move: ImageVector by lazy {
        materialIcon(name = "Phasma.Move") {
            materialPath {
                moveTo(12f, 2f); lineTo(8.5f, 5.5f); lineTo(11f, 5.5f); lineTo(11f, 11f); lineTo(5.5f, 11f)
                lineTo(5.5f, 8.5f); lineTo(2f, 12f); lineTo(5.5f, 15.5f); lineTo(5.5f, 13f); lineTo(11f, 13f)
                lineTo(11f, 18.5f); lineTo(8.5f, 18.5f); lineTo(12f, 22f); lineTo(15.5f, 18.5f); lineTo(13f, 18.5f)
                lineTo(13f, 13f); lineTo(18.5f, 13f); lineTo(18.5f, 15.5f); lineTo(22f, 12f); lineTo(18.5f, 8.5f)
                lineTo(18.5f, 11f); lineTo(13f, 11f); lineTo(13f, 5.5f); lineTo(15.5f, 5.5f); close()
            }
        }
    }

    /** Diagonal double arrow: resize. */
    val Resize: ImageVector by lazy {
        materialIcon(name = "Phasma.Resize") {
            materialPath {
                moveTo(21f, 3f); lineTo(14f, 3f); lineTo(16.6f, 5.6f); lineTo(5.6f, 16.6f); lineTo(3f, 14f)
                lineTo(3f, 21f); lineTo(10f, 21f); lineTo(7.4f, 18.4f); lineTo(18.4f, 7.4f); lineTo(21f, 10f); close()
            }
        }
    }
}
