package com.phasma.launcher.widgets

import android.content.Context
import com.phasma.launcher.core.data.entity.HomeAppEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Grid of this device's home pages ([WidgetGrid.sizeFor]). Rows come from the screen height, not
 * the measured page, so the add flows, which have no layout at hand, and the display use the
 * same grid (Q-10).
 */
fun homeGridSize(context: Context): GridSize {
    val metrics = context.resources.displayMetrics
    return WidgetGrid.sizeFor(metrics.heightPixels / metrics.density)
}

/** Current grid of the home pages, for the code that places items without a layout. */
fun interface HomeGridSize {
    fun current(): GridSize
}

/** [HomeGridSize] read from the display, bound in `WidgetsModule`. */
class DisplayHomeGridSize @Inject constructor(
    @ApplicationContext private val context: Context,
) : HomeGridSize {
    override fun current(): GridSize = homeGridSize(context)
}

/**
 * Apps pinned on a home page, which share its grid with the widgets (Q-10). Owned by the
 * launcher layer (`HomeAppsRepository`, bound in `launcher/di/LauncherModule.kt`): `widgets`
 * cannot import `launcher`. Called under [WidgetPlacementLock], which every app write also
 * takes: an implementation must not take that lock itself.
 */
fun interface PageApps {
    suspend fun appsOn(pageIndex: Int): List<HomeAppEntity>
}
