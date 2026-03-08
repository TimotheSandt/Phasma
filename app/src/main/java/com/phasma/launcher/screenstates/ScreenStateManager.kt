package com.phasma.launcher.screenstates

import com.phasma.launcher.core.data.dao.ScreenStateDao
import com.phasma.launcher.core.data.entity.ScreenStateEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reason for deactivating a Screen State.
 */
enum class DeactivationReason {
    MANUAL,         // User chose "Deactivate permanently"
    SUSPENDED,      // User chose "Deactivate temporarily" (goes to left page)
    CONDITION_LOST, // TriggerEvaluator: condition no longer met
}

/**
 * Singleton managing the currently active Screen State.
 * Exposes a StateFlow for the active state that all surfaces
 * (home, lock, AOD) observe.
 */
@Singleton
class ScreenStateManager @Inject constructor(
    private val screenStateDao: ScreenStateDao,
) {

    private val _activeState = MutableStateFlow<ScreenStateEntity?>(null)
    val activeState: StateFlow<ScreenStateEntity?> = _activeState.asStateFlow()

    val allStates: Flow<List<ScreenStateEntity>> = screenStateDao.getAllScreenStates()

    /**
     * Activate a Screen State (automatic or manual trigger).
     */
    suspend fun activateState(stateId: String) {
        val state = screenStateDao.getScreenStateById(stateId) ?: return
        _activeState.value = state
        // TODO: Notify StateTransitionEngine to animate the transition
    }

    /**
     * Deactivate the current Screen State.
     */
    suspend fun deactivateState(reason: DeactivationReason) {
        val currentState = _activeState.value ?: return

        when (reason) {
            DeactivationReason.SUSPENDED -> {
                // TODO: Delegate to NavigationEngine.suspendScreenState()
            }
            DeactivationReason.MANUAL,
            DeactivationReason.CONDITION_LOST -> {
                // Full deactivation: remove from view
            }
        }

        _activeState.value = null
        // TODO: Notify StateTransitionEngine
    }
}
