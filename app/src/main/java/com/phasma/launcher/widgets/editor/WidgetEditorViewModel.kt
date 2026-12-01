package com.phasma.launcher.widgets.editor

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonElement
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.widgets.ApiPollingManager
import com.phasma.launcher.widgets.HomeGridSize
import com.phasma.launcher.widgets.JsonPathExtractor
import com.phasma.launcher.widgets.JsonWidgetCheck
import com.phasma.launcher.widgets.JsonWidgetConfigLoad
import com.phasma.launcher.widgets.JsonWidgetImporter
import com.phasma.launcher.widgets.JsonWidgetParser
import com.phasma.launcher.widgets.JsonWidgetRepository
import com.phasma.launcher.widgets.JsonWidgetTokenNeeds
import com.phasma.launcher.widgets.NoRoomForWidgetException
import com.phasma.launcher.widgets.WidgetDataFetcher
import com.phasma.launcher.widgets.requiredTokenKeys
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** What the editor creates or modifies. */
sealed interface EditorTarget {
    /** A new widget, placed on home page [pageIndex]. */
    data class New(val pageIndex: Int) : EditorTarget

    /** The saved JSON widget [widgetId]: its config is replaced, its id and place are kept. */
    data class Existing(val widgetId: String) : EditorTarget
}

/** Result of the « Tester » button. */
sealed interface ApiTest {
    data object Idle : ApiTest
    data object Running : ApiTest

    /** [root] is the parsed response, [at] the time of the call (epoch ms). */
    data class Loaded(val root: JsonElement, val at: Long) : ApiTest
    data class Failed(val message: String) : ApiTest
}

/** How a token the widget needs is handled at its origin. */
enum class TokenStatus {
    /** Stored and bound to this origin: nothing to do. */
    STORED,

    /** Stored for other origins only: the user must allow it for this one. */
    TO_CONFIRM,

    /** Not stored (or never bound): the user types its value, masked. */
    MISSING,
}

/** After a save: [label] for the message, [stateId] when the widget has a Screen State trigger. */
data class EditorSaved(val label: String, val stateId: String?)

/**
 * State of the widget editor (T-75). [typedTokens] are values typed for missing tokens: kept in
 * memory only, sent by « Tester », stored by « Enregistrer », never put in the draft nor the export.
 */
data class WidgetEditorUi(
    val target: EditorTarget? = null,
    val loading: Boolean = false,
    val draft: WidgetDraft = WidgetDraft(),
    val tokenNeeds: JsonWidgetTokenNeeds? = null,
    val typedTokens: Map<String, String> = emptyMap(),
    val approvedTokens: Set<String> = emptySet(),
    val test: ApiTest = ApiTest.Idle,
    val expanded: Set<List<PathStep>> = emptySet(),
    val errors: List<String> = emptyList(),
    val saving: Boolean = false,
    val saved: EditorSaved? = null,
) {
    val open: Boolean get() = target != null

    /** Tokens the draft refers to, with how each is handled (MISSING until the origin is known). */
    val tokens: List<Pair<String, TokenStatus>>
        get() = WidgetDrafts.toConfig(draft).requiredTokenKeys().map { key ->
            key to when {
                tokenNeeds == null || key in tokenNeeds.missing -> TokenStatus.MISSING
                key in tokenNeeds.toConfirm -> TokenStatus.TO_CONFIRM
                else -> TokenStatus.STORED
            }
        }
}

/**
 * Widget editor (T-75): builds a JSON widget (schema v1) without writing JSON, then saves it
 * through the import flow ([JsonWidgetImporter]): file in `filesDir/widgets/`, [WidgetType.JSON]
 * row, place on the grid, immediate refresh. A saved widget can be opened again and modified.
 */
@HiltViewModel
class WidgetEditorViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val importer: JsonWidgetImporter,
    private val fetcher: WidgetDataFetcher,
    private val parser: JsonWidgetParser,
    private val widgetDao: WidgetDao,
    private val repository: JsonWidgetRepository,
    private val pollingManager: ApiPollingManager,
    private val gridSize: HomeGridSize,
) : ViewModel() {

    private val _ui = MutableStateFlow(WidgetEditorUi())
    val ui: StateFlow<WidgetEditorUi> = _ui.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)

    /** Messages shown once (Toast). */
    val messages: Flow<String> = _messages.receiveAsFlow()

    private val _exports = Channel<File>(Channel.BUFFERED)

    /** Exported files to share, each once. */
    val exports: Flow<File> = _exports.receiveAsFlow()

    private var needsJob: Job? = null
    private var testJob: Job? = null

    fun openNew(pageIndex: Int) {
        reset(WidgetEditorUi(target = EditorTarget.New(pageIndex)))
    }

    fun openExisting(widgetId: String) {
        reset(WidgetEditorUi(target = EditorTarget.Existing(widgetId), loading = true))
        viewModelScope.launch {
            val entity = try {
                widgetDao.getById(widgetId)?.takeIf { it.type == WidgetType.JSON }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Reading widget $widgetId failed", e)
                null
            }
            val load = entity?.let { repository.loadConfig(it) }
            if (load !is JsonWidgetConfigLoad.Loaded) {
                val reason = (load as? JsonWidgetConfigLoad.Failed)?.message ?: "widget introuvable"
                _messages.trySend("Impossible d'ouvrir ce widget : $reason")
                close()
                return@launch
            }
            if (_ui.value.target != EditorTarget.Existing(widgetId)) return@launch
            _ui.update { it.copy(loading = false, draft = WidgetDrafts.fromConfig(load.config)) }
            refreshTokenNeeds(immediately = true)
        }
    }

    fun close() {
        reset(WidgetEditorUi())
    }

    private fun reset(state: WidgetEditorUi) {
        needsJob?.cancel()
        testJob?.cancel()
        _ui.value = state
    }

    /** Applies [change] to the draft; the token needs are read again when the API part changed. */
    fun updateDraft(change: (WidgetDraft) -> WidgetDraft) {
        val before = _ui.value.draft
        _ui.update { it.copy(draft = change(it.draft), errors = emptyList()) }
        val after = _ui.value.draft
        if (before.url != after.url || before.headers != after.headers) refreshTokenNeeds(immediately = false)
    }

    fun typeToken(key: String, value: String) {
        _ui.update { it.copy(typedTokens = it.typedTokens + (key to value)) }
    }

    fun approveToken(key: String, approved: Boolean) {
        _ui.update { it.copy(approvedTokens = if (approved) it.approvedTokens + key else it.approvedTokens - key) }
    }

    fun toggle(steps: List<PathStep>) {
        _ui.update { it.copy(expanded = if (steps in it.expanded) it.expanded - setOf(steps) else it.expanded + setOf(steps)) }
    }

    fun addField(steps: List<PathStep>) = updateDraft { WidgetDrafts.addField(it, steps) }

    /** Token needs at the url's origin, read off the main thread ([immediately] or after a short pause in typing). */
    private fun refreshTokenNeeds(immediately: Boolean) {
        needsJob?.cancel()
        needsJob = viewModelScope.launch {
            if (!immediately) delay(NEEDS_DEBOUNCE_MS)
            val config = WidgetDrafts.toConfig(_ui.value.draft)
            val needs = try {
                importer.tokenNeedsFor(config)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Token needs not read", e)
                null
            }
            _ui.update { it.copy(tokenNeeds = needs) }
        }
    }

    /** « Tester »: one GET call through [WidgetDataFetcher.fetchBody], off the main thread; the response becomes the tree. */
    fun test() {
        val state = _ui.value
        testJob?.cancel()
        _ui.update { it.copy(test = ApiTest.Running, errors = emptyList()) }
        testJob = viewModelScope.launch {
            val config = WidgetDrafts.toConfig(state.draft)
            val result = when (val body = fetcher.fetchBody(config, state.typedTokens, state.approvedTokens)) {
                is WidgetDataFetcher.BodyResult.Failure -> ApiTest.Failed(body.message)
                is WidgetDataFetcher.BodyResult.Body -> try {
                    val root = withContext(Dispatchers.Default) { JsonPathExtractor.parseJson(body.text) }
                    ApiTest.Loaded(root, System.currentTimeMillis())
                } catch (e: IllegalArgumentException) {
                    ApiTest.Failed("La réponse n'est pas du JSON valide")
                }
            }
            _ui.update { it.copy(test = result, expanded = if (result is ApiTest.Loaded) emptySet() else it.expanded) }
        }
    }

    /** Builds the file and saves it: a new widget is imported and placed, an existing one gets its config replaced. */
    fun save() {
        val state = _ui.value
        val target = state.target ?: return
        if (state.saving) return
        val build = WidgetDrafts.build(state.draft, parser)
        if (build is DraftBuild.Invalid) {
            _ui.update { it.copy(errors = build.errors) }
            return
        }
        build as DraftBuild.Valid
        _ui.update { it.copy(saving = true, errors = emptyList()) }
        viewModelScope.launch {
            val error: String? = try {
                when (val check = importer.check(build.json)) {
                    is JsonWidgetCheck.Invalid -> check.message
                    is JsonWidgetCheck.Ready -> {
                        val missing = check.missingTokens.filter { state.typedTokens[it].isNullOrBlank() }
                        val notApproved = check.tokensToConfirm.filter { it !in state.approvedTokens }
                        when {
                            missing.isNotEmpty() -> "Saisissez la valeur de : ${missing.joinToString()}"
                            notApproved.isNotEmpty() -> "Autorisez ou retirez : ${notApproved.joinToString()}"
                            else -> {
                                commit(target, check, state)
                                null
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: NoRoomForWidgetException) {
                e.message.orEmpty()
            } catch (e: Exception) {
                Log.e(TAG, "Saving the widget failed", e)
                "Enregistrement impossible : ${e.message}"
            }
            if (error != null) {
                _ui.update { it.copy(saving = false, errors = listOf(error)) }
                return@launch
            }
            requestFirstData()
            _ui.update {
                it.copy(
                    saving = false,
                    typedTokens = emptyMap(),
                    saved = EditorSaved(build.config.label, build.config.screenStateTrigger?.stateId),
                )
            }
        }
    }

    private suspend fun commit(target: EditorTarget, ready: JsonWidgetCheck.Ready, state: WidgetEditorUi) {
        val tokens = state.typedTokens.filterKeys { it in ready.missingTokens }
        val dir = File(context.filesDir, "widgets")
        when (target) {
            is EditorTarget.New -> importer.commit(
                ready, tokens, dir, JsonWidgetImporter.homePageId(target.pageIndex), gridSize.current(), state.approvedTokens,
            )
            is EditorTarget.Existing -> importer.replace(target.widgetId, ready, tokens, dir, state.approvedTokens)
        }
    }

    /**
     * Writes the file of the draft to the cache (`widget-export/`) and hands it to [exports] to be
     * shared. The draft holds no token value, so neither does the file.
     */
    fun export() {
        val build = WidgetDrafts.build(_ui.value.draft, parser)
        if (build is DraftBuild.Invalid) {
            _ui.update { it.copy(errors = build.errors) }
            return
        }
        build as DraftBuild.Valid
        val name = WidgetDrafts.exportFileName(_ui.value.draft)
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, EXPORT_DIR).apply { mkdirs() }
                    File(dir, name).apply { writeText(build.json) }
                }
                _exports.trySend(file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Export failed", e)
                _messages.trySend("Export impossible : ${e.message}")
            }
        }
    }

    private fun requestFirstData() {
        try {
            pollingManager.refreshNow()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Immediate refresh not scheduled", e)
        }
    }

    companion object {
        private const val TAG = "WidgetEditor"
        private const val NEEDS_DEBOUNCE_MS = 400L

        /** Folder of `cacheDir` shared through the FileProvider (`res/xml/widget_export_paths.xml`). */
        const val EXPORT_DIR = "widget-export"
    }
}
