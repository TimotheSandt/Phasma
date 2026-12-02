package com.phasma.launcher.screenstates

import android.util.Log
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.widgets.JsonWidgetDisplay
import com.phasma.launcher.widgets.JsonWidgetRepository
import com.phasma.launcher.widgets.JsonWidgetUi
import com.phasma.launcher.widgets.SystemWidgetPlacement
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.ZoneId
import javax.inject.Inject

/** JSON widgets of a Screen State, presented live for a surface (used by [StateTransitionEngine]). */
class ScreenStateWidgets @Inject constructor(
    private val widgetDao: WidgetDao,
    private val jsonWidgets: JsonWidgetRepository,
) {
    /** Warning log (android.util.Log by default; JVM tests replace it). */
    internal var warn: (String, Throwable) -> Unit = { message, e -> Log.w(TAG, message, e) }

    /**
     * Live presentation of [state]'s JSON widgets, in its order. Missing or non-JSON widgets are
     * skipped, and a widget removed while the state is shown leaves the list at once. A widget
     * whose data cannot be read is dropped (logged): it never stops the other widgets nor the surface.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(state: ScreenState, compact: Boolean): Flow<List<JsonWidgetUi>> =
        effectiveIds(state).flatMapLatest { ids -> observeIds(ids, compact, owner = "Screen State ${state.id}") }

    /**
     * Widgets of [state] (T-82): those placed on its pages (T-81, T-86), page by page, top to
     * bottom then left to right; while its pages hold none, those chosen before T-82 (`widgetIds`,
     * [StatePages.effectiveWidgetIds]).
     */
    fun effectiveIds(state: ScreenState): Flow<List<String>> {
        val pages = StatePages.decode(state.pagesJson).pages
        if (pages.isEmpty()) return flowOf(state.widgetIds)
        val perPage = pages.map { page ->
            widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(page))
                .map { widgets -> StatePages.pageWidgetOrder(widgets.map { Triple(it.widgetId, it.y, it.x) }) }
        }
        return combine(perPage) { lists -> StatePages.effectiveWidgetIds(lists.flatMap { it }, state.widgetIds) }
            .distinctUntilChanged()
    }

    /** [state] with its effective widgets as `widgetIds` ([effectiveIds]), for the engines that read them. */
    fun withEffectiveWidgets(state: ScreenState): Flow<ScreenState> =
        effectiveIds(state).map { ids -> state.copy(widgetIds = ids) }

    /** Same rules as [observe] for the widgets [ids] of any surface ([owner] names it in the logs; AOD, T-60). */
    fun observeIds(ids: List<String>, compact: Boolean, owner: String): Flow<List<JsonWidgetUi>> {
        val sources = ids.map { id -> widget(owner, id, compact) }
        return if (sources.isEmpty()) flowOf(emptyList()) else combine(sources) { it.filterNotNull() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun widget(owner: String, id: String, compact: Boolean): Flow<JsonWidgetUi?> =
        widgetDao.observeById(id)
            .map { it?.takeIf { w -> w.type == WidgetType.JSON } }
            .distinctUntilChanged()
            .flatMapLatest { widget ->
                if (widget == null) {
                    flowOf(null)
                } else {
                    flow { emit(jsonWidgets.loadConfig(widget)) }.flatMapLatest { load ->
                        jsonWidgets.observeData(id).map { data ->
                            // Engine, lock screen and AOD draw only the title and fields: no DSL evaluation (T-76).
                            JsonWidgetDisplay.present(
                                load, data, System.currentTimeMillis(), ZoneId.systemDefault(), compact, withDsl = false,
                            )
                        }
                    }
                }
            }
            .catch { e ->
                if (e is CancellationException) throw e
                warn("Widget $id of $owner not shown", e)
                emit(null)
            }

    private companion object {
        const val TAG = "StateTransition"
    }
}
