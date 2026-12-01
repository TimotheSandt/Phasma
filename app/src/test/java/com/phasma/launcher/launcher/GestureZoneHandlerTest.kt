package com.phasma.launcher.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.phasma.launcher.launcher.GestureZoneHandler.SwipeUpTarget
import com.phasma.launcher.launcher.GestureZoneHandler.Zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-15: top 80 % / bottom 20 % zones of the home page. */
class GestureZoneHandlerTest {

    private val height = 2000f // bottom zone starts at 1600

    @Test
    fun `zones split at 80 percent, line included in the bottom zone`() {
        assertEquals(Zone.TOP, GestureZoneHandler.zoneOf(0f, height))
        assertEquals(Zone.TOP, GestureZoneHandler.zoneOf(1599.9f, height))
        assertEquals(Zone.BOTTOM, GestureZoneHandler.zoneOf(1600f, height))
        assertEquals(Zone.BOTTOM, GestureZoneHandler.zoneOf(1999f, height))
    }

    @Test
    fun `swipe up from the top opens the drawer once past the threshold`() {
        assertNull(GestureZoneHandler.swipeUpTarget(800f, height, -150f))
        assertEquals(SwipeUpTarget.APP_DRAWER, GestureZoneHandler.swipeUpTarget(800f, height, -151f))
    }

    @Test
    fun `swipe up from the bottom targets the Screen State menu`() {
        assertNull(GestureZoneHandler.swipeUpTarget(1800f, height, -100f))
        assertEquals(SwipeUpTarget.SCREEN_STATE_MENU, GestureZoneHandler.swipeUpTarget(1800f, height, -200f))
    }

    @Test
    fun `downward drags do nothing`() {
        assertNull(GestureZoneHandler.swipeUpTarget(800f, height, 400f))
        assertNull(GestureZoneHandler.swipeUpTarget(1800f, height, 400f))
    }

    @Test
    fun `offset helpers agree with zoneOf`() {
        val screen = IntSize(1000, 2000)
        assertTrue(GestureZoneHandler.isBottomZone(Offset(10f, 1600f), screen))
        assertFalse(GestureZoneHandler.isBottomZone(Offset(10f, 1599f), screen))
        assertTrue(GestureZoneHandler.isTopZone(Offset(10f, 100f), screen))
    }
}
