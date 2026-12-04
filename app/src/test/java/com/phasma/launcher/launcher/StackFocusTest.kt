package com.phasma.launcher.launcher

import com.phasma.launcher.screenstates.ApiCondition
import com.phasma.launcher.screenstates.CalendarCondition
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.StateTrigger
import com.phasma.launcher.widgets.OfficialCategory
import org.junit.Assert.assertEquals
import org.junit.Test

/** T-113, AC2: what the active state puts first in a widget stack. */
class StackFocusTest {

    @Test
    fun `no state, no focus`() {
        assertEquals(emptySet<OfficialCategory>(), StackFocus.of(null))
        assertEquals(emptySet<OfficialCategory>(), StackFocus.of(ScreenState("s", "Calme")))
    }

    @Test
    fun `the state's official widgets and its conditions give the categories`() {
        val race = ScreenState(
            id = "race",
            name = "Course",
            widgetIds = listOf("official-f1tv-timing-1a2b3c4d", "json-abc", "official-weather-9z"),
            trigger = StateTrigger.Conditions(
                all = false,
                parts = listOf(
                    StateTrigger.Calendar(CalendarCondition("GP")),
                    StateTrigger.Api(ApiCondition("official-steps-77", "steps", ">", "1000")),
                ),
            ),
        )
        assertEquals(
            setOf(OfficialCategory.F1, OfficialCategory.WEATHER, OfficialCategory.AGENDA, OfficialCategory.HEALTH),
            StackFocus.of(race),
        )
    }
}
