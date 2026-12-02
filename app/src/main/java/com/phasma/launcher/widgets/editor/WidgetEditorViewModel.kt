package com.phasma.launcher.widgets.editor

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import com.phasma.launcher.widgets.NoRoomForWidgetException
import com.phasma.launcher.widgets.TokenOrigins
import com.phasma.launcher.widgets.WidgetDataFetcher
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
import java.util.UUID
import javax.inject.Inject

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

    private var sessions = 0L
    private var needsJob: Job? = null
    private var testJob: Job? = null

    fun openNew(pageIndex: Int) {
        reset(WidgetEditorUi(target = EditorTarget.New(pageIndex)))
        refreshTokenNeeds(immediately = true)
    }

    fun openExisting(widgetId: String) {
        reset(WidgetEditorUi(target = EditorTarget.Existing(widgetId), loading = true))
        val session = _ui.value.session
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
            // Another opening (or a close) happened meanwhile: this read is not for it.
            if (_ui.value.session != session) return@launch
            if (load !is JsonWidgetConfigLoad.Loaded) {
                val reason = (load as? JsonWidgetConfigLoad.Failed)?.message ?: "widget introuvable"
                _messages.trySend("Impossible d'ouvrir ce widget : $reason")
                close()
                return@launch
            }
            _ui.update { if (it.session != session) it else it.copy(loading = false, draft = WidgetDrafts.fromConfig(load.config)) }
            refreshTokenNeeds(immediately = true)
        }
    }

    fun close() {
        reset(WidgetEditorUi())
    }

    private fun reset(state: WidgetEditorUi) {
        needsJob?.cancel()
        testJob?.cancel()
        _ui.value = state.copy(session = ++sessions)
    }

    /** Applies [change] to the draft; the token needs are read again when the API part changed. */
    fun updateDraft(change: (WidgetDraft) -> WidgetDraft) {
        val before = _ui.value.draft
        _ui.update { it.withDraft(change(it.draft)) }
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
            val draft = _ui.value.draft
            val config = WidgetDrafts.toConfig(draft)
            val needs = try {
                importer.tokenNeedsFor(config)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Token needs not read", e)
                null
            }
            _ui.update { it.withTokenNeeds(WidgetEditorUi.sourceOf(draft), needs) }
        }
    }

    /** « Tester »: one GET call through [WidgetDataFetcher.fetchBody], off the main thread; the response becomes the tree. */
    fun test() {
        val state = _ui.value
        val session = state.session
        testJob?.cancel()
        _ui.update { it.copy(test = ApiTest.Running, errors = emptyList()) }
        testJob = viewModelScope.launch {
            val config = WidgetDrafts.toConfig(state.draft)
            val result = when (val body = fetcher.fetchBody(
                config,
                state.typedTokens,
                state.approvedTokens,
                // Typed values and approvals were given for the draft's origin (dropped when it changes).
                inputsOrigin = TokenOrigins.of(state.draft.url.trim()).orEmpty(),
            )) {
                is WidgetDataFetcher.BodyResult.Failure -> ApiTest.Failed(body.message)
                is WidgetDataFetcher.BodyResult.Body -> try {
                    val root = withContext(Dispatchers.Default) { JsonPathExtractor.parseJson(body.text) }
                    ApiTest.Loaded(root, System.currentTimeMillis())
                } catch (e: IllegalArgumentException) {
                    ApiTest.Failed("La réponse n'est pas du JSON valide")
                }
            }
            _ui.update { it.withTestResult(session, result, WidgetEditorUi.sourceOf(state.draft)) }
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
        val session = state.session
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
                _ui.update { it.withSaveError(session, error) }
                return@launch
            }
            requestFirstData()
            _ui.update { it.withSaved(session, EditorSaved(build.config.label, build.config.screenStateTrigger?.stateId)) }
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
        val draft = _ui.value.draft
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val root = File(context.cacheDir, EXPORT_DIR)
                    removeOldExports(root, System.currentTimeMillis())
                    // One folder per export: a file already shared is never overwritten.
                    val file = WidgetDrafts.exportFile(root, draft, UUID.randomUUID().toString())
                    file.parentFile?.mkdirs()
                    file.apply { writeText(build.json) }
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

    /** Exports older than a day: the app that received them has had time to read them. */
    private fun removeOldExports(root: File, now: Long) {
        root.listFiles()?.filter { it.isDirectory && now - it.lastModified() > EXPORT_KEEP_MS }
            ?.forEach { it.deleteRecursively() }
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
        private const val EXPORT_KEEP_MS = 24L * 60 * 60 * 1000
    }
}
