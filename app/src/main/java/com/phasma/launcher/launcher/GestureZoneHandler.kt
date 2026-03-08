package com.phasma.launcher.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize

/**
 * Determines gesture zones based on screen position.
 *
 * Zone layout:
 *  - Top 80% of screen: swipe up opens AppDrawer / global pages
 *  - Bottom 20% of screen: swipe up opens Screen State menu (if active)
 *  - Full width: swipe left/right for page navigation
 */
object GestureZoneHandler {

    private const val BOTTOM_ZONE_RATIO = 0.20f

    /**
     * Returns true if the touch point is in the bottom 20% zone.
     */
    fun isBottomZone(touchPosition: Offset, screenSize: IntSize): Boolean {
        return touchPosition.y > screenSize.height * (1f - BOTTOM_ZONE_RATIO)
    }

    /**
     * Returns true if the touch point is in the top 80% zone.
     */
    fun isTopZone(touchPosition: Offset, screenSize: IntSize): Boolean {
        return !isBottomZone(touchPosition, screenSize)
    }

    enum class SwipeDirection {
        UP, DOWN, LEFT, RIGHT, NONE
    }

    /**
     * Determine swipe direction from start and end positions.
     * Requires minimum displacement to trigger.
     */
    fun detectSwipeDirection(
        start: Offset,
        end: Offset,
        minDisplacement: Float = 100f
    ): SwipeDirection {
        val dx = end.x - start.x
        val dy = end.y - start.y

        return when {
            kotlin.math.abs(dx) < minDisplacement && kotlin.math.abs(dy) < minDisplacement -> SwipeDirection.NONE
            kotlin.math.abs(dy) > kotlin.math.abs(dx) -> {
                if (dy < 0) SwipeDirection.UP else SwipeDirection.DOWN
            }
            else -> {
                if (dx < 0) SwipeDirection.LEFT else SwipeDirection.RIGHT
            }
        }
    }
}
