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

    /** Upward drag (px, negative = up) needed before a swipe up does anything. */
    const val SWIPE_UP_THRESHOLD_PX = 150f

    enum class Zone { TOP, BOTTOM }

    /** What a swipe up does, depending on where it started (T-15). */
    enum class SwipeUpTarget {
        /** Started in the top 80 %: opens the app drawer. */
        APP_DRAWER,

        /** Started in the bottom 20 %: the Screen State menu (T-47, not built yet). */
        SCREEN_STATE_MENU,
    }

    /** Zone of a touch at [y] in an area [height] tall: the bottom 20 % (line included) is [Zone.BOTTOM]. */
    fun zoneOf(y: Float, height: Float): Zone =
        if (y < height * (1f - BOTTOM_ZONE_RATIO)) Zone.TOP else Zone.BOTTOM

    /**
     * Target of a vertical drag that started at [startY] in an area [height] tall and has moved
     * [cumulativeDy] px so far (negative = up), or null while it is below the threshold.
     */
    fun swipeUpTarget(startY: Float, height: Float, cumulativeDy: Float): SwipeUpTarget? {
        if (cumulativeDy >= -SWIPE_UP_THRESHOLD_PX) return null
        return when (zoneOf(startY, height)) {
            Zone.TOP -> SwipeUpTarget.APP_DRAWER
            Zone.BOTTOM -> SwipeUpTarget.SCREEN_STATE_MENU
        }
    }

    /**
     * Returns true if the touch point is in the bottom 20% zone.
     */
    fun isBottomZone(touchPosition: Offset, screenSize: IntSize): Boolean {
        return zoneOf(touchPosition.y, screenSize.height.toFloat()) == Zone.BOTTOM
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
