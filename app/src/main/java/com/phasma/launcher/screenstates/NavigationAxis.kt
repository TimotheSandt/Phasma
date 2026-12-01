package com.phasma.launcher.screenstates

/** What one page of the unified horizontal axis shows (T-43). */
sealed interface AxisPage {
    /** Synthetic page of a suspended Screen State (index < 0). */
    data class Suspended(val stateId: String) : AxisPage

    /** Home page [index] of the Default State (0 = home, then the next pages). */
    data class Home(val index: Int) : AxisPage

    /** "Toutes les apps", after the last home page. */
    data object AllApps : AxisPage
}

/**
 * Pure mapping between the pager index (0 … [pagerPageCount] - 1) and the navigation axis (T-43):
 *
 * ```
 * [suspended oldest] … [suspended newest] [home 0] [home 1] … [home n-1] [all apps]
 *  axis -k              axis -1           axis 0   axis 1      axis n-1   axis n
 *  pager 0              pager k-1         pager k  …
 * ```
 *
 * [suspendedIds] is oldest first (as `EngineState.suspended`): the most recent one is next to home.
 * [homePageCount] is at least 1 (smaller values are treated as 1).
 */
data class NavigationAxis(val suspendedIds: List<String>, val homePageCount: Int) {

    private val homes = homePageCount.coerceAtLeast(1)

    /** Number of left (suspended) pages. */
    val leftCount: Int get() = suspendedIds.size

    /** Pages of the pager: left pages, home pages, then "Toutes les apps". */
    val pagerPageCount: Int get() = leftCount + homes + 1

    /** Pager index of home (axis 0): the initial page. */
    val homePagerIndex: Int get() = leftCount

    fun axisIndexOf(pagerIndex: Int): Int = pagerIndex - leftCount

    /** Pager index of [axisIndex], clamped to the existing pages. */
    fun pagerIndexOf(axisIndex: Int): Int = (axisIndex + leftCount).coerceIn(0, pagerPageCount - 1)

    fun pageAt(pagerIndex: Int): AxisPage {
        val axis = axisIndexOf(pagerIndex.coerceIn(0, pagerPageCount - 1))
        return when {
            axis < 0 -> AxisPage.Suspended(suspendedIds[axis + leftCount])
            axis < homes -> AxisPage.Home(axis)
            else -> AxisPage.AllApps
        }
    }

    /** Axis index of the left page of [stateId], or null if it is not suspended. */
    fun axisIndexOfState(stateId: String): Int? =
        suspendedIds.indexOf(stateId).takeIf { it >= 0 }?.let { it - leftCount }

    /**
     * Home page index used by the home actions (add an app, a widget) for the page at [pagerIndex]:
     * the axis index, never negative. Without left pages it is the pager index, as before T-43.
     */
    fun homeActionPage(pagerIndex: Int): Int = axisIndexOf(pagerIndex).coerceAtLeast(0)

    /**
     * Stable key of the page at [pagerIndex], for `HorizontalPager(key = …)`: when the left stack or
     * the page count changes, the pager keeps the page with the same key on screen (same suspended
     * state, same home page, "Toutes les apps") instead of the same index.
     */
    fun keyAt(pagerIndex: Int): String = when (val page = pageAt(pagerIndex)) {
        is AxisPage.Suspended -> "suspended:${page.stateId}"
        is AxisPage.Home -> "home:${page.index}"
        AxisPage.AllApps -> "all-apps"
    }

    companion object {
        /** Axis index of home. */
        const val HOME = 0
    }
}
