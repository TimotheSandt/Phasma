package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.wallpaper.WidgetDepth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persistence of the home widget grid in the existing `widgets` table: Android system widgets
 * (type SYSTEM) and the position / size of every drawn widget (T-33). Every check is made
 * against the whole page, pinned apps included ([PageApps], one grid, Q-10). Room runs the
 * suspend queries off the main thread. Releasing the appWidgetId is the caller's job ([SystemWidgetsViewModel]).
 */
@Singleton
class SystemWidgetRepository @Inject constructor(
    private val widgetDao: WidgetDao,
    private val placementLock: WidgetPlacementLock,
    private val pageBounds: WidgetPageBounds,
    private val pageApps: PageApps,
) {

    /** Widgets drawn on a home page's grid (system and JSON). */
    fun observePage(pageIndex: Int): Flow<List<WidgetEntity>> =
        widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(pageIndex))
            .map(SystemWidgetPlacement::drawable)

    /**
     * @throws WidgetPageGoneException if page [pageIndex] no longer exists ([WidgetPageBounds]).
     * @throws NoRoomForWidgetException if no free area of the page holds the widget.
     */
    suspend fun add(
        appWidgetId: Int,
        pageIndex: Int,
        minWidthDp: Float,
        minHeightDp: Float,
        grid: GridSize,
    ) = placementLock.withLock {
        if (pageIndex !in 0 until pageBounds.homePageCount()) throw WidgetPageGoneException()
        val existing = widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(pageIndex)).first()
        val apps = pageApps.appsOn(pageIndex)
        val widget = SystemWidgetPlacement.newWidget(appWidgetId, pageIndex, existing, minWidthDp, minHeightDp, grid, apps)
            ?: throw NoRoomForWidgetException()
        widgetDao.insert(widget)
    }

    /**
     * Adds an official PHASMA widget of [kind] on page [pageIndex] (T-74), at its largest size that fits
     * (from [preferred], a favorite's stored size, when given: [OfficialWidgets.sizes]).
     * @throws WidgetPageGoneException if page [pageIndex] no longer exists ([WidgetPageBounds]).
     * @throws NoRoomForWidgetException if no free area of the page holds it.
     */
    suspend fun addOfficial(kind: OfficialWidgetKind, pageIndex: Int, grid: GridSize, preferred: Pair<Int, Int>? = null) = placementLock.withLock {
        if (pageIndex !in 0 until pageBounds.homePageCount()) throw WidgetPageGoneException()
        val existing = widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(pageIndex)).first()
        val widget = OfficialWidgets.newWidget(kind, pageIndex, existing, grid, pageApps.appsOn(pageIndex), preferred = preferred)
            ?: throw NoRoomForWidgetException()
        widgetDao.insert(widget)
    }

    /**
     * Stores [widget] at the area it already holds (favorite group page, T-73), if that area is
     * still free on its page (widgets and pinned apps, one grid, Q-10) and inside [grid].
     * @return false, with nothing written, if the page is gone or the area is taken meanwhile.
     */
    suspend fun insertAt(widget: WidgetEntity, grid: GridSize): Boolean = placementLock.withLock {
        val pageIndex = SystemWidgetPlacement.pageIndexOf(widget.pageId) ?: return@withLock false
        if (pageIndex !in 0 until pageBounds.homePageCount()) return@withLock false
        val occupied = WidgetGrid.resolveHome(
            SystemWidgetPlacement.drawable(widgetDao.getWidgetsForPage(widget.pageId).first()),
            pageApps.appsOn(pageIndex),
            grid,
        ).placed.values
        if (!WidgetGrid.canPlace(WidgetGrid.rectOf(widget), occupied, grid)) return@withLock false
        widgetDao.insert(widget)
        true
    }

    /** True when the row of system widget [appWidgetId] is stored (its [add] went through). */
    suspend fun isStored(appWidgetId: Int): Boolean =
        widgetDao.getById(SystemWidgetPlacement.widgetIdFor(appWidgetId)) != null

    /**
     * Stores [rect] as the position and size of [widget], after checking it again against the
     * page's displayed layout ([WidgetGrid.resolveHome] of the whole page, widgets and pinned
     * apps, as the UI draws it; another change may have happened since the UI checked it). The
     * widgets that layout had relocated are stored at their displayed area in the same
     * transaction, so stored and displayed positions agree and the move cannot shift them on the
     * next resolution.
     * @return false, with nothing written, if [rect] is out of the grid or overlaps another item,
     *   or if a widget in overflow would then take an area back (the page would change under the user).
     */
    suspend fun updatePlacement(widget: WidgetEntity, rect: GridRect, grid: GridSize): Boolean = placementLock.withLock {
        val page = SystemWidgetPlacement.drawable(widgetDao.getWidgetsForPage(widget.pageId).first())
        val pageIndex = SystemWidgetPlacement.pageIndexOf(widget.pageId)
        val apps = if (pageIndex == null) emptyList() else pageApps.appsOn(pageIndex)
        val displayed = WidgetGrid.resolveHome(page, apps, grid).placed
        val appAreas = displayed.filterKeys(WidgetGrid::isAppKey).values
        val others = displayed.filterKeys { it != widget.widgetId && !WidgetGrid.isAppKey(it) }
        if (!WidgetGrid.canPlace(rect, others.values + appAreas, grid)) return@withLock false
        val normalised = page.mapNotNull { other ->
            val shown = others[other.widgetId] ?: return@mapNotNull null
            if (shown == WidgetGrid.rectOf(other)) null else other.at(shown)
        }
        // The stored row, not the UI's copy: columns changed meanwhile (depth, T-30) are kept.
        val stored = page.firstOrNull { it.widgetId == widget.widgetId } ?: return@withLock false
        val updates = normalised + stored.at(rect)
        // The same resolution as the display, run on the rows as they would be stored: refuse a
        // move after which the page would not be drawn as checked, widgets and apps alike (e.g. a
        // widget in overflow taking its area back, or an app drawn elsewhere returning to its cell).
        val updated = updates.associateBy { it.widgetId }
        val after = WidgetGrid.resolveHome(page.map { updated[it.widgetId] ?: it }, apps, grid).placed
        if (after != displayed + (widget.widgetId to rect)) return@withLock false
        widgetDao.updateAll(updates)
        true
    }

    /**
     * Stores [depthLayerIndex] for the widget [widgetId] (T-30), on the stored row so its
     * position is kept. The value is clamped to `0..`[WidgetDepth.MAX_DEPTH]; the drawing clamps
     * it again to the wallpaper's layer count ([WidgetDepth.effectiveDepth]).
     * @return false, with nothing written, if the widget no longer exists.
     */
    suspend fun updateDepth(widgetId: String, depthLayerIndex: Int): Boolean = placementLock.withLock {
        val stored = widgetDao.getById(widgetId) ?: return@withLock false
        val depth = depthLayerIndex.coerceIn(0, WidgetDepth.MAX_DEPTH)
        if (stored.depthLayerIndex != depth) widgetDao.update(stored.copy(depthLayerIndex = depth))
        true
    }

    private fun WidgetEntity.at(rect: GridRect) =
        copy(x = rect.x.toFloat(), y = rect.y.toFloat(), width = rect.width, height = rect.height)

    suspend fun remove(widget: WidgetEntity) {
        widgetDao.delete(widget)
    }
}
