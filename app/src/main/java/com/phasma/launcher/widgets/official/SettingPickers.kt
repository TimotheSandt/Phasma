package com.phasma.launcher.widgets.official

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * What the pickers of the official widgets' settings read and write (T-125): the texts stay in
 * the format the widgets already parse ([TimerState.parsePresets], [Countdown.parse]), so the
 * settings typed before keep working. Pure, unit-tested.
 */
object SettingPickers {

    /** Durations offered to a timer, in seconds: 30 s to 1 h 30. */
    val DURATIONS: List<Int> = listOf(30, 60, 120, 180, 300, 600, 900, 1_200, 1_500, 1_800, 2_700, 3_600, 5_400)

    /** At most as many presets as the timer shows. */
    const val MAX_PRESETS = 8

    /** `30 s`, `5 min`, `1 h`, `1 h 30`. */
    fun durationLabel(seconds: Int): String = when {
        seconds < 60 -> "$seconds s"
        seconds < 3_600 -> if (seconds % 60 == 0) "${seconds / 60} min" else "${seconds / 60} min ${seconds % 60}"
        else -> {
            val minutes = seconds / 60 % 60
            if (minutes == 0) "${seconds / 3_600} h" else "${seconds / 3_600} h ${"%02d".format(minutes)}"
        }
    }

    /** Presets of [text] (the defaults when it holds none), in seconds. */
    fun presets(text: String?): List<Int> = TimerState.parsePresets(text)

    /**
     * [text] with [seconds] added or taken away, written in minutes (`0.5, 1, 5`); the last preset
     * stays, and no more than [MAX_PRESETS] are kept.
     */
    fun togglePreset(text: String?, seconds: Int): String {
        val current = presets(text)
        val next = when {
            seconds in current -> (current - seconds).ifEmpty { current }
            current.size >= MAX_PRESETS -> current
            else -> current + seconds
        }
        return next.sorted().joinToString(", ") { minutesText(it) }
    }

    private fun minutesText(seconds: Int): String =
        if (seconds % 60 == 0) (seconds / 60).toString() else (seconds / 60.0).toBigDecimal().stripTrailingZeros().toPlainString()

    /** Date and optional time of a countdown's [text]; null when there is none or it does not read. */
    fun readDateTime(text: String?): Pair<LocalDate, LocalTime?>? {
        val target = Countdown.parse(text, ZoneOffset.UTC) ?: return null
        return target.at.toLocalDate() to target.at.toLocalTime().takeIf { target.hasTime }
    }

    /** `2027-07-14`, or `2027-07-14 18:30` with a time. */
    fun writeDateTime(date: LocalDate, time: LocalTime?): String =
        DateTimeFormatter.ISO_LOCAL_DATE.format(date) + (time?.let { " %02d:%02d".format(it.hour, it.minute) } ?: "")

    /**
     * Picks of [text] (commas, semicolons, spaces or lines), each written as the option it matches
     * whatever its case (`usd` → `USD`); one matching none stays as it is (typed before T-126).
     */
    fun picks(text: String?, options: List<Pair<String, String>>): List<String> =
        text.orEmpty().split(',', ';', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }
            .map { token -> options.firstOrNull { it.first.equals(token, ignoreCase = true) }?.first ?: token }
            .distinct()

    /**
     * [text] with [value] picked or left (T-126), in the order picked. With [max] one, a touch
     * replaces the pick and the pick stays; with more, nothing is added past [max].
     */
    fun togglePick(text: String?, value: String, max: Int, options: List<Pair<String, String>>): String {
        val current = picks(text, options)
        val next = when {
            max == 1 -> listOf(value)
            value in current -> current - value
            current.size >= max -> current
            else -> current + value
        }
        return next.joinToString(", ")
    }

    /** The whole number [stored] reads as: one typed before T-126 (`2,5` Go) rounds to the nearest. */
    fun readNumber(stored: String?): Long? =
        stored?.replace(" ", "")?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { Math.round(it) }

    /**
     * What to store for [stored] so that it is what the picker shows (review #159): rounded and
     * within bounds, null for « no value » (the [SettingField.Number.none] chip), the default when
     * unreadable and there is no such chip. Null [stored] stays null.
     */
    fun storedNumber(stored: String?, field: SettingField.Number): String? {
        if (stored == null) return null
        val read = readNumber(stored)
        return when {
            read != null -> read.coerceIn(field.min, field.max).toString()
            field.none != null -> null
            else -> field.default.toString()
        }
    }

    /** Options a long list of chips shows before « Voir les N » (recette du 2026-12-29). */
    const val SHOWN_OPTIONS = 6

    /**
     * Values of the chips to show: every option when [expanded] or when the list is short, else
     * the first [SHOWN_OPTIONS] and the [chosen] ones (one typed before and not offered too).
     */
    fun visibleOptions(options: List<Pair<String, String>>, chosen: List<String>, expanded: Boolean): List<String> {
        val all = options.map { it.first }
        val first = if (expanded || all.size <= SHOWN_OPTIONS + 2) all else all.take(SHOWN_OPTIONS) + chosen.filter { it in all }
        return (first + chosen.filter { it !in all }).distinct()
    }

    /** Names of [text] (commas, semicolons or lines), trimmed, the empty ones left out. */
    fun names(text: String?): List<String> =
        text.orEmpty().split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    /** [rows] as stored: no comma, semicolon or line break inside a name, the empty rows left out. */
    fun writeNames(rows: List<String>): String =
        rows.map { row -> row.replace(Regex("[,;\n]"), " ").replace(Regex(" +"), " ").trim() }.filter { it.isNotEmpty() }.joinToString(", ")

    /** `mercredi 14 juillet 2027, 18:30`, as the button shows it. */
    fun describeDateTime(date: LocalDate, time: LocalTime?): String {
        val french = Locale.FRENCH
        val day = date.dayOfWeek.getDisplayName(TextStyle.FULL, french)
        val month = date.month.getDisplayName(TextStyle.FULL, french)
        return "$day ${date.dayOfMonth} $month ${date.year}" + (time?.let { ", %02d:%02d".format(it.hour, it.minute) } ?: "")
    }
}
