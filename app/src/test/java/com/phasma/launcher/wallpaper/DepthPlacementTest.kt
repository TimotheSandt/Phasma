package com.phasma.launcher.wallpaper

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

/** T-30, Timothe's feedback of 2026-12-02: a layer drawn again over a widget lands where the wallpaper shows it. */
class DepthPlacementTest {

    @Test
    fun `a widget moved by the pager draws the layer at its root place minus its own position`() {
        // Widget at (300, 500) in the root, page half swiped: the layer's root rect is unchanged.
        val placement = DepthPlacement.of(Offset(300f, 500f), Offset(400f, 600f), 100f)
        assertEquals(Rect(-340f, -540f, 760f, 1460f), placement.toLocal(Rect(-40f, -40f, 1060f, 1960f)))
    }

    @Test
    fun `a page shrunk by its transition gets the layer drawn larger, so that it lands on the wallpaper`() {
        // Page scaled by 0.5: 100 local px are 50 root px.
        val placement = DepthPlacement.of(Offset(100f, 200f), Offset(150f, 250f), 100f)
        assertEquals(0.5f, placement.scaleX, 1e-6f)
        assertEquals(Rect(-200f, -400f, 1800f, 3600f), placement.toLocal(Rect(0f, 0f, 1000f, 2000f)))
    }

    @Test
    fun `a degenerate scale counts as no scale`() {
        val placement = DepthPlacement.of(Offset(10f, 10f), Offset(10f, 10f), 100f)
        assertEquals(1f, placement.scaleX, 0f)
        assertEquals(1f, placement.scaleY, 0f)
    }
}
