package com.phasma.launcher.screenstates.editor

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.screenstates.DeactivationReason
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.ScreenStateManager
import com.phasma.launcher.screenstates.ScreenStateRepository
import com.phasma.launcher.screenstates.TransitionResult
import com.phasma.launcher.widgets.JsonWidgetConfigLoad
import com.phasma.launcher.widgets.JsonWidgetRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** A JSON widget whose file has a `screenStateTrigger` with no Screen State yet (T-36 → editor). */
data class TriggerSuggestion(
    val widgetLabel: String,
    val form: ScreenStateForm,
)

/** What the editor shows: the list of states, or the form of one. */
sealed interface EditorPage {
    data object List : EditorPage

    /** [errors] come from the last "Enregistrer"; [isNew] when the state is not saved yet. */
    data class Edit(
        val form: ScreenStateForm,
        val errors: Map<FormField, String> = emptyMap(),
        val isNew: Boolean,
    ) : EditorPage
}

/**
 * Screen State editor (v0.5): lists, creates, edits and deletes states, activates a manual one.
 * Validation and conversions are the pure [ScreenStateForms]; writes go through
 * [ScreenStateRepository] (the evaluator picks the changes up), activation through [ScreenStateManager].
 */
@HiltViewModel
class ScreenStateEditorViewModel @Inject constructor(
    private val repository: ScreenStateRepository,
    private val manager: ScreenStateManager,
    private val widgetDao: WidgetDao,
    private val jsonWidgets: JsonWidgetRepository,
) : ViewModel() {

    val states: StateFlow<List<ScreenState>> = repository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeId: StateFlow<String?> = manager.activeState.map { it?.id }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _widgets = MutableStateFlow<List<WidgetChoice>>(emptyList())

    /** JSON widgets of the home pages, with their fields: what a condition can read. */
    val widgets: StateFlow<List<WidgetChoice>> = _widgets.asStateFlow()

    private val triggers = MutableStateFlow<List<TriggerSuggestion>>(emptyList())

    /** Widgets whose `screenStateTrigger` has no state yet (hidden once a state has its id). */
    val suggestions: StateFlow<List<TriggerSuggestion>> = combine(triggers, states) { all, existing ->
        val ids = existing.mapTo(HashSet()) { it.id }
        all.filter { it.form.id !in ids }.distinctBy { it.form.id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _page = MutableStateFlow<EditorPage>(EditorPage.List)
    val page: StateFlow<EditorPage> = _page.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Reads the JSON widgets again (call when the editor opens: a widget may have been imported). */
    fun refreshWidgets() {
        viewModelScope.launch {
            val choices = mutableListOf<WidgetChoice>()
            val found = mutableListOf<TriggerSuggestion>()
            try {
                for (widget in widgetDao.getJsonWidgets()) {
                    val config = (jsonWidgets.loadConfig(widget) as? JsonWidgetConfigLoad.Loaded)?.config ?: continue
                    choices += WidgetChoice(
                        widgetId = widget.widgetId,
                        label = config.label,
                        fields = config.fields.map { FieldChoice(it.id, it.label.ifBlank { it.id }) },
                    )
                    config.screenStateTrigger?.let { t ->
                        found += TriggerSuggestion(
                            widgetLabel = config.label,
                            form = ScreenStateForms.fromWidgetTrigger(
                                t.stateId, widget.widgetId, t.condition.field, t.condition.operator, t.condition.value,
                            ),
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "JSON widgets not read", e)
                _messages.tryEmit("Widgets JSON illisibles : ${e.message}")
            }
            _widgets.value = choices.sortedBy { it.label.lowercase() }
            triggers.value = found
        }
    }

    fun newState() {
        _page.value = EditorPage.Edit(ScreenStateForm(), isNew = true)
    }

    fun edit(state: ScreenState) {
        val known = _widgets.value.mapTo(HashSet()) { it.widgetId }
        _page.value = EditorPage.Edit(ScreenStateForms.fromState(state, known), isNew = false)
    }

    fun openSuggestion(suggestion: TriggerSuggestion) {
        _page.value = EditorPage.Edit(suggestion.form, isNew = true)
    }

    /** Typing: the form changes, errors stay until the next save (they say what to fix). */
    fun update(form: ScreenStateForm) {
        val current = _page.value as? EditorPage.Edit ?: return
        _page.value = current.copy(form = form)
    }

    fun backToList() {
        _page.value = EditorPage.List
    }

    fun save() {
        val current = _page.value as? EditorPage.Edit ?: return
        when (val result = ScreenStateForms.validate(current.form, _widgets.value) { UUID.randomUUID().toString() }) {
            is FormResult.Invalid -> _page.value = current.copy(errors = result.errors)
            is FormResult.Valid -> viewModelScope.launch {
                try {
                    if (current.isNew && repository.get(result.state.id) != null) {
                        _page.value = current.copy(errors = mapOf(FormField.Name to "Un état avec l'identifiant « ${result.state.id} » existe déjà"))
                        return@launch
                    }
                    repository.save(result.state)
                    _page.value = EditorPage.List
                    _messages.tryEmit("État « ${result.state.name} » enregistré")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Screen State not saved", e)
                    _messages.tryEmit("Enregistrement impossible : ${e.message}")
                }
            }
        }
    }

    /** Deletes [state]; if it is the active one it is deactivated first. */
    fun delete(state: ScreenState) {
        viewModelScope.launch {
            try {
                if (manager.activeState.value?.id == state.id) manager.deactivate(DeactivationReason.STATE_REMOVED)
                repository.delete(state.id)
                _messages.tryEmit("État « ${state.name} » supprimé")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Screen State not deleted", e)
                _messages.tryEmit("Suppression impossible : ${e.message}")
            }
        }
    }

    /** "Activer maintenant": user activation (sticky until the user deactivates it). */
    fun activateNow(state: ScreenState) {
        viewModelScope.launch {
            val message = when (val result = manager.activate(state.id)) {
                is TransitionResult.Applied, TransitionResult.Unchanged -> "État « ${state.name} » activé"
                is TransitionResult.Rejected -> "Activation refusée (${result.reason})"
            }
            _messages.tryEmit(message)
        }
    }

    fun deactivate() {
        viewModelScope.launch { manager.deactivate(DeactivationReason.MANUAL) }
    }

    private companion object {
        const val TAG = "ScreenStateEditor"
    }
}
