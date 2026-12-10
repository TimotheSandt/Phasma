package com.phasma.launcher.widgets.official.common

import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A line of the « Liste de tâches » widget (T-134). */
data class TodoItem(val text: String, val done: Boolean)

/** Tasks of « Liste de tâches », stored one per line (`x|texte` done, `-|texte` to do). Pure. */
object TodoList {
    const val MAX = 40
    const val MAX_LENGTH = 120

    fun parse(text: String?): List<TodoItem> = text.orEmpty().lines().mapNotNull { line ->
        val mark = line.substringBefore('|', "")
        val body = line.substringAfter('|', "").trim()
        if (body.isEmpty() || mark !in setOf("x", "-")) null else TodoItem(body, mark == "x")
    }

    fun join(items: List<TodoItem>): String = items.joinToString("\n") { (if (it.done) "x|" else "-|") + it.text.replace('\n', ' ') }

    /** [items] with [text] added at the end of the tasks to do; unchanged when blank or full. */
    fun add(items: List<TodoItem>, text: String): List<TodoItem> {
        val clean = text.replace('\n', ' ').trim().take(MAX_LENGTH)
        if (clean.isEmpty() || items.size >= MAX) return items
        val firstDone = items.indexOfFirst { it.done }.takeIf { it >= 0 } ?: items.size
        return items.toMutableList().apply { add(firstDone, TodoItem(clean, false)) }
    }

    /** Ticks or unticks [index]; a ticked task goes after the tasks to do. */
    fun toggle(items: List<TodoItem>, index: Int): List<TodoItem> {
        val item = items.getOrNull(index) ?: return items
        val rest = items.toMutableList().apply { removeAt(index) }
        val flipped = item.copy(done = !item.done)
        return if (flipped.done) rest + flipped else add(rest, flipped.text)
    }

    fun clearDone(items: List<TodoItem>): List<TodoItem> = items.filterNot { it.done }
}

/** Ticks of the « Habitudes » widget (T-134): the days each habit was done. Pure. */
object HabitLog {
    const val MAX_HABITS = 4
    const val KEEP_DAYS = 60L

    /**
     * Habit names of the setting (commas or lines), at most four of 24 characters. A `|` becomes
     * `/`: it separates the name from its days in the log.
     */
    fun names(text: String?): List<String> =
        text.orEmpty().split(',', '\n', ';').map { it.replace('|', '/').trim().take(24) }.filter { it.isNotEmpty() }.distinct().take(MAX_HABITS)

    /** `Sport|2026-12-03,2026-12-04` per line. */
    fun parse(text: String?): Map<String, Set<LocalDate>> = text.orEmpty().lines().mapNotNull { line ->
        val name = line.substringBefore('|', "").trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        name to line.substringAfter('|').split(',').mapNotNull { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }.toSet()
    }.toMap()

    fun join(log: Map<String, Set<LocalDate>>): String =
        log.entries.filter { it.value.isNotEmpty() }.joinToString("\n") { (name, days) -> name + "|" + days.sorted().joinToString(",") }

    /** [log] with [name] ticked or unticked on [day]; days older than [KEEP_DAYS] are dropped. */
    fun toggle(log: Map<String, Set<LocalDate>>, name: String, day: LocalDate): Map<String, Set<LocalDate>> {
        val days = log[name].orEmpty()
        val next = (if (day in days) days - day else days + day).filter { ChronoUnit.DAYS.between(it, day) < KEEP_DAYS }.toSet()
        return log + (name to next)
    }

    /** Days in a row up to [today] (or up to yesterday while today is not ticked yet). */
    fun streak(days: Set<LocalDate>, today: LocalDate): Int {
        var d = if (today in days) today else today.minusDays(1)
        var n = 0
        while (d in days) {
            n++
            d = d.minusDays(1)
        }
        return n
    }
}

/** Value of the « Compteur » widget (T-134), back to 0 each day when [daily]. Pure. */
data class CounterState(val value: Int = 0, val day: String = "") {
    fun at(today: LocalDate, daily: Boolean): Int = if (daily && day != today.toString()) 0 else value

    fun plus(step: Int, today: LocalDate, daily: Boolean): CounterState =
        CounterState((at(today, daily) + step).coerceIn(0, 999_999), today.toString())

    fun toSettings(): Map<String, String> = mapOf(K_VALUE to value.toString(), K_DAY to day)

    companion object {
        private const val K_VALUE = "counter.value"
        private const val K_DAY = "counter.day"
        val KEYS = setOf(K_VALUE, K_DAY)

        fun fromSettings(s: Map<String, String>) = CounterState(s[K_VALUE]?.toIntOrNull() ?: 0, s[K_DAY].orEmpty())

        /** Step or goal typed in the settings (1 to 100 000), or [default]. */
        fun number(text: String?, default: Int?): Int? = text?.trim()?.toIntOrNull()?.takeIf { it in 1..100_000 } ?: default
    }
}

/** « Jours depuis » (T-134). Pure. */
object DaysSince {
    fun days(from: LocalDate, today: LocalDate): Long = ChronoUnit.DAYS.between(from, today).coerceAtLeast(0)

    /** `aujourd'hui`, `1 jour`, `142 jours`. */
    fun text(days: Long): String = when (days) {
        0L -> "aujourd'hui"
        1L -> "1 jour"
        else -> "$days jours"
    }
}

/** An event drawn on « Journée en cadran » (T-134): where it starts and ends on the 24-hour dial. */
data class DialArc(val start: Float, val end: Float, val color: Int, val title: String)

/** Places the day's events on a 24-hour dial (T-134). Pure. */
object DayDial {
    /** Fraction of the day (0 at midnight) of [millis] on [day], clamped to the day. */
    fun fraction(millis: Long, day: LocalDate, zone: ZoneId): Float {
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return ((millis - start).toFloat() / (end - start)).coerceIn(0f, 1f)
    }

    /** Timed events of [day] as arcs (all-day ones left out), in start order. */
    fun arcs(events: List<com.phasma.launcher.core.calendar.CalendarEvent>, day: LocalDate, zone: ZoneId): List<DialArc> {
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return events.filter { !it.allDay && it.end > start && it.begin < end && it.end > it.begin }
            .sortedBy { it.begin }
            .map { DialArc(fraction(it.begin, day, zone), fraction(it.end, day, zone), it.color, it.title) }
    }
}
