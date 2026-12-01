package com.phasma.launcher.screenstates

import android.util.Log
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.lockscreen.LockScreenCompactWidget
import com.phasma.launcher.lockscreen.LockScreenManager
import com.phasma.launcher.lockscreen.LockScreenStateDisplay
import com.phasma.launcher.widgets.JsonWidgetCompact
import com.phasma.launcher.widgets.JsonWidgetConfigLoad
import com.phasma.launcher.widgets.JsonWidgetDisplay
import com.phasma.launcher.widgets.JsonWidgetRepository
import com.phasma.launcher.widgets.JsonWidgetUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** A Screen State with its widgets ready to draw ([JsonWidgetUi], full or compact fields). */
data class ScreenStateDisplay(
    val state: ScreenState,
    val widgets: List<JsonWidgetUi>,
)

/** How the home animates a change of Screen State (graphicsLayer, `ActiveScreenStateLayer`). */
enum class StateTransitionStyle {
    /** Fade with a short upward slide. */
    FADE_SLIDE,
}

/**
 * Follows [ScreenStateManager] and tells every surface what to show (T-46):
 *  - home: [homeDisplay] (active state and its widgets, full fields), animated by `ActiveScreenStateLayer`;
 *  - lock screen: [lockScreenState], pushed to [LockScreenManager.applyScreenState] with compact widgets
 *    (T-49, `lockScreenOnSuspend` rule in [SurfaceStates.resolve]);
 *  - AOD: [aodState], published only: the AOD draws nothing of it yet (docs/GAPS.md).
 *
 * Started once with the app ([start]); everything runs off the main thread. Widget values follow
 * `widget_data` live.
 */
@Singleton
class StateTransitionEngine @Inject constructor(
    private val manager: ScreenStateManager,
    private val repository: ScreenStateRepository,
    private val lockScreenManager: LockScreenManager,
    private val widgetDao: WidgetDao,
    private val jsonWidgets: JsonWidgetRepository,
) {
    val transitionStyle: StateTransitionStyle = StateTransitionStyle.FADE_SLIDE

    private val _surfaces = MutableStateFlow(SurfaceStates())

    /** Screen State of each surface (null = Default State). */
    val surfaces: StateFlow<SurfaceStates> = _surfaces.asStateFlow()

    private val _homeDisplay = MutableStateFlow<ScreenStateDisplay?>(null)

    /** Active state shown on the home, with its widgets; null = the Default State's pages. */
    val homeDisplay: StateFlow<ScreenStateDisplay?> = _homeDisplay.asStateFlow()

    private val _lockScreenState = MutableStateFlow<ScreenStateDisplay?>(null)

    /** State shown on the lock screen, compact widgets. */
    val lockScreenState: StateFlow<ScreenStateDisplay?> = _lockScreenState.asStateFlow()

    private val _aodState = MutableStateFlow<ScreenState?>(null)

    /** State the AOD should mirror (shared mode). Not drawn yet. */
    val aodState: StateFlow<ScreenState?> = _aodState.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    /** Starts following the manager once (later calls do nothing). Returns immediately. */
    @Synchronized
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            launch { followSurfaces() }
            launch { displays({ it.home }, compact = false).collect { _homeDisplay.value = it } }
            launch {
                displays({ it.lockScreen }, compact = true).collect { display ->
                    _lockScreenState.value = display
                    lockScreenManager.applyScreenState(display?.toLockScreen())
                }
            }
            launch { surfaces.map { it.aod }.distinctUntilChanged().collect { _aodState.value = it } }
        }
    }

    private suspend fun followSurfaces() {
        val configs = repository.observeAll().map { list -> list.associateBy { it.id } }
        combine(manager.engineState, manager.activeState, configs) { engine, active, byId ->
            SurfaceStates.resolve(engine, active, byId)
        }.distinctUntilChanged().collect { _surfaces.value = it }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun displays(pick: (SurfaceStates) -> ScreenState?, compact: Boolean): Flow<ScreenStateDisplay?> =
        surfaces.map(pick).distinctUntilChanged().flatMapLatest { state ->
            if (state == null) flowOf(null) else widgetsOf(state, compact).map { ScreenStateDisplay(state, it) }
        }

    /** Live presentation of [state]'s JSON widgets (missing or non-JSON widgets are skipped). */
    private fun widgetsOf(state: ScreenState, compact: Boolean): Flow<List<JsonWidgetUi>> = flow {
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
                Log.w(TAG, "Widget $id of Screen State ${state.id} not shown", e)
                null
            }
        }
        if (sources.isEmpty()) emit(emptyList()) else combine(sources) { it.toList() }.collect { emit(it) }
    }

    private fun ScreenStateDisplay.toLockScreen() = LockScreenStateDisplay(
        name = state.name,
        accentColor = state.accentColor,
        widgets = widgets.map { ui -> LockScreenCompactWidget(ui.title, ui.rows.map { it.label to it.value }) },
    )

    private companion object {
        const val TAG = "StateTransition"
    }
}
