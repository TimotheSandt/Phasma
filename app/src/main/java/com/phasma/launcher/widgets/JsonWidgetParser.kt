package com.phasma.launcher.widgets

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonParseException
import com.google.gson.annotations.SerializedName
import javax.inject.Inject
import javax.inject.Singleton

/**
 * JSON widget schema v1 — parsed model classes.
 */
data class ApiWidgetConfig(
    val id: String,
    val label: String,
    val api: ApiConfig,
    val fields: List<FieldConfig>,
    val screenStateTrigger: ScreenStateTrigger? = null,
    val layouts: LayoutConfig? = null,
    /** Widget DSL source (T-76, Q-35): when present, the card is drawn by the DSL interpreter. */
    val dsl: String? = null,
)

data class ApiConfig(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val pollingIntervalSec: Int = 30,
    /** Event mode interval (1–60 s); null when the file declares none: the widget stays in standby (Q-26). */
    val eventIntervalSec: Int? = null,
    val webSocketUrl: String? = null,
)

data class FieldConfig(
    val id: String,
    val jsonPath: String,
    val label: String,
    val style: FieldStyle? = null,
)

data class FieldStyle(
    val fontSize: Int = 14,
    val color: String = "#FFFFFF",
    val bold: Boolean = false,
)

data class ScreenStateTrigger(
    val stateId: String,
    val condition: TriggerCondition,
)

data class TriggerCondition(
    val field: String,
    val operator: String,  // eq, gt, lt, contains
    val value: String,
)

data class LayoutConfig(
    val compact: List<String> = emptyList(),  // Field IDs for suspended page
    val full: List<String> = emptyList(),     // Field IDs for active Screen State
)

/**
 * Parser and validator for .json widget configuration files.
 * Validates the schema v1 structure and extracts ApiWidgetConfig.
 *
 * Gson builds objects without calling Kotlin constructors, so non-null fields can end up null
 * and default values are skipped. The file is therefore read into nullable [Raw] mirrors first,
 * then converted with explicit defaults and checks.
 */
@Singleton
class JsonWidgetParser @Inject constructor() {

    private val gson = Gson()

    /**
     * Parse a JSON string into an ApiWidgetConfig.
     * @throws IllegalArgumentException if the JSON is invalid or missing required fields.
     */
    fun parse(json: String): ApiWidgetConfig {
        val raw = try {
            gson.fromJson(json, Raw.Widget::class.java)
        } catch (e: JsonParseException) {
            throw IllegalArgumentException("Invalid widget JSON: ${e.message}", e)
        } ?: throw IllegalArgumentException("Widget JSON is empty")
        return raw.toConfig().also(::validate)
    }

    private fun validate(config: ApiWidgetConfig) {
        require(config.id.isNotBlank()) { "Widget id is required" }
        require(config.label.isNotBlank()) { "Widget label is required" }
        require(config.api.url.isNotBlank()) { "API url is required" }
        require(config.fields.isNotEmpty()) { "At least one field is required" }

        config.screenStateTrigger?.let { trigger ->
            require(trigger.stateId.isNotBlank()) { "Trigger stateId is required" }
            require(trigger.condition.operator in listOf("eq", "gt", "lt", "contains")) {
                "Unsupported operator: ${trigger.condition.operator}"
            }
        }
    }

    private fun Raw.Widget.toConfig(): ApiWidgetConfig {
        val rawApi = requireNotNull(api) { "API block is required" }
        val defaultApi = ApiConfig(url = "")
        return ApiWidgetConfig(
            id = id.orEmpty(),
            label = label.orEmpty(),
            api = ApiConfig(
                url = rawApi.url.orEmpty(),
                method = rawApi.method ?: defaultApi.method,
                headers = rawApi.headers.orEmpty().mapValues { (name, value) ->
                    requireNotNull(value) { "Header $name has no value" }
                },
                pollingIntervalSec = rawApi.pollingIntervalSec ?: defaultApi.pollingIntervalSec,
                eventIntervalSec = rawApi.eventIntervalSec,
                webSocketUrl = rawApi.webSocketUrl,
            ),
            fields = fields.orEmpty().filterNotNull().map { field ->
                FieldConfig(
                    id = field.id.orEmpty(),
                    jsonPath = field.jsonPath.orEmpty(),
                    label = field.label.orEmpty(),
                    style = field.style,
                )
            },
            screenStateTrigger = screenStateTrigger?.let { trigger ->
                val condition = requireNotNull(trigger.condition) { "Trigger condition is required" }
                ScreenStateTrigger(
                    stateId = trigger.stateId.orEmpty(),
                    condition = TriggerCondition(
                        field = condition.field.orEmpty(),
                        operator = condition.operator.orEmpty(),
                        value = condition.value.orEmpty(),
                    ),
                )
            },
            layouts = layouts,
            dsl = dsl?.let(::dslText),
        )
    }

    /** `"dsl"` is one text, or a list of lines (easier to write in JSON), joined with line breaks. */
    private fun dslText(element: JsonElement): String? = when {
        element.isJsonNull -> null
        element.isJsonPrimitive && element.asJsonPrimitive.isString -> element.asString
        element.isJsonArray && element.asJsonArray.all { it.isJsonPrimitive && it.asJsonPrimitive.isString } ->
            element.asJsonArray.joinToString("\n") { it.asString }
        else -> throw IllegalArgumentException("\"dsl\" must be a text or a list of lines")
    }

    /** Nullable mirrors of the schema, safe to fill with Gson. */
    private object Raw {
        class Widget(
            val id: String? = null,
            val label: String? = null,
            val api: Api? = null,
            val fields: List<Field?>? = null,
            val screenStateTrigger: Trigger? = null,
            val layouts: LayoutConfig? = null,
            val dsl: JsonElement? = null,
        )

        class Api(
            val url: String? = null,
            val method: String? = null,
            val headers: Map<String, String?>? = null,
            val pollingIntervalSec: Int? = null,
            val eventIntervalSec: Int? = null,
            val webSocketUrl: String? = null,
        )

        class Field(
            val id: String? = null,
            val jsonPath: String? = null,
            val label: String? = null,
            val style: FieldStyle? = null,
        )

        class Trigger(
            val stateId: String? = null,
            val condition: Condition? = null,
        )

        class Condition(
            val field: String? = null,
            val operator: String? = null,
            val value: String? = null,
        )
    }
}
