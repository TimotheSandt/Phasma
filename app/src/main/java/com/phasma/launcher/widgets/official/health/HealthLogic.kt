package com.phasma.launcher.widgets.official.health

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt

/** Today's activity (T-92), from Health Connect or the phone's step counter. */
data class ActivityToday(
    val steps: Long,
    /** Null when the source does not know it (step counter alone). */
    val distanceMeters: Double? = null,
    val activeKcal: Double? = null,
    val source: StepSource,
)

enum class StepSource(val label: String) {
    HEALTH_CONNECT("Health Connect"),
    PHONE_SENSOR("Podomètre du téléphone"),
}

data class HeartSummary(
    /** Last measure today (or in the last 24 h) and its time. */
    val lastBpm: Long?,
    val lastAt: LocalDateTime?,
    val minBpm: Long?,
    val maxBpm: Long?,
)

data class SleepSummary(val start: LocalDateTime, val end: LocalDateTime, val asleep: Duration)

/** Pure rules and formats of the health widgets (T-92), tested on the JVM. */
object HealthFormat {

    fun steps(value: Long): String = "%,d".format(Locale.FRENCH, value).replace(' ', ' ').replace(' ', ' ')

    /** `850 m`, `4,2 km`. */
    fun distance(meters: Double): String =
        if (meters < 1_000) "${meters.roundToInt()} m" else "%.1f km".format(Locale.FRENCH, meters / 1_000)

    fun kcal(value: Double): String = "${value.roundToInt()} kcal"

    /** `7 h 32`, `45 min`. */
    fun duration(d: Duration): String {
        val minutes = d.toMinutes().coerceAtLeast(0)
        return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${"%02d".format(Locale.ROOT, minutes % 60)}"
    }

    /** Part of the goal reached, 0 to 1 (a goal of 0 or less counts as reached). */
    fun progress(steps: Long, goal: Long): Float = if (goal <= 0) 1f else (steps.toFloat() / goal).coerceIn(0f, 1f)

    /** Step goal of the settings: 1 000 to 100 000, 10 000 by default. */
    fun goal(text: String?): Long = text?.trim()?.replace(" ", "")?.toLongOrNull()?.takeIf { it in 1_000..100_000 } ?: DEFAULT_GOAL

    const val DEFAULT_GOAL = 10_000L

    /**
     * Window searched for « last night »: from 18:00 the day before [today] to now. A nap in the
     * afternoon counts too (the widget shows the latest session that ended in it).
     */
    fun nightWindowStart(today: LocalDate): LocalDateTime = today.minusDays(1).atTime(LocalTime.of(18, 0))

    /** Heights of the week's bars, 0 to 1, relative to the largest value (or the goal if larger). */
    fun bars(values: List<Long>, goal: Long): List<Float> {
        val top = maxOf(values.maxOrNull() ?: 0, goal, 1)
        return values.map { (it.toFloat() / top).coerceIn(0f, 1f) }
    }
}

/**
 * Steps of the day from the phone's step counter (T-92), which counts since boot: the count at
 * the first reading of the day is the day's base. Pure: the widget keeps the state in DataStore.
 * Steps taken between midnight and the first reading of the day go to the previous day (the
 * launcher does not watch the sensor in the background).
 */
data class StepCounterDay(val date: LocalDate, val base: Float, val last: Float) {

    val steps: Long get() = (last - base).toLong().coerceAtLeast(0)

    /** New state after the sensor gave [raw] on [today]. */
    fun next(raw: Float, today: LocalDate): StepCounterDay = when {
        today != date -> StepCounterDay(today, raw, raw)
        // Counter restarted at 0 (reboot): today's steps so far plus those counted since the boot.
        raw < last -> StepCounterDay(date, -(last - base), raw)
        else -> copy(last = raw)
    }

    fun toSettings(): Map<String, String> = mapOf(KEY_DATE to date.toString(), KEY_BASE to base.toString(), KEY_LAST to last.toString())

    companion object {
        private const val KEY_DATE = "steps.date"
        private const val KEY_BASE = "steps.base"
        private const val KEY_LAST = "steps.last"

        fun first(raw: Float, today: LocalDate) = StepCounterDay(today, raw, raw)

        fun fromSettings(values: Map<String, String>): StepCounterDay? {
            val date = values[KEY_DATE]?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
            val base = values[KEY_BASE]?.toFloatOrNull() ?: return null
            val last = values[KEY_LAST]?.toFloatOrNull() ?: return null
            return StepCounterDay(date, base, last)
        }

        fun update(previous: StepCounterDay?, raw: Float, today: LocalDate): StepCounterDay =
            previous?.next(raw, today) ?: first(raw, today)
    }
}
