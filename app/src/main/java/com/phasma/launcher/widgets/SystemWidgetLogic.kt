package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import kotlin.math.ceil

/** Next step of the "add a system widget" flow (pick → bind → configure → commit). */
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
 * Simple placement of system widgets (T-33 minimal): full-width stack at the top of a page.
 * Positions and sizes are in grid units (4 columns), as in [WidgetEntity].
 */
object SystemWidgetPlacement {

    const val GRID_COLUMNS = 4
    private const val MAX_ROWS = 4

    /** Share of the page height the widget stack may take; the rest stays for the app grid. */
    const val MAX_STACK_FRACTION = 0.5f

    /** Maximum height of the widget stack (scrollable beyond it), in dp. */
    fun maxStackHeightDp(pageHeightDp: Float): Float =
        (pageHeightDp * MAX_STACK_FRACTION).coerceAtLeast(0f)

    /** Stable id of a home page until pages get their own identity (see QUESTIONS.md Q-06). */
    fun pageIdFor(pageIndex: Int): String = "home:$pageIndex"

    fun widgetIdFor(appWidgetId: Int): String = "system:$appWidgetId"

    /**
     * Cells needed for a provider's minimum size, using the Android sizing rule
     * (n cells ≈ 70 × n − 30 dp), clamped to the grid.
     */
    fun cellsFor(minSizeDp: Float, maxCells: Int): Int =
        ceil((minSizeDp + 30f) / 70f).toInt().coerceIn(1, maxCells)

    /** New widget for [appWidgetId], stacked below the widgets already on the page. */
    fun newWidget(
        appWidgetId: Int,
        pageIndex: Int,
        existing: List<WidgetEntity>,
        minWidthDp: Float,
        minHeightDp: Float,
    ): WidgetEntity {
        val pageId = pageIdFor(pageIndex)
        val nextRow = nextRow(existing, pageId)
        return WidgetEntity(
            widgetId = widgetIdFor(appWidgetId),
            type = WidgetType.SYSTEM,
            appWidgetId = appWidgetId,
            pageId = pageId,
            x = 0f,
            y = nextRow,
            width = cellsFor(minWidthDp, GRID_COLUMNS),
            height = cellsFor(minHeightDp, MAX_ROWS),
        )
    }

    /** System widgets of a page in display order (top to bottom). */
    fun displayOrder(widgets: List<WidgetEntity>): List<WidgetEntity> =
        widgets.filter { it.type == WidgetType.SYSTEM }.sortedBy { it.y }

    /** Widgets of the home stack (system and JSON, T-37), top to bottom; SDK widgets are not drawn yet. */
    fun stackOrder(widgets: List<WidgetEntity>): List<WidgetEntity> =
        widgets.filter { it.type == WidgetType.SYSTEM || it.type == WidgetType.JSON }.sortedBy { it.y }

    /** Grid row just below the widgets already on [pageId] (0 for an empty page). */
    fun nextRow(existing: List<WidgetEntity>, pageId: String): Float =
        existing.filter { it.pageId == pageId }.maxOfOrNull { it.y + it.height } ?: 0f
}
