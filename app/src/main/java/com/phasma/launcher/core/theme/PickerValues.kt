package com.phasma.launcher.core.theme

import java.time.LocalTime

/**
 * Values shown and written by the pickers that replace typed formats (T-125, Timothe's test of
 * 2026-12-05: « met un sélecteur qui permet direct de choisir les bonnes valeurs »). The stored
 * texts keep their former format, so what was typed before still reads. Pure, unit-tested.
 */
object PickerValues {

    /** `HH:mm`, `H:mm` or `HHhmm` to a time; null when it is not one. */
    fun parseTime(text: String?): LocalTime? {
        val parts = text?.trim()?.lowercase()?.split(':', 'h')?.takeIf { it.size == 2 } ?: return null
        val hour = parts[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
        val minute = (parts[1].ifEmpty { "0" }).toIntOrNull()?.takeIf { it in 0..59 && parts[1].length <= 2 } ?: return null
        return LocalTime.of(hour, minute)
    }

    /** `HH:mm`, the format the Screen State slots store. */
    fun formatTime(hour: Int, minute: Int): String = "%02d:%02d".format(hour.coerceIn(0, 23), minute.coerceIn(0, 59))

    /**
     * [value] moved by [delta] steps of [step], kept between [min] and [max] and on the grid of
     * [step] from [min] (a typed 10 250 goes to 10 500 with « + », 10 000 with « − »).
     */
    fun stepNumber(value: Long, delta: Int, min: Long, max: Long, step: Long): Long {
        require(step > 0 && min <= max)
        val clamped = value.coerceIn(min, max)
        val offset = clamped - min
        val onGrid = if (delta > 0) offset / step * step + delta * step else (offset + step - 1) / step * step + delta * step
        return (min + onGrid).coerceIn(min, max)
    }

    /** `10 000`: thousands apart with a space, as the hints wrote them. */
    fun formatNumber(value: Long): String {
        val digits = kotlin.math.abs(value).toString().reversed().chunked(3).joinToString(" ").reversed()
        return if (value < 0) "-$digits" else digits
    }
}
