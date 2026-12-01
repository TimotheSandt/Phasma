package com.phasma.launcher.aod

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure clock rules of the AOD (T-60 / T-61): text of the time and the date, minute ticks. */
object AodTimeFormat {

    const val MINUTE_MS = 60_000L

    /** Skeleton of the date: weekday, day and month, no year (the locale orders and joins them). */
    const val DATE_SKELETON = "EEEEdMMMM"

    /** Wait until the next minute starts (1 ms to 60 s). */
    fun millisUntilNextMinute(nowMillis: Long): Long = MINUTE_MS - Math.floorMod(nowMillis, MINUTE_MS)

    /** « 13:05 » in 24-hour format, « 1:05 » otherwise (no AM/PM: the AOD keeps few pixels lit). */
    fun time(epochMillis: Long, zone: ZoneId, locale: Locale, is24Hour: Boolean): String =
        DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm", locale)
            .format(Instant.ofEpochMilli(epochMillis).atZone(zone))

    /**
     * Day and month in [locale], e.g. « mardi 1 décembre », « вторник, 1 декабря ». The pattern comes from
     * [patterns] for [DATE_SKELETON] (CLDR: never a year nor its word).
     */
    fun date(epochMillis: Long, zone: ZoneId, locale: Locale, patterns: DatePatterns): String =
        DateTimeFormatter.ofPattern(patterns.best(locale, DATE_SKELETON), locale)
            .format(Instant.ofEpochMilli(epochMillis).atZone(zone))
}

/**
 * Best localized pattern for a CLDR skeleton: `android.text.format.DateFormat.getBestDateTimePattern`
 * on the device (`AndroidDatePatterns`), ICU4J in JVM tests (same CLDR data).
 */
fun interface DatePatterns {
    fun best(locale: Locale, skeleton: String): String
}
