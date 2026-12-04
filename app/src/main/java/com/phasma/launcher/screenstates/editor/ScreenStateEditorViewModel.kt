package com.phasma.launcher.screenstates.editor

import android.graphics.Bitmap
import com.phasma.launcher.core.calendar.CalendarEventSource
import com.phasma.launcher.core.theme.PhasmaThemeSettings
import com.phasma.launcher.core.theme.ThemeSettingsRepository
import com.phasma.launcher.wallpaper.WallpaperRepository
import com.phasma.launcher.core.calendar.CalendarInfo
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.screenstates.ScreenStateManager
import com.phasma.launcher.screenstates.ScreenStateRepository
import com.phasma.launcher.screenstates.StateTrial
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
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
    private val settings: StateEditorSettings,
    trial: StateTrial,
    themeSettings: ThemeSettingsRepository,
    wallpapers: WallpaperRepository,
) : ViewModel() {
    val editor = ScreenStateEditor(viewModelScope, repository, manager, catalog, trial = trial::start)

    /** Layout of the form (T-114, EE1 or EE3). */
    val formLayout: StateFlow<StateFormLayout> = settings.formLayout
        .stateIn(viewModelScope, SharingStarted.Eagerly, StateFormLayout.DEFAULT)

    /** List or day view of the states (T-114, EE2). */
    val listView: StateFlow<StateListView> = settings.listView
        .stateIn(viewModelScope, SharingStarted.Eagerly, StateListView.DEFAULT)

    /** Global look, for the live preview of a state (EE3): `forState` gives the state's own. */
    val theme: StateFlow<PhasmaThemeSettings> = themeSettings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, PhasmaThemeSettings())

    /** Wallpaper behind the live preview (EE3); null: a gradient. */
    val backdrop: StateFlow<Bitmap?> = wallpapers.activeBackdrop
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setFormLayout(layout: StateFormLayout) {
        viewModelScope.launch { settings.setFormLayout(layout) }
    }

    fun setListView(view: StateListView) {
        viewModelScope.launch { settings.setListView(view) }
    }

    /** Calendars of the phone for the agenda condition (T-103); empty without permission. */
    suspend fun calendars(): List<CalendarInfo> = calendar.calendars()
}
