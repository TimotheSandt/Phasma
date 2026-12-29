package com.phasma.launcher.core.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Margins of the screens against the edges (T-129, Timothe's test of 2026-12-05: « l'app a
 * beaucoup de problèmes avec les bords et les zones sûres »). Content keeps clear of the status
 * bar, the navigation bar (gestures or buttons) and the cut-out, and never comes closer than
 * [SIDE] to the left and right edges, whose corners are rounded on most phones.
 */
object ScreenEdges {
    /** Least gap between content and the left or right edge of the screen. */
    val SIDE: Dp = 16.dp

    /**
     * Margins of an area that takes the whole screen: on each side the system inset ([insets]:
     * bars, cut-out), at least [minimum] there. Pure, unit-tested.
     */
    fun screen(insets: PaddingValues, minimum: PaddingValues, direction: LayoutDirection): PaddingValues =
        SafeMargins.larger(insets, minimum, direction)

    /**
     * Margins of a home page grid: [SIDE] at least on the sides, the status bar above, and below
     * the navigation bar plus [bottomReserve] (page dots and dock, which sit above that bar).
     */
    fun grid(insets: PaddingValues, bottomReserve: Dp, direction: LayoutDirection): PaddingValues = PaddingValues(
        start = maxOf(insets.calculateStartPadding(direction), SIDE),
        top = insets.calculateTopPadding(),
        end = maxOf(insets.calculateEndPadding(direction), SIDE),
        bottom = insets.calculateBottomPadding() + bottomReserve,
    )
}

/** System bars and cut-out, without the keyboard: home pages do not shrink when it opens. */
val WindowInsets.Companion.screenBars: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

/**
 * Margins of a screen-wide area: the safe drawing insets (bars, cut-out, keyboard), at least
 * [minimum] on each side (T-129). For a window that gets no insets (overlay), [minimum] alone.
 * Used as `Modifier.padding(safeScreenMargins())`.
 */
@Composable
fun safeScreenMargins(minimum: PaddingValues = PaddingValues(horizontal = ScreenEdges.SIDE)): PaddingValues =
    ScreenEdges.screen(WindowInsets.safeDrawing.asPaddingValues(), minimum, LocalLayoutDirection.current)

/** Margins of a home page grid ([ScreenEdges.grid]), shared by the home and the state pages. */
@Composable
fun homeGridMargins(bottomReserve: Dp): PaddingValues =
    ScreenEdges.grid(WindowInsets.screenBars.asPaddingValues(), bottomReserve, LocalLayoutDirection.current)
