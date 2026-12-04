package com.phasma.launcher.settings

import kotlinx.coroutines.flow.Flow

/** One choice of a list setting: stored [id] and the [label] shown. */
data class SettingChoice(val id: String, val label: String)

/**
 * Home settings that live in the `launcher` layer ("Masquer le nom des apps", "Transition des
 * pages", "Tiroir d'apps"). `settings` may not import `launcher` (docs/ARCHITECTURE.md, layering rule): the
 * launcher binds its implementation (`LauncherHomePreferences`).
 */
interface HomePreferences {
    val hideAppLabels: Flow<Boolean>

    /** False if the write failed (the stored value is unchanged). */
    suspend fun setHideAppLabels(hide: Boolean): Boolean

    val pageTransitionChoices: List<SettingChoice>

    /** Id of the current transition, one of [pageTransitionChoices]. */
    val pageTransition: Flow<String>

    /** False if the write failed or [id] is unknown. */
    suspend fun setPageTransition(id: String): Boolean

    /** Layouts of the app drawer (T-113, TI1 to TI3). */
    val drawerLayoutChoices: List<SettingChoice>

    /** Id of the current drawer layout, one of [drawerLayoutChoices]. */
    val drawerLayout: Flow<String>

    /** False if the write failed or [id] is unknown. */
    suspend fun setDrawerLayout(id: String): Boolean

    /** Layouts of the home pages (T-113, AC1 and AC3). */
    val homeLayoutChoices: List<SettingChoice>

    val homeLayout: Flow<String>

    suspend fun setHomeLayout(id: String): Boolean

    /** How a folder opens (T-113, DO1 and DO2). */
    val folderLayoutChoices: List<SettingChoice>

    val folderLayout: Flow<String>

    suspend fun setFolderLayout(id: String): Boolean
}
