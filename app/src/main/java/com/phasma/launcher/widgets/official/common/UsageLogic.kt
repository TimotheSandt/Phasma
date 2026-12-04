package com.phasma.launcher.widgets.official.common

import java.util.Locale
import kotlin.math.roundToLong

/**
 * One event of Android's usage log (T-132), reduced to what the usage widgets need. Pure, so the
 * screen-time sums are tested on the JVM; `UsageReader` maps `UsageEvents.Event` to it.
 */
data class UsageEvent(val kind: Kind, val packageName: String, val time: Long) {
    enum class Kind { APP_SHOWN, APP_HIDDEN, SCREEN_ON, SCREEN_OFF, UNLOCKED }

    companion object {
        // UsageEvents.Event types, by value: some names are newer than minSdk 26.
        private const val RESUMED = 1 // ACTIVITY_RESUMED (MOVE_TO_FOREGROUND)
        private const val PAUSED = 2 // ACTIVITY_PAUSED (MOVE_TO_BACKGROUND)
        private const val SCREEN_ON = 15 // SCREEN_INTERACTIVE (Android 9)
        private const val SCREEN_OFF = 16 // SCREEN_NON_INTERACTIVE (Android 9)
        private const val UNLOCKED = 18 // KEYGUARD_HIDDEN (Android 9)

        /**
         * Kind of an Android usage event type, or null when it does not count. ACTIVITY_STOPPED
         * (23) is left out: it comes after the next screen of the same app is shown, and would
         * end that one too.
         */
        fun kindOf(type: Int): Kind? = when (type) {
            RESUMED -> Kind.APP_SHOWN
            PAUSED -> Kind.APP_HIDDEN
            SCREEN_ON -> Kind.SCREEN_ON
            SCREEN_OFF -> Kind.SCREEN_OFF
            UNLOCKED -> Kind.UNLOCKED
            else -> null
        }
    }
}

/** Screen time of a day, from its usage events (T-132). Pure. */
data class UsageDay(
    /** Foreground time per app, longest first. */
    val apps: List<Pair<String, Long>>,
    val screenMillis: Long,
    val unlocks: Int,
    /** Longest time with the screen off, between [from] and now. */
    val longestBreakMillis: Long,
) {
    val screenMinutes: Long get() = screenMillis / 60_000

    companion object {
        /**
         * Sums [events] (in time order) between [from] and [now]. An app shown before [from] and
         * still shown counts from [from]; one still shown counts until [now]. Screen time is the
         * time the screen was on (an app shown with no screen event counts as on). [exclude]: apps
         * left out of the list (the launcher itself), still counted in the screen time.
         */
        fun of(events: List<UsageEvent>, from: Long, now: Long, exclude: Set<String> = emptySet()): UsageDay {
            val shownSince = HashMap<String, Long>()
            // Screens of each app open now: an app stays shown until its last one is hidden.
            val openScreens = HashMap<String, Int>()
            val perApp = HashMap<String, Long>()
            var screenOnSince: Long? = null
            var screenOffSince: Long? = from
            var screenMillis = 0L
            var unlocks = 0
            var longestBreak = 0L
            var sawScreenEvent = false
            fun add(pkg: String, start: Long, end: Long) {
                val s = maxOf(start, from)
                val e = minOf(end, now)
                if (e > s) perApp[pkg] = (perApp[pkg] ?: 0L) + (e - s)
            }
            for (ev in events) {
                if (ev.time > now) break
                when (ev.kind) {
                    UsageEvent.Kind.APP_SHOWN -> {
                        openScreens[ev.packageName] = (openScreens[ev.packageName] ?: 0) + 1
                        if (ev.packageName !in shownSince) shownSince[ev.packageName] = ev.time
                    }
                    UsageEvent.Kind.APP_HIDDEN -> {
                        val open = (openScreens[ev.packageName] ?: 0) - 1
                        if (open > 0) {
                            openScreens[ev.packageName] = open
                        } else {
                            openScreens.remove(ev.packageName)
                            shownSince.remove(ev.packageName)?.let { add(ev.packageName, it, ev.time) }
                        }
                    }
                    UsageEvent.Kind.SCREEN_ON -> {
                        sawScreenEvent = true
                        if (screenOnSince == null) {
                            screenOnSince = ev.time
                            screenOffSince?.let { off -> longestBreak = maxOf(longestBreak, ev.time - maxOf(off, from)) }
                            screenOffSince = null
                        }
                    }
                    UsageEvent.Kind.SCREEN_OFF -> {
                        sawScreenEvent = true
                        screenOnSince?.let { on -> screenMillis += (ev.time - maxOf(on, from)).coerceAtLeast(0) }
                        screenOnSince = null
                        if (screenOffSince == null) screenOffSince = ev.time
                        // Apps are hidden with the screen; a missing « hidden » event must not run on.
                        shownSince.toList().forEach { (pkg, since) -> add(pkg, since, ev.time) }
                        shownSince.clear()
                        openScreens.clear()
                    }
                    UsageEvent.Kind.UNLOCKED -> if (ev.time >= from) unlocks++
                }
            }
            shownSince.forEach { (pkg, since) -> add(pkg, since, now) }
            // A break still going on at [now] counts too.
            if (sawScreenEvent) screenOffSince?.let { off -> longestBreak = maxOf(longestBreak, now - maxOf(off, from)) }
            screenOnSince?.let { on -> screenMillis += (now - maxOf(on, from)).coerceAtLeast(0) }
            if (!sawScreenEvent) screenMillis = perApp.values.sum()
            val apps = perApp.filterKeys { it !in exclude }.toList().sortedByDescending { it.second }
            return UsageDay(apps, screenMillis, unlocks, longestBreak)
        }

        /** `3 h 05`, `42 min`, `0 min`. */
        fun text(millis: Long): String {
            val minutes = millis / 60_000
            return if (minutes >= 60) "${minutes / 60} h ${"%02d".format(Locale.ROOT, minutes % 60)}" else "$minutes min"
        }
    }
}

/** Mobile data of the « Données mobiles » widget (T-132). Pure. */
object MobileData {
    /** Start (as a date) of the billing period holding [today] that starts each month on [cycleDay] (1 to 28). */
    fun cycleStart(today: java.time.LocalDate, cycleDay: Int): java.time.LocalDate {
        val day = cycleDay.coerceIn(1, 28)
        val thisMonth = today.withDayOfMonth(day)
        return if (today.dayOfMonth >= day) thisMonth else thisMonth.minusMonths(1)
    }

    /** Renewal day of the « Jour de renouvellement » setting, between 1 and 28 (1 when unreadable). */
    fun cycleDay(text: String?): Int = text?.trim()?.toIntOrNull()?.coerceIn(1, 28) ?: 1

    /** Decimal units, as phone settings count them: `840 Mo`, `1,2 Go`, `12 Go`. */
    fun text(bytes: Long): String = when {
        bytes >= 10_000_000_000 -> "${(bytes / 1e9).roundToLong()} Go"
        bytes >= 1_000_000_000 -> "%.1f Go".format(Locale.FRENCH, bytes / 1e9)
        else -> "${(bytes / 1e6).roundToLong()} Mo"
    }

    /** Limit setting in gigabytes (`5`, `2,5`), or null when empty or not a positive number. */
    fun limitBytes(text: String?): Long? =
        text?.trim()?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0 && it <= 10_000 }?.let { (it * 1e9).roundToLong() }

    fun megabytes(bytes: Long): String = (bytes / 1_000_000).toString()

    fun gigabytesPlain(bytes: Long): String = "%.1f".format(Locale.ROOT, bytes / 1e9)
}
