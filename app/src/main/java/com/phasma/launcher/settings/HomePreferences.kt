package com.phasma.launcher.settings

import kotlinx.coroutines.flow.Flow

/** One choice of a list setting: stored [id] and the [label] shown. */
data class SettingChoice(val id: String, val label: String)

/**
 * Home settings that live in the `launcher` layer ("Masquer le nom des apps", "Transition des
 * pages"). `settings` may not import `launcher` (docs/ARCHITECTURE.md, layering rule): the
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
}
