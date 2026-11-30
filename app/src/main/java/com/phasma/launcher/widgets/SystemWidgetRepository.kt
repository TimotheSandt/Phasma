package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persistence of Android system widgets (type SYSTEM) in the existing `widgets` table.
 * Releasing the appWidgetId is the caller's job ([SystemWidgetsViewModel]), on the main thread.
 */
@Singleton
class SystemWidgetRepository @Inject constructor(
    private val widgetDao: WidgetDao,
) {

    /** Widgets of a home page's stack (system and JSON), top to bottom. */
    fun observeStack(pageIndex: Int): Flow<List<WidgetEntity>> =
        widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(pageIndex))
            .map(SystemWidgetPlacement::stackOrder)

    suspend fun add(appWidgetId: Int, pageIndex: Int, minWidthDp: Float, minHeightDp: Float) {
        val existing = widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(pageIndex)).first()
        widgetDao.insert(
            SystemWidgetPlacement.newWidget(appWidgetId, pageIndex, existing, minWidthDp, minHeightDp)
        )
    }

    suspend fun remove(widget: WidgetEntity) {
        widgetDao.delete(widget)
    }
}
