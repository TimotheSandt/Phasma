package com.phasma.launcher.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class GestureZoneHandlerTest {

    private val height = 2000f
    private fun target(startY: Float, dy: Float, handler: Boolean = false) =
        GestureZoneHandler.swipeUpTarget(startY, height, dy, bottomZoneHandlerSet = handler)

    @Test
    fun `a short swipe up does nothing`() {
        assertEquals(SwipeUpTarget.None, target(1000f, -100f))
        assertEquals(SwipeUpTarget.None, target(1000f, 200f)) // downwards
    }

    @Test
    fun `a swipe up opens the drawer from anywhere, bottom of the screen included`() {
        assertEquals(SwipeUpTarget.AppDrawer, target(100f, -200f))
        assertEquals(SwipeUpTarget.AppDrawer, target(1500f, -200f)) // above the dock
        assertEquals(SwipeUpTarget.AppDrawer, target(1950f, -200f)) // on the dock
    }

    @Test
    fun `with a bottom zone handler (T-47), only the bottom 20 percent goes to it`() {
        assertEquals(SwipeUpTarget.BottomZoneHandler, target(1700f, -200f, handler = true))
        assertEquals(SwipeUpTarget.AppDrawer, target(1500f, -200f, handler = true))
    }
}
