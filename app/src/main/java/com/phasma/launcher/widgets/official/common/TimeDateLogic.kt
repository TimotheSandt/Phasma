package com.phasma.launcher.widgets.official.common

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.util.Locale
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

private val FR = Locale.FRENCH

/** French public holidays (T-130), for the date widgets and the « jour férié » condition. Pure. */
object FrenchHolidays {
    /** Easter Sunday of [year] (anonymous Gregorian algorithm). */
    fun easter(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }

    /** Holidays of metropolitan France in [year], by date. */
    fun of(year: Int): Map<LocalDate, String> {
        val e = easter(year)
        return sortedMapOf(
            LocalDate.of(year, 1, 1) to "Jour de l'an",
            e.plusDays(1) to "Lundi de Pâques",
            LocalDate.of(year, 5, 1) to "Fête du Travail",
            LocalDate.of(year, 5, 8) to "Victoire 1945",
            e.plusDays(39) to "Ascension",
            e.plusDays(50) to "Lundi de Pentecôte",
            LocalDate.of(year, 7, 14) to "Fête nationale",
            LocalDate.of(year, 8, 15) to "Assomption",
            LocalDate.of(year, 11, 1) to "Toussaint",
            LocalDate.of(year, 11, 11) to "Armistice 1918",
            LocalDate.of(year, 12, 25) to "Noël",
        )
    }

    fun nameOf(date: LocalDate): String? = of(date.year)[date]

    /** The next holiday from [from] (included), within a year. */
    fun next(from: LocalDate): Pair<LocalDate, String> =
        (of(from.year) + of(from.year + 1)).entries.filter { !it.key.isBefore(from) }.minBy { it.key }.toPair()
}

/** What the « Date » widget shows and publishes (T-130). Pure. */
data class DateFacts(
    val date: LocalDate,
    val weekday: String,
    val month: String,
    val weekend: Boolean,
    val holiday: String?,
    val dayOfYear: Int,
    val week: Int,
) {
    companion object {
        /** French names of the days, Monday first (the « Jour de la semaine » condition lists them). */
        val WEEKDAYS: List<String> = DayOfWeek.entries.map { it.getDisplayName(TextStyle.FULL, FR) }
        val MONTHS: List<String> = java.time.Month.entries.map { it.getDisplayName(TextStyle.FULL, FR) }

        fun of(date: LocalDate) = DateFacts(
            date = date,
            weekday = date.dayOfWeek.getDisplayName(TextStyle.FULL, FR),
            month = date.month.getDisplayName(TextStyle.FULL, FR),
            weekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY,
            holiday = FrenchHolidays.nameOf(date),
            dayOfYear = date.dayOfYear,
            week = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
        )
    }
}

/** How much of the year, month, week and day has passed (T-130, « Life in dots » of Nothing). Pure. */
data class TimeProgress(val year: Double, val month: Double, val week: Double, val day: Double) {
    companion object {
        fun at(now: LocalDateTime): TimeProgress {
            val date = now.toLocalDate()
            val secondOfDay = now.toLocalTime().toSecondOfDay().toDouble()
            val day = secondOfDay / 86_400.0
            val year = (date.dayOfYear - 1 + day) / date.lengthOfYear()
            val month = (date.dayOfMonth - 1 + day) / date.lengthOfMonth()
            val week = (date.dayOfWeek.value - 1 + day) / 7.0
            return TimeProgress(year, month, week, day)
        }

        /** `42` for 0.423 (floor, so 100 only at the very end). */
        fun percent(fraction: Double): Int = (fraction * 100).toInt().coerceIn(0, 100)
    }
}

/** French time in words, to the nearest five minutes (T-130, « Il est dix heures et quart »). Pure. */
object WordClock {
    private val HOURS = listOf("minuit", "une heure", "deux heures", "trois heures", "quatre heures", "cinq heures", "six heures",
        "sept heures", "huit heures", "neuf heures", "dix heures", "onze heures", "midi")

    private fun hourName(hour24: Int): String = when (val h = hour24 % 24) {
        0 -> HOURS[0]
        12 -> HOURS[12]
        else -> HOURS[if (h > 12) h - 12 else h]
    }

    fun text(time: LocalTime): String {
        val rounded = ((time.minute + 2) / 5) * 5
        val hour = if (rounded == 60) time.hour + 1 else time.hour
        val minute = rounded % 60
        val noonOrMidnight = hour % 12 == 0
        val words = when (minute) {
            0 -> hourName(hour)
            5 -> "${hourName(hour)} cinq"
            10 -> "${hourName(hour)} dix"
            15 -> "${hourName(hour)} et quart"
            20 -> "${hourName(hour)} vingt"
            25 -> "${hourName(hour)} vingt-cinq"
            30 -> "${hourName(hour)} et ${if (noonOrMidnight) "demi" else "demie"}"
            35 -> "${hourName(hour + 1)} moins vingt-cinq"
            40 -> "${hourName(hour + 1)} moins vingt"
            45 -> "${hourName(hour + 1)} moins le quart"
            50 -> "${hourName(hour + 1)} moins dix"
            else -> "${hourName(hour + 1)} moins cinq"
        }
        return "Il est $words"
    }
}

/** Weeks of a month, Monday first, with null outside the month (T-130, « Calendrier du mois »). Pure. */
object MonthGrid {
    fun weeks(month: java.time.YearMonth): List<List<LocalDate?>> {
        val first = month.atDay(1)
        val lead = first.dayOfWeek.value - 1
        val cells = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        return cells.chunked(7).map { it + List(7 - it.size) { null } }
    }
}

/**
 * Sun of a day at a place (T-130): rise, set, solar noon, golden hours (sun under 6°) and civil
 * twilight (6° below), from the NOAA approximations (a minute or two off). A null time: the sun
 * does not cross that height that day (polar day or night). Pure.
 */
data class SunDay(
    val sunrise: ZonedDateTime?,
    val sunset: ZonedDateTime?,
    val noon: ZonedDateTime,
    /** Morning golden hour ends / evening one starts (sun at 6°). */
    val goldenMorningEnd: ZonedDateTime?,
    val goldenEveningStart: ZonedDateTime?,
    val dawn: ZonedDateTime?,
    val dusk: ZonedDateTime?,
    /** True when the sun never sets this day (no rise or set, sun up at noon). */
    val polarDay: Boolean = false,
) {
    val dayLength: Duration? get() = if (sunrise != null && sunset != null) Duration.between(sunrise, sunset) else null

    fun isDay(now: ZonedDateTime): Boolean = when {
        sunrise != null && sunset != null -> !now.isBefore(sunrise) && now.isBefore(sunset)
        else -> polarDay
    }

    /** In a golden hour: sun up and under 6° (morning or evening). */
    fun golden(now: ZonedDateTime): Boolean =
        (sunrise != null && goldenMorningEnd != null && !now.isBefore(sunrise) && now.isBefore(goldenMorningEnd)) ||
            (sunset != null && goldenEveningStart != null && !now.isBefore(goldenEveningStart) && now.isBefore(sunset))

    companion object {
        private const val RISE_ZENITH = 90.833
        private const val GOLDEN_ZENITH = 84.0
        private const val CIVIL_ZENITH = 96.0

        fun of(date: LocalDate, latitude: Double, longitude: Double, zone: ZoneId): SunDay {
            val gamma = 2 * Math.PI / (if (date.isLeapYear) 366 else 365) * (date.dayOfYear - 1)
            val eqTime = 229.18 * (0.000075 + 0.001868 * cos(gamma) - 0.032077 * sin(gamma) -
                0.014615 * cos(2 * gamma) - 0.040849 * sin(2 * gamma))
            val decl = 0.006918 - 0.399912 * cos(gamma) + 0.070257 * sin(gamma) - 0.006758 * cos(2 * gamma) +
                0.000907 * sin(2 * gamma) - 0.002697 * cos(3 * gamma) + 0.00148 * sin(3 * gamma)
            val lat = Math.toRadians(latitude)
            val midnightUtc = date.atStartOfDay(ZoneId.of("UTC"))
            fun at(minutesUtc: Double): ZonedDateTime =
                midnightUtc.plusSeconds((minutesUtc * 60).roundToLong()).withZoneSameInstant(zone)
            fun hourAngle(zenith: Double): Double? {
                val c = cos(Math.toRadians(zenith)) / (cos(lat) * cos(decl)) - tan(lat) * tan(decl)
                return if (c < -1 || c > 1) null else Math.toDegrees(acos(c))
            }
            val noonMinutes = 720 - 4 * longitude - eqTime
            fun pair(zenith: Double): Pair<ZonedDateTime?, ZonedDateTime?> = hourAngle(zenith)?.let { ha ->
                at(720 - 4 * (longitude + ha) - eqTime) to at(720 - 4 * (longitude - ha) - eqTime)
            } ?: (null to null)
            val (rise, set) = pair(RISE_ZENITH)
            val (goldenEnd, goldenStart) = pair(GOLDEN_ZENITH)
            val (dawn, dusk) = pair(CIVIL_ZENITH)
            // No rise: polar day when the noon sun is above the horizon.
            val polarDay = rise == null && 90 - Math.toDegrees(kotlin.math.abs(lat - decl)) > 0
            return SunDay(rise, set, at(noonMinutes), goldenEnd, goldenStart, dawn, dusk, polarDay)
        }
    }
}

/**
 * Pomodoro of the « Focus » widget (T-130): a work run then a break, each started by a tap. The
 * state lives in the widget's settings ([toSettings]); [at] gives the view at a moment without
 * writing (a run that ended counts once in [sessionsToday]). Pure.
 */
data class FocusState(
    val phase: Phase = Phase.IDLE,
    /** End of the running phase; null while idle or paused. */
    val endsAt: Long? = null,
    /** Time left of a paused phase. */
    val pausedLeft: Long? = null,
    val sessions: Int = 0,
    /** Day ([LocalDate] text) of [sessions]: they start again from 0 each day. */
    val day: String = "",
) {
    enum class Phase(val label: String) { IDLE("arrêt"), WORK("travail"), BREAK("pause") }

    data class View(val phase: Phase, val leftMillis: Long, val running: Boolean, val sessionsToday: Int, val justFinished: Phase?)

    fun at(now: Long, today: LocalDate): View {
        val sameDay = day == today.toString()
        val base = if (sameDay) sessions else 0
        val end = endsAt
        return when {
            phase == Phase.IDLE -> View(Phase.IDLE, 0, false, base, null)
            end == null -> View(phase, pausedLeft ?: 0, false, base, null)
            now >= end -> View(Phase.IDLE, 0, false, base + if (phase == Phase.WORK) 1 else 0, phase)
            else -> View(phase, end - now, true, base, null)
        }
    }

    /** State with the finished phase folded in (count and day), before an action. */
    private fun settled(now: Long, today: LocalDate): FocusState {
        val v = at(now, today)
        return if (v.justFinished != null || day != today.toString()) {
            FocusState(phase = if (v.justFinished != null) Phase.IDLE else phase, endsAt = if (v.justFinished != null) null else endsAt,
                pausedLeft = if (v.justFinished != null) null else pausedLeft, sessions = v.sessionsToday, day = today.toString())
        } else this
    }

    fun start(next: Phase, minutes: Int, now: Long, today: LocalDate): FocusState =
        settled(now, today).copy(phase = next, endsAt = now + minutes * 60_000L, pausedLeft = null, day = today.toString())

    fun pause(now: Long, today: LocalDate): FocusState {
        val s = settled(now, today)
        val end = s.endsAt ?: return s
        return s.copy(endsAt = null, pausedLeft = end - now)
    }

    fun resume(now: Long, today: LocalDate): FocusState {
        val s = settled(now, today)
        val left = s.pausedLeft ?: return s
        return s.copy(endsAt = now + left, pausedLeft = null)
    }

    fun stop(now: Long, today: LocalDate): FocusState = settled(now, today).copy(phase = Phase.IDLE, endsAt = null, pausedLeft = null)

    fun toSettings(): Map<String, String> = buildMap {
        put(K_PHASE, phase.name)
        endsAt?.let { put(K_END, it.toString()) }
        pausedLeft?.let { put(K_LEFT, it.toString()) }
        put(K_SESSIONS, sessions.toString())
        put(K_DAY, day)
    }

    companion object {
        private const val K_PHASE = "focus.phase"
        private const val K_END = "focus.end"
        private const val K_LEFT = "focus.left"
        private const val K_SESSIONS = "focus.sessions"
        private const val K_DAY = "focus.day"
        val KEYS = setOf(K_PHASE, K_END, K_LEFT, K_SESSIONS, K_DAY)
        const val DEFAULT_WORK = 25
        const val DEFAULT_BREAK = 5

        fun fromSettings(s: Map<String, String>) = FocusState(
            phase = s[K_PHASE]?.let { p -> Phase.entries.firstOrNull { it.name == p } } ?: Phase.IDLE,
            endsAt = s[K_END]?.toLongOrNull(),
            pausedLeft = s[K_LEFT]?.toLongOrNull(),
            sessions = s[K_SESSIONS]?.toIntOrNull() ?: 0,
            day = s[K_DAY].orEmpty(),
        )

        /** Minutes of a setting (1 to 180), or [default]. */
        fun minutes(text: String?, default: Int): Int = text?.trim()?.toIntOrNull()?.takeIf { it in 1..180 } ?: default
    }
}

/** Guided breathing of the « Respiration » widget (T-130). Pure. */
enum class BreathPattern(val label: String, val steps: List<Pair<String, Int>>) {
    BOX("Carré 4-4-4-4", listOf("Inspirez" to 4, "Retenez" to 4, "Expirez" to 4, "Retenez" to 4)),
    RELAX("4-7-8", listOf("Inspirez" to 4, "Retenez" to 7, "Expirez" to 8)),
    COHERENCE("Cohérence 5-5", listOf("Inspirez" to 5, "Expirez" to 5));

    val cycleSeconds: Int get() = steps.sumOf { it.second }

    /** Step shown [elapsedMillis] after the start: its word, its progress (0..1), and the lung size (0..1). */
    data class Moment(val word: String, val progress: Float, val fullness: Float, val secondsLeft: Int)

    fun at(elapsedMillis: Long): Moment {
        var t = (elapsedMillis % (cycleSeconds * 1000L)).toFloat() / 1000f
        var fullness = 0f
        for ((word, seconds) in steps) {
            if (t < seconds) {
                val p = t / seconds
                val f = when (word) {
                    "Inspirez" -> p
                    "Expirez" -> 1 - p
                    else -> fullness
                }
                return Moment(word, p, f, (seconds - t).toInt() + 1)
            }
            t -= seconds
            fullness = when (word) {
                "Inspirez" -> 1f
                "Expirez" -> 0f
                else -> fullness
            }
        }
        return Moment(steps.first().first, 0f, 0f, steps.first().second)
    }

    companion object {
        fun of(id: String?): BreathPattern = entries.firstOrNull { it.name.equals(id, ignoreCase = true) } ?: BOX
    }
}

/** `2 h 05`, `12 min`, `maintenant`. Pure. */
object ShortDurations {
    fun text(d: Duration): String {
        val minutes = d.toMinutes().coerceAtLeast(0)
        return when {
            minutes == 0L -> "maintenant"
            minutes < 60 -> "$minutes min"
            else -> "${minutes / 60} h ${"%02d".format(Locale.ROOT, minutes % 60)}"
        }
    }

    fun minutesBetween(from: Instant, to: Instant): Long = ChronoUnit.MINUTES.between(from, to)
}
