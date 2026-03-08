package com.phasma.launcher.screenstates

import com.phasma.launcher.lockscreen.LockScreenManager
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Animates transitions between Screen States and notifies
 * all display surfaces (home, lock screen, AOD).
 */
@Singleton
class StateTransitionEngine @Inject constructor(
    private val lockScreenManager: LockScreenManager,
    private val navigationEngine: NavigationEngine,
) {

    /**
     * Execute a Screen State activation transition.
     */
    suspend fun transitionToState(stateId: String) {
        // TODO: Animate transition (configurable: fade, slide, etc.)
        // TODO: Notify home screen (NavigationEngine)
        lockScreenManager.applyScreenState(stateId)
        // TODO: Notify AOD
    }

    /**
     * Execute a Screen State deactivation transition.
     */
    suspend fun transitionToDefault() {
        // TODO: Animate reverse transition
        lockScreenManager.applyScreenState(null)
        // TODO: Notify AOD to revert
    }

    /**
     * Handle suspension: apply lockScreenOnSuspend behavior.
     */
    suspend fun transitionToSuspended(stateId: String, keepOnLockScreen: Boolean) {
        if (keepOnLockScreen) {
            lockScreenManager.applyScreenState(stateId)
        } else {
            lockScreenManager.applyScreenState(null)
        }
    }
}
