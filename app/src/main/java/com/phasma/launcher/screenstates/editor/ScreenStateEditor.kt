package com.phasma.launcher.screenstates.editor

import android.util.Log
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.screenstates.DeactivationReason
import com.phasma.launcher.screenstates.RejectionReason
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.ScreenStateManager
import com.phasma.launcher.screenstates.ScreenStateRepository
import com.phasma.launcher.screenstates.TransitionResult
import com.phasma.launcher.widgets.JsonWidgetConfigLoad
import com.phasma.launcher.widgets.JsonWidgetRepository
import com.phasma.launcher.widgets.FieldValueType
import com.phasma.launcher.widgets.OfficialWidgets
import com.phasma.launcher.widgets.WidgetValuesCodec
import com.phasma.launcher.widgets.official.OfficialFields
import com.phasma.launcher.widgets.official.OfficialSources
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** JSON widgets the editor can use, and the states their files propose. */
data class WidgetCatalog(
    val choices: List<WidgetChoice>,
    val suggestions: List<TriggerSuggestion>,
)

/** Reads the [WidgetCatalog] (replaced by a fake in tests). */
fun interface WidgetCatalogSource {
    suspend fun load(): WidgetCatalog
}

/** [WidgetCatalogSource] of the JSON widgets stored in Room and their copied files, and the official widgets (T-74). */
class JsonWidgetCatalogSource @Inject constructor(
    private val widgetDao: WidgetDao,
    private val jsonWidgets: JsonWidgetRepository,
) : WidgetCatalogSource {
    override suspend fun load(): WidgetCatalog {
        val choices = mutableListOf<WidgetChoice>()
        val found = mutableListOf<TriggerSuggestion>()
        for (widget in widgetDao.getJsonWidgets()) {
            val config = when (val load = jsonWidgets.loadConfig(widget)) {
                is JsonWidgetConfigLoad.Loaded -> load.config
                // An unreadable file does not mean the widget is gone: it stays listed (and kept in
                // the states that show it), without fields to build a condition on.
                is JsonWidgetConfigLoad.Failed -> {
                    choices += WidgetChoice(widget.widgetId, "Widget illisible (${widget.widgetId})", emptyList())
                    continue
                }
            }
            val current = try {
                jsonWidgets.observeData(widget.widgetId).first()?.let { WidgetValuesCodec.decode(it.valuesJson) }.orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyMap()
            }
            choices += WidgetChoice(
                widgetId = widget.widgetId,
                label = config.label,
                // T-101: the kind of each field is guessed from its current value (true/false, number…).
                fields = config.fields.map { f -> FieldChoice(f.id, f.label.ifBlank { f.id }, FieldValueType.infer(current[f.id])) },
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
        // T-99: official widgets publish fields (OfficialDataRefresher), offered to conditions too.
        for (widget in widgetDao.getOfficialWidgets()) {
            val kind = OfficialWidgets.kindOf(widget) ?: continue
            choices += WidgetChoice(widget.widgetId, kind.label, OfficialFields.fieldsFor(kind).map { FieldChoice(it.id, it.label, it.type) })
        }
        // T-124: the same fields without placing a widget (battery, weather here, agenda…).
        for ((kind, label) in OfficialSources.all) {
            choices += WidgetChoice(
                OfficialSources.idFor(kind),
                "$label (sans widget)",
                OfficialFields.fieldsFor(kind).map { FieldChoice(it.id, it.label, it.type) },
            )
        }
        return WidgetCatalog(choices.sortedBy { it.label.lowercase() }, found)
    }
}

/**
 * Screen State editor logic (v0.5), run in [scope] (the ViewModel's): lists, creates, edits and
 * deletes states, activates a manual one. Validation and conversions are the pure [ScreenStateForms];
 * writes go through [ScreenStateRepository] (the evaluator picks the changes up), activation through
 * [ScreenStateManager].
 */
class ScreenStateEditor(
    private val scope: CoroutineScope,
    private val repository: ScreenStateRepository,
    private val manager: ScreenStateManager,
    private val catalog: WidgetCatalogSource,
    /** Starts the 30 s trial of a state (T-114, EE1: `StateTrial.start`); null: no trial. */
    private val trial: (suspend (String) -> TransitionResult)? = null,
    /** Warning log (android.util.Log by default; JVM tests pass their own). */
    private val warn: (String, Throwable) -> Unit = { message, e -> Log.w(TAG, message, e) },
) {

    val states: StateFlow<List<ScreenState>> = repository.observeAll()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeId: StateFlow<String?> = manager.activeState.map { it?.id }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null while [refreshWidgets] reads them: nothing is opened for editing meanwhile. */
    private val loadedWidgets = MutableStateFlow<List<WidgetChoice>?>(null)

    /** JSON widgets of the home pages, with their fields: what a condition can read. */
    val widgets: StateFlow<List<WidgetChoice>> = loadedWidgets.map { it.orEmpty() }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _widgets: List<WidgetChoice> get() = loadedWidgets.value.orEmpty()

    private val triggers = MutableStateFlow<List<TriggerSuggestion>>(emptyList())

    /** Widgets whose `screenStateTrigger` has no state yet (hidden once a state has its id). */
    val suggestions: StateFlow<List<TriggerSuggestion>> = combine(triggers, states) { all, existing ->
        val ids = existing.mapTo(HashSet()) { it.id }
        all.filter { it.form.id !in ids }.distinctBy { it.form.id }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _page = MutableStateFlow<EditorPage>(EditorPage.List)
    val page: StateFlow<EditorPage> = _page.asStateFlow()

    private val _saving = MutableStateFlow(false)

    /** A save is running: « Enregistrer » is disabled and a second press does nothing. */
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Reads the JSON widgets again (call when the editor opens: a widget may have been imported). */
    fun refreshWidgets() {
        loadedWidgets.value = null
        loadFailed.value = false
        scope.launch {
            try {
                val loaded = catalog.load()
                triggers.value = loaded.suggestions
                loadedWidgets.value = loaded.choices
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                warn("JSON widgets not read", e)
                _messages.tryEmit("Widgets JSON illisibles : ${e.message}")
                loadedWidgets.value = null
                loadFailed.value = true
            }
        }
    }

    /** The last [refreshWidgets] failed: editing keeps every widget of a state as it is. */
    private val loadFailed = MutableStateFlow(false)

    /**
     * Widgets [ScreenStateForms.validate] keeps. While they cannot be read, those of the form are
     * kept as they are (without fields: a condition on one of them is refused until they are read).
     */
    private fun widgetsForSave(form: ScreenStateForm): List<WidgetChoice> {
        val known = _widgets
        if (!loadFailed.value) return known
        val knownIds = known.mapTo(HashSet()) { it.widgetId }
        return known + form.widgetIds.filterNot { it in knownIds }.map { WidgetChoice(it, it, emptyList()) }
    }

    fun newState() {
        _page.value = EditorPage.Edit(ScreenStateForm(), isNew = true, session = nextSession())
    }

    /**
     * Opens [state] once the widgets are read: before that, its widgets would look removed and be
     * dropped from the form. If they could not be read, the form keeps them all.
     */
    fun edit(state: ScreenState) {
        scope.launch {
            val known = combine(loadedWidgets, loadFailed) { list, failed ->
                list?.mapTo(HashSet()) { it.widgetId } ?: if (failed) state.widgetIds.toSet() else null
            }.filterNotNull().first()
            _page.value = EditorPage.Edit(ScreenStateForms.fromState(state, known), isNew = false, session = nextSession())
        }
    }

    fun openSuggestion(suggestion: TriggerSuggestion) {
        _page.value = EditorPage.Edit(suggestion.form, isNew = true, session = nextSession())
    }

    /** Typing: the form changes, errors stay until the next save (they say what to fix). */
    fun update(form: ScreenStateForm) {
        val current = _page.value as? EditorPage.Edit ?: return
        _page.value = current.copy(form = form)
    }

    fun backToList() {
        _page.value = EditorPage.List
    }

    /** True when « Essayer » can be offered. */
    val canTry: Boolean get() = trial != null

    private val _trialStarted = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** A trial started (id of the state): the editor closes so the state can be seen. */
    val trialStarted: SharedFlow<String> = _trialStarted.asSharedFlow()

    /** Shows [state] for 30 s (T-114, EE1), then what was shown before comes back. */
    fun tryOut(state: ScreenState) {
        scope.launch { runTrial(state) }
    }

    private suspend fun runTrial(state: ScreenState) {
        val start = trial ?: return
        try {
            when (val result = start(state.id)) {
                is TransitionResult.Rejected -> _messages.tryEmit(
                    if (result.reason == RejectionReason.ALREADY_ACTIVE) "« ${state.name} » est déjà affiché" else "Essai refusé (${result.reason})",
                )
                else -> {
                    _messages.tryEmit("Essai de « ${state.name} » pendant 30 s")
                    _trialStarted.tryEmit(state.id)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            warn("Screen State trial not started", e)
            _messages.tryEmit("Essai impossible : ${e.message}")
        }
    }

    /** Saves the form; with [thenTry], the saved state is then tried for 30 s (EE1). */
    fun save(thenTry: Boolean = false) {
        val current = _page.value as? EditorPage.Edit ?: return
        if (!_saving.compareAndSet(expect = false, update = true)) return
        when (val result = ScreenStateForms.validate(current.form, widgetsForSave(current.form)) { UUID.randomUUID().toString() }) {
            is FormResult.Invalid -> {
                _page.value = current.copy(errors = result.errors)
                _saving.value = false
            }
            is FormResult.Valid -> scope.launch {
                try {
                    if (current.isNew && repository.get(result.state.id) != null) {
                        val error = mapOf<FormField, String>(FormField.Name to "Un état avec l'identifiant « ${result.state.id} » existe déjà")
                        updateIfStillShown(current.session) { it.copy(errors = error) }
                        return@launch
                    }
                    repository.save(result.state)
                    updateIfStillShown(current.session) { EditorPage.List }
                    _messages.tryEmit("État « ${result.state.name} » enregistré")
                    if (thenTry) runTrial(result.state)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    warn("Screen State not saved", e)
                    _messages.tryEmit("Enregistrement impossible : ${e.message}")
                } finally {
                    _saving.value = false
                }
            }
        }
    }

    /** Deletes [state]; if it is the active one it is deactivated first. */
    fun delete(state: ScreenState) {
        scope.launch {
            try {
                if (manager.activeState.value?.id == state.id) manager.deactivate(DeactivationReason.STATE_REMOVED)
                repository.delete(state.id)
                _messages.tryEmit("État « ${state.name} » supprimé")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                warn("Screen State not deleted", e)
                _messages.tryEmit("Suppression impossible : ${e.message}")
            }
        }
    }

    /** "Activer maintenant": user activation (sticky until the user deactivates it). */
    fun activateNow(state: ScreenState) {
        scope.launch {
            val message = try {
                when (val result = manager.activate(state.id)) {
                    is TransitionResult.Applied, TransitionResult.Unchanged -> "État « ${state.name} » activé"
                    is TransitionResult.Rejected -> "Activation refusée (${result.reason})"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                warn("Screen State not activated", e)
                "Activation impossible : ${e.message}"
            }
            _messages.tryEmit(message)
        }
    }

    fun deactivate() {
        scope.launch {
            try {
                manager.deactivate(DeactivationReason.MANUAL)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                warn("Screen State not deactivated", e)
                _messages.tryEmit("Désactivation impossible : ${e.message}")
            }
        }
    }

    private var sessions = 0L

    private fun nextSession(): Long = synchronized(this) { ++sessions }

    /** Replaces the page only if the form of [session] is still the one shown. */
    private fun updateIfStillShown(session: Long, change: (EditorPage.Edit) -> EditorPage) {
        _page.update { page -> if (page is EditorPage.Edit && page.session == session) change(page) else page }
    }

    private companion object {
        const val TAG = "ScreenStateEditor"
    }
}
