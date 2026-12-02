package com.phasma.launcher.screenstates

import com.phasma.launcher.core.data.entity.DisplayMode
import com.phasma.launcher.core.data.entity.LockScreenSuspendBehavior
import com.phasma.launcher.core.data.entity.ScreenStateEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenStateModelTest {

    @Test
    fun `entity round trip keeps every field`() {
        val state = ScreenState(
            id = "f1", name = "F1",
            trigger = StateTrigger.Api(ApiCondition("w1", "status", "eq", "active")),
            priority = 3, displayMode = DisplayMode.OVERLAY_LEFT, wallpaperId = 7, accentColor = 0xFF00FF00,
            lockScreenOnSuspend = LockScreenSuspendBehavior.KEEP_SCREEN_STATE,
            widgetIds = listOf("w1", "w2"), pagesJson = """[{"p":1}]""",
        )
        assertEquals(state, ScreenState.fromEntity(state.toEntity()))
    }

    @Test
    fun `legacy row reads as a manual full-replace state`() {
        val state = ScreenState.fromEntity(ScreenStateEntity(id = "x", name = "X"))
        assertEquals(StateTrigger.Manual, state.trigger)
        assertEquals(DisplayMode.FULL_REPLACE, state.displayMode)
        assertEquals(0, state.priority)
        assertEquals(emptyList<String>(), state.widgetIds)
    }

    @Test
    fun `malformed widget list gives no widgets`() {
        for (json in listOf("{", "{}", "[1, {}, null]", "")) {
            assertEquals(json, emptyList<String>(), ScreenState.fromEntity(ScreenStateEntity(id = "x", name = "X", widgetsJson = json)).widgetIds)
        }
        assertEquals(listOf("a"), ScreenState.fromEntity(ScreenStateEntity(id = "x", name = "X", widgetsJson = """["a", 2]""")).widgetIds)
    }
}
