package com.phasma.launcher.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GridResizeTest {

    private val grid = GridSize(4, 6)

    @Test
    fun `corner drag snaps the size to the nearest cell, top-left fixed`() {
        val rect = GridRect(1, 1, 2, 2)
        // 100 px cells: +40 px keeps 2, +60 px gives 3; -60 px gives 1.
        assertEquals(GridRect(1, 1, 2, 2), GridResize.resize(rect, 40f, 40f, 100f, 100f, SpanLimits(), grid))
        assertEquals(GridRect(1, 1, 3, 2), GridResize.resize(rect, 60f, 0f, 100f, 100f, SpanLimits(), grid))
        assertEquals(GridRect(1, 1, 1, 3), GridResize.resize(rect, -60f, 120f, 100f, 100f, SpanLimits(), grid))
    }

    @Test
    fun `corner drag never goes below the limits nor past the grid`() {
        val rect = GridRect(2, 4, 2, 2)
        assertEquals(GridRect(2, 4, 2, 2), GridResize.resize(rect, 500f, 500f, 100f, 100f, SpanLimits(), grid))
        assertEquals(GridRect(2, 4, 1, 1), GridResize.resize(rect, -500f, -500f, 100f, 100f, SpanLimits(), grid))
        assertEquals(GridRect(2, 4, 2, 2), GridResize.resize(rect, -500f, -500f, 100f, 100f, SpanLimits(2, 2), grid))
        // Limits larger than the room left from this cell: unchanged.
        assertEquals(rect, GridResize.resize(rect, 0f, 0f, 100f, 100f, SpanLimits(3, 1), grid))
    }

    @Test
    fun `in a right-to-left layout a move to the left grows towards higher columns`() {
        val rect = GridRect(1, 1, 1, 1)
        val leftwards = -150f
        assertEquals(150f, GridResize.alongLayout(leftwards, rtl = true))
        assertEquals(-150f, GridResize.alongLayout(leftwards, rtl = false))
        assertEquals(
            GridRect(1, 1, 3, 1),
            GridResize.resize(rect, GridResize.alongLayout(leftwards, rtl = true), 0f, 100f, 100f, SpanLimits(), grid),
        )
    }

    @Test
    fun `square items take the larger span`() {
        val rect = GridRect(0, 0, 1, 1)
        assertEquals(GridRect(0, 0, 3, 3), GridResize.resize(rect, 210f, 40f, 100f, 100f, SpanLimits.APP, grid))
        assertEquals(GridRect(0, 0, 4, 4), GridResize.resize(rect, 900f, 0f, 100f, 100f, SpanLimits.APP, grid))
    }

    @Test
    fun `drop keeps a size that fits, otherwise goes back`() {
        val rect = GridRect(0, 0, 1, 1)
        val others = listOf(GridRect(2, 0, 1, 1))
        assertEquals(GridRect(0, 0, 2, 2), GridResize.drop(rect, GridRect(0, 0, 2, 2), others, grid))
        assertEquals(rect, GridResize.drop(rect, GridRect(0, 0, 3, 1), others, grid))
    }

    @Test
    fun `grow tries both directions then one, shrink respects the limits`() {
        val rect = GridRect(0, 0, 2, 2)
        assertEquals(GridRect(0, 0, 3, 3), GridResize.grow(rect, SpanLimits(), emptyList(), grid))
        // Something right of it: only taller.
        assertEquals(GridRect(0, 0, 2, 3), GridResize.grow(rect, SpanLimits(), listOf(GridRect(2, 0, 2, 1)), grid))
        assertNull(GridResize.grow(GridRect(0, 0, 4, 6), SpanLimits(), emptyList(), grid))
        assertEquals(GridRect(0, 0, 1, 1), GridResize.shrink(rect, SpanLimits()))
        assertEquals(GridRect(0, 0, 2, 1), GridResize.shrink(rect, SpanLimits(minWidth = 2)))
        assertNull(GridResize.shrink(rect, SpanLimits(2, 2)))
        assertNull(GridResize.grow(GridRect(0, 0, 2, 2), SpanLimits.APP, listOf(GridRect(2, 2, 1, 1)), grid))
    }
}

class WidgetSizingTest {

    /** A clock-like provider: 110 × 110 dp minimum, resizable down to 70 dp, up to 250 × 180 dp. */
    private val clock = WidgetSizeSpec(
        minWidthDp = 110f,
        minHeightDp = 110f,
        minResizeWidthDp = 70f,
        minResizeHeightDp = 70f,
        maxResizeWidthDp = 250f,
        maxResizeHeightDp = 180f,
        resizeHorizontal = true,
        resizeVertical = true,
    )

    @Test
    fun `smallest spans follow minResize on resizable axes and the minimum otherwise`() {
        // 100 dp cells, 8 dp of padding: 70 dp needs 1 cell, 110 dp needs 2.
        assertEquals(SpanLimits(1, 1), WidgetSizing.minSpans(clock, 100f, 100f))
        assertEquals(SpanLimits(2, 1), WidgetSizing.minSpans(clock.copy(resizeHorizontal = false), 100f, 100f))
        assertEquals(SpanLimits(2, 2), WidgetSizing.minSpans(clock.copy(minResizeWidthDp = 0f, minResizeHeightDp = 0f), 100f, 100f))
        // A minResize larger than the minimum is ignored (Android rule).
        assertEquals(110f, WidgetSizing.acceptedMinDp(110f, 200f, resizable = true))
        assertEquals(1, WidgetSizing.spanFor(92f, 100f))
        assertEquals(2, WidgetSizing.spanFor(92.5f, 100f))
    }

    @Test
    fun `inside the accepted sizes the widget is laid out at its real size`() {
        val render = WidgetSizing.renderFor(clock, GridRect(0, 0, 2, 1), 100f, 100f)
        assertEquals(WidgetRender(192f, 92f, 1f), render)
        assertFalse(render.scaled)
        // Resizable without a declared max (before Android 12): never scaled.
        val noMax = clock.copy(maxResizeWidthDp = 0f, maxResizeHeightDp = 0f)
        assertEquals(1f, WidgetSizing.renderFor(noMax, GridRect(0, 0, 4, 6), 100f, 100f).scale)
    }

    @Test
    fun `past its maximum the widget is drawn larger, keeping the area's proportions`() {
        // 4 × 4 cells: 392 × 392 dp; max 250 × 180 → laid out at 180 × 180, drawn 392 / 180 times larger.
        val render = WidgetSizing.renderFor(clock, GridRect(0, 0, 4, 4), 100f, 100f)
        assertEquals(180f, render.widthDp, 0.01f)
        assertEquals(180f, render.heightDp, 0.01f)
        assertEquals(392f / 180f, render.scale, 0.001f)
        assertTrue(render.scaled)
        // Too wide only: width is held at the max, height scaled with it (above its 40 dp minimum).
        val wide = WidgetSizing.renderFor(clock.copy(minResizeHeightDp = 40f), GridRect(0, 0, 4, 1), 100f, 100f)
        assertEquals(250f, wide.widthDp, 0.01f)
        assertEquals(92f * 250f / 392f, wide.heightDp, 0.01f)
        assertEquals(392f / 250f, wide.scale, 0.001f)
    }

    @Test
    fun `a scaled size is never laid out below the minimum`() {
        // Area 400 × 50 dp, max 100 × 100, min 60 × 40: proportional 100 × 12.5 is too low.
        val render = WidgetSizing.render(400f, 50f, 60f, 40f, 100f, 100f)
        assertEquals(100f, render.widthDp, 0.01f)
        assertEquals(40f, render.heightDp, 0.01f)
        assertEquals(1.25f, render.scale, 0.001f) // min(400 / 100, 50 / 40)
    }

    @Test
    fun `the host view padding counts in the spans and in the measured size`() {
        // Accepted minimum 92 dp wide: 1 cell of 100 dp without padding, 2 with 16 dp of padding.
        val spec = WidgetSizeSpec(minWidthDp = 92f, minHeightDp = 40f, paddingWidthDp = 16f, paddingHeightDp = 0f)
        assertEquals(SpanLimits(2, 1), WidgetSizing.minSpans(spec, 100f, 100f))
        // Measured with room for the padding: never 92 dp for the whole view.
        val render = WidgetSizing.renderFor(spec, GridRect(0, 0, 1, 1), 100f, 100f)
        assertTrue(render.widthDp >= 108f)
        // A declared max holds the content, the padding comes on top of it.
        val resizable = spec.copy(resizeHorizontal = true, maxResizeWidthDp = 150f)
        assertEquals(WidgetRender(166f, 92f, 1f), WidgetSizing.renderFor(resizable, GridRect(0, 0, 2, 1), 87f, 100f))
    }

    @Test
    fun `an area below the accepted minimum is laid out at the minimum and drawn smaller`() {
        // Cells narrowed after the resize: area 100 × 100 dp, min 150 × 50, no max.
        val inf = Float.POSITIVE_INFINITY
        val render = WidgetSizing.render(100f, 100f, 150f, 50f, inf, inf)
        assertEquals(150f, render.widthDp, 0.01f)
        assertEquals(100f, render.heightDp, 0.01f)
        assertEquals(100f / 150f, render.scale, 0.001f)
        assertFalse(render.scaled)
        // Too narrow and past the max height: min width, max height, drawn to fit the area.
        val tall = WidgetSizing.render(100f, 400f, 150f, 50f, inf, 200f)
        assertEquals(WidgetRender(150f, 200f, 100f / 150f), tall)
        // Through renderFor: a 1 × 1 area on 60 dp cells for a widget of at least 110 × 40 dp.
        val narrow = WidgetSizing.renderFor(clock.copy(resizeHorizontal = false), GridRect(0, 0, 1, 1), 60f, 100f)
        assertTrue(narrow.widthDp >= 110f)
    }

    @Test
    fun `a size held at its max without scaling is still measured at that size, not the area`() {
        // 4 × 1 cells of 66 × 80 dp: area 256 × 72. Max width 128, min height 72: laid out at
        // 128 × 72 with a scale of 1 — the view must not fill the 256 dp it is given.
        val spec = WidgetSizeSpec(
            minWidthDp = 40f, minHeightDp = 72f, maxResizeWidthDp = 128f, maxResizeHeightDp = 100f,
            resizeHorizontal = true, resizeVertical = true,
        )
        val rect = GridRect(0, 0, 4, 1)
        val render = WidgetSizing.renderFor(spec, rect, 66f, 80f)
        assertEquals(WidgetRender(128f, 72f, 1f), render)
        assertFalse(render.scaled)
        assertFalse(WidgetSizing.fillsArea(render, rect, 66f, 80f))
        val inside = WidgetSizing.renderFor(spec, GridRect(0, 0, 1, 1), 66f, 80f)
        assertTrue(WidgetSizing.fillsArea(inside, GridRect(0, 0, 1, 1), 66f, 80f))
    }

    @Test
    fun `a fixed axis keeps the area it got when added, then scales`() {
        // Not resizable, 110 × 110 dp: added on 2 × 2 cells (Android rule 70 × n − 30).
        val fixed = WidgetSizeSpec(minWidthDp = 110f, minHeightDp = 110f)
        assertEquals(1f, WidgetSizing.renderFor(fixed, GridRect(0, 0, 2, 2), 100f, 100f).scale)
        val doubled = WidgetSizing.renderFor(fixed, GridRect(0, 0, 4, 4), 100f, 100f)
        assertEquals(192f, doubled.widthDp, 0.01f)
        assertEquals(392f / 192f, doubled.scale, 0.001f)
    }

    @Test
    fun `json card content scales with its size, 1 at its import size`() {
        val grid = GridSize(4, 8)
        val height = WidgetGrid.jsonWidgetHeight(3, grid) // 3 rows
        assertEquals(1f, WidgetSizing.jsonCardScale(GridRect(0, 0, 4, height), 3, grid))
        assertEquals(1f, WidgetSizing.jsonCardScale(GridRect(0, 0, 2, height), 3, grid))
        assertEquals(2f, WidgetSizing.jsonCardScale(GridRect(0, 0, 4, height * 2), 3, grid))
        assertEquals(0.5f, WidgetSizing.jsonCardScale(GridRect(0, 0, 1, height), 3, grid))
    }

    @Test
    fun `an app is drawn as large as its span`() {
        assertEquals(1f, WidgetSizing.appScale(GridRect(0, 0, 1, 1)))
        assertEquals(3f, WidgetSizing.appScale(GridRect(0, 0, 3, 3)))
    }
}
