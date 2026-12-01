package com.phasma.launcher.launcher

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Transition between home pages (T-16), chosen in "Transition des pages" and kept in DataStore
 * ([PageTransitionSettings]). Applied by `Modifier.pageTransition` with `graphicsLayer`, from the
 * page offset only: no recomposition per frame.
 */
enum class PageTransition(val label: String) {
    /** The pager's own horizontal slide (default, unchanged behaviour). */
    SLIDE("Glissement"),

    /** Pages stay in place and cross-fade. */
    FADE("Fondu"),

    /** Pages slide and shrink slightly when they leave the centre. */
    DEPTH("Profondeur");

    /**
     * Layer values for a page at [pageOffset] from the centre of the screen:
     * 0 = fully shown, 1 or -1 = one page away (sign as in Compose's pager:
     * `(currentPage - page) + currentPageOffsetFraction`, positive when the page is on the left).
     */
    fun transform(pageOffset: Float): PageLayerTransform {
        val distance = abs(pageOffset).coerceAtMost(1f)
        return when (this) {
            SLIDE -> PageLayerTransform.IDENTITY
            // Cancels the pager's slide (page laid out at -pageOffset * width).
            FADE -> PageLayerTransform(alpha = 1f - distance, scale = 1f, translationXFraction = pageOffset)
            DEPTH -> PageLayerTransform(
                alpha = 1f - DEPTH_FADE * distance,
                scale = 1f - DEPTH_SHRINK * distance,
                translationXFraction = 0f,
            )
        }
    }

    companion object {
        val DEFAULT = SLIDE

        /** Scale lost by a page one page away from the centre ("légère mise à l'échelle"). */
        const val DEPTH_SHRINK = 0.15f

        /** Alpha lost by a page one page away in [DEPTH]. */
        const val DEPTH_FADE = 0.3f

        /** Stored name to value; unknown or missing → [DEFAULT]. */
        fun fromStored(name: String?): PageTransition = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** What `graphicsLayer` applies to a page. [translationXFraction] is multiplied by the page width. */
data class PageLayerTransform(val alpha: Float, val scale: Float, val translationXFraction: Float) {
    /**
     * `graphicsLayer.translationX` in px for a page [width] px wide. [translationXFraction] is
     * logical (LTR); the pager mirrors placement in RTL, so the physical translation flips sign.
     */
    fun translationXPx(width: Float, isRtl: Boolean): Float =
        translationXFraction * width * (if (isRtl) -1f else 1f)

    companion object {
        val IDENTITY = PageLayerTransform(alpha = 1f, scale = 1f, translationXFraction = 0f)
    }
}

/**
 * Page indicator interpolation (T-13): each dot follows the pager position
 * (`currentPage + currentPageOffsetFraction`) while the user drags.
 */
object PageIndicatorMath {
    const val DOT_SIZE_DP = 6f
    const val SELECTED_DOT_SIZE_DP = 9f
    const val SPACING_DP = 6f

    /** White at 40 % alpha (idle dot) and opaque white (selected dot), ARGB. */
    const val IDLE_COLOR: Int = 0x66FFFFFF
    const val SELECTED_COLOR: Int = 0xFFFFFFFF.toInt()

    /**
     * How much dot [index] is selected, from 0 (pager one page or more away) to 1 (pager on it).
     * [position] = `currentPage + currentPageOffsetFraction`.
     */
    fun selection(index: Int, position: Float): Float = (1f - abs(index - position)).coerceIn(0f, 1f)

    fun dotSizeDp(selection: Float): Float = lerp(DOT_SIZE_DP, SELECTED_DOT_SIZE_DP, selection)

    fun dotColor(selection: Float): Int = lerpArgb(IDLE_COLOR, SELECTED_COLOR, selection)

    /** Total width of the indicator, every dot at its largest size so it never moves. */
    fun widthDp(dotCount: Int): Float =
        if (dotCount <= 0) 0f else dotCount * SELECTED_DOT_SIZE_DP + (dotCount - 1) * SPACING_DP

    /** Horizontal centre of dot [index], from the left edge of the indicator. */
    fun centerXDp(index: Int): Float = index * (SELECTED_DOT_SIZE_DP + SPACING_DP) + SELECTED_DOT_SIZE_DP / 2f

    fun lerp(start: Float, end: Float, t: Float): Float = start + (end - start) * t.coerceIn(0f, 1f)

    /** Per-channel interpolation of two ARGB colours. */
    fun lerpArgb(start: Int, end: Int, t: Float): Int {
        fun channel(shift: Int): Int {
            val a = (start ushr shift) and 0xFF
            val b = (end ushr shift) and 0xFF
            return lerp(a.toFloat(), b.toFloat(), t).roundToInt() and 0xFF
        }
        return (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
