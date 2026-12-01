package com.phasma.launcher.aod

import java.time.Instant
import java.time.ZoneId
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale

/** Pure clock rules of the AOD (T-60 / T-61): text of the time and the date, minute ticks. */
object AodTimeFormat {

    const val MINUTE_MS = 60_000L

    /** Year and what only belongs to it in a localized pattern (« , y », « 'de' y », « y年 », « y. »). */
    private val year = Regex("""(\s*'[^']*')?[\s,]*y+[.年년]?\s*""")

    /** Wait until the next minute starts (1 ms to 60 s). */
    fun millisUntilNextMinute(nowMillis: Long): Long = MINUTE_MS - Math.floorMod(nowMillis, MINUTE_MS)

    /** « 13:05 » in 24-hour format, « 1:05 » otherwise (no AM/PM: the AOD keeps few pixels lit). */
    fun time(epochMillis: Long, zone: ZoneId, locale: Locale, is24Hour: Boolean): String =
        DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm", locale)
            .format(Instant.ofEpochMilli(epochMillis).atZone(zone))

    /** The locale's full date pattern without the year (fr « EEEE d MMMM », en-US « EEEE, MMMM d »). */
    fun datePattern(locale: Locale): String =
        DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.FULL, null, IsoChronology.INSTANCE, locale)
            .replace(year, " ")
            .trim(' ', ',')

    /** Day and month in [locale], e.g. « mardi 1 décembre ». */
    fun date(epochMillis: Long, zone: ZoneId, locale: Locale): String =
        DateTimeFormatter.ofPattern(datePattern(locale), locale).format(Instant.ofEpochMilli(epochMillis).atZone(zone))
}
