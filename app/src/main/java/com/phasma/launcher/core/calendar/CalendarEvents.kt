package com.phasma.launcher.core.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.CalendarContract
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One occurrence of a calendar event (T-93). Times are epoch milliseconds; an all-day event is
 * already placed on the local day(s) it covers (the provider stores it at UTC midnight).
 */
data class CalendarEvent(
    val eventId: Long,
    val title: String,
    val location: String = "",
    val begin: Long,
    val end: Long,
    val allDay: Boolean = false,
    val calendarName: String = "",
    /** ARGB colour of the event or of its calendar, 0 when unknown. */
    val color: Int = 0,
    /** Calendar the event belongs to (T-103), -1 when unknown. */
    val calendarId: Long = -1,
)

/** A calendar of the phone (T-103): « Travail », « Famille », a shared one… */
data class CalendarInfo(val id: Long, val name: String, val account: String, val color: Int)

/** Events of the phone's calendars (a fake replaces it in JVM tests). */
interface CalendarEventSource {
    fun permitted(): Boolean

    /** Occurrences overlapping `[fromMillis, toMillis)`, sorted by start; empty without permission. */
    suspend fun events(fromMillis: Long, toMillis: Long): List<CalendarEvent>

    /** Visible calendars, by account then name; empty without permission. */
    suspend fun calendars(): List<CalendarInfo> = emptyList()

    companion object {
        /** No calendar: the default of tests that do not care. */
        val NONE = object : CalendarEventSource {
            override fun permitted() = false
            override suspend fun events(fromMillis: Long, toMillis: Long) = emptyList<CalendarEvent>()
        }
    }
}

/** Pure rules on calendar events (T-93), tested on the JVM. */
object CalendarRules {

    /** Lower case without accents, for keyword matching. */
    fun fold(text: String): String =
        Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    /**
     * True when [event] matches [keyword] (in its title or location, case and accents ignored;
     * blank = every event). Several keywords separated by commas: any of them.
     */
    fun matches(event: CalendarEvent, keyword: String): Boolean {
        val words = keyword.split(',').map { fold(it.trim()) }.filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val haystack = fold(event.title + " " + event.location)
        return words.any { haystack.contains(it) }
    }

    /** All-day events are stored at UTC midnight: their local start and end on the same dates. */
    fun localAllDay(beginUtc: Long, endUtc: Long, zone: ZoneId): Pair<Long, Long> {
        fun local(millis: Long) = Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        return local(beginUtc) to local(endUtc)
    }

    /** Events not finished at [now] that start before [until], sorted (all-day first on a day). */
    fun upcoming(events: List<CalendarEvent>, now: Long, until: Long): List<CalendarEvent> =
        events.filter { it.end > now && it.begin < until }.sortedWith(compareBy<CalendarEvent> { it.begin }.thenByDescending { it.allDay }.thenBy { it.title })

    /** Day label of [date] seen on [today]: `Aujourd'hui`, `Demain`, else `jeu. 4 déc.`. */
    fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "Aujourd'hui"
        today.plusDays(1) -> "Demain"
        else -> date.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", Locale.FRENCH))
    }
}

/**
 * Calendar events read from the phone's calendar provider (T-93), visible calendars only.
 * Needs READ_CALENDAR; without it every read is empty.
 */
@Singleton
class CalendarRepository @Inject constructor(@ApplicationContext private val context: Context) : CalendarEventSource {

    override fun permitted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    override suspend fun events(fromMillis: Long, toMillis: Long): List<CalendarEvent> {
        if (!permitted()) return emptyList()
        return withContext(Dispatchers.IO) {
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
                ContentUris.appendId(it, fromMillis - DAY_MS) // all-day events are stored at UTC midnight
                ContentUris.appendId(it, toMillis + DAY_MS)
            }.build()
            val zone = ZoneId.systemDefault()
            try {
                context.contentResolver.query(uri, PROJECTION, "${CalendarContract.Instances.VISIBLE} = 1", null, "${CalendarContract.Instances.BEGIN} ASC")
                    ?.use { cursor -> buildList { while (cursor.moveToNext()) read(cursor, zone)?.let(::add) } }
                    .orEmpty()
                    .filter { it.end > fromMillis && it.begin < toMillis }
            } catch (e: SecurityException) {
                Log.w(TAG, "Calendar permission withdrawn", e)
                emptyList()
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Calendar query refused", e)
                emptyList()
            }
        }
    }

    private fun read(c: Cursor, zone: ZoneId): CalendarEvent? {
        val begin = c.getLong(1)
        val end = if (c.isNull(2)) begin else c.getLong(2)
        val allDay = c.getInt(5) != 0
        val (b, e) = if (allDay) CalendarRules.localAllDay(begin, end, zone) else begin to end
        return CalendarEvent(
            eventId = c.getLong(0),
            title = c.getString(3)?.takeIf { it.isNotBlank() } ?: "(Sans titre)",
            location = c.getString(4).orEmpty(),
            begin = b,
            end = maxOf(e, b),
            allDay = allDay,
            calendarName = c.getString(6).orEmpty(),
            color = if (c.isNull(7)) 0 else c.getInt(7),
            calendarId = if (c.isNull(8)) -1 else c.getLong(8),
        )
    }

    override suspend fun calendars(): List<CalendarInfo> {
        if (!permitted()) return emptyList()
        return withContext(Dispatchers.IO) {
            try {
                context.contentResolver.query(
                    CalendarContract.Calendars.CONTENT_URI,
                    arrayOf(
                        CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                        CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.CALENDAR_COLOR,
                    ),
                    "${CalendarContract.Calendars.VISIBLE} = 1", null, null,
                )?.use { c ->
                    buildList {
                        while (c.moveToNext()) {
                            add(CalendarInfo(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty(), if (c.isNull(3)) 0 else c.getInt(3)))
                        }
                    }
                }.orEmpty().sortedWith(compareBy({ it.account.lowercase() }, { it.name.lowercase() }))
            } catch (e: SecurityException) {
                Log.w(TAG, "Calendar permission withdrawn", e)
                emptyList()
            } catch (e: IllegalArgumentException) {
                emptyList()
            }
        }
    }

    private companion object {
        const val TAG = "Calendar"
        const val DAY_MS = 86_400_000L
        val PROJECTION = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
            CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.CALENDAR_ID,
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class CalendarModule {
    @Binds
    abstract fun bindCalendarEventSource(repository: CalendarRepository): CalendarEventSource
}
