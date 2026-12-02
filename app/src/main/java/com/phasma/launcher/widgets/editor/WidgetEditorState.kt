package com.phasma.launcher.widgets.editor

import com.google.gson.JsonElement
import com.phasma.launcher.widgets.JsonWidgetTokenNeeds
import com.phasma.launcher.widgets.TokenOrigins
import com.phasma.launcher.widgets.requiredTokenKeys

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

    /** The url or the headers changed since the last check: being read again. */
    CHECKING,
}

/** After a save: [label] for the message, [stateId] when the widget has a Screen State trigger. */
data class EditorSaved(val label: String, val stateId: String?)

/**
 * State of the widget editor (T-75). [typedTokens] are values typed for missing tokens: kept in
 * memory only, sent by « Tester », stored by « Enregistrer », never put in the draft nor the export.
 * They and [approvedTokens] belong to the origin of the draft's url: they are dropped when it
 * changes. [tokenNeeds] were read for the source [needsSource] ([sourceOf]).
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
    /** Number of this opening of the editor: results of another one are dropped. */
    val session: Long = 0,
    val needsSource: SourceKey? = null,
) {
    val open: Boolean get() = target != null

    /**
     * Tokens the draft refers to, with how each is handled: CHECKING while the needs read are not
     * those of the current url and headers, MISSING when the url has no valid origin.
     */
    val tokens: List<Pair<String, TokenStatus>>
        get() = WidgetDrafts.toConfig(draft).requiredTokenKeys().map { key ->
            key to when {
                needsSource != sourceOf(draft) -> TokenStatus.CHECKING
                tokenNeeds == null || key in tokenNeeds.missing -> TokenStatus.MISSING
                key in tokenNeeds.toConfirm -> TokenStatus.TO_CONFIRM
                else -> TokenStatus.STORED
            }
        }

    /**
     * The draft after an edit (errors of the last save are cleared). A new url or new headers
     * drop the test response (its paths may not exist in the new one); a new origin also drops
     * the typed tokens and the approvals, given for the previous one (CWE-200, CWE-863).
     */
    fun withDraft(next: WidgetDraft): WidgetEditorUi {
        val sourceChanged = sourceOf(draft) != sourceOf(next)
        val originChanged = TokenOrigins.of(draft.url.trim()) != TokenOrigins.of(next.url.trim())
        return copy(
            draft = next,
            errors = emptyList(),
            test = if (sourceChanged) ApiTest.Idle else test,
            expanded = if (sourceChanged) emptySet() else expanded,
            typedTokens = if (originChanged) emptyMap() else typedTokens,
            approvedTokens = if (originChanged) emptySet() else approvedTokens,
        )
    }

    /** Token needs read for [fromSource]; dropped if the url or headers changed meanwhile. */
    fun withTokenNeeds(fromSource: SourceKey, needs: JsonWidgetTokenNeeds?): WidgetEditorUi =
        if (fromSource != sourceOf(draft)) this else copy(tokenNeeds = needs, needsSource = fromSource)

    /** Result of a « Tester » started from [fromSession] on the source [fromSource] ([sourceOf]); dropped otherwise. */
    fun withTestResult(fromSession: Long, result: ApiTest, fromSource: SourceKey = sourceOf(draft)): WidgetEditorUi =
        if (fromSession != session || fromSource != sourceOf(draft)) this
        else copy(test = result, expanded = if (result is ApiTest.Loaded) emptySet() else expanded)

    /** Successful save started from [fromSession]; another opening of the editor is left alone. */
    fun withSaved(fromSession: Long, result: EditorSaved): WidgetEditorUi =
        if (fromSession != session) this else copy(saving = false, typedTokens = emptyMap(), saved = result)

    /** Failed save started from [fromSession]; another opening of the editor is left alone. */
    fun withSaveError(fromSession: Long, message: String): WidgetEditorUi =
        if (fromSession != session) this else copy(saving = false, errors = listOf(message))

    companion object {
        /** What the API call depends on: url and headers (not the fields nor the layout). */
        fun sourceOf(draft: WidgetDraft): SourceKey =
            WidgetDrafts.toConfig(draft).api.let { api -> SourceKey(api.url, api.headers.toList()) }
    }
}

/** What an API call depends on, compared structurally (never through a printed text). */
data class SourceKey(val url: String, val headers: List<Pair<String, String>>)
