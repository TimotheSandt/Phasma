package com.phasma.launcher.widgets.official.common

import com.phasma.launcher.widgets.FieldValueType
import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.official.OfficialField
import com.phasma.launcher.widgets.official.OfficialFields
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime

/**
 * Fields of the common widgets (T-130 to T-136) for the Screen State conditions, and the values
 * they publish. Same rules as [OfficialFields]: yes / no values are `oui` / `non`, numbers plain.
 * Pure, tested on the JVM.
 */
object CommonFields {
    private fun yn(b: Boolean) = if (b) OfficialFields.YES else OfficialFields.NO
    private val BOOL = FieldValueType.Bool(OfficialFields.YES, OfficialFields.NO)

    fun fieldsFor(kind: OfficialWidgetKind): List<OfficialField> = when (kind) {
        OfficialWidgetKind.DATE -> listOf(
            OfficialField("weekday", "Jour de la semaine", FieldValueType.Choice(DateFacts.WEEKDAYS)),
            OfficialField("weekend", "Week-end", BOOL),
            OfficialField("holiday", "Jour férié", BOOL),
            OfficialField("holiday_name", "Nom du jour férié"),
            OfficialField("day", "Jour du mois", FieldValueType.Number("")),
            OfficialField("month", "Mois", FieldValueType.Choice(DateFacts.MONTHS)),
        )
        OfficialWidgetKind.PROGRESS -> listOf(
            OfficialField("year_percent", "Année écoulée", FieldValueType.Number("%")),
            OfficialField("day_percent", "Journée écoulée", FieldValueType.Number("%")),
            OfficialField("week", "Numéro de semaine", FieldValueType.Number("")),
        )
        OfficialWidgetKind.SUN -> listOf(
            OfficialField("is_day", "Il fait jour", BOOL),
            OfficialField("golden_hour", "Heure dorée", BOOL),
            OfficialField("minutes_to_sunset", "Temps avant le coucher", FieldValueType.Number("min")),
            OfficialField("minutes_to_sunrise", "Temps avant le lever", FieldValueType.Number("min")),
        )
        OfficialWidgetKind.FOCUS -> listOf(
            OfficialField("focus_running", "Focus en cours", BOOL),
            OfficialField("phase", "Phase", FieldValueType.Choice(FocusState.Phase.entries.map { it.label })),
            OfficialField("minutes_left", "Temps restant", FieldValueType.Number("min")),
            OfficialField("sessions_today", "Séances du jour", FieldValueType.Number("")),
        )
        else -> emptyList()
    }

    fun date(date: LocalDate): Map<String, String> {
        val f = DateFacts.of(date)
        return mapOf(
            "weekday" to f.weekday,
            "weekend" to yn(f.weekend),
            "holiday" to yn(f.holiday != null),
            "holiday_name" to f.holiday.orEmpty(),
            "day" to date.dayOfMonth.toString(),
            "month" to f.month,
        )
    }

    fun progress(now: LocalDateTime): Map<String, String> {
        val p = TimeProgress.at(now)
        return mapOf(
            "year_percent" to TimeProgress.percent(p.year).toString(),
            "day_percent" to TimeProgress.percent(p.day).toString(),
            "week" to DateFacts.of(now.toLocalDate()).week.toString(),
        )
    }

    /**
     * Sun fields at [now] from today's and tomorrow's [SunDay] (after sunset, the next rise is
     * tomorrow's). A time the sun does not reach (polar day or night) is left out.
     */
    fun sun(today: SunDay, tomorrow: SunDay, now: ZonedDateTime): Map<String, String> = buildMap {
        put("is_day", yn(today.isDay(now)))
        put("golden_hour", yn(today.golden(now)))
        today.sunset?.takeIf { it.isAfter(now) }?.let { put("minutes_to_sunset", minutes(now, it)) }
        val rise = today.sunrise?.takeIf { it.isAfter(now) } ?: tomorrow.sunrise
        rise?.let { put("minutes_to_sunrise", minutes(now, it)) }
    }

    fun focus(state: FocusState, now: Long, today: LocalDate): Map<String, String> {
        val v = state.at(now, today)
        return mapOf(
            "focus_running" to yn(v.running && v.phase == FocusState.Phase.WORK),
            "phase" to v.phase.label,
            "minutes_left" to ((v.leftMillis + 59_999) / 60_000).toString(),
            "sessions_today" to v.sessionsToday.toString(),
        )
    }

    private fun minutes(from: ZonedDateTime, to: ZonedDateTime): String =
        java.time.Duration.between(from, to).toMinutes().coerceAtLeast(0).toString()
}
