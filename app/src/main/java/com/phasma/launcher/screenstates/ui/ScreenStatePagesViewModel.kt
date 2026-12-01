package com.phasma.launcher.screenstates.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.screenstates.NavigationEngine
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.ScreenStateManager
import com.phasma.launcher.screenstates.SuspendedScreenState
import com.phasma.launcher.screenstates.TransitionResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Page of the active Screen State and left pages of the suspended ones (T-43 / T-44 / T-48). */
@HiltViewModel
class ScreenStatePagesViewModel @Inject constructor(
    private val navigationEngine: NavigationEngine,
    manager: ScreenStateManager,
    private val widgetDao: WidgetDao,
) : ViewModel() {

    val activeState: StateFlow<ScreenState?> = manager.activeState

    /** Configurations by id (name, accent colour, widgets of a suspended state). */
    val states: StateFlow<Map<String, ScreenState>> = manager.allStates
        .map { list -> list.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val suspended: StateFlow<List<SuspendedScreenState>> = navigationEngine.suspendedPages

    val badges: StateFlow<Set<String>> = navigationEngine.badges

    private val _errors = Channel<String>(Channel.BUFFERED)

    /** Refused actions, shown as a Toast. */
    val errors: Flow<String> = _errors.receiveAsFlow()

    /**
     * JSON widgets among [widgetIds] (`widgets.widgetId`), in that order. Other widget types and
     * unknown ids are skipped (docs/GAPS.md).
     */
    fun jsonWidgets(widgetIds: List<String>): Flow<List<WidgetEntity>> = flow {
        emit(widgetIds.mapNotNull { widgetDao.getById(it) }.filter { it.type == WidgetType.JSON })
    }

    fun suspendActive() = run("Suspendre") { navigationEngine.suspendActive() }
    fun quitActive() = run("Quitter") { navigationEngine.quitActive() }
    fun reactivate(stateId: String) = run("Réactiver") { navigationEngine.reactivate(stateId) }
    fun dismiss(stateId: String) = run("Fermer") { navigationEngine.dismiss(stateId) }

    private fun run(label: String, action: suspend () -> TransitionResult) {
        viewModelScope.launch {
            val result = action()
            if (result is TransitionResult.Rejected) _errors.trySend("« $label » refusé (${result.reason})")
        }
    }
}
