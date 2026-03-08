package com.phasma.launcher.screenstates

import com.phasma.launcher.core.data.dao.ScreenStateDao
import com.phasma.launcher.core.data.entity.SuspendedStateEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Unified page layout: left pages (suspended) + right pages (Default State).
 */
data class PageLayout(
    val suspendedPages: List<SuspendedStatePage> = emptyList(),  // Sorted by suspendedAt ascending
    val defaultPages: List<DefaultPage> = emptyList(),
)

data class SuspendedStatePage(
    val screenStateId: String,
    val suspendedAt: Long,
    val eventStillActive: Boolean,
)

data class DefaultPage(
    val id: String,
    val index: Int,
)

/**
 * Manages the unified horizontal navigation axis.
 *
 * Navigation model:
 *  [SS_Bourse] <- [SS_F1] <- [Home default] -> [Page 2] -> [Page 3]
 *   index -2      index -1    index 0          index 1     index 2
 *
 * Left pages: synthetic views for suspended Screen States (compact widgets,
 *   background wallpaper, reactivate/deactivate buttons)
 * Right pages: Default State pages with full widget layouts
 */
@Singleton
class NavigationEngine @Inject constructor(
    private val screenStateDao: ScreenStateDao,
) {

    private val _pageLayout = MutableStateFlow(PageLayout())
    val pageLayout: StateFlow<PageLayout> = _pageLayout.asStateFlow()

    private val _currentPageIndex = MutableStateFlow(0)
    val currentPageIndex: StateFlow<Int> = _currentPageIndex.asStateFlow()

    /**
     * Suspend a Screen State: create a synthetic left page.
     * The most recently suspended state is closest to Home (index -1).
     */
    suspend fun suspendScreenState(stateId: String) {
        val suspended = SuspendedStatePage(
            screenStateId = stateId,
            suspendedAt = System.currentTimeMillis(),
            eventStillActive = true,
        )

        _pageLayout.value = _pageLayout.value.copy(
            suspendedPages = _pageLayout.value.suspendedPages + suspended
        )

        // Persist to Room for reboot survival
        screenStateDao.insertSuspended(
            SuspendedStateEntity(
                screenStateId = stateId,
                suspendedAt = suspended.suspendedAt,
                eventStillActive = true,
            )
        )

        // Scroll to Home
        scrollTo(0, animate = true)
    }

    /**
     * Reactivate a suspended Screen State from its left page.
     */
    suspend fun reactivateFromSuspended(stateId: String) {
        _pageLayout.value = _pageLayout.value.copy(
            suspendedPages = _pageLayout.value.suspendedPages.filter { it.screenStateId != stateId }
        )
        screenStateDao.removeSuspended(stateId)
        // TODO: Transition to the full Screen State via ScreenStateManager.activateState()
    }

    /**
     * Silently remove a suspended state whose event has ended.
     */
    suspend fun autoDeactivateSuspended(stateId: String) {
        _pageLayout.value = _pageLayout.value.copy(
            suspendedPages = _pageLayout.value.suspendedPages.filter { it.screenStateId != stateId }
        )
        screenStateDao.removeSuspended(stateId)
    }

    /**
     * Navigate to a specific page index.
     */
    suspend fun scrollTo(pageIndex: Int, animate: Boolean = true) {
        _currentPageIndex.value = pageIndex
        // TODO: Trigger animated scroll in the UI
    }

    /**
     * Replace right-side pages with a new Default State's pages.
     */
    suspend fun applyDefaultState(stateId: String) {
        // TODO: Load page definitions from DefaultStateRepository
        //  _pageLayout.value = _pageLayout.value.copy(defaultPages = loadDefaultPages(stateId))
    }
}
