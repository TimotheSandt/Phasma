package com.phasma.launcher.widgets.dsl.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phasma.launcher.widgets.dsl.CanvasSpace
import com.phasma.launcher.widgets.dsl.DrawOp
import com.phasma.launcher.widgets.dsl.DslAlign
import com.phasma.launcher.widgets.dsl.DslBox
import com.phasma.launcher.widgets.dsl.DslCanvasMapping
import com.phasma.launcher.widgets.dsl.DslEdges
import com.phasma.launcher.widgets.dsl.DslIcons
import com.phasma.launcher.widgets.dsl.DslNode
import com.phasma.launcher.widgets.dsl.DslView

/** Height of a DSL widget drawn where the height is not bounded (Screen State pages), unless its root sets one. */
private const val UNBOUNDED_HEIGHT_DP = 160f

/**
 * Draws a widget DSL view (T-76): the [DslNode] tree in Compose, or an error card. Fills the
 * area it is given; in an area of unbounded height it takes the root's height, or 160 dp.
 */
@Composable
fun DslRenderer(view: DslView, modifier: Modifier = Modifier) {
    when (view) {
        is DslView.Error -> DslErrorCard(view.message, modifier)
        is DslView.Rendered -> BoxWithConstraints(modifier) {
            val area = if (constraints.hasBoundedHeight) {
                Modifier.fillMaxSize()
            } else {
                Modifier.fillMaxWidth().height((view.root.box.height ?: UNBOUNDED_HEIGHT_DP).dp)
            }
            Box(area, contentAlignment = Alignment.Center) {
                Node(view.root, if (view.root is DslNode.Canvas) Modifier.fillMaxSize() else Modifier)
            }
        }
    }
}

/** Parse or evaluation error of a DSL widget, with its line and column. */
@Composable
fun DslErrorCard(message: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(Color(0x66B3261E), RoundedCornerShape(8.dp))
            .padding(8.dp),
    ) {
        Text("Erreur du widget DSL", color = Color(0xFFFFB4AB), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(message, color = Color.White, fontSize = 12.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Node(node: DslNode, modifier: Modifier) {
    val m = modifier.box(node.box)
    when (node) {
        is DslNode.Stack -> when (node.axis) {
            DslNode.Axis.VERTICAL -> Column(
                m,
                verticalArrangement = Arrangement.spacedBy(node.spacing.dp),
                horizontalAlignment = when (node.alignment.horizontal) {
                    -1 -> Alignment.Start
                    1 -> Alignment.End
                    else -> Alignment.CenterHorizontally
                },
            ) {
                node.children.forEach { child ->
                    val grows = (child is DslNode.Spacer && child.size == null) ||
                        (child is DslNode.Canvas && child.box.height == null)
                    var childModifier: Modifier = if (grows) Modifier.weight(1f) else Modifier
                    if (child is DslNode.Canvas && child.box.width == null) childModifier = childModifier.fillMaxWidth()
                    if (child is DslNode.Spacer && child.size != null) childModifier = childModifier.height(child.size.dp)
                    Node(child, childModifier)
                }
            }
            DslNode.Axis.HORIZONTAL -> Row(
                m,
                horizontalArrangement = Arrangement.spacedBy(node.spacing.dp),
                verticalAlignment = when (node.alignment.vertical) {
                    -1 -> Alignment.Top
                    1 -> Alignment.Bottom
                    else -> Alignment.CenterVertically
                },
            ) {
                node.children.forEach { child ->
                    val grows = (child is DslNode.Spacer && child.size == null) ||
                        (child is DslNode.Canvas && child.box.width == null)
                    var childModifier: Modifier = if (grows) Modifier.weight(1f) else Modifier
                    if (child is DslNode.Canvas && child.box.height == null) childModifier = childModifier.fillMaxHeight()
                    if (child is DslNode.Spacer && child.size != null) childModifier = childModifier.width(child.size.dp)
                    Node(child, childModifier)
                }
            }
            DslNode.Axis.LAYERED -> Box(m, contentAlignment = node.alignment.toAlignment()) {
                node.children.forEach { child ->
                    Node(child, if (child is DslNode.Canvas) Modifier.matchParentSize() else Modifier)
                }
            }
        }
        is DslNode.Text -> Text(
            node.text,
            modifier = m,
            color = Color(node.color.toInt()),
            fontSize = node.fontSize.sp,
            fontWeight = if (node.bold) FontWeight.Bold else FontWeight.Normal,
            textAlign = when (node.alignment.horizontal) {
                -1 -> TextAlign.Start
                1 -> TextAlign.End
                else -> TextAlign.Center
            },
            maxLines = node.maxLines,
            overflow = TextOverflow.Ellipsis,
        )
        is DslNode.Image -> DslIcon(node, m)
        is DslNode.Spacer -> Spacer(m)
        is DslNode.Shape -> {
            val shape = if (node.kind == DslNode.ShapeKind.CIRCLE) CircleShape else RectangleShape
            Box(m.clip(shape).background(Color(node.fill.toInt()), shape))
        }
        is DslNode.Canvas -> {
            val measurer = rememberTextMeasurer()
            Spacer(
                m.drawWithCache {
                    // Texts measured and paths built once per tree and size, not at each frame.
                    val prepared = node.ops.map { op ->
                        when (op) {
                            is DrawOp.Text -> measurer.measure(op.text, TextStyle(color = Color(op.color.toInt()), fontSize = op.size.sp))
                            is DrawOp.Path -> buildPath(op, node.space, size.width, size.height, density)
                            else -> null
                        }
                    }
                    onDrawBehind { node.ops.forEachIndexed { i, op -> draw(op, node.space, prepared[i]) } }
                },
            )
        }
    }
}

private fun DslAlign.toAlignment(): Alignment = when (this) {
    DslAlign.TOP_START -> Alignment.TopStart
    DslAlign.TOP -> Alignment.TopCenter
    DslAlign.TOP_END -> Alignment.TopEnd
    DslAlign.START -> Alignment.CenterStart
    DslAlign.CENTER -> Alignment.Center
    DslAlign.END -> Alignment.CenterEnd
    DslAlign.BOTTOM_START -> Alignment.BottomStart
    DslAlign.BOTTOM -> Alignment.BottomCenter
    DslAlign.BOTTOM_END -> Alignment.BottomEnd
}

private fun Modifier.box(box: DslBox): Modifier {
    var m = this
    if (box.opacity < 1f) m = m.alpha(box.opacity)
    box.width?.let { m = m.width(it.dp) }
    box.height?.let { m = m.height(it.dp) }
    val shape = RoundedCornerShape(box.cornerRadius.dp)
    if (box.cornerRadius > 0f) m = m.clip(shape)
    box.background?.let { m = m.background(Color(it.toInt()), shape) }
    val p = box.padding
    if (p != DslEdges.NONE) m = m.padding(start = p.start.dp, top = p.top.dp, end = p.end.dp, bottom = p.bottom.dp)
    return m
}

// ----- canvas -----

/** Path of [op] in pixels; null when it has no point. */
private fun buildPath(op: DrawOp.Path, space: CanvasSpace, width: Float, height: Float, density: Float): Path? {
    if (op.points.isEmpty()) return null
    val path = Path()
    op.points.forEachIndexed { i, p ->
        val px = if (op.normalized) p.x * width else DslCanvasMapping.x(p.x, space, width, density)
        val py = if (op.normalized) p.y * height else DslCanvasMapping.y(p.y, space, height, density)
        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
    }
    if (op.closed || op.fill) path.close()
    return path
}

/** [prepared]: the measured text of a [DrawOp.Text], the built path of a [DrawOp.Path]. */
private fun DrawScope.draw(op: DrawOp, space: CanvasSpace, prepared: Any?) {
    fun x(v: Float) = DslCanvasMapping.x(v, space, size.width, density)
    fun y(v: Float) = DslCanvasMapping.y(v, space, size.height, density)
    when (op) {
        is DrawOp.Line -> drawLine(Color(op.color.toInt()), Offset(x(op.x1), y(op.y1)), Offset(x(op.x2), y(op.y2)), op.width.dp.toPx())
        is DrawOp.Rect -> {
            val left = x(op.x)
            val top = y(op.y)
            drawRoundRect(
                Color(op.color.toInt()),
                topLeft = Offset(left, top),
                size = Size(x(op.x + op.w) - left, y(op.y + op.h) - top),
                cornerRadius = CornerRadius(op.cornerRadius.dp.toPx()),
                style = if (op.fill) Fill else Stroke(op.strokeWidth.dp.toPx()),
            )
        }
        is DrawOp.Circle -> drawCircle(
            Color(op.color.toInt()),
            radius = op.radius.dp.toPx(),
            center = Offset(x(op.x), y(op.y)),
            style = if (op.fill) Fill else Stroke(op.strokeWidth.dp.toPx()),
        )
        is DrawOp.Path -> {
            val path = prepared as? Path ?: return
            drawPath(path, Color(op.color.toInt()), style = if (op.fill) Fill else Stroke(op.width.dp.toPx()))
        }
        is DrawOp.Text -> {
            val layout = prepared as? TextLayoutResult ?: return
            val w = layout.size.width
            val h = layout.size.height
            drawText(
                layout,
                topLeft = Offset(x(op.x) - w * (op.anchor.horizontal + 1) / 2f, y(op.y) - h * (op.anchor.vertical + 1) / 2f),
            )
        }
    }
}

// ----- icons -----

private val MATERIAL_ICONS: Map<String, ImageVector> = mapOf(
    "add" to Icons.Filled.Add, "check" to Icons.Filled.Check, "close" to Icons.Filled.Close,
    "delete" to Icons.Filled.Delete, "info" to Icons.Filled.Info, "menu" to Icons.Filled.Menu,
    "settings" to Icons.Filled.Settings, "star" to Icons.Filled.Star, "play" to Icons.Filled.PlayArrow,
    "favorite" to Icons.Filled.Favorite, "home" to Icons.Filled.Home, "notifications" to Icons.Filled.Notifications,
    "person" to Icons.Filled.Person, "search" to Icons.Filled.Search, "share" to Icons.Filled.Share,
    "warning" to Icons.Filled.Warning, "email" to Icons.Filled.Email, "phone" to Icons.Filled.Phone,
    "place" to Icons.Filled.Place, "refresh" to Icons.Filled.Refresh, "date" to Icons.Filled.DateRange,
    "lock" to Icons.Filled.Lock, "build" to Icons.Filled.Build, "face" to Icons.Filled.Face,
    "cart" to Icons.Filled.ShoppingCart, "edit" to Icons.Filled.Edit, "thumb_up" to Icons.Filled.ThumbUp,
    "account" to Icons.Filled.AccountCircle, "call" to Icons.Filled.Call,
)

@Composable
private fun DslIcon(node: DslNode.Image, modifier: Modifier) {
    val tint = Color(node.tint.toInt())
    val sized = if (node.box.width == null && node.box.height == null) modifier.size(node.size.dp) else modifier
    val vector = MATERIAL_ICONS[node.name]
    when {
        vector != null -> Icon(vector, contentDescription = node.name, tint = tint, modifier = sized)
        node.name in WEATHER_ICONS -> Canvas(sized) { drawWeatherIcon(node.name, tint) }
        else -> Box(sized, contentAlignment = Alignment.Center) { Text("?", color = tint) }
    }
}

private val WEATHER_ICONS = DslIcons.WEATHER.toSet()

/** Weather icons drawn in a unit square scaled to the icon (no image file); also used by the official weather widgets (T-91). */
internal fun DrawScope.drawWeatherIcon(name: String, tint: Color) {
    val s = size.minDimension
    fun p(x: Float, y: Float) = Offset(x * s, y * s)
    fun cloud(dy: Float) {
        drawCircle(tint, 0.17f * s, p(0.33f, 0.55f + dy))
        drawCircle(tint, 0.22f * s, p(0.53f, 0.45f + dy))
        drawCircle(tint, 0.15f * s, p(0.72f, 0.57f + dy))
        drawRoundRect(tint, p(0.18f, 0.55f + dy), Size(0.68f * s, 0.17f * s), CornerRadius(0.08f * s))
    }
    when (name) {
        "sun" -> {
            drawCircle(tint, 0.2f * s, p(0.5f, 0.5f))
            repeat(8) { i ->
                val angle = Math.toRadians(i * 45.0)
                val dx = kotlin.math.cos(angle).toFloat()
                val dy = kotlin.math.sin(angle).toFloat()
                drawLine(tint, p(0.5f + 0.3f * dx, 0.5f + 0.3f * dy), p(0.5f + 0.44f * dx, 0.5f + 0.44f * dy), 0.06f * s)
            }
        }
        "cloud" -> cloud(0f)
        "rain" -> {
            cloud(-0.12f)
            listOf(0.35f, 0.52f, 0.69f).forEach { x -> drawLine(tint, p(x, 0.7f), p(x - 0.06f, 0.88f), 0.05f * s) }
        }
        "snow" -> {
            cloud(-0.12f)
            listOf(0.35f, 0.52f, 0.69f).forEach { x -> drawCircle(tint, 0.04f * s, p(x, 0.8f)) }
        }
        "storm" -> {
            cloud(-0.12f)
            val bolt = Path().apply {
                moveTo(0.55f * s, 0.62f * s); lineTo(0.42f * s, 0.8f * s); lineTo(0.52f * s, 0.8f * s)
                lineTo(0.45f * s, 0.97f * s); lineTo(0.64f * s, 0.74f * s); lineTo(0.54f * s, 0.74f * s); close()
            }
            drawPath(bolt, tint)
        }
        "moon" -> {
            val disc = Path().apply { addOval(androidx.compose.ui.geometry.Rect(p(0.5f, 0.5f), 0.36f * s)) }
            val bite = Path().apply { addOval(androidx.compose.ui.geometry.Rect(p(0.68f, 0.38f), 0.3f * s)) }
            drawPath(Path().apply { op(disc, bite, PathOperation.Difference) }, tint)
        }
    }
}
