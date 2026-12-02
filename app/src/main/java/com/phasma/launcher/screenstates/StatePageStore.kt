package com.phasma.launcher.screenstates

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.phasma.launcher.core.data.dao.ScreenStateDao
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pages of the Screen States (T-81): gives a state its normal page the first time it is shown
 * ([ensurePage]) and saves where and how its name is drawn ([setTitle]). The next page index is
 * kept in DataStore, so that the page of a deleted state is never given to another one.
 */
@Singleton
class StatePageStore @Inject constructor(
    private val dao: ScreenStateDao,
    private val dataStore: DataStore<Preferences>,
    private val lock: StatePageLock,
) {

    /** Normal page of state [stateId], given now if it has none; null when the state is gone. */
    suspend fun ensurePage(stateId: String): Int? = lock.withLock {
        val entity = dao.getScreenStateById(stateId) ?: return@withLock null
        val layout = StatePages.decode(entity.pagesJson)
        layout.page?.let { return@withLock it }
        val used = dao.getAllScreenStates().first().mapNotNull { StatePages.decode(it.pagesJson).page }
        val page = StatePages.nextPage(dataStore.data.first()[NEXT_PAGE], used)
        // Counter first: if the state cannot be saved, the index is lost, never given twice.
        dataStore.edit { it[NEXT_PAGE] = page + 1 }
        dao.insertScreenState(entity.copy(pagesJson = StatePages.encode(layout.copy(page = page))))
        page
    }

    /** Saves [title] for state [stateId]; false when the state is gone. */
    suspend fun setTitle(stateId: String, title: StateTitle): Boolean = lock.withLock {
        val entity = dao.getScreenStateById(stateId) ?: return@withLock false
        val layout = StatePages.decode(entity.pagesJson)
        dao.insertScreenState(entity.copy(pagesJson = StatePages.encode(layout.copy(title = title))))
        true
    }

    /** Saves [buttons] for state [stateId] (T-86); false when the state is gone. */
    suspend fun setButtons(stateId: String, buttons: StateButtons): Boolean = edit(stateId) { it.copy(buttons = buttons) }

    /**
     * One more page for state [stateId] (T-86, "+" in edit mode): the position of the new page
     * (0 = the first one), or null when the state is gone, has no first page yet, or already has
     * [StatePages.MAX_PAGES].
     */
    suspend fun addPage(stateId: String): Int? = lock.withLock {
        val entity = dao.getScreenStateById(stateId) ?: return@withLock null
        val layout = StatePages.decode(entity.pagesJson)
        if (layout.page == null || layout.pageCount >= StatePages.MAX_PAGES) return@withLock null
        dao.insertScreenState(entity.copy(pagesJson = StatePages.encode(layout.copy(pageCount = layout.pageCount + 1))))
        layout.pageCount
    }

    /** Sets the number of pages of [stateId] (clamped, [StatePages.clampPageCount]); false when the state is gone. */
    suspend fun setPageCount(stateId: String, count: Int): Boolean =
        edit(stateId) { it.copy(pageCount = StatePages.clampPageCount(count)) }

    private suspend fun edit(stateId: String, change: (StatePageLayout) -> StatePageLayout): Boolean = lock.withLock {
        val entity = dao.getScreenStateById(stateId) ?: return@withLock false
        val layout = StatePages.decode(entity.pagesJson)
        dao.insertScreenState(entity.copy(pagesJson = StatePages.encode(change(layout))))
        true
    }

    private companion object {
        val NEXT_PAGE = intPreferencesKey("screen_state_next_page")
    }
}
