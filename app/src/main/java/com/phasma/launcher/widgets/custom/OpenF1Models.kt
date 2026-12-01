package com.phasma.launcher.widgets.custom

import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.annotations.SerializedName
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** One OpenF1 session (`/v1/sessions`), dates in epoch millis (UTC). */
data class F1Session(
    val sessionKey: Int,
    val meetingKey: Int,
    val circuitKey: Int?,
    val sessionName: String,
    val sessionType: String,
    val circuitName: String,
    val countryName: String,
    val year: Int,
    val startMillis: Long,
    val endMillis: Long,
    val cancelled: Boolean = false,
)

/** One driver of a session (`/v1/drivers`): [teamColour] is opaque ARGB. */
data class F1Driver(
    val number: Int,
    val acronym: String,
    val teamName: String,
    val teamColour: Long,
)

/** One `/v1/location` sample: the car's (x, y) on the circuit at [timeMillis] (about 3.7 Hz). */
data class F1Sample(val driver: Int, val timeMillis: Long, val x: Float, val y: Float)

/** One `/v1/position` change: [driver] is at [position] from [timeMillis] on. */
data class F1PositionChange(val driver: Int, val timeMillis: Long, val position: Int)

/** One `/v1/laps` row; [startMillis] and [durationSec] are null when OpenF1 has no value. */
data class F1Lap(val driver: Int, val lapNumber: Int, val startMillis: Long?, val durationSec: Double?)

/** One `/v1/race_control` message (flags, safety car, penalties…). */
data class F1RaceControl(
    val timeMillis: Long,
    val category: String,
    val flag: String?,
    val message: String,
    /** `Track`, `Sector` or `Driver` for a flag; null when OpenF1 gives none. */
    val scope: String? = null,
)

/**
 * Parsing of OpenF1 JSON bodies (Gson, as the rest of the app), pure and tested on recorded responses.
 * Rows without the fields a widget needs (key, date, coordinates) are skipped, never guessed.
 * OpenF1 answers 404 `{"detail":"No results found."}` for an empty result: the client turns it into `[]`.
 */
object OpenF1Parser {

    private val gson = Gson()

    fun sessions(json: String): List<F1Session> = rows(json, Array<SessionDto>::class.java).mapNotNull { it.toModel() }
    fun drivers(json: String): List<F1Driver> = rows(json, Array<DriverDto>::class.java).mapNotNull { it.toModel() }
    fun locations(json: String): List<F1Sample> = rows(json, Array<LocationDto>::class.java).mapNotNull { it.toModel() }
    fun positions(json: String): List<F1PositionChange> = rows(json, Array<PositionDto>::class.java).mapNotNull { it.toModel() }
    fun laps(json: String): List<F1Lap> = rows(json, Array<LapDto>::class.java).mapNotNull { it.toModel() }
    fun raceControl(json: String): List<F1RaceControl> = rows(json, Array<RaceControlDto>::class.java).mapNotNull { it.toModel() }

    /** ISO-8601 date of OpenF1 (`2026-11-29T16:05:02.265000+00:00`) to epoch millis, or null. */
    fun parseDate(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        return try {
            OffsetDateTime.parse(value).toInstant().toEpochMilli()
        } catch (e: DateTimeParseException) {
            null
        }
    }

    /** Date as OpenF1 filters expect it (`2026-11-29T16:05:02.265`, UTC, no offset). */
    fun formatDate(epochMillis: Long): String = QUERY_DATE.format(java.time.Instant.ofEpochMilli(epochMillis))

    /** `RRGGBB` to opaque ARGB; grey when absent or invalid. */
    fun parseColour(hex: String?): Long {
        val clean = hex?.trim()?.removePrefix("#")
        val rgb = clean?.takeIf { it.length == 6 }?.toLongOrNull(16) ?: return DEFAULT_COLOUR
        return 0xFF000000L or rgb
    }

    const val DEFAULT_COLOUR = 0xFF9E9E9EL

    private val QUERY_DATE: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS").withZone(ZoneOffset.UTC)

    private fun <T> rows(json: String, type: Class<Array<T>>): List<T> {
        val array: Array<T>? = try {
            gson.fromJson(json, type)
        } catch (e: JsonParseException) {
            throw OpenF1Exception("Unexpected OpenF1 response", e)
        } catch (e: IllegalStateException) {
            throw OpenF1Exception("Unexpected OpenF1 response", e)
        }
        return array?.filterNotNull().orEmpty()
    }

    private class SessionDto(
        @SerializedName("session_key") val sessionKey: Int?,
        @SerializedName("meeting_key") val meetingKey: Int?,
        @SerializedName("circuit_key") val circuitKey: Int?,
        @SerializedName("session_name") val sessionName: String?,
        @SerializedName("session_type") val sessionType: String?,
        @SerializedName("circuit_short_name") val circuitShortName: String?,
        @SerializedName("country_name") val countryName: String?,
        @SerializedName("year") val year: Int?,
        @SerializedName("date_start") val dateStart: String?,
        @SerializedName("date_end") val dateEnd: String?,
        @SerializedName("is_cancelled") val isCancelled: Boolean?,
    ) {
        fun toModel(): F1Session? {
            val start = parseDate(dateStart) ?: return null
            val end = parseDate(dateEnd) ?: return null
            return F1Session(
                sessionKey = sessionKey ?: return null,
                meetingKey = meetingKey ?: return null,
                circuitKey = circuitKey,
                sessionName = sessionName.orEmpty(),
                sessionType = sessionType.orEmpty(),
                circuitName = circuitShortName.orEmpty(),
                countryName = countryName.orEmpty(),
                year = year ?: 0,
                startMillis = start,
                endMillis = end,
                cancelled = isCancelled == true,
            )
        }
    }

    private class DriverDto(
        @SerializedName("driver_number") val number: Int?,
        @SerializedName("name_acronym") val acronym: String?,
        @SerializedName("team_name") val teamName: String?,
        @SerializedName("team_colour") val teamColour: String?,
    ) {
        fun toModel(): F1Driver? {
            val n = number ?: return null
            return F1Driver(n, acronym?.takeIf { it.isNotBlank() } ?: n.toString(), teamName.orEmpty(), parseColour(teamColour))
        }
    }

    private class LocationDto(
        @SerializedName("driver_number") val driver: Int?,
        @SerializedName("date") val date: String?,
        @SerializedName("x") val x: Float?,
        @SerializedName("y") val y: Float?,
    ) {
        fun toModel(): F1Sample? {
            return F1Sample(driver ?: return null, parseDate(date) ?: return null, x ?: return null, y ?: return null)
        }
    }

    private class PositionDto(
        @SerializedName("driver_number") val driver: Int?,
        @SerializedName("date") val date: String?,
        @SerializedName("position") val position: Int?,
    ) {
        fun toModel(): F1PositionChange? {
            return F1PositionChange(driver ?: return null, parseDate(date) ?: return null, position ?: return null)
        }
    }

    private class LapDto(
        @SerializedName("driver_number") val driver: Int?,
        @SerializedName("lap_number") val lapNumber: Int?,
        @SerializedName("date_start") val dateStart: String?,
        @SerializedName("lap_duration") val lapDuration: Double?,
    ) {
        fun toModel(): F1Lap? {
            return F1Lap(driver ?: return null, lapNumber ?: return null, parseDate(dateStart), lapDuration)
        }
    }

    private class RaceControlDto(
        @SerializedName("date") val date: String?,
        @SerializedName("category") val category: String?,
        @SerializedName("flag") val flag: String?,
        @SerializedName("message") val message: String?,
        @SerializedName("scope") val scope: String?,
    ) {
        fun toModel(): F1RaceControl? {
            return F1RaceControl(parseDate(date) ?: return null, category.orEmpty(), flag, message.orEmpty(), scope)
        }
    }
}

/** OpenF1 call or body failure; [httpCode] is set for an HTTP error (429: rate limited). */
class OpenF1Exception(message: String, cause: Throwable? = null, val httpCode: Int? = null) : Exception(message, cause) {
    val rateLimited: Boolean get() = httpCode == 429
}
