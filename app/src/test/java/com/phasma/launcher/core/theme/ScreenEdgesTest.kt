package com.phasma.launcher.core.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** T-129: screens keep clear of the bars, the cut-out and the rounded sides of the screen. */
class ScreenEdgesTest {

    private fun PaddingValues.sides(direction: LayoutDirection = LayoutDirection.Ltr) = listOf(
        calculateStartPadding(direction), calculateTopPadding(), calculateEndPadding(direction), calculateBottomPadding(),
    )

    @Test
    fun `the home grid stays 16 dp from the sides, not 8`() {
        val bars = PaddingValues(top = 24.dp, bottom = 0.dp)
        assertEquals(listOf(16.dp, 24.dp, 16.dp, 120.dp), ScreenEdges.grid(bars, 120.dp, LayoutDirection.Ltr).sides())
    }

    @Test
    fun `the home grid ends above the dock, which sits above the navigation bar`() {
        // Three-button navigation: 48 dp. The page dots and the dock are placed from the bar up.
        val bars = PaddingValues(top = 32.dp, bottom = 48.dp)
        assertEquals(168.dp, ScreenEdges.grid(bars, 120.dp, LayoutDirection.Ltr).calculateBottomPadding())
    }

    @Test
    fun `a side cut-out wider than the margin wins, on its own side, right to left too`() {
        val bars = PaddingValues(start = 40.dp, top = 24.dp, end = 0.dp, bottom = 24.dp)
        assertEquals(
            listOf(40.dp, 24.dp, 16.dp, 144.dp),
            ScreenEdges.grid(bars, 120.dp, LayoutDirection.Rtl).sides(LayoutDirection.Rtl),
        )
    }

    @Test
    fun `a window without insets keeps its least margins`() {
        val none = PaddingValues(0.dp)
        val least = PaddingValues(start = 32.dp, top = 72.dp, end = 32.dp, bottom = 48.dp)
        assertEquals(least.sides(), ScreenEdges.screen(none, least, LayoutDirection.Ltr).sides())
    }

    @Test
    fun `bars taller than the least margins push the content`() {
        val bars = PaddingValues(top = 52.dp, bottom = 56.dp)
        val least = PaddingValues(start = 24.dp, top = 32.dp, end = 24.dp, bottom = 48.dp)
        assertEquals(listOf(24.dp, 52.dp, 24.dp, 56.dp), ScreenEdges.screen(bars, least, LayoutDirection.Ltr).sides())
    }
}
