package com.phasma.launcher.widgets.official.weather

import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.annotations.SerializedName
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeParseException
import java.util.Locale

/** A place to show the weather of (T-91). */
data class GeoPlace(val name: String, val latitude: Double, val longitude: Double, val detail: String = "") {
    /** Cache key: about 1 km, so two widgets of the same city share one call. */
    val key: String get() = "%.2f,%.2f".format(Locale.ROOT, latitude, longitude)
}

data class CurrentWeather(
    val temperature: Double,
    val apparent: Double?,
    val humidity: Int?,
    val windKmh: Double?,
    val code: Int,
    val isDay: Boolean,
)

data class HourWeather(val time: LocalDateTime, val temperature: Double, val code: Int, val rainChance: Int?)

data class DayWeather(
    val date: LocalDate,
    val code: Int,
    val min: Double,
    val max: Double,
    val rainChance: Int?,
    val sunrise: LocalDateTime?,
    val sunset: LocalDateTime?,
)

/** Forecast of one place, times in the place's own zone (`timezone=auto`). */
data class Forecast(
    val current: CurrentWeather,
    val hours: List<HourWeather>,
    val days: List<DayWeather>,
    /** Quarter hours of the next hours with rain, in mm (`minutely_15`), empty when unknown. */
    val quarters: List<Pair<LocalDateTime, Double>> = emptyList(),
)

/** WMO weather codes used by Open-Meteo (T-91): French label and drawn icon. Pure. */
object WeatherCodes {

    fun label(code: Int): String = when (code) {
        0 -> "Ciel dégagé"
        1 -> "Plutôt dégagé"
        2 -> "Partiellement nuageux"
        3 -> "Couvert"
        45, 48 -> "Brouillard"
        51, 53, 55 -> "Bruine"
        56, 57 -> "Bruine verglaçante"
        61 -> "Pluie faible"
        63 -> "Pluie"
        65 -> "Forte pluie"
        66, 67 -> "Pluie verglaçante"
        71 -> "Neige faible"
        73 -> "Neige"
        75 -> "Forte neige"
        77 -> "Grains de neige"
        80, 81 -> "Averses"
        82 -> "Fortes averses"
        85, 86 -> "Averses de neige"
        95 -> "Orage"
        96, 99 -> "Orage avec grêle"
        else -> "—"
    }

    /** Name of the drawn icon (`sun`, `moon`, `cloud`, `rain`, `snow`, `storm`), see `drawWeatherIcon`. */
    fun icon(code: Int, isDay: Boolean = true): String = when (code) {
        0, 1 -> if (isDay) "sun" else "moon"
        2, 3, 45, 48 -> "cloud"
        in 51..67, 80, 81, 82 -> "rain"
        in 71..77, 85, 86 -> "snow"
        95, 96, 99 -> "storm"
        else -> "cloud"
    }

    fun isWet(code: Int): Boolean = code in 51..67 || code in 80..82 || code in 95..99 || code in 71..77 || code in 85..86
}

/** Open-Meteo JSON (forecast and geocoding) to models (T-91). Pure, tested on the JVM. */
object OpenMeteoParser {
    private val gson = Gson()

    /** @throws WeatherException when the body is not a forecast. */
    fun forecast(json: String): Forecast {
        val dto = try {
            gson.fromJson(json, ForecastDto::class.java)
        } catch (e: JsonParseException) {
            throw WeatherException("Réponse météo illisible", e)
        } catch (e: IllegalStateException) {
            throw WeatherException("Réponse météo illisible", e)
        } ?: throw WeatherException("Réponse météo vide")
        val current = dto.current ?: throw WeatherException("Réponse météo sans conditions actuelles")
        val temperature = current.temperature ?: throw WeatherException("Réponse météo sans température")
        val hours = dto.hourly?.let { h ->
            h.time.orEmpty().indices.mapNotNull { i ->
                val time = parseTime(h.time?.getOrNull(i)) ?: return@mapNotNull null
                val t = h.temperature?.getOrNull(i) ?: return@mapNotNull null
                HourWeather(time, t, h.code?.getOrNull(i) ?: -1, h.rain?.getOrNull(i))
            }
        }.orEmpty()
        val days = dto.daily?.let { d ->
            d.time.orEmpty().indices.mapNotNull { i ->
                val date = d.time?.getOrNull(i)?.let(::parseDate) ?: return@mapNotNull null
                val min = d.min?.getOrNull(i) ?: return@mapNotNull null
                val max = d.max?.getOrNull(i) ?: return@mapNotNull null
                DayWeather(
                    date, d.code?.getOrNull(i) ?: -1, min, max, d.rain?.getOrNull(i),
                    parseTime(d.sunrise?.getOrNull(i)), parseTime(d.sunset?.getOrNull(i)),
                )
            }
        }.orEmpty()
        val quarters = dto.minutely?.let { m ->
            m.time.orEmpty().indices.mapNotNull { i ->
                val time = parseTime(m.time?.getOrNull(i)) ?: return@mapNotNull null
                time to (m.precipitation?.getOrNull(i) ?: return@mapNotNull null)
            }
        }.orEmpty()
        return Forecast(
            CurrentWeather(temperature, current.apparent, current.humidity, current.wind, current.code ?: -1, current.isDay != 0),
            hours, days, quarters,
        )
    }

    fun places(json: String): List<GeoPlace> {
        val dto = try {
            gson.fromJson(json, GeoDto::class.java)
        } catch (e: JsonParseException) {
            throw WeatherException("Réponse de recherche illisible", e)
        } catch (e: IllegalStateException) {
            throw WeatherException("Réponse de recherche illisible", e)
        }
        return dto?.results.orEmpty().mapNotNull { r ->
            val name = r.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val lat = r.latitude ?: return@mapNotNull null
            val lon = r.longitude ?: return@mapNotNull null
            GeoPlace(name, lat, lon, listOfNotNull(r.admin1, r.country).filter { it.isNotBlank() }.distinct().joinToString(", "))
        }
    }

    private fun parseTime(text: String?): LocalDateTime? = text?.let {
        try {
            LocalDateTime.parse(it)
        } catch (e: DateTimeParseException) {
            null
        }
    }

    private fun parseDate(text: String): LocalDate? = try {
        LocalDate.parse(text)
    } catch (e: DateTimeParseException) {
        null
    }

    private class ForecastDto(
        val current: CurrentDto?,
        val hourly: HourlyDto?,
        val daily: DailyDto?,
        @SerializedName("minutely_15") val minutely: MinutelyDto?,
    )

    private class CurrentDto(
        @SerializedName("temperature_2m") val temperature: Double?,
        @SerializedName("apparent_temperature") val apparent: Double?,
        @SerializedName("relative_humidity_2m") val humidity: Int?,
        @SerializedName("wind_speed_10m") val wind: Double?,
        @SerializedName("weather_code") val code: Int?,
        @SerializedName("is_day") val isDay: Int?,
    )

    private class HourlyDto(
        val time: List<String?>?,
        @SerializedName("temperature_2m") val temperature: List<Double?>?,
        @SerializedName("weather_code") val code: List<Int?>?,
        @SerializedName("precipitation_probability") val rain: List<Int?>?,
    )

    private class DailyDto(
        val time: List<String?>?,
        @SerializedName("weather_code") val code: List<Int?>?,
        @SerializedName("temperature_2m_min") val min: List<Double?>?,
        @SerializedName("temperature_2m_max") val max: List<Double?>?,
        @SerializedName("precipitation_probability_max") val rain: List<Int?>?,
        val sunrise: List<String?>?,
        val sunset: List<String?>?,
    )

    private class MinutelyDto(val time: List<String?>?, val precipitation: List<Double?>?)

    private class GeoDto(val results: List<GeoResultDto>?)

    private class GeoResultDto(
        val name: String?,
        val latitude: Double?,
        val longitude: Double?,
        val country: String?,
        val admin1: String?,
    )
}

class WeatherException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** What the widgets say about the coming rain (T-91). Pure. */
object RainNowcast {
    /** Rain from 0.1 mm per quarter hour. */
    private const val WET_MM = 0.1

    /**
     * `Pluie vers 14:30`, `Pluie jusqu'à 15:00`, or null when the next two hours are dry (or unknown):
     * from the quarters after [now].
     */
    fun sentence(quarters: List<Pair<LocalDateTime, Double>>, now: LocalDateTime): String? {
        val next = quarters.filter { (t, _) -> !t.isBefore(now.minusMinutes(15)) && t.isBefore(now.plusHours(2)) }
        if (next.isEmpty()) return null
        val first = next.first()
        return if (first.second >= WET_MM) {
            val dry = next.firstOrNull { it.second < WET_MM } ?: return "Pluie pour les 2 prochaines heures"
            "Pluie jusqu'à ${hm(dry.first)}"
        } else {
            next.firstOrNull { it.second >= WET_MM }?.let { "Pluie vers ${hm(it.first)}" }
        }
    }

    private fun hm(t: LocalDateTime) = "%02d:%02d".format(Locale.ROOT, t.hour, t.minute)
}
