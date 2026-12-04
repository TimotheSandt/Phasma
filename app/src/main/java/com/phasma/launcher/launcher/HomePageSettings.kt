package com.phasma.launcher.launcher

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.phasma.launcher.core.data.dao.ScreenStateDao
import com.phasma.launcher.screenstates.StatePages
import com.phasma.launcher.widgets.WidgetPageBounds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Home page settings in DataStore: the number of home pages (T-69): [HomeAppGrid.MIN_PAGES] to
 * [HomeAppGrid.MAX_PAGES], [HomeAppGrid.DEFAULT_PAGES] until the user changes it, and
 * "Masquer le nom des apps" ([hideAppLabels]). Since the v0.4 fixes there is no "all apps"
 * page any more (the drawer opens with a swipe up). Only [HomeAppsRepository] writes the count
 * (a reduction must first move the apps of the removed pages). Widgets read it through
 * [WidgetPageBounds] before every add.
 */
@Singleton
class HomePageSettings @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val screenStates: ScreenStateDao,
) : WidgetPageBounds {
    val pageCount: Flow<Int> = dataStore.data
        .map { HomeAppGrid.clampPageCount(it[KEY] ?: HomeAppGrid.DEFAULT_PAGES) }
        .distinctUntilChanged()

    override suspend fun homePageCount(): Int = pageCount.first()

    /** A home page, or the page of a Screen State (T-81, [StatePages]). */
    override suspend fun exists(pageIndex: Int): Boolean =
        pageIndex in 0 until homePageCount() || isGivenStatePage(pageIndex)

    /** [page] is one of the pages of an existing Screen State (T-81, T-86), not any index from 1000 up. */
    suspend fun isGivenStatePage(page: Int): Boolean =
        StatePages.isStatePage(page) && screenStates.getAllScreenStates().first().any {
            val layout = StatePages.decode(it.pagesJson)
            page in layout.pages || page == layout.namePage // T-104: the name page is a grid too
        }

    suspend fun setPageCount(count: Int) {
        dataStore.edit { it[KEY] = HomeAppGrid.clampPageCount(count) }
    }

    /** "Masquer le nom des apps" (R-26): home pages and dock only, never the drawer. Off by default. */
    val hideAppLabels: Flow<Boolean> = dataStore.data
        .map { it[HIDE_LABELS_KEY] ?: false }
        .distinctUntilChanged()

    suspend fun setHideAppLabels(hide: Boolean) {
        dataStore.edit { it[HIDE_LABELS_KEY] = hide }
    }

    /** Layout of the app drawer (T-113): the tiles until changed. */
    val drawerLayout: Flow<DrawerLayout> = dataStore.data
        .map { DrawerLayout.fromStored(it[DRAWER_LAYOUT_KEY]) }
        .distinctUntilChanged()

    suspend fun setDrawerLayout(layout: DrawerLayout) {
        dataStore.edit { it[DRAWER_LAYOUT_KEY] = layout.name }
    }

    /** Layout of the home pages (T-113): the grid until changed. */
    val homeLayout: Flow<HomeLayout> = dataStore.data
        .map { HomeLayout.fromStored(it[HOME_LAYOUT_KEY]) }
        .distinctUntilChanged()

    suspend fun setHomeLayout(layout: HomeLayout) {
        dataStore.edit { it[HOME_LAYOUT_KEY] = layout.name }
    }

    /** How a folder opens (T-113): a card until changed. */
    val folderLayout: Flow<FolderLayout> = dataStore.data
        .map { FolderLayout.fromStored(it[FOLDER_LAYOUT_KEY]) }
        .distinctUntilChanged()

    suspend fun setFolderLayout(layout: FolderLayout) {
        dataStore.edit { it[FOLDER_LAYOUT_KEY] = layout.name }
    }

    private companion object {
        val HOME_LAYOUT_KEY = stringPreferencesKey("home_layout")
        val FOLDER_LAYOUT_KEY = stringPreferencesKey("folder_layout")
        val DRAWER_LAYOUT_KEY = stringPreferencesKey("drawer_layout")
        val KEY = intPreferencesKey("home_page_count")
        val HIDE_LABELS_KEY = booleanPreferencesKey("home_hide_app_labels")
    }
}
