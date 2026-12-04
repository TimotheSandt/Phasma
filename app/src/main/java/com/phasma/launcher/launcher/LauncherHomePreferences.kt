package com.phasma.launcher.launcher

import com.phasma.launcher.settings.HomePreferences
import com.phasma.launcher.settings.SettingChoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** The launcher's home settings, for the settings screen (T-64), which may not import `launcher`. */
@Singleton
class LauncherHomePreferences @Inject constructor(
    private val homePageSettings: HomePageSettings,
    private val pageTransitionSettings: PageTransitionSettings,
) : HomePreferences {

    override val hideAppLabels: Flow<Boolean> = homePageSettings.hideAppLabels

    override suspend fun setHideAppLabels(hide: Boolean): Boolean = try {
        homePageSettings.setHideAppLabels(hide)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    override val pageTransitionChoices: List<SettingChoice> =
        PageTransition.entries.map { SettingChoice(it.name, it.label) }

    override val pageTransition: Flow<String> = pageTransitionSettings.transition.map { it.name }

    override suspend fun setPageTransition(id: String): Boolean {
        val transition = PageTransition.entries.firstOrNull { it.name == id } ?: return false
        return pageTransitionSettings.setTransition(transition)
    }

    override val drawerLayoutChoices: List<SettingChoice> =
        DrawerLayout.entries.map { SettingChoice(it.name, it.label) }

    override val drawerLayout: Flow<String> = homePageSettings.drawerLayout.map { it.name }

    override suspend fun setDrawerLayout(id: String): Boolean {
        val layout = DrawerLayout.entries.firstOrNull { it.name == id } ?: return false
        return try {
            homePageSettings.setDrawerLayout(layout)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
}
