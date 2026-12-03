package com.phasma.launcher.widgets.official

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** Formats of durations shown by the time widgets (T-90). Pure. */
object Durations {

    /** `1:02:03.4` above an hour, `02:03.45` below ([hundredths]) or `02:03`. Negative = 0. */
    fun stopwatch(millis: Long, hundredths: Boolean = true): String {
        val ms = millis.coerceAtLeast(0)
        val h = ms / 3_600_000
        val m = ms / 60_000 % 60
        val s = ms / 1_000 % 60
        val cs = ms / 10 % 100
        return when {
            h > 0 -> "%d:%02d:%02d".format(Locale.ROOT, h, m, s)
            hundredths -> "%02d:%02d.%02d".format(Locale.ROOT, m, s, cs)
            else -> "%02d:%02d".format(Locale.ROOT, m, s)
        }
    }

    /** Remaining time of a timer, rounded up to the second: `4:59`, `1:00:00`. */
    fun timer(millis: Long): String {
        val total = (millis.coerceAtLeast(0) + 999) / 1_000
        val h = total / 3_600
        val m = total / 60 % 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, s) else "%d:%02d".format(Locale.ROOT, m, s)
    }

    /** Short label of a preset: `30 s`, `5 min`, `1 h 30`. */
    fun preset(seconds: Int): String = when {
        seconds < 60 -> "$seconds s"
        seconds % 3_600 == 0 -> "${seconds / 3_600} h"
        seconds >= 3_600 -> "${seconds / 3_600} h ${"%02d".format(Locale.ROOT, seconds / 60 % 60)}"
        seconds % 60 == 0 -> "${seconds / 60} min"
        else -> "${seconds / 60} min ${seconds % 60} s"
    }
}

/**
 * Stopwatch state (T-90), kept in the widget's settings so it runs on while the launcher is
 * closed: wall-clock times (not elapsedRealtime, which restarts at boot). Pure: every change
 * takes the time [now] in epoch milliseconds.
 */
data class StopwatchState(
    /** Start of the current run, or null while paused / reset. */
    val runningSince: Long? = null,
    /** Time measured by the previous runs. */
    val accumulated: Long = 0,
    /** Total time at each lap, oldest first (at most [MAX_LAPS]). */
    val laps: List<Long> = emptyList(),
    /** Total time at the end of the last lap dropped by [MAX_LAPS] (start of the oldest kept lap). */
    val lapBase: Long = 0,
) {
    val running: Boolean get() = runningSince != null

    fun elapsed(now: Long): Long = accumulated + (runningSince?.let { (now - it).coerceAtLeast(0) } ?: 0)

    fun start(now: Long): StopwatchState = if (running) this else copy(runningSince = now)

    fun pause(now: Long): StopwatchState = if (!running) this else copy(runningSince = null, accumulated = elapsed(now))

    fun reset(): StopwatchState = StopwatchState()

    fun lap(now: Long): StopwatchState {
        if (!running) return this
        val all = laps + elapsed(now)
        if (all.size <= MAX_LAPS) return copy(laps = all)
        val dropped = all.size - MAX_LAPS
        return copy(laps = all.drop(dropped), lapBase = all[dropped - 1])
    }

    /** Duration of each lap, newest first (what the widget lists). */
    fun lapDurations(): List<Long> = laps.mapIndexed { i, t -> t - (laps.getOrNull(i - 1) ?: lapBase) }.reversed()

    fun toSettings(): Map<String, String> = buildMap {
        runningSince?.let { put(KEY_SINCE, it.toString()) }
        if (accumulated > 0) put(KEY_ACC, accumulated.toString())
        if (laps.isNotEmpty()) put(KEY_LAPS, laps.joinToString(","))
        if (lapBase > 0) put(KEY_LAP_BASE, lapBase.toString())
    }

    companion object {
        const val MAX_LAPS = 99
        private const val KEY_SINCE = "sw.since"
        private const val KEY_ACC = "sw.acc"
        private const val KEY_LAPS = "sw.laps"
        private const val KEY_LAP_BASE = "sw.lapbase"
        val KEYS = setOf(KEY_SINCE, KEY_ACC, KEY_LAPS, KEY_LAP_BASE)

        fun fromSettings(settings: Map<String, String>): StopwatchState = StopwatchState(
            runningSince = settings[KEY_SINCE]?.toLongOrNull(),
            accumulated = settings[KEY_ACC]?.toLongOrNull()?.coerceAtLeast(0) ?: 0,
            laps = settings[KEY_LAPS]?.split(',')?.mapNotNull { it.trim().toLongOrNull() }.orEmpty(),
            lapBase = settings[KEY_LAP_BASE]?.toLongOrNull()?.coerceAtLeast(0) ?: 0,
        )
    }
}

/**
 * Timer state (T-90). The ringing is done by the phone's clock app (AlarmClock.ACTION_SET_TIMER),
 * which PHASMA cannot stop afterwards; this state only drives the countdown shown on the widget.
 */
data class TimerState(val endsAt: Long? = null, val durationMs: Long = 0) {

    fun remaining(now: Long): Long = endsAt?.let { (it - now).coerceAtLeast(0) } ?: 0

    fun running(now: Long): Boolean = endsAt != null && now < endsAt

    /** Done but not cleared yet: the widget says « Terminé ». */
    fun finished(now: Long): Boolean = endsAt != null && now >= endsAt

    /** 0 to 1, part of the duration already gone (for the ring). */
    fun progress(now: Long): Float =
        if (endsAt == null || durationMs <= 0) 0f else (1f - remaining(now).toFloat() / durationMs).coerceIn(0f, 1f)

    fun toSettings(): Map<String, String> = buildMap {
        endsAt?.let { put(KEY_END, it.toString()) }
        if (durationMs > 0) put(KEY_DURATION, durationMs.toString())
    }

    companion object {
        private const val KEY_END = "timer.end"
        private const val KEY_DURATION = "timer.duration"
        val KEYS = setOf(KEY_END, KEY_DURATION)

        fun start(now: Long, seconds: Int) = TimerState(now + seconds * 1_000L, seconds * 1_000L)

        fun fromSettings(settings: Map<String, String>) = TimerState(
            settings[KEY_END]?.toLongOrNull(),
            settings[KEY_DURATION]?.toLongOrNull()?.coerceAtLeast(0) ?: 0,
        )

        val DEFAULT_PRESETS = listOf(60, 180, 300, 600, 900, 1_500)

        /**
         * Presets typed by the user in minutes (`1, 3, 5, 25` or `0.5`), in seconds, sorted, without
         * duplicates, 1 s to 24 h, at most 8; the defaults when nothing valid is left.
         */
        fun parsePresets(text: String?): List<Int> {
            val parsed = text.orEmpty().split(',', ';', ' ')
                .mapNotNull { it.trim().replace(',', '.').toDoubleOrNull() }
                .map { (it * 60).toInt() }
                .filter { it in 1..86_400 }
                .distinct().sorted().take(8)
            return parsed.ifEmpty { DEFAULT_PRESETS }
        }
    }
}

/** Countdown to a date (T-90). Pure. */
object Countdown {

    data class Target(val at: ZonedDateTime, val hasTime: Boolean)

    data class Remaining(val days: Long, val hours: Long, val minutes: Long, val past: Boolean)

    /**
     * Reads `2027-07-14` or `2027-07-14 18:30` (also `14/07/2027` and `14/07/2027 18:30`) in
     * [zone]; null when invalid. A date alone means midnight at the start of that day.
     */
    fun parse(text: String?, zone: ZoneId): Target? {
        val value = text?.trim().orEmpty()
        if (value.isEmpty()) return null
        val parts = value.split(' ', 'T').filter { it.isNotBlank() }
        val date = parts.getOrNull(0)?.let(::parseDate) ?: return null
        val time = parts.getOrNull(1)?.let { runCatching { LocalTime.parse(it, HM) }.getOrNull() ?: return null }
        if (parts.size > 2) return null
        return Target(LocalDateTime.of(date, time ?: LocalTime.MIDNIGHT).atZone(zone), time != null)
    }

    private fun parseDate(text: String): LocalDate? = listOf(ISO, FR).firstNotNullOfOrNull {
        try {
            LocalDate.parse(text, it)
        } catch (e: DateTimeParseException) {
            null
        }
    }

    fun remaining(target: ZonedDateTime, now: ZonedDateTime): Remaining {
        val minutesTotal = ChronoUnit.MINUTES.between(now, target)
        val past = minutesTotal < 0
        // Round up while counting down: 59.5 s before the target still shows « 1 min ».
        val m = if (past) -minutesTotal else minutesTotal + if (ChronoUnit.SECONDS.between(now, target) % 60 > 0) 1 else 0
        return Remaining(m / 1_440, m / 60 % 24, m % 60, past)
    }

    /** Text of a past target seen on [today]: calendar days, so yesterday is never « 0 j ». */
    fun pastText(target: ZonedDateTime, today: LocalDate): String {
        val since = -daysUntil(target, today)
        return if (since <= 0) "C'est aujourd'hui !" else "Passé depuis $since j"
    }

    /** Whole calendar days to [target]'s date (0 = today), for « J-12 ». */
    fun daysUntil(target: ZonedDateTime, today: LocalDate): Long = ChronoUnit.DAYS.between(today, target.toLocalDate())

    private val ISO = DateTimeFormatter.ofPattern("uuuu-MM-dd")
    private val FR = DateTimeFormatter.ofPattern("dd/MM/uuuu")
    private val HM = DateTimeFormatter.ofPattern("H:mm")
}

/** World clocks (T-90): the list of zones of the widget and their labels. Pure. */
object WorldClocks {

    val DEFAULT_ZONES = listOf("America/New_York", "Asia/Tokyo")
    const val MAX_ZONES = 6

    /** Zones stored as `Europe/Paris,Asia/Tokyo`; unknown ids dropped; the defaults when empty. */
    fun parse(text: String?): List<ZoneId> {
        val zones = text.orEmpty().split(',', ';', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull {
                try {
                    ZoneId.of(it)
                } catch (e: DateTimeException) {
                    null
                }
            }
            .distinct().take(MAX_ZONES)
        return zones.ifEmpty { DEFAULT_ZONES.map(ZoneId::of) }
    }

    /** `Europe/Paris` → `Paris`, `America/Argentina/Buenos_Aires` → `Buenos Aires`. */
    fun city(zone: ZoneId): String = zone.id.substringAfterLast('/').replace('_', ' ')

    /** Difference with [home] at [instant]: `+8 h`, `-5 h 30`, `même heure`. */
    fun offsetLabel(zone: ZoneId, home: ZoneId, instant: Instant): String {
        val diff = zone.rules.getOffset(instant).totalSeconds - home.rules.getOffset(instant).totalSeconds
        if (diff == 0) return "même heure"
        val sign = if (diff > 0) "+" else "-"
        val h = abs(diff) / 3_600
        val m = abs(diff) / 60 % 60
        return if (m == 0) "$sign$h h" else "$sign$h h ${"%02d".format(Locale.ROOT, m)}"
    }

    /** `demain`, `hier` or null when [zone]'s date is [home]'s at [instant]. */
    fun dayShift(zone: ZoneId, home: ZoneId, instant: Instant): String? {
        val days = ChronoUnit.DAYS.between(instant.atZone(home).toLocalDate(), instant.atZone(zone).toLocalDate())
        return when {
            days > 0 -> "demain"
            days < 0 -> "hier"
            else -> null
        }
    }

    /** Zone ids matching [query] (city or id, accents and case ignored), sorted, at most [limit]. */
    fun search(query: String, all: Collection<String> = ZoneId.getAvailableZoneIds(), limit: Int = 50): List<String> {
        val q = fold(query.trim())
        return all.asSequence()
            .filter { it.contains('/') && !it.startsWith("Etc/") && !it.startsWith("SystemV/") }
            .filter { q.isEmpty() || fold(it.replace('_', ' ')).contains(q) }
            .sorted().take(limit).toList()
    }

    private fun fold(text: String): String =
        java.text.Normalizer.normalize(text.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
}

/** Angles of an analog clock's hands, in degrees clockwise from 12 o'clock (T-90). Pure. */
object ClockHands {
    data class Angles(val hour: Float, val minute: Float, val second: Float)

    fun of(time: LocalTime): Angles {
        val s = time.second + time.nano / 1e9f
        val m = time.minute + s / 60f
        val h = time.hour % 12 + m / 60f
        return Angles(h * 30f, m * 6f, s * 6f)
    }
}

/** Moon phase from the date (T-90), mean synodic month: good to about a day. Pure. */
object MoonPhase {
    private const val SYNODIC_DAYS = 29.530588853
    /** A new moon: 2000-01-06 18:14 UTC. */
    private const val REFERENCE_NEW_MOON_MS = 947_182_440_000L

    data class Phase(
        /** Days since the last new moon, 0 to 29.53. */
        val age: Double,
        /** Lit fraction of the disc, 0 to 1. */
        val illumination: Double,
        /** True from new moon to full moon. */
        val waxing: Boolean,
        val name: String,
    )

    fun at(epochMillis: Long): Phase {
        val days = (epochMillis - REFERENCE_NEW_MOON_MS) / 86_400_000.0
        val age = ((days % SYNODIC_DAYS) + SYNODIC_DAYS) % SYNODIC_DAYS
        val angle = 2 * Math.PI * age / SYNODIC_DAYS
        val illumination = (1 - kotlin.math.cos(angle)) / 2
        return Phase(age, illumination, age < SYNODIC_DAYS / 2, name(age))
    }

    /** Milliseconds from [epochMillis] to the next full moon (age 14.77 days). */
    fun untilNextFull(epochMillis: Long): Long {
        val age = at(epochMillis).age
        val full = SYNODIC_DAYS / 2
        val wait = if (age < full) full - age else SYNODIC_DAYS - age + full
        return (wait * 86_400_000).toLong()
    }

    private fun name(age: Double): String = when {
        age < 1.0 || age >= 28.53 -> "Nouvelle lune"
        age < 6.38 -> "Premier croissant"
        age < 8.38 -> "Premier quartier"
        age < 13.77 -> "Gibbeuse croissante"
        age < 15.77 -> "Pleine lune"
        age < 21.15 -> "Gibbeuse décroissante"
        age < 23.15 -> "Dernier quartier"
        else -> "Dernier croissant"
    }
}

/** Next alarm of the phone (T-90). Pure formatting. */
object NextAlarmText {
    /** `dans 7 h 12`, `dans 25 min`, `dans 2 j` ; null when the alarm is past. */
    fun until(triggerAt: Long, now: Long): String? {
        val minutes = (triggerAt - now + 59_999) / 60_000
        return when {
            triggerAt < now -> null
            minutes < 60 -> "dans $minutes min"
            minutes < 24 * 60 -> "dans ${minutes / 60} h ${"%02d".format(Locale.ROOT, minutes % 60)}"
            else -> "dans ${minutes / 1_440} j"
        }
    }
}
