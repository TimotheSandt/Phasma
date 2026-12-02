package com.phasma.launcher.widgets.official

import com.phasma.launcher.core.calendar.CalendarEvent
import com.phasma.launcher.screenstates.TriggerConditions
import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.official.dev.CheckState
import com.phasma.launcher.widgets.official.dev.GitHubInbox
import com.phasma.launcher.widgets.official.dev.GitHubItem
import com.phasma.launcher.widgets.official.dev.RepoStatus
import com.phasma.launcher.widgets.official.dev.WorkflowRun
import com.phasma.launcher.widgets.official.f1.F1Race
import com.phasma.launcher.widgets.official.f1.F1SessionTime
import com.phasma.launcher.widgets.official.health.ActivityToday
import com.phasma.launcher.widgets.official.health.StepSource
import com.phasma.launcher.widgets.official.weather.CurrentWeather
import com.phasma.launcher.widgets.official.weather.DayWeather
import com.phasma.launcher.widgets.official.weather.Forecast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** T-99: fields published by the official widgets for Screen State conditions. */
class OfficialFieldsTest {

    @Test
    fun `every published value is a declared field of its kind`() {
        val weather = OfficialFields.weather(
            Forecast(CurrentWeather(6.44, 3.0, 80, 10.0, 61, true), emptyList(), listOf(DayWeather(LocalDate.now(), 61, 2.0, 8.0, 70, null, null))),
            LocalDateTime.now(),
        )
        assertEquals(OfficialFields.fieldsFor(OfficialWidgetKind.WEATHER).map { it.id }.toSet(), weather.keys)
        assertEquals(OfficialFields.fieldsFor(OfficialWidgetKind.BATTERY).map { it.id }.toSet(), OfficialFields.battery(40, true).keys)
        assertTrue(OfficialFields.fieldsFor(OfficialWidgetKind.F1_NEXT).map { it.id }.containsAll(OfficialFields.f1(null, Instant.now()).keys))
        assertTrue(OfficialFields.fieldsFor(OfficialWidgetKind.CLOCK).isEmpty())
    }

    @Test
    fun `weather fields compare as the conditions expect`() {
        val now = LocalDateTime.of(2026, 12, 2, 17, 5)
        val f = Forecast(
            CurrentWeather(6.44, 3.0, 80, 10.0, 61, false), emptyList(),
            listOf(DayWeather(now.toLocalDate(), 61, 2.0, 8.0, 70, null, null)),
            listOf(now.withMinute(0) to 0.0, now.withMinute(30) to 0.4),
        )
        val v = OfficialFields.weather(f, now)
        assertEquals("6.4", v["temperature"])
        assertEquals("Pluie faible", v["condition"])
        assertEquals("oui", v["rain_soon"])
        assertEquals("non", v["is_day"])
        assertTrue(TriggerConditions.evaluate("gt", v["temperature"], "5"))
        assertTrue(TriggerConditions.evaluate("eq", v["rain_soon"], "oui"))
        assertTrue(TriggerConditions.evaluate("contains", v["condition"], "pluie"))
    }

    @Test
    fun `f1 fields say when a session is live and during the weekend`() {
        val quali = F1SessionTime("Qualifications", Instant.parse("2026-12-05T14:00:00Z"))
        val race = F1SessionTime(F1Race.RACE, Instant.parse("2026-12-06T13:00:00Z"))
        val gp = F1Race("2026", 23, "GP d'Abu Dhabi", "Yas", "Abu Dhabi", "UAE", listOf(quali, race))
        val during = OfficialFields.f1(gp, Instant.parse("2026-12-06T13:30:00Z"))
        assertEquals("oui", during["session_live"])
        assertEquals("Course", during["session"])
        assertEquals("oui", during["race_weekend"])
        val before = OfficialFields.f1(gp, Instant.parse("2026-12-05T13:00:00Z"))
        assertEquals("non", before["session_live"])
        assertEquals("60", before["minutes_to_session"])
        assertEquals("non", OfficialFields.f1(gp, Instant.parse("2026-12-01T12:00:00Z"))["race_weekend"])
        assertEquals("non", OfficialFields.f1(null, Instant.now())["session_live"])
    }

    @Test
    fun `steps, agenda, github and countdown fields`() {
        assertEquals(mapOf("steps" to "8000", "goal_reached" to "non"), OfficialFields.steps(ActivityToday(8_000, source = StepSource.HEALTH_CONNECT), 10_000))
        val t = 1_000_000_000_000L
        val agenda = OfficialFields.agenda(listOf(CalendarEvent(1, "Cours", begin = t - 60_000, end = t + 60_000), CalendarEvent(2, "Sport", begin = t + 30 * 60_000, end = t + 90 * 60_000)), t)
        assertEquals("Cours", agenda["event_now"])
        assertEquals("oui", agenda["busy"])
        assertEquals("30", agenda["minutes_to_next"])
        val item = GitHubItem(1, "x", "u", "a/b", false, "CHANGES_REQUESTED", CheckState.FAILURE, null, true)
        assertEquals(mapOf("open" to "3", "failing" to "1", "changes_requested" to "1"), OfficialFields.inbox(GitHubInbox("me", 3, listOf(item))))
        val repo = OfficialFields.repo(RepoStatus("a/b", 2, 0, listOf(WorkflowRun("CI", "CI", "dev", CheckState.FAILURE, "", null))))
        assertEquals("oui", repo["ci_failed"])
        assertEquals("échec", repo["ci"])
        val paris = ZoneId.of("Europe/Paris")
        assertEquals("3", OfficialFields.countdown(mapOf("target" to "2026-12-05"), Instant.parse("2026-12-02T10:00:00Z"), paris)["days_left"])
        assertTrue(OfficialFields.countdown(emptyMap(), Instant.now(), paris).isEmpty())
    }

    @Test
    fun `numbers and cadence`() {
        assertEquals("7", OfficialFields.num(7.0))
        assertEquals("12.5", OfficialFields.num(12.46))
        assertTrue(OfficialRefreshCadence.due(OfficialWidgetKind.BATTERY, null, 0))
        assertFalse(OfficialRefreshCadence.due(OfficialWidgetKind.WEATHER, 0, 29 * 60_000L))
        assertTrue(OfficialRefreshCadence.due(OfficialWidgetKind.WEATHER, 0, 30 * 60_000L))
    }

    @Test
    fun `stale fields are dropped so a condition does not stay true (revue #97)`() {
        val min = 60_000L
        // Kept while young enough, even after a failed read.
        assertFalse(OfficialRefreshCadence.expired(OfficialWidgetKind.BATTERY, fetchedAt = 0, now = 9 * min))
        assertTrue(OfficialRefreshCadence.expired(OfficialWidgetKind.BATTERY, fetchedAt = 0, now = 10 * min))
        assertTrue(OfficialRefreshCadence.expired(OfficialWidgetKind.WEATHER, fetchedAt = 0, now = 3 * 60 * min))
        assertFalse(OfficialRefreshCadence.expired(OfficialWidgetKind.WEATHER, fetchedAt = 0, now = 2 * 60 * min))
        assertTrue(OfficialRefreshCadence.expired(OfficialWidgetKind.WEATHER, fetchedAt = null, now = 0))
    }
}
