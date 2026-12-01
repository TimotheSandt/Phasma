package com.phasma.launcher.screenstates

import android.util.Log
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.widgets.JsonWidgetCompact
import com.phasma.launcher.widgets.JsonWidgetConfigLoad
import com.phasma.launcher.widgets.JsonWidgetDisplay
import com.phasma.launcher.widgets.JsonWidgetRepository
import com.phasma.launcher.widgets.JsonWidgetUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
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

    /** Live presentation of [state]'s JSON widgets (missing or non-JSON widgets are skipped). */
    fun observe(state: ScreenState, compact: Boolean): Flow<List<JsonWidgetUi>> = flow {
        val sources = state.widgetIds.mapNotNull { id ->
            try {
                val widget = widgetDao.getById(id)?.takeIf { it.type == WidgetType.JSON } ?: return@mapNotNull null
                val load = when (val loaded = jsonWidgets.loadConfig(widget)) {
                    is JsonWidgetConfigLoad.Loaded ->
                        if (compact) JsonWidgetConfigLoad.Loaded(JsonWidgetCompact.compactConfig(loaded.config)) else loaded
                    is JsonWidgetConfigLoad.Failed -> loaded
                }
                jsonWidgets.observeData(id).map { data ->
                    JsonWidgetDisplay.present(load, data, System.currentTimeMillis(), ZoneId.systemDefault())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                warn("Widget $id of Screen State ${state.id} not shown", e)
                null
            }
        }
        if (sources.isEmpty()) emit(emptyList()) else combine(sources) { it.toList() }.collect { emit(it) }
    }

    private companion object {
        const val TAG = "StateTransition"
    }
}
