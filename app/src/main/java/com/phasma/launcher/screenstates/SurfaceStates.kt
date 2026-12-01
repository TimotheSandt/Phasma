package com.phasma.launcher.screenstates

import com.phasma.launcher.core.data.entity.LockScreenSuspendBehavior

/**
 * Screen State shown by each surface (T-46 / T-49): null means the Default State.
 * The AOD follows the lock screen: the minimal AOD shows its name and compact widgets
 * (`ScreenStateAodWidgetSource`, T-60); the shared mode is not done (docs/GAPS.md).
 */
data class SurfaceStates(
    val home: ScreenState? = null,
    val lockScreen: ScreenState? = null,
    val aod: ScreenState? = null,
) {
    companion object {
        /**
         * Home: the active state. Lock screen: the active state; with none active, the most recently
         * suspended state (index -1) if it asks to stay on the lock screen
         * ([LockScreenSuspendBehavior.KEEP_SCREEN_STATE], spec 02 §3.3), otherwise the Default State.
         * [configs] are the stored states by id (a suspended state missing from it is ignored).
         */
        fun resolve(engine: EngineState, active: ScreenState?, configs: Map<String, ScreenState>): SurfaceStates {
            val home = active?.takeIf { engine.active?.stateId == it.id }
            val lock = home ?: engine.suspended.lastOrNull()
                ?.let { configs[it.stateId] }
                ?.takeIf { it.lockScreenOnSuspend == LockScreenSuspendBehavior.KEEP_SCREEN_STATE }
            return SurfaceStates(home = home, lockScreen = lock, aod = lock)
        }
    }
}
