package com.phasma.launcher.widgets.official

import com.phasma.launcher.core.calendar.CalendarEvent
import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.official.dev.CheckState
import com.phasma.launcher.widgets.official.dev.GitHubInbox
import com.phasma.launcher.widgets.official.dev.RepoStatus
import com.phasma.launcher.widgets.official.f1.DriverStanding
import com.phasma.launcher.widgets.official.f1.F1Race
import com.phasma.launcher.widgets.official.f1.Standings
import com.phasma.launcher.widgets.official.f1.TeamStanding
import com.phasma.launcher.widgets.official.f1live.LiveWindow
import com.phasma.launcher.widgets.official.health.ActivityToday
import com.phasma.launcher.widgets.official.health.HeartSummary
import com.phasma.launcher.widgets.official.health.SleepSummary
import com.phasma.launcher.widgets.official.weather.Forecast
import com.phasma.launcher.widgets.official.weather.WeatherCodes
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/** A value an official widget publishes for Screen State conditions (T-99): id and label. */
data class OfficialField(val id: String, val label: String)

/**
 * Fields published by the official widgets (T-99), so that a Screen State condition can read them
 * like a JSON widget's (`widget_data`, operators eq / gt / lt / contains). Yes / no values are
 * `oui` / `non`; numbers are plain (dot decimal). Pure, tested on the JVM.
 */
object OfficialFields {
    const val YES = "oui"
    const val NO = "non"

    private fun yn(b: Boolean) = if (b) YES else NO

    fun fieldsFor(kind: OfficialWidgetKind): List<OfficialField> = when (kind) {
        OfficialWidgetKind.WEATHER, OfficialWidgetKind.WEATHER_WEEK -> listOf(
            OfficialField("temperature", "Température (°C)"),
            OfficialField("condition", "Ciel (texte)"),
            OfficialField("rain_soon", "Pluie dans les 2 h (oui/non)"),
            OfficialField("rain_chance", "Risque de pluie aujourd'hui (%)"),
            OfficialField("tmax", "Maximum du jour (°C)"),
            OfficialField("is_day", "Il fait jour (oui/non)"),
        )
        OfficialWidgetKind.STEPS, OfficialWidgetKind.STEPS_WEEK -> listOf(
            OfficialField("steps", "Pas du jour"),
            OfficialField("goal_reached", "Objectif atteint (oui/non)"),
        )
        OfficialWidgetKind.HEART -> listOf(OfficialField("bpm", "Dernière fréquence cardiaque (bpm)"))
        OfficialWidgetKind.SLEEP -> listOf(OfficialField("sleep_minutes", "Sommeil de la nuit (minutes)"))
        OfficialWidgetKind.BATTERY -> listOf(
            OfficialField("level", "Niveau de batterie (%)"),
            OfficialField("charging", "En charge (oui/non)"),
        )
        OfficialWidgetKind.AGENDA, OfficialWidgetKind.NEXT_EVENT -> listOf(
            OfficialField("event_now", "Événement en cours (titre)"),
            OfficialField("busy", "Occupé maintenant (oui/non)"),
            OfficialField("next_title", "Prochain événement (titre)"),
            OfficialField("minutes_to_next", "Minutes avant le prochain"),
        )
        OfficialWidgetKind.F1_LIVE, OfficialWidgetKind.F1_NEXT, OfficialWidgetKind.F1_LIVE_TIMING,
        OfficialWidgetKind.F1_LIVE_POINTS, OfficialWidgetKind.F1_LIVE_DRIVER -> listOf(
            OfficialField("session_live", "Séance F1 en cours (oui/non)"),
            OfficialField("session", "Séance en cours ou prochaine (Course, Qualifications…)"),
            OfficialField("race_weekend", "Week-end de Grand Prix (oui/non)"),
            OfficialField("minutes_to_session", "Minutes avant la prochaine séance"),
            OfficialField("grand_prix", "Grand Prix (nom)"),
        )
        OfficialWidgetKind.F1_DRIVERS -> listOf(OfficialField("leader", "Leader du championnat pilotes (code)"), OfficialField("leader_points", "Points du leader"))
        OfficialWidgetKind.F1_TEAMS -> listOf(OfficialField("leader", "Écurie en tête"), OfficialField("leader_points", "Points de l'écurie en tête"))
        OfficialWidgetKind.F1_LAST -> emptyList()
        OfficialWidgetKind.GITHUB_INBOX -> listOf(
            OfficialField("open", "Éléments ouverts"),
            OfficialField("failing", "PR dont la CI échoue"),
            OfficialField("changes_requested", "PR avec changements demandés"),
        )
        OfficialWidgetKind.GITHUB_REPO -> listOf(
            OfficialField("ci", "Dernière CI (succès, échec, en cours)"),
            OfficialField("ci_failed", "Dernière CI en échec (oui/non)"),
            OfficialField("open_prs", "PR ouvertes"),
        )
        OfficialWidgetKind.COUNTDOWN -> listOf(OfficialField("days_left", "Jours restants"))
        else -> emptyList()
    }

    fun weather(f: Forecast, now: LocalDateTime): Map<String, String> = buildMap {
        put("temperature", num(f.current.temperature))
        put("condition", WeatherCodes.label(f.current.code))
        put("rain_soon", yn(hasRainSoon(f, now)))
        f.days.firstOrNull()?.rainChance?.let { put("rain_chance", it.toString()) }
        f.days.firstOrNull()?.let { put("tmax", num(it.max)) }
        put("is_day", yn(f.current.isDay))
    }

    /** True when a quarter of the next two hours has rain (from 0.1 mm). */
    private fun hasRainSoon(f: Forecast, now: LocalDateTime): Boolean =
        f.quarters.any { (t, mm) -> !t.isBefore(now.minusMinutes(15)) && t.isBefore(now.plusHours(2)) && mm >= 0.1 }

    fun steps(a: ActivityToday, goal: Long): Map<String, String> = mapOf("steps" to a.steps.toString(), "goal_reached" to yn(a.steps >= goal))

    fun heart(h: HeartSummary): Map<String, String> = buildMap { h.lastBpm?.let { put("bpm", it.toString()) } }

    fun sleep(s: SleepSummary?): Map<String, String> = mapOf("sleep_minutes" to (s?.asleep?.toMinutes() ?: 0L).toString())

    fun battery(percent: Int, charging: Boolean): Map<String, String> = mapOf("level" to percent.toString(), "charging" to yn(charging))

    fun agenda(events: List<CalendarEvent>, now: Long): Map<String, String> {
        val current = events.firstOrNull { !it.allDay && it.begin <= now && now < it.end }
        val next = events.filter { !it.allDay && it.begin > now }.minByOrNull { it.begin }
        return buildMap {
            put("event_now", current?.title.orEmpty())
            put("busy", yn(current != null))
            put("next_title", next?.title.orEmpty())
            next?.let { put("minutes_to_next", ((it.begin - now) / 60_000).toString()) }
        }
    }

    fun f1(race: F1Race?, now: Instant): Map<String, String> {
        val live = LiveWindow.current(race, now)
        val next = LiveWindow.next(race, now)
        val weekend = race != null && race.sessions.isNotEmpty() &&
            !now.isBefore(race.sessions.first().start.minus(Duration.ofHours(12))) &&
            now.isBefore(race.sessions.last().start.plus(LiveWindow.length(race.sessions.last())))
        return buildMap {
            put("session_live", yn(live != null))
            put("session", (live ?: next)?.name.orEmpty())
            put("race_weekend", yn(weekend))
            next?.let { put("minutes_to_session", Duration.between(now, it.start).toMinutes().coerceAtLeast(0).toString()) }
            put("grand_prix", race?.name.orEmpty())
        }
    }

    fun drivers(s: Standings<DriverStanding>): Map<String, String> =
        s.rows.firstOrNull()?.let { mapOf("leader" to it.code, "leader_points" to num(it.points)) }.orEmpty()

    fun teams(s: Standings<TeamStanding>): Map<String, String> =
        s.rows.firstOrNull()?.let { mapOf("leader" to it.name, "leader_points" to num(it.points)) }.orEmpty()

    fun inbox(i: GitHubInbox): Map<String, String> = mapOf(
        "open" to i.total.toString(),
        "failing" to i.items.count { it.isPullRequest && it.checks == CheckState.FAILURE }.toString(),
        "changes_requested" to i.items.count { it.review == "CHANGES_REQUESTED" }.toString(),
    )

    fun repo(r: RepoStatus): Map<String, String> {
        val last = r.runs.firstOrNull()?.state
        return buildMap {
            put("ci", when (last) {
                CheckState.SUCCESS -> "succès"
                CheckState.FAILURE -> "échec"
                CheckState.PENDING -> "en cours"
                else -> ""
            })
            put("ci_failed", yn(last == CheckState.FAILURE))
            put("open_prs", r.openPulls.toString())
        }
    }

    fun countdown(settings: Map<String, String>, now: Instant, zone: ZoneId): Map<String, String> {
        val target = Countdown.parse(settings[OfficialSettingsSpec.TARGET], zone) ?: return emptyMap()
        return mapOf("days_left" to Countdown.daysUntil(target.at, now.atZone(zone).toLocalDate()).toString())
    }

    /** `12.5`, `7` (no trailing `.0`), dot decimal for the `gt` / `lt` operators. */
    fun num(value: Double): String {
        val rounded = (value * 10).roundToInt() / 10.0
        return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else "%.1f".format(Locale.ROOT, rounded)
    }
}
