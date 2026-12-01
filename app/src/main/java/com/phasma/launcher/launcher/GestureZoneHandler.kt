package com.phasma.launcher.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize

/** Where a swipe up on the home screen leads ([GestureZoneHandler.swipeUpTarget]). */
enum class SwipeUpTarget {
    /** Not far enough up yet. */
    None,

    /** Full-screen app drawer (every app, search, "Ajouter à l'accueil"). */
    AppDrawer,

    /** `onBottomZoneSwipeUp` of `HomeScreen`, only when it is set (nothing sets it, Q-21). */
    BottomZoneHandler,
}

/**
 * Determines gesture zones based on screen position.
 *
 * Zone layout (Q-21, since the v0.4 fixes):
 *  - Swipe up anywhere, the dock and the area just above it included: opens the AppDrawer.
 *  - Bottom 20% of the screen: still recognised ([isBottomZone]) and handed to
 *    `onBottomZoneSwipeUp` when that callback is set. Nothing sets it: the menu of the active
 *    Screen State (T-47) opens from a button on its page (Q-21), so the drawer opens.
 *  - Full width: swipe left/right for page navigation
 */
object GestureZoneHandler {

    private const val BOTTOM_ZONE_RATIO = 0.20f

    /** Upward travel (px) before a swipe up counts on the pages. */
    const val SWIPE_UP_THRESHOLD_PX = 150f

    /**
     * Classifies a swipe up that has travelled [upwardDragPx] (negative = up) and started at
     * [startY] on a screen [height] high. [bottomZoneHandlerSet] is true when `HomeScreen` got an
     * `onBottomZoneSwipeUp` callback; without it (always, Q-21), every zone opens the drawer.
     */
    fun swipeUpTarget(
        startY: Float,
        height: Float,
        upwardDragPx: Float,
        bottomZoneHandlerSet: Boolean,
        threshold: Float = SWIPE_UP_THRESHOLD_PX,
    ): SwipeUpTarget = when {
        upwardDragPx > -threshold -> SwipeUpTarget.None
        bottomZoneHandlerSet && startY > height * (1f - BOTTOM_ZONE_RATIO) -> SwipeUpTarget.BottomZoneHandler
        else -> SwipeUpTarget.AppDrawer
    }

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
