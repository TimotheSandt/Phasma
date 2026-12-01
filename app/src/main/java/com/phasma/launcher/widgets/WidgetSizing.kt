package com.phasma.launcher.widgets

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Sizes an Android widget provider accepts, in dp (`AppWidgetProviderInfo` converted from px).
 * A max of 0 means "no maximum declared" (before Android 12, or not set).
 */
data class WidgetSizeSpec(
    val minWidthDp: Float,
    val minHeightDp: Float,
    val minResizeWidthDp: Float = 0f,
    val minResizeHeightDp: Float = 0f,
    val maxResizeWidthDp: Float = 0f,
    val maxResizeHeightDp: Float = 0f,
    val resizeHorizontal: Boolean = false,
    val resizeVertical: Boolean = false,
    /** Padding the `AppWidgetHostView` adds around the provider's content (left + right, dp). */
    val paddingWidthDp: Float = 0f,
    /** Same, top + bottom. */
    val paddingHeightDp: Float = 0f,
)

/**
 * How a widget is drawn in its area: laid out at [widthDp] × [heightDp] (the size given to the
 * provider), then drawn [scale] times larger, centred. [scale] is 1 inside the accepted sizes,
 * below 1 for an area smaller than the accepted minimum.
 */
data class WidgetRender(val widthDp: Float, val heightDp: Float, val scale: Float) {
    val scaled: Boolean get() = scale > 1.0001f
}

/**
 * Sizes of grid items when resized by their corner (Q-22). Pure logic, unit tested on the JVM.
 *
 * Android widget: the corner snaps to whole cells, never below the smallest size the provider
 * accepts (`minResizeWidth` / `minResizeHeight` on an axis it lets resize, `minWidth` /
 * `minHeight` otherwise). Up to its largest accepted size (`maxResizeWidth` / `maxResizeHeight`
 * on a resizable axis; the area it was given when added on a fixed axis) it is laid out at the
 * real size; past it, it is laid out at an accepted size and drawn larger, keeping its proportions.
 */
object WidgetSizing {

    /** Padding around an item inside its cells (4 dp on each side). */
    const val ITEM_PADDING_DP = 8f

    /** Smallest size the provider accepts on one axis. */
    fun acceptedMinDp(minDp: Float, minResizeDp: Float, resizable: Boolean): Float =
        if (resizable && minResizeDp > 0f) min(minDp, minResizeDp) else minDp

    /** Cells of [cellDp] needed to show [dp] once the item padding is taken off; at least one. */
    fun spanFor(dp: Float, cellDp: Float): Int =
        if (cellDp <= 0f) 1 else ceil((dp + ITEM_PADDING_DP) / cellDp - EPSILON).toInt().coerceAtLeast(1)

    /** Smallest spans of a widget described by [spec] on cells of [cellWidthDp] × [cellHeightDp]. */
    fun minSpans(spec: WidgetSizeSpec, cellWidthDp: Float, cellHeightDp: Float): SpanLimits = SpanLimits(
        minWidth = spanFor(acceptedMinDp(spec.minWidthDp, spec.minResizeWidthDp, spec.resizeHorizontal) + spec.paddingWidthDp, cellWidthDp),
        minHeight = spanFor(acceptedMinDp(spec.minHeightDp, spec.minResizeHeightDp, spec.resizeVertical) + spec.paddingHeightDp, cellHeightDp),
    )

    /**
     * Largest size laid out as is on one axis: the declared max of a resizable axis (none if not
     * declared), otherwise the area the widget gets when added ([SystemWidgetPlacement.cellsFor]).
     * [paddingDp] (host view padding) is added to the provider's bounds.
     */
    fun nativeMaxDp(
        minDp: Float,
        minResizeDp: Float,
        maxResizeDp: Float,
        resizable: Boolean,
        cellDp: Float,
        paddingDp: Float = 0f,
    ): Float {
        val accepted = acceptedMinDp(minDp, minResizeDp, resizable) + paddingDp
        if (resizable) return if (maxResizeDp > 0f) max(maxResizeDp + paddingDp, accepted) else Float.POSITIVE_INFINITY
        val defaultCells = SystemWidgetPlacement.cellsFor(minDp, Int.MAX_VALUE) ?: 1
        return max(defaultCells * cellDp - ITEM_PADDING_DP, minDp + paddingDp)
    }

    /**
     * Layout of a widget in an area of [areaWidthDp] × [areaHeightDp] (padding already taken off),
     * given its accepted min and native max sizes. Never measured below the min: an area smaller
     * than it on one axis gives the min (drawn smaller, scale below 1). Otherwise as is when the
     * area does not exceed the max,
     * otherwise scaled up uniformly from the largest size that keeps the area's proportions within
     * the max (raised to the min if needed, then centred).
     */
    fun render(
        areaWidthDp: Float,
        areaHeightDp: Float,
        minWidthDp: Float,
        minHeightDp: Float,
        maxWidthDp: Float,
        maxHeightDp: Float,
    ): WidgetRender {
        if (areaWidthDp <= 0f || areaHeightDp <= 0f) return WidgetRender(areaWidthDp, areaHeightDp, 1f)
        if (areaWidthDp < minWidthDp - EPSILON || areaHeightDp < minHeightDp - EPSILON) {
            // Area below the accepted minimum (cells narrowed since the widget was sized): laid
            // out within its accepted sizes, then drawn smaller to fit, centred.
            val width = areaWidthDp.coerceIn(minWidthDp, max(minWidthDp, maxWidthDp))
            val height = areaHeightDp.coerceIn(minHeightDp, max(minHeightDp, maxHeightDp))
            return WidgetRender(width, height, min(areaWidthDp / width, areaHeightDp / height))
        }
        if (areaWidthDp <= maxWidthDp + EPSILON && areaHeightDp <= maxHeightDp + EPSILON) {
            return WidgetRender(areaWidthDp, areaHeightDp, 1f)
        }
        val factor = max(areaWidthDp / maxWidthDp, areaHeightDp / maxHeightDp)
        var width = areaWidthDp / factor
        var height = areaHeightDp / factor
        if (width >= minWidthDp && height >= minHeightDp) return WidgetRender(width, height, factor)
        width = max(width, min(minWidthDp, areaWidthDp))
        height = max(height, min(minHeightDp, areaHeightDp))
        return WidgetRender(width, height, max(1f, min(areaWidthDp / width, areaHeightDp / height)))
    }

    /**
     * [render] for a widget described by [spec] in [rect], on cells of [cellWidthDp] × [cellHeightDp].
     * Sizes are those of the whole host view: the provider's bounds plus the host view padding
     * (`AppWidgetHostView.updateAppWidgetSize` takes that padding off again for the provider).
     */
    fun renderFor(spec: WidgetSizeSpec, rect: GridRect, cellWidthDp: Float, cellHeightDp: Float): WidgetRender = render(
        areaWidthDp = rect.width * cellWidthDp - ITEM_PADDING_DP,
        areaHeightDp = rect.height * cellHeightDp - ITEM_PADDING_DP,
        minWidthDp = acceptedMinDp(spec.minWidthDp, spec.minResizeWidthDp, spec.resizeHorizontal) + spec.paddingWidthDp,
        minHeightDp = acceptedMinDp(spec.minHeightDp, spec.minResizeHeightDp, spec.resizeVertical) + spec.paddingHeightDp,
        maxWidthDp = nativeMaxDp(spec.minWidthDp, spec.minResizeWidthDp, spec.maxResizeWidthDp, spec.resizeHorizontal, cellWidthDp, spec.paddingWidthDp),
        maxHeightDp = nativeMaxDp(spec.minHeightDp, spec.minResizeHeightDp, spec.maxResizeHeightDp, spec.resizeVertical, cellHeightDp, spec.paddingHeightDp),
    )

    /**
     * True when [render] lays the widget out at the whole area of [rect] (padding taken off):
     * the host view can simply fill it. Otherwise it must be measured at [WidgetRender.widthDp] ×
     * [WidgetRender.heightDp], the size told to the provider, even when the scale is 1 (a size
     * held at its max on one axis and raised to its min on the other).
     */
    fun fillsArea(render: WidgetRender, rect: GridRect, cellWidthDp: Float, cellHeightDp: Float): Boolean =
        kotlin.math.abs(render.widthDp - (rect.width * cellWidthDp - ITEM_PADDING_DP)) < 0.5f &&
            kotlin.math.abs(render.heightDp - (rect.height * cellHeightDp - ITEM_PADDING_DP)) < 0.5f

    /**
     * Scale of a JSON card's content in [rect]: 1 at the size it gets when imported (at least
     * [WidgetGrid.MIN_JSON_WIDTH] columns, [WidgetGrid.jsonWidgetHeight] rows for [fieldCount]
     * fields), proportionally larger or smaller otherwise, between 0.25 and 4.
     */
    fun jsonCardScale(rect: GridRect, fieldCount: Int, grid: GridSize): Float {
        val baseHeight = WidgetGrid.jsonWidgetHeight(fieldCount, grid).toFloat()
        return min(rect.width.toFloat() / WidgetGrid.MIN_JSON_WIDTH, rect.height / baseHeight).coerceIn(0.25f, 4f)
    }

    /** Scale of a pinned app's icon and label: its span (a 2 × 2 app is drawn twice as large). */
    fun appScale(rect: GridRect): Float = min(rect.width, rect.height).coerceAtLeast(1).toFloat()

    private const val EPSILON = 0.001f
}
