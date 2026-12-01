package com.phasma.launcher.widgets

/**
 * Compact form of a JSON widget (suspended pages, lock screen, AOD): the fields of
 * `layouts.compact` in that order (unknown ids skipped), or the first [MAX_FIELDS] fields shown on
 * the card ([JsonWidgetDisplay.shownFields]) when it is absent or matches none.
 */
object JsonWidgetCompact {

    const val MAX_FIELDS = 2

    fun fieldIds(config: ApiWidgetConfig): List<String> {
        val known = config.fields.mapTo(HashSet()) { it.id }
        return config.layouts?.compact.orEmpty().filter { it in known }.distinct()
            .ifEmpty { JsonWidgetDisplay.shownFields(config).take(MAX_FIELDS).map { it.id } }
    }

    /** [config] whose card shows the compact fields: give it to [JsonWidgetDisplay.present]. */
    fun compactConfig(config: ApiWidgetConfig): ApiWidgetConfig =
        config.copy(layouts = LayoutConfig(compact = config.layouts?.compact.orEmpty(), full = fieldIds(config)))
}
