package com.phasma.launcher.widgets.editor

import com.google.gson.GsonBuilder
import com.phasma.launcher.widgets.ApiConfig
import com.phasma.launcher.widgets.ApiWidgetConfig
import com.phasma.launcher.widgets.FieldConfig
import com.phasma.launcher.widgets.FieldStyle
import com.phasma.launcher.widgets.JsonWidgetDisplay
import com.phasma.launcher.widgets.JsonWidgetParser
import com.phasma.launcher.widgets.LayoutConfig
import com.phasma.launcher.widgets.ScreenStateTrigger
import com.phasma.launcher.widgets.TokenOrigins
import com.phasma.launcher.widgets.TokenPlaceholders
import com.phasma.launcher.widgets.TriggerCondition
import java.text.Normalizer
import java.util.Locale

/**
 * One header of the API call. [tokenKey] null: plain header, sent as [value]. Otherwise a secret
 * header: [value] is the visible prefix (e.g. `Bearer `) and the file holds `value{{tokenKey}}`;
 * the secret itself is typed masked and stored by `TokenRepository`, never in the draft.
 */
data class HeaderDraft(
    val name: String,
    val value: String = "",
    val tokenKey: String? = null,
)

/** One field of the widget: [jsonPath] picked in the response tree, its style and its layouts. */
data class FieldDraft(
    val id: String,
    val jsonPath: String,
    val label: String,
    val fontSize: Int = JsonWidgetDisplay.DEFAULT_FONT_SIZE_SP,
    val color: String = WidgetDrafts.PALETTE.first(),
    val bold: Boolean = false,
    val inFull: Boolean = true,
    val inCompact: Boolean = false,
)

/** Optional `screenStateTrigger`: [fieldId] is a field of the draft, [operator] `eq` / `gt` / `lt` / `contains`. */
data class TriggerDraft(
    val stateId: String,
    val fieldId: String,
    val operator: String = "eq",
    val value: String = "",
)

/**
 * What the widget editor edits (T-75). Holds no token value: an export of it cannot carry one.
 * [configId], [eventIntervalSec], [webSocketUrl] and [dsl] (T-76) are kept from an opened file (not edited).
 */
data class WidgetDraft(
    val configId: String? = null,
    val name: String = "",
    val url: String = "",
    val headers: List<HeaderDraft> = emptyList(),
    val fields: List<FieldDraft> = emptyList(),
    val pollingIntervalSec: Int = WidgetDrafts.DEFAULT_INTERVAL_SEC,
    val eventIntervalSec: Int? = null,
    val webSocketUrl: String? = null,
    val trigger: TriggerDraft? = null,
    val dsl: String? = null,
)

/** Result of [WidgetDrafts.build]. */
sealed interface DraftBuild {
    /** [json] is a schema v1 file accepted by [JsonWidgetParser], which read it as [config]. */
    data class Valid(val json: String, val config: ApiWidgetConfig) : DraftBuild

    /** Messages for the user, in French. */
    data class Invalid(val errors: List<String>) : DraftBuild
}

/** Pure rules of the widget editor (T-75): draft ↔ schema v1 file. */
object WidgetDrafts {

    /** Small palette offered for the text colour (white first: the default of the card). */
    val PALETTE = listOf("#FFFFFF", "#B0BEC5", "#FFD54F", "#FF8A65", "#E57373", "#81C784", "#64B5F6", "#BA68C8")

    val FONT_SIZES = listOf(12, 14, 18, 24, 32)

    /** Refresh intervals offered, in seconds. */
    val INTERVALS = listOf(60, 300, 900, 1800, 3600)
    const val DEFAULT_INTERVAL_SEC = 900

    val OPERATORS = listOf("eq", "gt", "lt", "contains")

    private val SECRET_HEADER = Regex("""^(.*)\{\{(\w+)\}\}$""", RegexOption.DOT_MATCHES_ALL)
    private val AUTH_SCHEME = Regex("""^\s*(Bearer|Token|Basic|Bot|ApiKey)\s""", RegexOption.IGNORE_CASE)

    /** Prefix of a secret header: empty, or a known scheme and a space (`Bearer `), never a value. */
    private val SECRET_PREFIX = Regex("""^((Bearer|Token|Basic|Bot|ApiKey) )?$""", RegexOption.IGNORE_CASE)
    private val HEADER_NAME = Regex("""[!#$%&'*+.^_`|~0-9A-Za-z-]+""")

    /**
     * Adds the value at [steps] as a new field, shown in the full view (and in the compact one if
     * no field is there yet). Its id comes from the last key, made unique; its label is that key.
     * Unchanged if a field already reads that path or if no JSONPath can address it.
     */
    fun addField(draft: WidgetDraft, steps: List<PathStep>): WidgetDraft {
        val path = JsonPaths.of(steps) ?: return draft
        if (draft.fields.any { it.jsonPath == path }) return draft
        val lastKey = steps.lastOrNull { it is PathStep.Key } as PathStep.Key?
        val label = when (val last = steps.lastOrNull()) {
            null -> "Valeur"
            is PathStep.Key -> last.name.ifBlank { "Valeur" }
            is PathStep.Index -> "${lastKey?.name ?: "Élément"} [${last.index}]"
        }
        val taken = draft.fields.mapTo(HashSet()) { it.id }
        val id = uniqueId(slug(lastKey?.name.orEmpty()).ifEmpty { "champ" }, taken)
        val field = FieldDraft(
            id = id,
            jsonPath = path,
            label = label,
            inCompact = draft.fields.none { it.inCompact },
        )
        return draft.copy(fields = draft.fields + field)
    }

    /** Removes field [id]; a trigger on it is removed too. */
    fun removeField(draft: WidgetDraft, id: String): WidgetDraft = draft.copy(
        fields = draft.fields.filterNot { it.id == id },
        trigger = draft.trigger?.takeIf { it.fieldId != id },
    )

    /** Moves the field at [from] to [to] (indices in [WidgetDraft.fields]); out of range: unchanged. */
    fun moveField(draft: WidgetDraft, from: Int, to: Int): WidgetDraft {
        val fields = draft.fields
        if (from !in fields.indices || to !in fields.indices || from == to) return draft
        val moved = fields.toMutableList().apply { add(to, removeAt(from)) }
        return draft.copy(fields = moved)
    }

    fun updateField(draft: WidgetDraft, id: String, change: (FieldDraft) -> FieldDraft): WidgetDraft =
        draft.copy(fields = draft.fields.map { if (it.id == id) change(it) else it })

    /** Token key proposed for a secret header named [headerName]: `X-Api-Key` → `X_API_KEY`, unique among [taken]. */
    fun tokenKeyFor(headerName: String, taken: Set<String>): String {
        val base = Normalizer.normalize(headerName, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .uppercase(Locale.ROOT)
            .replace(Regex("[^A-Z0-9_]+"), "_")
            .trim('_')
            .ifEmpty { "TOKEN" }
        return uniqueId(base, taken, separator = "_")
    }

    /** [header] turned into a secret header (with a token key unique among [taken]) or back into a plain one. */
    fun withSecret(header: HeaderDraft, secret: Boolean, taken: Set<String>): HeaderDraft =
        // The typed value may be the secret itself: only a known scheme word is kept as prefix,
        // and nothing is carried back to a plain (visible, exported) value (CWE-200).
        if (secret) {
            val scheme = AUTH_SCHEME.find(header.value)?.groupValues?.get(1)
            header.copy(value = scheme?.let { "$it " }.orEmpty(), tokenKey = tokenKeyFor(header.name, taken))
        } else {
            header.copy(value = "", tokenKey = null)
        }

    /** Where export [uniqueId] of [draft] is written under [dir]; its name is [exportFileName]. */
    fun exportFile(dir: java.io.File, draft: WidgetDraft, uniqueId: String): java.io.File =
        java.io.File(java.io.File(dir, uniqueId), exportFileName(draft))

    /** Header value written in the file. */
    fun headerValue(header: HeaderDraft): String =
        header.tokenKey?.let { "${header.value}{{$it}}" } ?: header.value

    /** Configuration of [draft], without any check (the live preview uses it while the draft is incomplete). */
    fun toConfig(draft: WidgetDraft): ApiWidgetConfig {
        val fields = draft.fields.map { field ->
            FieldConfig(
                id = field.id,
                jsonPath = field.jsonPath,
                label = field.label.trim(),
                style = FieldStyle(fontSize = field.fontSize, color = field.color, bold = field.bold),
            )
        }
        val compact = draft.fields.filter { it.inCompact }.map { it.id }
        val full = draft.fields.filter { it.inFull }.map { it.id }
        return ApiWidgetConfig(
            id = configIdOf(draft),
            label = draft.name.trim(),
            api = ApiConfig(
                url = draft.url.trim(),
                method = "GET",
                headers = draft.headers.filter { it.name.isNotBlank() }
                    .associate { it.name.trim() to headerValue(it) },
                pollingIntervalSec = draft.pollingIntervalSec,
                eventIntervalSec = draft.eventIntervalSec,
                webSocketUrl = draft.webSocketUrl,
            ),
            fields = fields,
            screenStateTrigger = draft.trigger?.let { trigger ->
                ScreenStateTrigger(
                    stateId = trigger.stateId.trim(),
                    condition = TriggerCondition(trigger.fieldId, trigger.operator, trigger.value.trim()),
                )
            },
            layouts = LayoutConfig(compact = compact, full = full),
            dsl = draft.dsl,
        )
    }

    /**
     * Schema v1 text of [draft], pretty-printed, keys in the documented order. A compact layout
     * with no field is left out (the card then shows the first two fields of the full one).
     * Only `{{KEY}}` placeholders can appear for secret headers: the draft holds no token value.
     */
    fun toJson(draft: WidgetDraft): String {
        val config = toConfig(draft)
        val root = linkedMapOf<String, Any>(
            "id" to config.id,
            "label" to config.label,
            "api" to linkedMapOf<String, Any?>(
                "url" to config.api.url,
                "method" to config.api.method,
                "headers" to config.api.headers,
                "pollingIntervalSec" to config.api.pollingIntervalSec,
            ).apply {
                config.api.eventIntervalSec?.let { put("eventIntervalSec", it) }
                config.api.webSocketUrl?.let { put("webSocketUrl", it) }
            },
            "fields" to config.fields.map { field ->
                linkedMapOf(
                    "id" to field.id,
                    "jsonPath" to field.jsonPath,
                    "label" to field.label,
                    "style" to linkedMapOf(
                        "fontSize" to field.style?.fontSize,
                        "color" to field.style?.color,
                        "bold" to field.style?.bold,
                    ),
                )
            },
            "layouts" to linkedMapOf<String, Any>().apply {
                val layouts = config.layouts ?: LayoutConfig()
                if (layouts.compact.isNotEmpty()) put("compact", layouts.compact)
                put("full", layouts.full)
            },
        )
        config.screenStateTrigger?.let { trigger ->
            root["screenStateTrigger"] = linkedMapOf(
                "stateId" to trigger.stateId,
                "condition" to linkedMapOf(
                    "field" to trigger.condition.field,
                    "operator" to trigger.condition.operator,
                    "value" to trigger.condition.value,
                ),
            )
        }
        config.dsl?.let { root["dsl"] = it }
        return gson.toJson(root)
    }

    /**
     * Checks [draft] and writes its file; the file must then be read back by [parser] (the same
     * check as an import). Errors are listed in French, all at once.
     */
    fun build(draft: WidgetDraft, parser: JsonWidgetParser): DraftBuild {
        val errors = mutableListOf<String>()
        if (draft.name.isBlank()) errors += "Donnez un nom au widget."
        if (draft.url.isBlank()) {
            errors += "Saisissez l'adresse de l'API."
        } else if (TokenOrigins.of(draft.url.trim()) == null) {
            errors += "L'adresse de l'API doit commencer par http:// ou https://, sans token dans l'hôte ni identifiants."
        }
        draft.headers.forEach { header ->
            val name = header.name.trim()
            // `{{KEY}}` is allowed in a name (resolved by the fetcher): checked with a neutral stand-in.
            val shape = TokenPlaceholders.resolve(name) { "a" }
            when {
                name.isEmpty() -> errors += "Un en-tête n'a pas de nom."
                "{" in shape || "}" in shape || !HEADER_NAME.matches(shape) -> errors += "Nom d'en-tête invalide : $name"
            }
            if (header.tokenKey != null && !TokenPlaceholders.isKey(header.tokenKey)) {
                errors += "Nom de token invalide pour l'en-tête $name"
            }
            if (header.tokenKey != null && !SECRET_PREFIX.matches(header.value)) {
                errors += "En-tête $name : le texte avant le token doit être vide ou l'un de Bearer, Token, Basic, Bot, ApiKey suivi d'une espace, jamais le secret."
            }
        }
        val names = draft.headers.map { it.name.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }
        if (names.size != names.toSet().size) errors += "Deux en-têtes ont le même nom."
        if (draft.fields.isEmpty()) errors += "Choisissez au moins un champ dans la réponse (onglet Champs)."
        if (draft.fields.isNotEmpty() && draft.fields.none { it.inFull }) {
            errors += "Mettez au moins un champ dans la vue complète."
        }
        draft.fields.filter { it.label.isBlank() }.forEach { errors += "Le champ ${it.jsonPath} n'a pas de libellé." }
        draft.trigger?.let { trigger ->
            if (trigger.stateId.isBlank()) errors += "Donnez un identifiant à l'état du déclencheur."
            if (draft.fields.none { it.id == trigger.fieldId }) errors += "Choisissez le champ du déclencheur."
            if (trigger.operator !in OPERATORS) errors += "Opérateur inconnu : ${trigger.operator}"
            if (trigger.value.isBlank()) errors += "Donnez la valeur du déclencheur."
            if (trigger.operator in setOf("gt", "lt") && trigger.value.trim().toDoubleOrNull() == null) {
                errors += "« plus grand » et « plus petit » comparent des nombres : la valeur doit en être un."
            }
        }
        if (errors.isNotEmpty()) return DraftBuild.Invalid(errors)
        val json = toJson(draft)
        return try {
            DraftBuild.Valid(json, parser.parse(json))
        } catch (e: IllegalArgumentException) {
            DraftBuild.Invalid(listOf("Fichier généré refusé : ${e.message}"))
        }
    }

    /**
     * Draft of an existing [config], to modify it. Secret headers (`prefix{{KEY}}`) come back as
     * such. Fields are listed in the order of the full view, then the others; a field is in the
     * compact view if the card shows it there today (explicit list, or its fallback).
     */
    fun fromConfig(config: ApiWidgetConfig): WidgetDraft {
        val shown = JsonWidgetDisplay.shownFields(config)
        val shownIds = shown.mapTo(HashSet()) { it.id }
        val compactIds = JsonWidgetDisplay.compactFields(config).mapTo(HashSet()) { it.id }
        val ordered = shown + config.fields.filter { it.id !in shownIds }
        return WidgetDraft(
            configId = config.id,
            name = config.label,
            url = config.api.url,
            headers = config.api.headers.map { (name, value) ->
                val secret = SECRET_HEADER.matchEntire(value)
                    ?.takeIf { SECRET_PREFIX.matches(it.groupValues[1]) }
                if (secret != null) HeaderDraft(name, secret.groupValues[1], secret.groupValues[2])
                else HeaderDraft(name, value)
            },
            fields = ordered.map { field ->
                // Gson-built style: members may be null despite their types.
                val style: FieldStyle? = field.style
                val size: Int? = style?.fontSize
                val color: String? = style?.color
                FieldDraft(
                    id = field.id,
                    jsonPath = field.jsonPath,
                    label = field.label,
                    fontSize = size?.takeIf { it > 0 } ?: JsonWidgetDisplay.DEFAULT_FONT_SIZE_SP,
                    color = color?.takeIf { JsonWidgetDisplay.parseColor(it) != null } ?: PALETTE.first(),
                    bold = style?.bold == true,
                    inFull = field.id in shownIds,
                    inCompact = field.id in compactIds,
                )
            },
            pollingIntervalSec = config.api.pollingIntervalSec,
            eventIntervalSec = config.api.eventIntervalSec,
            webSocketUrl = config.api.webSocketUrl,
            trigger = config.screenStateTrigger?.let {
                TriggerDraft(it.stateId, it.condition.field, it.condition.operator, it.condition.value)
            },
            dsl = config.dsl,
        )
    }

    /** `id` of the file: the one of an opened file, else made from the name. */
    fun configIdOf(draft: WidgetDraft): String =
        draft.configId?.takeIf { it.isNotBlank() } ?: slug(draft.name).ifEmpty { "widget" }

    /** Name of the exported file: `meteo_paris.json`. */
    fun exportFileName(draft: WidgetDraft): String = "${slug(draft.name).ifEmpty { "widget" }}.json"

    /** Lower-case ASCII letters, digits and `_`, at most 40 characters: `Météo Paris` → `meteo_paris`. */
    fun slug(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(40)
            .trimEnd('_')

    private fun uniqueId(base: String, taken: Set<String>, separator: String = "_"): String {
        if (base !in taken) return base
        var n = 2
        while ("$base$separator$n" in taken) n++
        return "$base$separator$n"
    }

    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
}
