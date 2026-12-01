package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import kotlin.math.ceil

/** Next step of the "add a system widget" flow (choose → bind → configure → commit). */
enum class AddWidgetNext {
    /** Ask the user to allow PHASMA to bind this provider (ACTION_APPWIDGET_BIND). */
    BIND,

    /** Launch the provider's configuration activity. */
    CONFIGURE,

    /** Persist the widget: the flow succeeded. */
    COMMIT,

    /** Abandon: the allocated appWidgetId must be released. */
    CANCEL,
}

/**
 * Pure decisions of the add-widget flow. The Android side (intents, AppWidgetManager) lives in
 * `AddSystemWidgetLauncher.kt`; the functions are given lazy checks so that nothing is queried
 * once the outcome is known (e.g. no bind attempt after a cancelled pick).
 */
object AddWidgetFlow {

    /**
     * After ACTION_APPWIDGET_PICK. The system picker usually binds the widget itself; otherwise
     * the picked provider is bound silently if PHASMA is already allowed, or the user is asked.
     */
    fun afterPick(
        resultOk: Boolean,
        isBound: () -> Boolean,
        hasProvider: () -> Boolean,
        bindIfAllowed: () -> Boolean,
        needsConfigure: () -> Boolean,
    ): AddWidgetNext = when {
        !resultOk -> AddWidgetNext.CANCEL
        isBound() -> configureOrCommit(needsConfigure)
        !hasProvider() -> AddWidgetNext.CANCEL
        bindIfAllowed() -> configureOrCommit(needsConfigure)
        else -> AddWidgetNext.BIND
    }

    /**
     * After a widget is chosen in PHASMA's own picker ([WidgetPickerDialog], Q-23): the new id is
     * not bound yet and the provider is known, so it is the case of a successful pick without a
     * system bind: bound silently if allowed, otherwise the user is asked.
     */
    fun afterChoose(bindIfAllowed: () -> Boolean, needsConfigure: () -> Boolean): AddWidgetNext =
        afterPick(
            resultOk = true,
            isBound = { false },
            hasProvider = { true },
            bindIfAllowed = bindIfAllowed,
            needsConfigure = needsConfigure,
        )

    /** After ACTION_APPWIDGET_BIND (the user's permission dialog). */
    fun afterBind(resultOk: Boolean, needsConfigure: () -> Boolean): AddWidgetNext =
        if (resultOk) configureOrCommit(needsConfigure) else AddWidgetNext.CANCEL

    /** After the provider's configuration activity. */
    fun afterConfigure(resultOk: Boolean): AddWidgetNext =
        if (resultOk) AddWidgetNext.COMMIT else AddWidgetNext.CANCEL

    /**
     * The configuration activity could not be started (not found, or not exported). The widget
     * is kept only if its provider declares configuration as optional; otherwise it would stay
     * unconfigured and broken, so the flow is cancelled.
     */
    fun afterConfigureLaunchFailed(configurationOptional: Boolean): AddWidgetNext =
        if (configurationOptional) AddWidgetNext.COMMIT else AddWidgetNext.CANCEL

    private fun configureOrCommit(needsConfigure: () -> Boolean) =
        if (needsConfigure()) AddWidgetNext.CONFIGURE else AddWidgetNext.COMMIT
}

/**
 * Placement of new system widgets on the page grid ([WidgetGrid], T-33).
 * Positions and sizes are in grid cells, as in [WidgetEntity].
 */
object SystemWidgetPlacement {

    const val GRID_COLUMNS = WidgetGrid.COLUMNS

    /** Stable id of a home page until pages get their own identity (see QUESTIONS.md Q-06). */
    fun pageIdFor(pageIndex: Int): String = "home:$pageIndex"

    /** Index of a home page id made by [pageIdFor], or null for another format. */
    fun pageIndexOf(pageId: String): Int? = pageId.removePrefix("home:").takeIf { it != pageId }?.toIntOrNull()

    fun widgetIdFor(appWidgetId: Int): String = "system:$appWidgetId"

    /**
     * Cells needed for a provider's minimum size, using the Android sizing rule
     * (n cells ≈ 70 × n − 30 dp; with rows of [WidgetGrid.CELL_HEIGHT_DP] and columns of at least
     * 70 dp, n cells always hold the minimum). Null if more than [maxCells] are needed: the host
     * must not give a widget less than its minimum size.
     */
    fun cellsFor(minSizeDp: Float, maxCells: Int): Int? =
        ceil((minSizeDp + 30f) / 70f).toInt().coerceAtLeast(1).takeIf { it <= maxCells }

    /**
     * New widget for [appWidgetId] in the first free area of page [pageIndex] that holds the
     * provider's minimum size, around the page's widgets and pinned [apps] (one grid, Q-10), or
     * null if the page has no such area (or the grid is smaller than that minimum).
     */
    fun newWidget(
        appWidgetId: Int,
        pageIndex: Int,
        existing: List<WidgetEntity>,
        minWidthDp: Float,
        minHeightDp: Float,
        grid: GridSize,
        apps: List<HomeAppEntity> = emptyList(),
    ): WidgetEntity? {
        val pageId = pageIdFor(pageIndex)
        val occupied = WidgetGrid.resolveHome(
            drawable(existing.filter { it.pageId == pageId }),
            apps.filter { it.page == pageIndex },
            grid,
        ).placed.values
        val spot = WidgetGrid.findFreeSpot(
            cellsFor(minWidthDp, grid.columns) ?: return null,
            cellsFor(minHeightDp, grid.rows) ?: return null,
            occupied,
            grid,
        ) ?: return null
        return WidgetEntity(
            widgetId = widgetIdFor(appWidgetId),
            type = WidgetType.SYSTEM,
            appWidgetId = appWidgetId,
            pageId = pageId,
            x = spot.x.toFloat(),
            y = spot.y.toFloat(),
            width = spot.width,
            height = spot.height,
        )
    }

    /** Widgets drawn on the home grid (system, JSON T-37, official T-74); SDK widgets are not drawn yet. */
    fun drawable(widgets: List<WidgetEntity>): List<WidgetEntity> =
        widgets.filter { it.type == WidgetType.SYSTEM || it.type == WidgetType.JSON || it.type == WidgetType.OFFICIAL }
}
