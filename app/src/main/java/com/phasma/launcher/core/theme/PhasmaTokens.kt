package com.phasma.launcher.core.theme

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.unit.dp

/**
 * Design tokens of the launcher (UI audit of 2026-12-02, `docs/AUDIT_UI.md`): one set of
 * spacings, radii, durations and veils instead of values repeated screen by screen. The radius
 * of tiles, the dock and widget cards stays the theme's ([LauncherThemeValues.shape], T-71).
 */
object Spacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

/** Corner radii that do not follow the theme's (menus, sheets, pills). */
object Radius {
    val xs = 8.dp
    val s = 12.dp
    val m = 16.dp
    val xl = 28.dp
}

/** Durations (ms), easings and springs. */
object Motion {
    const val FAST = 120
    const val MEDIUM = 220
    const val SLOW = 350
    val enter = FastOutSlowInEasing
    val exit = FastOutLinearInEasing

    /** An item picked up: a little bounce. */
    fun <T> lift(): SpringSpec<T> = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium)

    /** A press: quick, no bounce. */
    fun <T> press(): SpringSpec<T> = spring(dampingRatio = 0.8f, stiffness = 800f)
}

/** Alpha of the black veils laid on the wallpaper. */
object Scrim {
    /** Hints, empty states. */
    const val HINT = 0.40f

    /** Widget cards without blur. */
    const val CARD = 0.45f

    /** Floating action bars. */
    const val BAR = 0.60f

    /** Icon bar right under a selected item ([ItemActionBar]): darker, it sits over other items. */
    const val ACTION = 0.72f

    /** Under an open folder or a card. */
    const val OVERLAY = 0.55f

    /** The app drawer. */
    const val DRAWER = 0.80f
}

/** Text and icons drawn on the wallpaper. */
object OnWallpaper {
    /** Alpha of secondary text, never lower. */
    const val SECONDARY = 0.78f

    /** Alpha of tertiary text (hints), never lower. */
    const val TERTIARY = 0.64f

    val error = Color(0xFFFFB4AB)
    val warning = Color(0xFFFFD54F)
    val success = Color(0xFF81C784)

    /** Shadow under the names of the apps, readable on a light wallpaper. */
    val labelShadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), blurRadius = 6f)
}

/** Shadows. */
object Elevation {
    val handle = 4.dp
    val bar = 8.dp
    val lifted = 12.dp
}

/** Smallest touch target (Material). */
val MinTouchTarget = 48.dp

/**
 * Outline of a selected item on the wallpaper (UI audit P1-3): 2 dp in the accent, over a soft
 * dark halo so that it shows on a light wallpaper too, in the theme's [shape]; fades in.
 */
@androidx.compose.runtime.Composable
fun Modifier.selectionOutline(selected: Boolean, shape: androidx.compose.ui.graphics.Shape = LocalLauncherTheme.current.shape): Modifier {
    val accent = LocalLauncherTheme.current.accent
    val alpha by androidx.compose.animation.core.animateFloatAsState(
        if (selected) 1f else 0f,
        androidx.compose.animation.core.tween(Motion.FAST),
        label = "selectionOutline",
    )
    if (alpha == 0f) return this
    return this
        .border(4.dp, Color.Black.copy(alpha = 0.25f * alpha), shape)
        .border(2.dp, accent.copy(alpha = alpha), shape)
}
