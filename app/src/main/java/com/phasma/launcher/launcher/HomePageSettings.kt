package com.phasma.launcher.launcher

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Number of home pages (T-69), kept in DataStore: [HomeAppGrid.MIN_PAGES] to
 * [HomeAppGrid.MAX_PAGES], [HomeAppGrid.DEFAULT_PAGES] until the user changes it.
 * The "all apps" page comes after them and is not counted. Only [HomeAppsRepository] writes it
 * (a reduction must first move the apps of the removed pages).
 */
@Singleton
class HomePageSettings @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val pageCount: Flow<Int> = dataStore.data
        .map { HomeAppGrid.clampPageCount(it[KEY] ?: HomeAppGrid.DEFAULT_PAGES) }
        .distinctUntilChanged()

    suspend fun setPageCount(count: Int) {
        dataStore.edit { it[KEY] = HomeAppGrid.clampPageCount(count) }
    }

    private companion object {
        val KEY = intPreferencesKey("home_page_count")
    }
}
