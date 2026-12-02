package com.phasma.launcher.launcher.categories

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Icons previewed in a category tile of the drawer (T-77, Q-37 point 3): the first row holds the
 * first [FIRST_ROW] apps, large; each next row is smaller ([SHRINK]) and holds as many as fit,
 * down to [MIN_ICON_DP]. What does not fit in the area is summed up in the last slot as "+N".
 * Pure, unit tested; sizes in dp.
 */
object CategoryPreviewLayout {

    const val FIRST_ROW = 3
    const val SHRINK = 0.65f

    /** Below this an icon is no longer recognisable: the rest becomes "+N". */
    const val MIN_ICON_DP = 14f
    const val GAP_DP = 4f

    /** One row: [count] icons of [iconDp]. */
    data class Row(val iconDp: Float, val count: Int)

    /**
     * Rows of icons shown for [appCount] apps in an area of [widthDp] × [heightDp], and [overflow]:
     * when above 0, the last slot of the last row shows "+[overflow]" instead of an icon.
     * The icons drawn plus [overflow] always equal [appCount].
     */
    data class Preview(val rows: List<Row>, val overflow: Int) {
        val shownIcons: Int get() = rows.sumOf { it.count } - if (overflow > 0) 1 else 0
    }

    fun layout(appCount: Int, widthDp: Float, heightDp: Float): Preview {
        if (appCount <= 0 || widthDp <= 0f || heightDp <= 0f) return Preview(emptyList(), 0)
        val rows = mutableListOf<Row>()
        var left = appCount
        var usedHeight = 0f
        // First row: three large icons side by side, never taller than the area.
        var size = min((widthDp - GAP_DP * (FIRST_ROW - 1)) / FIRST_ROW, heightDp)
        var perRow = FIRST_ROW
        while (left > 0) {
            val needed = if (rows.isEmpty()) size else size + GAP_DP
            if (usedHeight + needed > heightDp + 0.01f) break
            val count = min(perRow, left)
            rows += Row(size, count)
            left -= count
            usedHeight += needed
            // Next row: smaller, as many as fit across.
            size = max(size * SHRINK, MIN_ICON_DP)
            perRow = max(1, floor((widthDp + GAP_DP) / (size + GAP_DP)).toInt())
        }
        if (left == 0) return Preview(rows, 0)
        if (rows.isEmpty()) return Preview(listOf(Row(min(widthDp, heightDp), 1)), appCount)
        // The last slot shows "+N": N counts the app it replaces.
        return Preview(rows, left + 1)
    }
}
