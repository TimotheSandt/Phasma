package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persistence of the home widget grid in the existing `widgets` table: Android system widgets
 * (type SYSTEM) and the position / size of every drawn widget (T-33). Room runs the suspend
 * queries off the main thread. Releasing the appWidgetId is the caller's job ([SystemWidgetsViewModel]).
 */
@Singleton
class SystemWidgetRepository @Inject constructor(
    private val widgetDao: WidgetDao,
    private val placementLock: WidgetPlacementLock,
) {

    /** Widgets drawn on a home page's grid (system and JSON). */
    fun observePage(pageIndex: Int): Flow<List<WidgetEntity>> =
        widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(pageIndex))
            .map(SystemWidgetPlacement::drawable)

    /** @throws NoRoomForWidgetException if no free area of the page holds the widget. */
    suspend fun add(
        appWidgetId: Int,
        pageIndex: Int,
        minWidthDp: Float,
        minHeightDp: Float,
        grid: GridSize,
    ) = placementLock.withLock {
        val existing = widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(pageIndex)).first()
        val widget = SystemWidgetPlacement.newWidget(appWidgetId, pageIndex, existing, minWidthDp, minHeightDp, grid)
            ?: throw NoRoomForWidgetException()
        widgetDao.insert(widget)
    }

    /**
     * Stores [rect] as the position and size of [widget], after checking it again against the
     * page as stored (another change may have happened since the UI checked it).
     * @return false, with nothing written, if [rect] is out of the grid or overlaps another widget.
     */
    suspend fun updatePlacement(widget: WidgetEntity, rect: GridRect, grid: GridSize): Boolean = placementLock.withLock {
        val others = WidgetGrid.resolve(
            SystemWidgetPlacement.drawable(widgetDao.getWidgetsForPage(widget.pageId).first())
                .filter { it.widgetId != widget.widgetId },
            grid,
        ).placed.values
        if (!WidgetGrid.canPlace(rect, others, grid)) return@withLock false
        widgetDao.update(
            widget.copy(x = rect.x.toFloat(), y = rect.y.toFloat(), width = rect.width, height = rect.height)
        )
        true
    }

    suspend fun remove(widget: WidgetEntity) {
        widgetDao.delete(widget)
    }
}
