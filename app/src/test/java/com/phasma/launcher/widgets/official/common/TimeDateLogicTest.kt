package com.phasma.launcher.widgets.official.common

import com.phasma.launcher.widgets.OfficialWidgetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

/** T-130: pure logic of the common time and date widgets. */
class TimeDateLogicTest {
    private val paris = ZoneId.of("Europe/Paris")

    @Test
    fun `easter and the french public holidays`() {
        assertEquals(LocalDate.of(2026, 4, 5), FrenchHolidays.easter(2026))
        assertEquals(LocalDate.of(2027, 3, 28), FrenchHolidays.easter(2027))
        assertEquals(LocalDate.of(2024, 3, 31), FrenchHolidays.easter(2024))
        val h = FrenchHolidays.of(2026)
        assertEquals(11, h.size)
        assertEquals("Lundi de Pâques", h[LocalDate.of(2026, 4, 6)])
        assertEquals("Ascension", h[LocalDate.of(2026, 5, 14)])
        assertEquals("Lundi de Pentecôte", h[LocalDate.of(2026, 5, 25)])
        assertNull(FrenchHolidays.nameOf(LocalDate.of(2026, 12, 4)))
        assertEquals(LocalDate.of(2026, 12, 25) to "Noël", FrenchHolidays.next(LocalDate.of(2026, 12, 4)))
        // After Christmas, the next one is in the following year.
        assertEquals(LocalDate.of(2027, 1, 1) to "Jour de l'an", FrenchHolidays.next(LocalDate.of(2026, 12, 26)))
    }

    @Test
    fun `date facts and their fields`() {
        val f = DateFacts.of(LocalDate.of(2026, 12, 5))
        assertEquals("samedi", f.weekday)
        assertEquals("décembre", f.month)
        assertTrue(f.weekend)
        assertEquals(49, f.week)
        val values = CommonFields.date(LocalDate.of(2026, 7, 14))
        assertEquals("oui", values["holiday"])
        assertEquals("Fête nationale", values["holiday_name"])
        assertEquals("mardi", values["weekday"])
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.DATE).map { it.id }.toSet(), values.keys)
        assertEquals(7, DateFacts.WEEKDAYS.size)
        assertEquals("lundi", DateFacts.WEEKDAYS.first())
    }

    @Test
    fun `time in words to the nearest five minutes`() {
        assertEquals("Il est dix heures et quart", WordClock.text(LocalTime.of(10, 14)))
        assertEquals("Il est midi", WordClock.text(LocalTime.of(11, 58)))
        assertEquals("Il est midi et demi", WordClock.text(LocalTime.of(12, 30)))
        assertEquals("Il est une heure et demie", WordClock.text(LocalTime.of(13, 31)))
        assertEquals("Il est minuit moins le quart", WordClock.text(LocalTime.of(23, 45)))
        assertEquals("Il est minuit", WordClock.text(LocalTime.of(23, 58)))
        assertEquals("Il est deux heures moins cinq", WordClock.text(LocalTime.of(13, 55)))
        assertEquals("Il est sept heures vingt-cinq", WordClock.text(LocalTime.of(7, 24)))
    }

    @Test
    fun `month grid starts on monday`() {
        val weeks = MonthGrid.weeks(YearMonth.of(2026, 12))
        assertEquals(5, weeks.size)
        assertNull(weeks[0][0]) // 1 December 2026 is a Tuesday
        assertEquals(LocalDate.of(2026, 12, 1), weeks[0][1])
        assertTrue(weeks.all { it.size == 7 })
        assertEquals(31, weeks.flatten().count { it != null })
        assertEquals(LocalDate.of(2026, 2, 1), MonthGrid.weeks(YearMonth.of(2026, 2))[0][6]) // a Sunday
    }

    @Test
    fun `progress of the year and the day`() {
        val p = TimeProgress.at(LocalDateTime.of(2026, 7, 2, 12, 0))
        assertEquals(50, TimeProgress.percent(p.year))
        assertEquals(50, TimeProgress.percent(p.day))
        assertEquals(0, TimeProgress.percent(TimeProgress.at(LocalDateTime.of(2026, 1, 1, 0, 0)).year))
        val values = CommonFields.progress(LocalDateTime.of(2026, 12, 4, 6, 0))
        assertEquals("25", values["day_percent"])
        assertEquals("49", values["week"])
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.PROGRESS).map { it.id }.toSet(), values.keys)
    }

    private fun near(expected: String, actual: ZonedDateTime?, minutes: Long = 4) {
        val e = LocalTime.parse(expected)
        val a = actual!!.toLocalTime()
        assertTrue("$expected vs $a", abs(java.time.Duration.between(e, a).toMinutes()) <= minutes)
    }

    @Test
    fun `sunrise and sunset in paris`() {
        val summer = SunDay.of(LocalDate.of(2026, 6, 21), 48.8566, 2.3522, paris)
        near("05:47", summer.sunrise)
        near("21:58", summer.sunset)
        val winter = SunDay.of(LocalDate.of(2026, 12, 21), 48.8566, 2.3522, paris)
        near("08:42", winter.sunrise)
        near("16:56", winter.sunset)
        assertTrue(winter.goldenMorningEnd!!.isAfter(winter.sunrise))
        assertTrue(winter.goldenEveningStart!!.isBefore(winter.sunset))
        assertTrue(winter.isDay(winter.noon))
        assertFalse(winter.golden(winter.noon))
        assertTrue(winter.golden(winter.sunset!!.minusMinutes(5)))
    }

    @Test
    fun `polar day and night have no rise`() {
        val tromso = ZoneId.of("Europe/Oslo")
        val night = SunDay.of(LocalDate.of(2026, 12, 21), 69.65, 18.96, tromso)
        assertNull(night.sunrise)
        assertFalse(night.polarDay)
        assertFalse(night.isDay(night.noon))
        val day = SunDay.of(LocalDate.of(2026, 6, 21), 69.65, 18.96, tromso)
        assertNull(day.sunset)
        assertTrue(day.polarDay)
        assertTrue(day.isDay(day.noon))
    }

    @Test
    fun `sun fields before sunrise and after sunset`() {
        val d = LocalDate.of(2026, 12, 21)
        val today = SunDay.of(d, 48.8566, 2.3522, paris)
        val tomorrow = SunDay.of(d.plusDays(1), 48.8566, 2.3522, paris)
        val morning = CommonFields.sun(today, tomorrow, d.atTime(8, 0).atZone(paris))
        assertEquals("non", morning["is_day"])
        assertTrue(morning["minutes_to_sunrise"]!!.toLong() in 38..46)
        assertTrue(morning["minutes_to_sunset"]!!.toLong() > 500)
        val evening = CommonFields.sun(today, tomorrow, d.atTime(22, 0).atZone(paris))
        assertNull(evening["minutes_to_sunset"])
        assertTrue(evening["minutes_to_sunrise"]!!.toLong() in 640..650) // tomorrow's
        assertTrue(CommonFields.fieldsFor(OfficialWidgetKind.SUN).map { it.id }.containsAll(morning.keys))
    }

    @Test
    fun `focus runs, ends, counts once and stops`() {
        val day = LocalDate.of(2026, 12, 4)
        val t0 = day.atTime(9, 0).atZone(paris).toInstant().toEpochMilli()
        val work = FocusState().start(FocusState.Phase.WORK, 25, t0, day)
        val running = work.at(t0 + 60_000, day)
        assertTrue(running.running)
        assertEquals(24 * 60_000L, running.leftMillis)
        assertEquals("oui", CommonFields.focus(work, t0 + 60_000, day)["focus_running"])
        val ended = work.at(t0 + 26 * 60_000, day)
        assertEquals(FocusState.Phase.IDLE, ended.phase)
        assertEquals(FocusState.Phase.WORK, ended.justFinished)
        assertEquals(1, ended.sessionsToday)
        // Stopped before its end: not counted, idle.
        val stopped = work.stop(t0 + 10 * 60_000, day)
        assertFalse(stopped.at(t0 + 30 * 60_000, day).running)
        assertEquals(0, stopped.at(t0 + 30 * 60_000, day).sessionsToday)
        assertEquals("non", CommonFields.focus(stopped, t0 + 30 * 60_000, day)["focus_running"])
        // The break after it keeps the count, and the next day starts again from 0.
        val brk = work.start(FocusState.Phase.BREAK, 5, t0 + 26 * 60_000, day)
        assertEquals(1, brk.sessions)
        assertEquals(0, brk.at(t0, day.plusDays(1)).sessionsToday)
        assertEquals(brk, FocusState.fromSettings(brk.toSettings()))
        // Ended late yesterday and never touched: not today's session, not « just finished » (revue #125).
        val late = day.atTime(23, 20).atZone(paris).toInstant().toEpochMilli()
        val night = FocusState().start(FocusState.Phase.WORK, 25, late, day, paris)
        val morning = night.at(day.plusDays(1).atTime(8, 0).atZone(paris).toInstant().toEpochMilli(), day.plusDays(1), paris)
        assertEquals(0, morning.sessionsToday)
        assertNull(morning.justFinished)
        assertEquals(1, night.at(late + 26 * 60_000, day, paris).sessionsToday)
        assertEquals(25, FocusState.minutes("abc", 25))
        assertEquals(50, FocusState.minutes(" 50 ", 25))
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.FOCUS).map { it.id }.toSet(), CommonFields.focus(brk, t0, day).keys)
    }

    @Test
    fun `breathing steps and lung size`() {
        val box = BreathPattern.BOX
        assertEquals(16, box.cycleSeconds)
        assertEquals("Inspirez", box.at(0).word)
        assertEquals(0.5f, box.at(2_000).fullness, 0.01f)
        assertEquals("Retenez", box.at(5_000).word)
        assertEquals(1f, box.at(5_000).fullness, 0.01f)
        assertEquals("Expirez", box.at(9_000).word)
        assertEquals(0f, box.at(13_000).fullness, 0.01f)
        assertEquals("Inspirez", box.at(16_500).word)
        assertEquals(box.at(0), box.at(-40_000))
        assertEquals(BreathPattern.RELAX, BreathPattern.of("relax"))
        assertEquals(BreathPattern.BOX, BreathPattern.of(null))
    }
}
