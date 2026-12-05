package com.phasma.launcher.core.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** T-123: the full-screen editors keep clear of the bars even when their dialog gets no insets. */
class SafeMarginsTest {

    private fun PaddingValues.sides(direction: LayoutDirection = LayoutDirection.Ltr) = listOf(
        calculateStartPadding(direction), calculateTopPadding(), calculateEndPadding(direction), calculateBottomPadding(),
    )

    @Test
    fun `a dialog without insets takes those of the screen behind it`() {
        val screen = PaddingValues(start = 0.dp, top = 24.dp, end = 0.dp, bottom = 48.dp)
        val dialog = PaddingValues(0.dp)
        assertEquals(listOf(0.dp, 24.dp, 0.dp, 48.dp), SafeMargins.larger(screen, dialog, LayoutDirection.Ltr).sides())
    }

    @Test
    fun `the keyboard of the dialog wins over the navigation bar`() {
        val screen = PaddingValues(top = 24.dp, bottom = 48.dp)
        val dialog = PaddingValues(top = 24.dp, bottom = 320.dp)
        assertEquals(listOf(0.dp, 24.dp, 0.dp, 320.dp), SafeMargins.larger(screen, dialog, LayoutDirection.Ltr).sides())
    }

    @Test
    fun `the same insets on both sides are not added twice`() {
        val bars = PaddingValues(start = 16.dp, top = 24.dp, end = 8.dp, bottom = 48.dp)
        assertEquals(bars.sides(), SafeMargins.larger(bars, bars, LayoutDirection.Ltr).sides())
    }

    @Test
    fun `side cut-out is kept on its side, right to left too`() {
        val screen = PaddingValues(start = 0.dp, end = 30.dp)
        val dialog = PaddingValues(start = 10.dp, end = 0.dp)
        assertEquals(listOf(10.dp, 0.dp, 30.dp, 0.dp), SafeMargins.larger(screen, dialog, LayoutDirection.Rtl).sides(LayoutDirection.Rtl))
    }
}
