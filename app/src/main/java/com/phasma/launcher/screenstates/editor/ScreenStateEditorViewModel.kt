package com.phasma.launcher.screenstates.editor

import com.phasma.launcher.core.calendar.CalendarEventSource
import com.phasma.launcher.core.calendar.CalendarInfo
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.screenstates.ScreenStateManager
import com.phasma.launcher.screenstates.ScreenStateRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** A JSON widget whose file has a `screenStateTrigger` with no Screen State yet (T-36 → editor). */
data class TriggerSuggestion(
    val widgetLabel: String,
    val form: ScreenStateForm,
)

/** What the editor shows: the list of states, or the form of one. */
sealed interface EditorPage {
    data object List : EditorPage

    /**
     * [errors] come from the last "Enregistrer"; [isNew] when the state is not saved yet.
     * [session] numbers each opening of a form: a save only closes the form it was started from.
     */
    data class Edit(
        val form: ScreenStateForm,
        val errors: Map<FormField, String> = emptyMap(),
        val isNew: Boolean,
        val session: Long = 0,
    ) : EditorPage
}

/** Screen State editor (v0.5): the [ScreenStateEditor] logic in the ViewModel's scope. */
@HiltViewModel
class ScreenStateEditorViewModel @Inject constructor(
    repository: ScreenStateRepository,
    manager: ScreenStateManager,
    catalog: JsonWidgetCatalogSource,
    private val calendar: CalendarEventSource,
) : ViewModel() {
    val editor = ScreenStateEditor(viewModelScope, repository, manager, catalog)

    /** Calendars of the phone for the agenda condition (T-103); empty without permission. */
    suspend fun calendars(): List<CalendarInfo> = calendar.calendars()
}
