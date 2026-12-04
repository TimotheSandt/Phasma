package com.phasma.launcher.launcher

import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.StateTrigger
import com.phasma.launcher.widgets.OfficialCategory
import com.phasma.launcher.widgets.OfficialWidgets

/**
 * What the active Screen State is about, for the widget stacks (T-113, AC2: « son ordre change
 * avec l'état actif »): the categories of the official widgets it shows or reads in its
 * conditions, and the agenda for a calendar trigger. Pure, tested on the JVM.
 */
object StackFocus {
    fun of(state: ScreenState?): Set<OfficialCategory> {
        if (state == null) return emptySet()
        val shown = state.widgetIds.mapNotNull { OfficialWidgets.kindOfId(it)?.category }
        return (shown + ofTrigger(state.trigger)).toSet()
    }

    private fun ofTrigger(trigger: StateTrigger): List<OfficialCategory> = when (trigger) {
        is StateTrigger.Calendar -> listOf(OfficialCategory.AGENDA)
        is StateTrigger.Api -> listOfNotNull(OfficialWidgets.kindOfId(trigger.condition.widgetId)?.category)
        is StateTrigger.Combined -> listOfNotNull(OfficialWidgets.kindOfId(trigger.condition.widgetId)?.category)
        is StateTrigger.Conditions -> trigger.parts.flatMap(::ofTrigger)
        StateTrigger.Manual, is StateTrigger.Scheduled, is StateTrigger.Invalid -> emptyList()
    }
}
