package com.phasma.launcher.screenstates

import com.phasma.launcher.aod.AodCompactWidget
import com.phasma.launcher.aod.AodWidgetChoice
import com.phasma.launcher.aod.AodWidgetSource
import com.phasma.launcher.aod.AodWidgets
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.widgets.SystemWidgetPlacement
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Widgets of the AOD (T-60): the Screen State of the AOD surface ([StateTransitionEngine.aodState]) and
 * the JSON widgets, chosen by [AodWidgetChoice], then presented live with their compact fields.
 * Only the two chosen widgets are followed, and only while the AOD collects.
 */
class ScreenStateAodWidgetSource @Inject constructor(
    private val engine: StateTransitionEngine,
    private val widgetDao: WidgetDao,
    private val stateWidgets: ScreenStateWidgets,
) : AodWidgetSource {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(): Flow<AodWidgets> =
        combine(stateWithWidgets(), widgetDao.observeJsonWidgets()) { state, widgets ->
            AodWidgetChoice.choose(state?.name, state?.widgetIds.orEmpty(), widgets, SystemWidgetPlacement::pageIndexOf)
        }
            .distinctUntilChanged()
            .flatMapLatest { pick ->
                stateWidgets.observeIds(pick.widgetIds, compact = true, owner = "AOD").map { list ->
                    AodWidgets(
                        stateName = pick.stateName,
                        widgets = list.map { ui -> AodCompactWidget(ui.title, ui.rows.map { it.label to it.value }) },
                    )
                }
            }

    /** T-82: the AOD state with the widgets of its page (or those chosen before, while it has none). */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun stateWithWidgets(): Flow<ScreenState?> =
        engine.aodState.flatMapLatest { state ->
            if (state == null) flowOf(null) else stateWidgets.withEffectiveWidgets(state)
        }
}
