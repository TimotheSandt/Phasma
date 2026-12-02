package com.phasma.launcher.screenstates.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.screenstates.NavigationEngine
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.ScreenStateManager
import com.phasma.launcher.screenstates.StatePageStore
import com.phasma.launcher.screenstates.StateButtons
import com.phasma.launcher.screenstates.StateTitle
import com.phasma.launcher.screenstates.SuspendedScreenState
import com.phasma.launcher.screenstates.TransitionResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Name pages of the active and suspended Screen States (T-43 / T-44 / T-48, T-81). */
@HiltViewModel
class ScreenStatePagesViewModel @Inject constructor(
    private val navigationEngine: NavigationEngine,
    manager: ScreenStateManager,
    private val pageStore: StatePageStore,
) : ViewModel() {

    val activeState: StateFlow<ScreenState?> = manager.activeState

    /** Configurations by id (name, accent colour, page layout of a state). */
    val states: StateFlow<Map<String, ScreenState>> = manager.allStates
        .map { list -> list.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val suspended: StateFlow<List<SuspendedScreenState>> = navigationEngine.suspendedPages

    val badges: StateFlow<Set<String>> = navigationEngine.badges

    private val _errors = Channel<String>(Channel.BUFFERED)

    /** Refused actions, shown as a Toast. */
    val errors: Flow<String> = _errors.receiveAsFlow()

    fun suspendActive() = run("Suspendre") { navigationEngine.suspendActive() }
    fun quitActive() = run("Quitter") { navigationEngine.quitActive() }
    fun reactivate(stateId: String) = run("Réactiver") { navigationEngine.reactivate(stateId) }
    fun dismiss(stateId: String) = run("Fermer") { navigationEngine.dismiss(stateId) }

    /** "Changer d'état" (T-81): [stateId] replaces the active state. */
    fun activate(stateId: String) = run("Changer d'état") { navigationEngine.activate(stateId) }

    /** Where and how the name of [stateId] is drawn (T-81). */
    fun setTitle(stateId: String, title: StateTitle) {
        viewModelScope.launch {
            if (!pageStore.setTitle(stateId, title)) _errors.trySend("Ce Screen State n'existe plus")
        }
    }

    /** Where and how the buttons of [stateId]'s name page are drawn (T-86). */
    fun setButtons(stateId: String, buttons: StateButtons) {
        viewModelScope.launch {
            if (!pageStore.setButtons(stateId, buttons)) _errors.trySend("Ce Screen State n'existe plus")
        }
    }

    private fun run(label: String, action: suspend () -> TransitionResult) {
        viewModelScope.launch {
            ScreenStateActions.run(label, action)?.let { _errors.trySend(it) }
        }
    }
}
