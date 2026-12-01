package com.phasma.launcher.aod

import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import kotlinx.coroutines.flow.Flow

/** A JSON widget reduced to its compact fields, ready for the AOD. */
data class AodCompactWidget(
    val title: String,
    val rows: List<Pair<String, String>>,
)

/** What the AOD shows under the clock: the Screen State's name (if any) and its widgets. */
data class AodWidgets(
    val stateName: String? = null,
    val widgets: List<AodCompactWidget> = emptyList(),
) {
    companion object {
        val EMPTY = AodWidgets()
    }
}

/** Where the widgets of [AodWidgetPick] come from. */
enum class AodWidgetOrigin { SCREEN_STATE, HOME, NONE }

/** Widgets chosen for the AOD, in display order (at most [AodWidgetChoice.MAX_WIDGETS]). */
data class AodWidgetPick(
    val stateName: String?,
    val widgetIds: List<String>,
    val origin: AodWidgetOrigin,
)

/**
 * Pure choice of the AOD widgets (T-60), without any setting (docs/QUESTIONS.md Q-30):
 *  1. a Screen State is shown on the AOD and has JSON widgets → its first two, in its order;
 *  2. otherwise the first two JSON widgets of the home pages, in reading order
 *     (page, then row, then column);
 *  3. otherwise none.
 * System and SDK widgets are never shown (they cannot be drawn compact).
 */
object AodWidgetChoice {

    const val MAX_WIDGETS = 2

    /**
     * [stateName] / [stateWidgetIds]: the Screen State of the AOD (null / empty for the Default State).
     * [widgets]: every widget row. [homePageIndex] gives the index of a home page id, null for another page.
     */
    fun choose(
        stateName: String?,
        stateWidgetIds: List<String>,
        widgets: List<WidgetEntity>,
        homePageIndex: (String) -> Int?,
    ): AodWidgetPick {
        val json = widgets.filter { it.type == WidgetType.JSON }
        val jsonIds = json.mapTo(HashSet()) { it.widgetId }
        val fromState = stateWidgetIds.distinct().filter { it in jsonIds }.take(MAX_WIDGETS)
        if (fromState.isNotEmpty()) return AodWidgetPick(stateName, fromState, AodWidgetOrigin.SCREEN_STATE)
        val fromHome = json
            .mapNotNull { w -> homePageIndex(w.pageId)?.let { page -> page to w } }
            .sortedWith(compareBy({ it.first }, { it.second.y }, { it.second.x }, { it.second.widgetId }))
            .take(MAX_WIDGETS)
            .map { it.second.widgetId }
        return AodWidgetPick(stateName, fromHome, if (fromHome.isEmpty()) AodWidgetOrigin.NONE else AodWidgetOrigin.HOME)
    }
}

/**
 * Live widgets of the AOD. `aod` sits below `widgets` and `screenstates` (docs/ARCHITECTURE.md, Layering
 * rule: `screenstates` may import `aod`, never the reverse): `aod` declares what it needs and
 * `screenstates` provides it (`ScreenStateAodWidgetSource`),
 * like the lock screen gets its compact widgets.
 */
fun interface AodWidgetSource {
    fun observe(): Flow<AodWidgets>
}
