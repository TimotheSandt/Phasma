package com.phasma.launcher.launcher

import com.phasma.launcher.launcher.PageIndicatorMath.SELECTED_COLOR
import com.phasma.launcher.launcher.PageIndicatorMath.IDLE_COLOR
import org.junit.Assert.assertEquals
import org.junit.Test

/** T-13: the indicator follows `currentPage + currentPageOffsetFraction`. */
class PageIndicatorMathTest {

    private val eps = 1e-5f

    @Test
    fun `settled pager selects exactly one dot`() {
        val position = 2f
        assertEquals(listOf(0f, 0f, 1f, 0f), (0..3).map { PageIndicatorMath.selection(it, position) })
    }

    @Test
    fun `during a drag the selection moves between the two dots`() {
        val position = 1f + 0.25f // on page 1, dragged a quarter toward page 2
        assertEquals(0.75f, PageIndicatorMath.selection(1, position), eps)
        assertEquals(0.25f, PageIndicatorMath.selection(2, position), eps)
        assertEquals(0f, PageIndicatorMath.selection(0, position), eps)
        // Backward drag: negative fraction.
        assertEquals(0.4f, PageIndicatorMath.selection(0, 1f - 0.4f), eps)
    }

    @Test
    fun `size grows with the selection`() {
        assertEquals(PageIndicatorMath.DOT_SIZE_DP, PageIndicatorMath.dotSizeDp(0f), eps)
        assertEquals(PageIndicatorMath.SELECTED_DOT_SIZE_DP, PageIndicatorMath.dotSizeDp(1f), eps)
        assertEquals(7.5f, PageIndicatorMath.dotSizeDp(0.5f), eps)
    }

    @Test
    fun `colour is interpolated per channel`() {
        assertEquals(IDLE_COLOR, PageIndicatorMath.dotColor(0f))
        assertEquals(SELECTED_COLOR, PageIndicatorMath.dotColor(1f))
        // 0x66 → 0xFF alpha, halfway = 0xB3 (178.5 rounded); white stays white.
        assertEquals(0xB3FFFFFF.toInt(), PageIndicatorMath.dotColor(0.5f))
        assertEquals(0xFF800000.toInt(), PageIndicatorMath.lerpArgb(0xFF000000.toInt(), 0xFFFF0000.toInt(), 0.5f))
    }

    @Test
    fun `layout keeps a fixed width`() {
        assertEquals(0f, PageIndicatorMath.widthDp(0), eps)
        assertEquals(9f, PageIndicatorMath.widthDp(1), eps)
        assertEquals(4 * 9f + 3 * 6f, PageIndicatorMath.widthDp(4), eps)
        assertEquals(4.5f, PageIndicatorMath.centerXDp(0), eps)
        assertEquals(4.5f + 2 * 15f, PageIndicatorMath.centerXDp(2), eps)
    }
}
