package com.phasma.launcher.widgets

import com.google.gson.Gson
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
)

data class ApiConfig(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val pollingIntervalSec: Int = 30,
    val eventIntervalSec: Int = 5,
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
 */
@Singleton
class JsonWidgetParser @Inject constructor() {

    private val gson = Gson()

    /**
     * Parse a JSON string into an ApiWidgetConfig.
     * @throws IllegalArgumentException if the JSON is invalid or missing required fields.
     */
    fun parse(json: String): ApiWidgetConfig {
        val config = gson.fromJson(json, ApiWidgetConfig::class.java)
        validate(config)
        return config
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
}
