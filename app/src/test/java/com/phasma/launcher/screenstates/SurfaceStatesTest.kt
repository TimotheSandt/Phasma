package com.phasma.launcher.screenstates

import com.phasma.launcher.core.data.entity.LockScreenSuspendBehavior.KEEP_SCREEN_STATE
import com.phasma.launcher.core.data.entity.LockScreenSuspendBehavior.REVERT_TO_DEFAULT
import org.junit.Assert.assertEquals
import org.junit.Test

class SurfaceStatesTest {

    private val f1 = ScreenState(id = "f1", name = "F1", lockScreenOnSuspend = KEEP_SCREEN_STATE)
    private val bourse = ScreenState(id = "bourse", name = "Bourse", lockScreenOnSuspend = REVERT_TO_DEFAULT)
    private val configs = listOf(f1, bourse).associateBy { it.id }
    private fun active(id: String) = ActiveScreenState(id, ActivationSource.USER, endsWithEvent = false, activatedAt = 0)
    private fun suspended(vararg ids: String) = ids.map { SuspendedScreenState(it, 0, eventStillActive = true) }

    @Test
    fun `nothing active and nothing suspended shows the Default State everywhere`() {
        assertEquals(SurfaceStates(), SurfaceStates.resolve(EngineState(), null, configs))
    }

    @Test
    fun `the active state is on the home, the lock screen and the AOD`() {
        val surfaces = SurfaceStates.resolve(EngineState(active = active("bourse"), suspended = suspended("f1")), bourse, configs)
        assertEquals(SurfaceStates(home = bourse, lockScreen = bourse, aod = bourse), surfaces)
    }

    @Test
    fun `a suspended state stays on the lock screen only if it asks to`() {
        // f1 (KEEP) is the most recent suspension: kept on the lock screen, not on the home.
        assertEquals(
            SurfaceStates(home = null, lockScreen = f1, aod = f1),
            SurfaceStates.resolve(EngineState(suspended = suspended("bourse", "f1")), null, configs),
        )
        // bourse (REVERT) is the most recent: back to the Default State.
        assertEquals(SurfaceStates(), SurfaceStates.resolve(EngineState(suspended = suspended("f1", "bourse")), null, configs))
        // A suspended state that is no longer configured is ignored.
        assertEquals(SurfaceStates(), SurfaceStates.resolve(EngineState(suspended = suspended("gone")), null, configs))
    }

    @Test
    fun `an active configuration that does not match the engine is not shown`() {
        assertEquals(SurfaceStates(), SurfaceStates.resolve(EngineState(), f1, configs))
    }
}
