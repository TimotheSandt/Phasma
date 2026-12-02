package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.entity.WidgetDataEntity
import com.phasma.launcher.widgets.dsl.DslView
import com.phasma.launcher.widgets.dsl.DslWidget
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One field of a JSON widget, ready to draw. [colorArgb] is 0xAARRGGBB. */
data class JsonFieldRow(
    val fieldId: String,
    val label: String,
    val value: String,
    val fontSizeSp: Int,
    val colorArgb: Long,
    val bold: Boolean,
)

/** Data line under a JSON widget's fields. */
sealed interface JsonWidgetStatus {
    /** Nothing fetched yet and no error: the first polling round has not finished. */
    data object Waiting : JsonWidgetStatus

    /** Last fetch succeeded; [time] is its formatted time. */
    data class Updated(val time: String) : JsonWidgetStatus

    /** Last attempt failed (or the config is unreadable); [lastUpdate] is the time of the shown values, if any. */
    data class Failed(val message: String, val lastUpdate: String?) : JsonWidgetStatus
}

/** Result of reading a JSON widget's configuration file. */
sealed interface JsonWidgetConfigLoad {
    data class Loaded(val config: ApiWidgetConfig) : JsonWidgetConfigLoad
    data class Failed(val message: String) : JsonWidgetConfigLoad
}

/**
 * Everything the home screen draws for one JSON widget. [dsl] is set when the file has a `dsl`
 * text (T-76): the card then draws it instead of [title] and [rows] (still filled, for the AOD).
 */
data class JsonWidgetUi(
    val title: String,
    val rows: List<JsonFieldRow>,
    val status: JsonWidgetStatus,
    val dsl: DslView? = null,
)

/**
 * Pure display rules of JSON widgets (T-37): which fields, which values, which style.
 * Gson skips Kotlin defaults, so [FieldStyle] members may be null or 0 here: every one is checked.
 */
object JsonWidgetDisplay {

    const val DEFAULT_FONT_SIZE_SP = 14
    const val MIN_FONT_SIZE_SP = 8
    const val MAX_FONT_SIZE_SP = 64
    const val DEFAULT_COLOR_ARGB = 0xFFFFFFFFL
    const val MISSING_VALUE = "—"
    const val FALLBACK_TITLE = "Widget JSON"

    /** Fields shown on a left page when `layouts.compact` is absent (T-44). */
    const val COMPACT_FALLBACK_FIELDS = 2

    private val timeOnly = DateTimeFormatter.ofPattern("HH:mm")
    private val dayAndTime = DateTimeFormatter.ofPattern("dd/MM HH:mm")

    /**
     * [compact]: fields of [compactFields] (left page of a suspended Screen State, T-44), else
     * [shownFields]. [withDsl]: evaluate the widget DSL (T-76); false for the surfaces that only
     * draw the title and fields (AOD, lock screen). [checkCancelled] is called during the evaluation.
     */
    fun present(
        load: JsonWidgetConfigLoad,
        data: WidgetDataEntity?,
        now: Long,
        zone: ZoneId,
        compact: Boolean = false,
        withDsl: Boolean = true,
        checkCancelled: () -> Unit = {},
    ): JsonWidgetUi {
        val lastUpdate = data?.fetchedAt?.let { formatTime(it, now, zone) }
        return when (load) {
            is JsonWidgetConfigLoad.Failed -> JsonWidgetUi(
                title = FALLBACK_TITLE,
                rows = emptyList(),
                status = JsonWidgetStatus.Failed("Configuration illisible : ${load.message}", null),
            )
            is JsonWidgetConfigLoad.Loaded -> {
                val values = data?.let { WidgetValuesCodec.decode(it.valuesJson) }.orEmpty()
                JsonWidgetUi(
                    title = load.config.label,
                    rows = rows(
                        load.config,
                        values,
                        if (compact) compactFields(load.config) else shownFields(load.config),
                    ),
                    status = when {
                        data?.lastError != null -> JsonWidgetStatus.Failed(data.lastError, lastUpdate)
                        lastUpdate != null -> JsonWidgetStatus.Updated(lastUpdate)
                        else -> JsonWidgetStatus.Waiting
                    },
                    dsl = if (withDsl) dsl(load.config, values, compact, checkCancelled) else null,
                )
            }
        }
    }

    /** DSL view of [config] with [values], or null when the file has no `dsl` (classic card). */
    fun dsl(
        config: ApiWidgetConfig,
        values: Map<String, String?>,
        compact: Boolean = false,
        checkCancelled: () -> Unit = {},
    ): DslView? {
        val source = config.dsl ?: return null
        return DslWidget.render(source, values, config.fields.mapTo(HashSet()) { it.id }, compact, checkCancelled = checkCancelled)
    }

    /**
     * Fields shown on the card: those of `layouts.full` in that order (unknown ids skipped), or
     * all fields if it is absent or matches none. Shared by [rows] and the card's height at import.
     */
    fun shownFields(config: ApiWidgetConfig): List<FieldConfig> {
        val byId = config.fields.associateBy { it.id }
        return config.layouts?.full.orEmpty().mapNotNull { byId[it] }.ifEmpty { config.fields }
    }

    /**
     * Fields of the compact layout (T-44): those of `layouts.compact` in that order (unknown ids
     * skipped), or the first [COMPACT_FALLBACK_FIELDS] of [shownFields] if it is absent or matches none.
     */
    fun compactFields(config: ApiWidgetConfig): List<FieldConfig> {
        val byId = config.fields.associateBy { it.id }
        return config.layouts?.compact.orEmpty().mapNotNull { byId[it] }
            .ifEmpty { shownFields(config).take(COMPACT_FALLBACK_FIELDS) }
    }

    /** One row per field of [fields] (default [shownFields]). */
    fun rows(
        config: ApiWidgetConfig,
        values: Map<String, String?>,
        fields: List<FieldConfig> = shownFields(config),
    ): List<JsonFieldRow> {
        return fields.map { field ->
            // Nullable view of the Gson-built style: its members can be null despite their types.
            val style: FieldStyle? = field.style
            val size: Int? = style?.fontSize
            val color: String? = style?.color
            JsonFieldRow(
                fieldId = field.id,
                label = field.label,
                value = values[field.id]?.takeIf { it.isNotBlank() } ?: MISSING_VALUE,
                fontSizeSp = size?.takeIf { it > 0 }?.coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP)
                    ?: DEFAULT_FONT_SIZE_SP,
                colorArgb = parseColor(color) ?: DEFAULT_COLOR_ARGB,
                bold = style?.bold == true,
            )
        }
    }

    /** `#RRGGBB` or `#AARRGGBB` (the `#` is optional) to 0xAARRGGBB; anything else gives null. */
    fun parseColor(hex: String?): Long? {
        val digits = hex?.trim()?.removePrefix("#") ?: return null
        if (digits.length != 6 && digits.length != 8) return null
        if (!digits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        val value = digits.toLong(16)
        return if (digits.length == 6) 0xFF000000L or value else value
    }

    /** Milliseconds from [now] to the next midnight in [zone] (at least 1). */
    fun millisUntilNextDay(now: Long, zone: ZoneId): Long {
        val nextDay = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone)
        return (nextDay.toInstant().toEpochMilli() - now).coerceAtLeast(1L)
    }

    /** `HH:mm` when [epochMillis] is the same day as [now] in [zone], `dd/MM HH:mm` otherwise. */
    fun formatTime(epochMillis: Long, now: Long, zone: ZoneId): String {
        val time = Instant.ofEpochMilli(epochMillis).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return (if (time.toLocalDate() == today) timeOnly else dayAndTime).format(time)
    }
}
