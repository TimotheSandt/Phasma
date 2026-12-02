package com.phasma.launcher.widgets.dsl

/**
 * Intermediate tree produced by [DslEvaluator] (T-76): every expression is resolved, every value
 * clamped. The Compose renderer (`dsl/render/DslRenderer`) only draws it; tests check it on the JVM.
 * Sizes are in dp, font sizes in sp, colours 0xAARRGGBB.
 */
sealed interface DslNode {
    val box: DslBox

    data class Stack(
        val axis: Axis,
        val spacing: Float,
        val alignment: DslAlign,
        val children: List<DslNode>,
        override val box: DslBox,
    ) : DslNode

    data class Text(
        val text: String,
        val color: Long,
        val fontSize: Float,
        val bold: Boolean,
        val alignment: DslAlign,
        val maxLines: Int,
        override val box: DslBox,
    ) : DslNode

    /** Built-in icon ([DslIcons.NAMES]); an unknown [name] is drawn as a placeholder. */
    data class Image(val name: String, val tint: Long, val size: Float, override val box: DslBox) : DslNode

    /** Takes the free space of its stack, or [size] dp when given. */
    data class Spacer(val size: Float?, override val box: DslBox) : DslNode

    data class Shape(val kind: ShapeKind, val fill: Long, override val box: DslBox) : DslNode

    /** Drawing area: fills its stack's free space unless [DslBox.height] is set. */
    data class Canvas(val space: CanvasSpace, val ops: List<DrawOp>, override val box: DslBox) : DslNode

    enum class Axis { VERTICAL, HORIZONTAL, LAYERED }
    enum class ShapeKind { CIRCLE, RECTANGLE }
}

/** Modifiers shared by every node. */
data class DslBox(
    val padding: DslEdges = DslEdges.NONE,
    val background: Long? = null,
    val cornerRadius: Float = 0f,
    val width: Float? = null,
    val height: Float? = null,
    val opacity: Float = 1f,
)

data class DslEdges(val top: Float, val end: Float, val bottom: Float, val start: Float) {
    companion object {
        val NONE = DslEdges(0f, 0f, 0f, 0f)
        fun all(value: Float) = DslEdges(value, value, value, value)
    }
}

/** Alignment in a box; stacks use only the component across their axis. */
enum class DslAlign(val horizontal: Int, val vertical: Int) {
    TOP_START(-1, -1), TOP(0, -1), TOP_END(1, -1),
    START(-1, 0), CENTER(0, 0), END(1, 0),
    BOTTOM_START(-1, 1), BOTTOM(0, 1), BOTTOM_END(1, 1);

    companion object {
        /** SwiftUI names (`leading`, `topTrailing`…) and Compose names (`start`, `topEnd`…). */
        fun of(name: String): DslAlign? = when (name.lowercase()) {
            "leading", "start", "left" -> START
            "trailing", "end", "right" -> END
            "center", "centre" -> CENTER
            "top" -> TOP
            "bottom" -> BOTTOM
            "topleading", "topstart", "topleft" -> TOP_START
            "toptrailing", "topend", "topright" -> TOP_END
            "bottomleading", "bottomstart", "bottomleft" -> BOTTOM_START
            "bottomtrailing", "bottomend", "bottomright" -> BOTTOM_END
            else -> null
        }
    }
}

/**
 * Coordinates of a canvas: [NORMALIZED] from 0 to 1 across its width and height (origin top
 * left, y downwards), [WIDGET] in dp from its top left corner.
 */
enum class CanvasSpace { NORMALIZED, WIDGET }

data class DslPoint(val x: Float, val y: Float)

/**
 * Drawing commands of a canvas. Positions and rectangle sizes are in the canvas space; radii,
 * stroke widths and text sizes are always in dp (sp for text).
 */
sealed interface DrawOp {
    data class Line(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val color: Long, val width: Float) : DrawOp

    data class Rect(
        val x: Float, val y: Float, val w: Float, val h: Float,
        val color: Long, val fill: Boolean, val strokeWidth: Float, val cornerRadius: Float,
    ) : DrawOp

    data class Circle(val x: Float, val y: Float, val radius: Float, val color: Long, val fill: Boolean, val strokeWidth: Float) : DrawOp

    /** [normalized]: the points are 0–1 whatever the canvas space (`path(values: …)`). */
    data class Path(
        val points: List<DslPoint>,
        val color: Long,
        val width: Float,
        val closed: Boolean,
        val fill: Boolean,
        val normalized: Boolean,
    ) : DrawOp

    /** [anchor] tells which point of the text is at (x, y). */
    data class Text(val text: String, val x: Float, val y: Float, val color: Long, val size: Float, val anchor: DslAlign) : DrawOp
}

/** Canvas coordinates to pixels (pure, shared by the renderer and the tests). */
object DslCanvasMapping {
    /** X of [x] in a canvas [widthPx] wide; [density] is px per dp. */
    fun x(x: Float, space: CanvasSpace, widthPx: Float, density: Float): Float =
        if (space == CanvasSpace.NORMALIZED) x * widthPx else x * density

    fun y(y: Float, space: CanvasSpace, heightPx: Float, density: Float): Float =
        if (space == CanvasSpace.NORMALIZED) y * heightPx else y * density
}

/** Names of the built-in icons of `Image(name: …)` (no file nor network access). */
object DslIcons {
    /** Drawn by the renderer itself. */
    val WEATHER = listOf("sun", "cloud", "rain", "snow", "moon", "storm")

    /** Material icons of the core set. */
    val MATERIAL = listOf(
        "add", "check", "close", "delete", "info", "menu", "settings", "star", "play", "favorite",
        "home", "notifications", "person", "search", "share", "warning", "email", "phone", "place",
        "refresh", "date", "lock", "build", "face", "cart", "edit", "thumb_up", "account", "call",
    )

    val NAMES: Set<String> = (WEATHER + MATERIAL).toSet()
}
