package com.phasma.launcher.aod

import com.ibm.icu.text.DateTimePatternGenerator
import com.ibm.icu.util.ULocale
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class AodTimeFormatTest {

    /** Same CLDR skeletons as `DateFormat.getBestDateTimePattern` on Android. */
    private val icu = DatePatterns { locale, skeleton -> DateTimePatternGenerator.getInstance(ULocale.forLocale(locale)).getBestPattern(skeleton) }

    private val paris = ZoneId.of("Europe/Paris")

    /** Tuesday 1 December 2026, 13:05:42 in Paris. */
    private val now = ZonedDateTime.of(2026, 12, 1, 13, 5, 42, 0, paris).toInstant().toEpochMilli()

    @Test
    fun `time in 24 and 12 hour formats, in the given zone`() {
        assertEquals("13:05", AodTimeFormat.time(now, paris, Locale.FRANCE, is24Hour = true))
        assertEquals("1:05", AodTimeFormat.time(now, paris, Locale.US, is24Hour = false))
        assertEquals("12:05", AodTimeFormat.time(now, ZoneId.of("UTC"), Locale.FRANCE, is24Hour = true))
        assertEquals("07:05", AodTimeFormat.time(now, ZoneId.of("America/New_York"), Locale.US, is24Hour = true))
    }

    @Test
    fun `date follows the locale, without the year`() {
        assertEquals("mardi 1 décembre", AodTimeFormat.date(now, paris, Locale.FRANCE, icu))
        assertEquals("Tuesday, December 1", AodTimeFormat.date(now, paris, Locale.US, icu))
        assertEquals("Dienstag, 1. Dezember", AodTimeFormat.date(now, paris, Locale.GERMANY, icu))
        assertEquals("martes, 1 de diciembre", AodTimeFormat.date(now, paris, Locale.forLanguageTag("es-ES"), icu))
        assertEquals("12月1日火曜日", AodTimeFormat.date(now, paris, Locale.JAPAN, icu))
    }

    @Test
    fun `no year word nor abbreviation left in ru, uk, lt, kk`() {
        assertEquals("вторник, 1 декабря", AodTimeFormat.date(now, paris, Locale.forLanguageTag("ru"), icu))
        assertEquals("вівторок, 1 грудня", AodTimeFormat.date(now, paris, Locale.forLanguageTag("uk"), icu))
        assertEquals("gruodžio 1 d., antradienis", AodTimeFormat.date(now, paris, Locale.forLanguageTag("lt"), icu))
        assertEquals("1 желтоқсан, сейсенбі", AodTimeFormat.date(now, paris, Locale.forLanguageTag("kk"), icu))
    }

    @Test
    fun `next tick at the start of the next minute`() {
        assertEquals(60_000 - 42_000L, AodTimeFormat.millisUntilNextMinute(now))
        assertEquals(60_000L, AodTimeFormat.millisUntilNextMinute(0))
        assertEquals(1L, AodTimeFormat.millisUntilNextMinute(59_999))
        assertEquals(1_000L, AodTimeFormat.millisUntilNextMinute(-1_000))
        val next = now + AodTimeFormat.millisUntilNextMinute(now)
        assertEquals("13:06", AodTimeFormat.time(next, paris, Locale.FRANCE, is24Hour = true))
        assertEquals(0L, next % 60_000)
    }
}
