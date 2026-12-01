package com.phasma.launcher.screenstates

import android.util.Log
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.widgets.JsonWidgetCompact
import com.phasma.launcher.widgets.JsonWidgetConfigLoad
import com.phasma.launcher.widgets.JsonWidgetDisplay
import com.phasma.launcher.widgets.JsonWidgetRepository
import com.phasma.launcher.widgets.JsonWidgetUi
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
    fun observe(state: ScreenState, compact: Boolean): Flow<List<JsonWidgetUi>> {
        val sources = state.widgetIds.map { id -> widget(state, id, compact) }
        return if (sources.isEmpty()) flowOf(emptyList()) else combine(sources) { it.filterNotNull() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun widget(state: ScreenState, id: String, compact: Boolean): Flow<JsonWidgetUi?> =
        widgetDao.observeById(id)
            .map { it?.takeIf { w -> w.type == WidgetType.JSON } }
            .distinctUntilChanged()
            .flatMapLatest { widget ->
                if (widget == null) {
                    flowOf(null)
                } else {
                    flow { emit(load(widget, compact)) }.flatMapLatest { load ->
                        jsonWidgets.observeData(id).map { data ->
                            JsonWidgetDisplay.present(load, data, System.currentTimeMillis(), ZoneId.systemDefault())
                        }
                    }
                }
            }
            .catch { e ->
                if (e is CancellationException) throw e
                warn("Widget $id of Screen State ${state.id} not shown", e)
                emit(null)
            }

    private suspend fun load(widget: WidgetEntity, compact: Boolean): JsonWidgetConfigLoad =
        when (val loaded = jsonWidgets.loadConfig(widget)) {
            is JsonWidgetConfigLoad.Loaded ->
                if (compact) JsonWidgetConfigLoad.Loaded(JsonWidgetCompact.compactConfig(loaded.config)) else loaded
            is JsonWidgetConfigLoad.Failed -> loaded
        }

    private companion object {
        const val TAG = "StateTransition"
    }
}
