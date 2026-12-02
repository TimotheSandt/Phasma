package com.phasma.launcher.screenstates

import android.content.Context
import android.util.Log
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.widgets.AndroidPollingWakeLockFactory
import com.phasma.launcher.widgets.EventPollingLoop
import com.phasma.launcher.widgets.EventTarget
import com.phasma.launcher.widgets.JsonWidgetConfigLoad
import com.phasma.launcher.widgets.JsonWidgetRepository
import com.phasma.launcher.widgets.PollingDecision
import com.phasma.launcher.widgets.SessionConfig
import com.phasma.launcher.widgets.TokenOriginMigration
import com.phasma.launcher.widgets.WebSocketEventSession
import com.phasma.launcher.widgets.WidgetDataRefresher
import com.phasma.launcher.widgets.WidgetWebSocketClient
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Glue between the Screen State engine and event polling (T-53, T-56), kept pure for JVM tests:
 * while [activeState] has a state, its widgets chosen by [resolveTargets] run in [loop]; when the
 * state is suspended, ended or replaced, the running loop is cancelled (WakeLocks released) and the
 * next one starts. Only the state id and widget list matter: an edited name does not restart it.
 */
class EventPollingFollower(
    private val activeState: Flow<ScreenState?>,
    private val resolveTargets: suspend (ScreenState) -> List<EventTarget>,
    private val loop: EventPollingLoop,
) {
    /** Warning log (android.util.Log by default; JVM tests replace it). */
    internal var warn: (String, Throwable) -> Unit = { message, e -> Log.w(TAG, message, e) }

    /** Suspends forever, following [activeState]. */
    suspend fun follow() {
        activeState
            .map { state -> state?.takeIf { it.widgetIds.isNotEmpty() } }
            .distinctUntilChanged { a, b -> a?.id == b?.id && a?.widgetIds == b?.widgetIds }
            .collectLatest { state ->
                if (state == null) return@collectLatest
                val targets = try {
                    resolveTargets(state)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    warn("Event polling of Screen State ${state.id} not started", e)
                    return@collectLatest
                }
                loop.run(targets) // cancelled by collectLatest when the active state changes
            }
    }

    private companion object {
        const val TAG = "WidgetPolling"
    }
}

/**
 * Event polling of the active Screen State's JSON widgets (T-53, spec 02 §5.4), started with the app.
 * Widgets are the state's `widgetIds`; each one follows [PollingDecision.eventTarget]: coroutine loop,
 * or WebSocket ([WebSocketEventSession] over [WidgetWebSocketClient], falling back as Q-28 says).
 * Refreshes and messages go through [WidgetDataRefresher], so the values land in `widget_data` like
 * standby polling and the trigger evaluator sees them.
 */
@Singleton
class EventPollingManager @Inject constructor(
    @ApplicationContext context: Context,
    private val manager: ScreenStateManager,
    private val widgetDao: WidgetDao,
    private val jsonWidgets: JsonWidgetRepository,
    private val refresher: WidgetDataRefresher,
    private val stateWidgets: ScreenStateWidgets,
    webSocketClient: WidgetWebSocketClient,
    originMigration: TokenOriginMigration,
) {
    private val wakeLocks = AndroidPollingWakeLockFactory(context)

    private val webSocket = WebSocketEventSession(
        wakeLocks = wakeLocks,
        loadConfig = { widgetId ->
            originMigration.ensureMigrated() // tokens saved before origin binding (Q-15), as a polling round does
            val widget = widgetDao.getById(widgetId)
            when (val load = widget?.let { jsonWidgets.loadConfig(it) }) {
                is JsonWidgetConfigLoad.Loaded -> SessionConfig(widget.jsonConfigPath, load.config)
                is JsonWidgetConfigLoad.Failed, null -> null
            }
        },
        watchWidget = widgetDao::observeById,
        open = webSocketClient::open,
        store = { widgetId, session, message -> refresher.applyMessage(widgetId, session, message, System.currentTimeMillis()) },
    )

    private val loop = EventPollingLoop(
        wakeLocks,
        refresh = { widgetId ->
            // Re-read each round: a widget removed while the state is active is skipped.
            widgetDao.getById(widgetId)?.let { refresher.refresh(it, System.currentTimeMillis()) }
        },
        webSocket = webSocket::run,
        // Read when the socket ends, not when the state started (revue #56): unreadable file → standby.
        fallbackOf = { widgetId ->
            val widget = widgetDao.getById(widgetId)
            when (val load = widget?.let { jsonWidgets.loadConfig(it) }) {
                is JsonWidgetConfigLoad.Loaded -> PollingDecision.fallbackTarget(widgetId, load.config.api)
                is JsonWidgetConfigLoad.Failed, null -> null
            }
        },
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    /** Starts following the engine once (later calls do nothing). Returns immediately. */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Synchronized
    fun start() {
        if (job?.isActive == true) return
        // T-82: the widgets of the state's page (or those chosen before, while it has none).
        val withWidgets = manager.activeState.flatMapLatest { state -> state?.let(stateWidgets::withEffectiveWidgets) ?: flowOf(null) }
        job = scope.launch { EventPollingFollower(withWidgets, ::targetsOf, loop).follow() }
    }

    private suspend fun targetsOf(state: ScreenState): List<EventTarget> =
        state.widgetIds.mapNotNull { id ->
            val widget = widgetDao.getById(id)?.takeIf { it.type == WidgetType.JSON } ?: return@mapNotNull null
            when (val load = jsonWidgets.loadConfig(widget)) {
                is JsonWidgetConfigLoad.Loaded -> PollingDecision.eventTarget(id, stateActive = true, api = load.config.api)
                is JsonWidgetConfigLoad.Failed -> null
            }
        }
}
