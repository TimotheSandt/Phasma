package com.phasma.launcher.screenstates

/** What one page of the unified horizontal axis shows (T-43). */
sealed interface AxisPage {
    /** Synthetic page of a suspended Screen State (index < 0). */
    data class Suspended(val stateId: String) : AxisPage

    /**
     * Name page of the active Screen State (T-81), just left of home (index -1): its name and the
     * buttons to change state or leave it. Home (index 0) is then the state's normal page.
     */
    data class ActiveName(val stateId: String) : AxisPage

    /** Home page [index] of the Default State (0 = home, then the next pages). */
    data class Home(val index: Int) : AxisPage

    /** "+" page of edit mode (R-26), after the last home page, only while a page can be added. */
    data object AddPage : AxisPage
}

/**
 * Pure mapping between the pager index (0 … [pagerPageCount] - 1) and the navigation axis (T-43):
 *
 * ```
 * [suspended oldest] … [suspended newest] [home 0] [home 1] … [home n-1] ([+])
 *  axis -k              axis -1           axis 0   axis 1      axis n-1   axis n
 *  pager 0              pager k-1         pager k  …
 * ```
 *
 * [suspendedIds] is oldest first (as `EngineState.suspended`): the most recent one is next to home.
 * With [activeStateId] (T-81), the name page of the active state sits between them and home
 * (axis -1), and the suspended pages move one step left.
 * [homePageCount] is at least 1 (smaller values are treated as 1). Every app is in the drawer
 * (Q-21): there is no "Toutes les apps" page. [showAddPage] adds the "+" page of edit mode after
 * the home pages (the caller decides, `HomePages.canAddPage`).
 */
data class NavigationAxis(
    val suspendedIds: List<String>,
    val homePageCount: Int,
    val showAddPage: Boolean = false,
    val activeStateId: String? = null,
) {

    private val homes = homePageCount.coerceAtLeast(1)

    /** Number of left pages: the suspended ones, then the active state's name page. */
    val leftCount: Int get() = suspendedIds.size + if (activeStateId != null) 1 else 0

    /** Pages of the pager: left pages, home pages, then the "+" page when shown. */
    val pagerPageCount: Int get() = leftCount + homes + if (showAddPage) 1 else 0

    /** Pager index of home (axis 0): the initial page. */
    val homePagerIndex: Int get() = leftCount

    fun axisIndexOf(pagerIndex: Int): Int = pagerIndex - leftCount

    /** Pager index of [axisIndex], clamped to the existing pages. */
    fun pagerIndexOf(axisIndex: Int): Int = (axisIndex + leftCount).coerceIn(0, pagerPageCount - 1)

    fun pageAt(pagerIndex: Int): AxisPage {
        val axis = axisIndexOf(pagerIndex.coerceIn(0, pagerPageCount - 1))
        return when {
            axis < 0 -> suspendedIds.getOrNull(axis + leftCount)?.let { AxisPage.Suspended(it) }
                ?: AxisPage.ActiveName(activeStateId.orEmpty())
            axis < homes -> AxisPage.Home(axis)
            else -> AxisPage.AddPage
        }
    }

    /** Axis index of the left page of [stateId], or null if it is not suspended. */
    fun axisIndexOfState(stateId: String): Int? =
        suspendedIds.indexOf(stateId).takeIf { it >= 0 }?.let { it - leftCount }

    /**
     * Home page index used by the home actions (add an app, a widget) for the page at [pagerIndex]:
     * the axis index, never negative. Without left pages it is the pager index, as before T-43.
     */
    fun homeActionPage(pagerIndex: Int): Int = axisIndexOf(pagerIndex).coerceIn(0, homes - 1)

    /**
     * Stable key of the page at [pagerIndex], for `HorizontalPager(key = …)`: when the left stack or
     * the page count changes, the pager keeps the page with the same key on screen (same suspended
     * state, same home page) instead of the same index. The "+" page has the key of the home page
     * it becomes ("home:n"): once the page is added, the pager stays on the new page (T-80).
     */
    fun keyAt(pagerIndex: Int): String = when (val page = pageAt(pagerIndex)) {
        is AxisPage.Suspended -> "suspended:${page.stateId}"
        is AxisPage.ActiveName -> "active:${page.stateId}"
        is AxisPage.Home -> "home:${page.index}"
        AxisPage.AddPage -> "home:$homes"
    }

    companion object {
        /** Axis index of home. */
        const val HOME = 0
    }
}
