package com.phasma.launcher.widgets.official.weather

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** What the weather widgets read (a fake replaces it in JVM tests). */
interface WeatherSource {
    suspend fun forecast(place: GeoPlace): Forecast
    suspend fun search(name: String): List<GeoPlace>
}

/**
 * Open-Meteo client (T-91): free, no key, no account (https://open-meteo.com, non-commercial use).
 * One forecast per place every [ttlMillis] at most, shared by every widget of that place (memory
 * cache, lost with the process). Reuses the app's OkHttp client (NetworkModule).
 */
@Singleton
class OpenMeteoClient internal constructor(
    client: OkHttpClient,
    private val forecastUrl: HttpUrl,
    private val geocodingUrl: HttpUrl,
    private val clock: () -> Long,
    private val ttlMillis: Long = TTL_MILLIS,
) : WeatherSource {

    @Inject
    constructor(client: OkHttpClient) : this(client, FORECAST.toHttpUrl(), GEOCODING.toHttpUrl(), System::currentTimeMillis)

    private val http = client.newBuilder().callTimeout(CALL_TIMEOUT_SEC, TimeUnit.SECONDS).build()
    private val mutex = Mutex()
    private val cache = HashMap<String, Pair<Long, Forecast>>()

    override suspend fun forecast(place: GeoPlace): Forecast = mutex.withLock {
        cache[place.key]?.let { (at, forecast) -> if (clock() - at < ttlMillis) return@withLock forecast }
        val url = forecastUrl.newBuilder()
            .addQueryParameter("latitude", place.latitude.toString())
            .addQueryParameter("longitude", place.longitude.toString())
            .addQueryParameter("current", "temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code,is_day")
            .addQueryParameter("hourly", "temperature_2m,weather_code,precipitation_probability")
            .addQueryParameter("daily", "weather_code,temperature_2m_min,temperature_2m_max,precipitation_probability_max,sunrise,sunset")
            .addQueryParameter("minutely_15", "precipitation")
            .addQueryParameter("forecast_days", "7")
            .addQueryParameter("forecast_minutely_15", "8")
            .addQueryParameter("timezone", "auto")
            .build()
        val forecast = OpenMeteoParser.forecast(get(url))
        cache[place.key] = clock() to forecast
        forecast
    }

    override suspend fun search(name: String): List<GeoPlace> {
        if (name.isBlank()) return emptyList()
        val url = geocodingUrl.newBuilder()
            .addQueryParameter("name", name.trim())
            .addQueryParameter("count", "8")
            .addQueryParameter("language", "fr")
            .addQueryParameter("format", "json")
            .build()
        return OpenMeteoParser.places(get(url))
    }

    private suspend fun get(url: HttpUrl): String = withContext(Dispatchers.IO) {
        try {
            http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) throw WeatherException("Météo indisponible (HTTP ${response.code})")
                val body = response.body ?: throw WeatherException("Réponse météo vide")
                if (body.contentLength() > MAX_BODY_BYTES) throw WeatherException("Réponse météo trop grande")
                val source = body.source()
                if (source.request(MAX_BODY_BYTES + 1)) throw WeatherException("Réponse météo trop grande")
                source.buffer.readUtf8()
            }
        } catch (e: IOException) {
            throw WeatherException("Pas de réseau pour la météo", e)
        }
    }

    companion object {
        const val FORECAST = "https://api.open-meteo.com/v1/forecast"
        const val GEOCODING = "https://geocoding-api.open-meteo.com/v1/search"
        const val TTL_MILLIS = 15 * 60_000L
        private const val CALL_TIMEOUT_SEC = 20L
        private const val MAX_BODY_BYTES = 512L * 1024
    }
}
