package com.phasma.launcher.widgets.official

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class TimeWidgetsLogicTest {

    private val paris = ZoneId.of("Europe/Paris")

    @Test
    fun `durations are formatted for the stopwatch and the timer`() {
        assertEquals("00:00.00", Durations.stopwatch(0))
        assertEquals("01:02.34", Durations.stopwatch(62_345))
        assertEquals("01:02", Durations.stopwatch(62_345, hundredths = false))
        assertEquals("1:00:05", Durations.stopwatch(3_605_000))
        assertEquals("00:00.00", Durations.stopwatch(-5))
        assertEquals("5:00", Durations.timer(300_000))
        assertEquals("0:01", Durations.timer(1)) // rounded up: never 0:00 while running
        assertEquals("1:00:00", Durations.timer(3_600_000))
        assertEquals("30 s", Durations.preset(30))
        assertEquals("5 min", Durations.preset(300))
        assertEquals("1 min 30 s", Durations.preset(90))
        assertEquals("1 h", Durations.preset(3_600))
        assertEquals("1 h 30", Durations.preset(5_400))
    }

    @Test
    fun `stopwatch runs, pauses, keeps laps and survives a round trip through the settings`() {
        var sw = StopwatchState().start(1_000)
        assertTrue(sw.running)
        assertEquals(500, sw.elapsed(1_500))
        sw = sw.lap(1_500).lap(2_200)
        assertEquals(listOf(700L, 500L), sw.lapDurations())
        sw = sw.pause(3_000)
        assertFalse(sw.running)
        assertEquals(2_000, sw.elapsed(99_999))
        assertEquals(sw, sw.lap(4_000)) // no lap while paused
        sw = sw.start(10_000)
        assertEquals(2_500, sw.elapsed(10_500))
        assertEquals(sw, StopwatchState.fromSettings(sw.toSettings()))
        assertEquals(StopwatchState(), sw.reset())
        assertTrue(StopwatchState().toSettings().isEmpty())
        // A clock set back never gives a negative time.
        assertEquals(0, StopwatchState().start(5_000).elapsed(4_000))
    }

    @Test
    fun `stopwatch reads broken settings as reset`() {
        assertEquals(StopwatchState(), StopwatchState.fromSettings(mapOf("sw.since" to "x", "sw.acc" to "-4", "sw.laps" to "a,")))
    }

    @Test
    fun `stopwatch keeps the last laps only`() {
        var sw = StopwatchState().start(0)
        repeat(StopwatchState.MAX_LAPS + 5) { sw = sw.lap(it * 10L + 10) }
        assertEquals(StopwatchState.MAX_LAPS, sw.laps.size)
    }

    @Test
    fun `beyond the lap limit the oldest kept lap still has its own duration (revue #90)`() {
        var sw = StopwatchState().start(0)
        repeat(StopwatchState.MAX_LAPS + 1) { sw = sw.lap((it + 1) * 1_000L) } // laps of 1 s each
        assertEquals(StopwatchState.MAX_LAPS, sw.laps.size)
        assertTrue(sw.lapDurations().all { it == 1_000L })
        assertEquals(sw, StopwatchState.fromSettings(sw.toSettings()))
    }

    @Test
    fun `a past countdown counts calendar days (revue #90)`() {
        val today = LocalDate.of(2026, 12, 2)
        assertEquals("Passé depuis 1 j", Countdown.pastText(ZonedDateTime.of(2026, 12, 1, 23, 0, 0, 0, paris), today))
        assertEquals("Passé depuis 1 j", Countdown.pastText(ZonedDateTime.of(2026, 12, 1, 0, 0, 0, 0, paris), today))
        assertEquals("C'est aujourd'hui !", Countdown.pastText(ZonedDateTime.of(2026, 12, 2, 8, 0, 0, 0, paris), today))
        assertEquals("Passé depuis 30 j", Countdown.pastText(ZonedDateTime.of(2026, 11, 2, 8, 0, 0, 0, paris), today))
    }

    @Test
    fun `timer counts down and finishes`() {
        val t = TimerState.start(now = 1_000, seconds = 60)
        assertTrue(t.running(1_000))
        assertEquals(30_000, t.remaining(31_000))
        assertEquals(0.5f, t.progress(31_000), 0.001f)
        assertFalse(t.running(61_000))
        assertTrue(t.finished(61_000))
        assertEquals(0, t.remaining(90_000))
        assertEquals(t, TimerState.fromSettings(t.toSettings()))
        assertFalse(TimerState().finished(0))
    }

    @Test
    fun `timer presets are parsed in minutes`() {
        assertEquals(listOf(30, 60, 300, 1_500), TimerState.parsePresets("25, 1, 5, 0.5, 5"))
        assertEquals(listOf(60, 300), TimerState.parsePresets("1,5")) // a comma separates, never a decimal
        assertEquals(TimerState.DEFAULT_PRESETS, TimerState.parsePresets(""))
        assertEquals(TimerState.DEFAULT_PRESETS, TimerState.parsePresets("abc, -3, 99999"))
        assertEquals(8, TimerState.parsePresets("1 2 3 4 5 6 7 8 9 10").size)
    }

    @Test
    fun `countdown dates are read in both formats, with an optional time`() {
        val a = Countdown.parse("2027-07-14", paris)!!
        assertEquals(ZonedDateTime.of(2027, 7, 14, 0, 0, 0, 0, paris), a.at)
        assertFalse(a.hasTime)
        val b = Countdown.parse(" 14/07/2027 18:30 ", paris)!!
        assertEquals(ZonedDateTime.of(2027, 7, 14, 18, 30, 0, 0, paris), b.at)
        assertTrue(b.hasTime)
        assertEquals(a.at, Countdown.parse("2027-07-14T0:00", paris)!!.at)
        assertNull(Countdown.parse("", paris))
        assertNull(Countdown.parse("2027-13-01", paris))
        assertNull(Countdown.parse("2027-07-14 25:00", paris))
        assertNull(Countdown.parse("2027-07-14 10:00 extra", paris))
        assertNull(Countdown.parse("demain", paris))
    }

    @Test
    fun `countdown remaining time rounds up and says when it is past`() {
        val target = ZonedDateTime.of(2027, 1, 2, 12, 0, 0, 0, paris)
        val r = Countdown.remaining(target, ZonedDateTime.of(2027, 1, 1, 10, 30, 30, 0, paris))
        assertEquals(Countdown.Remaining(days = 1, hours = 1, minutes = 30, past = false), r)
        val past = Countdown.remaining(target, target.plusDays(3).plusMinutes(5))
        assertTrue(past.past)
        assertEquals(3, past.days)
        assertEquals(12, Countdown.daysUntil(target, LocalDate.of(2026, 12, 21)))
    }

    @Test
    fun `world clocks parse zones, label cities and offsets`() {
        assertEquals(listOf(ZoneId.of("Asia/Tokyo"), paris), WorldClocks.parse("Asia/Tokyo, Nowhere/City,Europe/Paris,Asia/Tokyo"))
        assertEquals(WorldClocks.DEFAULT_ZONES.map(ZoneId::of), WorldClocks.parse(null))
        assertEquals(WorldClocks.MAX_ZONES, WorldClocks.parse(WorldClocks.search("", limit = 20).joinToString(",")).size)
        assertEquals("Buenos Aires", WorldClocks.city(ZoneId.of("America/Argentina/Buenos_Aires")))
        val winter = Instant.parse("2027-01-15T12:00:00Z")
        assertEquals("+8 h", WorldClocks.offsetLabel(ZoneId.of("Asia/Tokyo"), paris, winter))
        assertEquals("-6 h", WorldClocks.offsetLabel(ZoneId.of("America/New_York"), paris, winter))
        assertEquals("+4 h 30", WorldClocks.offsetLabel(ZoneId.of("Asia/Kolkata"), paris, winter))
        assertEquals("même heure", WorldClocks.offsetLabel(ZoneId.of("Europe/Berlin"), paris, winter))
        val lateEvening = Instant.parse("2027-01-15T22:00:00Z")
        assertEquals("demain", WorldClocks.dayShift(ZoneId.of("Asia/Tokyo"), paris, lateEvening))
        assertNull(WorldClocks.dayShift(ZoneId.of("America/New_York"), paris, lateEvening))
    }

    @Test
    fun `zone search ignores case and accents and hides technical zones`() {
        val all = listOf("Europe/Paris", "America/Sao_Paulo", "Etc/GMT+1", "UTC", "America/New_York")
        assertEquals(listOf("America/Sao_Paulo"), WorldClocks.search("são paulo", all))
        assertEquals(listOf("America/New_York"), WorldClocks.search("YORK", all))
        assertEquals(listOf("America/New_York", "America/Sao_Paulo", "Europe/Paris"), WorldClocks.search("", all))
    }

    @Test
    fun `clock hands angles`() {
        assertEquals(ClockHands.Angles(0f, 0f, 0f), ClockHands.of(LocalTime.MIDNIGHT))
        val a = ClockHands.of(LocalTime.of(15, 30, 15))
        assertEquals(105.125f, a.hour, 0.01f)
        assertEquals(181.5f, a.minute, 0.01f)
        assertEquals(90f, a.second, 0.01f)
    }

    @Test
    fun `moon phases at known dates`() {
        // New moon on 2026-01-18 19:52 UTC, full moon on 2026-02-01 22:09 UTC (published ephemerides).
        val newMoon = MoonPhase.at(Instant.parse("2026-01-18T20:00:00Z").toEpochMilli())
        assertTrue(newMoon.illumination < 0.02)
        assertEquals("Nouvelle lune", newMoon.name)
        val full = MoonPhase.at(Instant.parse("2026-02-01T22:00:00Z").toEpochMilli())
        assertTrue(full.illumination > 0.98)
        assertEquals("Pleine lune", full.name)
        val waxing = MoonPhase.at(Instant.parse("2026-01-25T12:00:00Z").toEpochMilli())
        assertTrue(waxing.waxing)
        assertTrue(waxing.illumination in 0.3..0.7)
        val wait = MoonPhase.untilNextFull(Instant.parse("2026-01-18T20:00:00Z").toEpochMilli())
        assertEquals(14.8, wait / 86_400_000.0, 0.5)
    }

    @Test
    fun `next alarm text`() {
        assertEquals("dans 25 min", NextAlarmText.until(25 * 60_000L, 0))
        assertEquals("dans 7 h 05", NextAlarmText.until((7 * 60 + 5) * 60_000L, 0))
        assertEquals("dans 2 j", NextAlarmText.until(50 * 3_600_000L, 0))
        assertNull(NextAlarmText.until(0, 1))
    }
}
