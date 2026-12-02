package com.phasma.launcher.screenstates

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.phasma.launcher.core.data.dao.ScreenStateDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
) {
    private val mutex = Mutex()

    /** Normal page of state [stateId], given now if it has none; null when the state is gone. */
    suspend fun ensurePage(stateId: String): Int? = mutex.withLock {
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
    suspend fun setTitle(stateId: String, title: StateTitle): Boolean = mutex.withLock {
        val entity = dao.getScreenStateById(stateId) ?: return@withLock false
        val layout = StatePages.decode(entity.pagesJson)
        dao.insertScreenState(entity.copy(pagesJson = StatePages.encode(layout.copy(title = title))))
        true
    }

    private companion object {
        val NEXT_PAGE = intPreferencesKey("screen_state_next_page")
    }
}
