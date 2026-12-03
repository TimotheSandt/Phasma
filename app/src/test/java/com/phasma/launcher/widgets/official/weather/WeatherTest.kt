package com.phasma.launcher.widgets.official.weather

import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.official.OfficialSettingsSpec
import com.phasma.launcher.widgets.official.WeatherPlaceSetting
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class WeatherTest {

    private val server = MockWebServer()

    @After
    fun tearDown() = server.shutdown()

    /** Shape of a real Open-Meteo answer (Paris, 2026-12-02), shortened. */
    private val forecastJson = """
        {"latitude":48.86,"longitude":2.35,"timezone":"Europe/Paris",
         "current":{"time":"2026-12-02T17:00","temperature_2m":6.4,"apparent_temperature":3.1,"relative_humidity_2m":87,
                    "wind_speed_10m":14.2,"weather_code":61,"is_day":0},
         "minutely_15":{"time":["2026-12-02T17:00","2026-12-02T17:15","2026-12-02T17:30"],"precipitation":[0.0,0.3,0.0]},
         "hourly":{"time":["2026-12-02T17:00","2026-12-02T18:00","bad"],"temperature_2m":[6.4,5.9,1.0],
                   "weather_code":[61,3,0],"precipitation_probability":[70,40,null]},
         "daily":{"time":["2026-12-02","2026-12-03"],"weather_code":[61,2],"temperature_2m_min":[3.2,1.0],
                  "temperature_2m_max":[8.1,7.5],"precipitation_probability_max":[80,null],
                  "sunrise":["2026-12-02T08:28","2026-12-03T08:29"],"sunset":["2026-12-02T16:54","2026-12-03T16:54"]}}
    """.trimIndent()

    @Test
    fun `forecast is parsed, broken rows skipped`() {
        val f = OpenMeteoParser.forecast(forecastJson)
        assertEquals(CurrentWeather(6.4, 3.1, 87, 14.2, 61, false), f.current)
        assertEquals(2, f.hours.size)
        assertEquals(HourWeather(LocalDateTime.of(2026, 12, 2, 18, 0), 5.9, 3, 40), f.hours[1])
        assertEquals(LocalDate.of(2026, 12, 3), f.days[1].date)
        assertNull(f.days[1].rainChance)
        assertEquals(LocalDateTime.of(2026, 12, 2, 16, 54), f.days[0].sunset)
        assertEquals(3, f.quarters.size)
    }

    @Test
    fun `a body without current weather is an error`() {
        listOf("{}", "not json", """{"current":{"weather_code":1}}""").forEach { body ->
            try {
                OpenMeteoParser.forecast(body)
                fail("expected an error for $body")
            } catch (e: WeatherException) {
                assertNotNull(e.message)
            }
        }
    }

    @Test
    fun `places are parsed with region and country`() {
        val places = OpenMeteoParser.places(
            """{"results":[{"name":"Lyon","latitude":45.75,"longitude":4.85,"country":"France","admin1":"Auvergne-Rhône-Alpes"},
               {"name":"","latitude":1,"longitude":1},{"name":"Nowhere"}]}""",
        )
        assertEquals(listOf(GeoPlace("Lyon", 45.75, 4.85, "Auvergne-Rhône-Alpes, France")), places)
        assertEquals(emptyList<GeoPlace>(), OpenMeteoParser.places("""{"generationtime_ms":0.5}"""))
        assertEquals("45.75,4.85", places[0].key)
    }

    @Test
    fun `weather codes give a label and an icon`() {
        assertEquals("Ciel dégagé", WeatherCodes.label(0))
        assertEquals("sun", WeatherCodes.icon(0, isDay = true))
        assertEquals("moon", WeatherCodes.icon(1, isDay = false))
        assertEquals("rain", WeatherCodes.icon(81))
        assertEquals("snow", WeatherCodes.icon(73))
        assertEquals("storm", WeatherCodes.icon(99))
        assertEquals("cloud", WeatherCodes.icon(45))
        assertEquals("—", WeatherCodes.label(1234))
        assertTrue(WeatherCodes.isWet(63))
    }

    @Test
    fun `rain nowcast sentences`() {
        val now = LocalDateTime.of(2026, 12, 2, 17, 5)
        fun q(vararg mm: Double) = mm.mapIndexed { i, v -> LocalDateTime.of(2026, 12, 2, 17, 0).plusMinutes(15L * i) to v }
        assertEquals("Pluie vers 17:30", RainNowcast.sentence(q(0.0, 0.0, 0.4), now))
        assertEquals("Pluie jusqu'à 17:30", RainNowcast.sentence(q(0.5, 0.2, 0.0), now))
        assertEquals("Pluie pour les 2 prochaines heures", RainNowcast.sentence(q(0.5, 0.5), now))
        assertNull(RainNowcast.sentence(q(0.0, 0.05), now))
        assertNull(RainNowcast.sentence(emptyList(), now))
    }

    @Test
    fun `place setting round trip and validation`() {
        val lyon = GeoPlace("Lyon", 45.75, 4.85)
        val fixed = WeatherPlaceSetting.Choice.Fixed(lyon)
        assertEquals(fixed, WeatherPlaceSetting.read(WeatherPlaceSetting.write(fixed)))
        assertEquals(WeatherPlaceSetting.Choice.Here, WeatherPlaceSetting.read(WeatherPlaceSetting.write(WeatherPlaceSetting.Choice.Here)))
        assertNull(WeatherPlaceSetting.read(mapOf("place.name" to "X", "place.lat" to "95", "place.lon" to "0")))
        assertNotNull(OfficialSettingsSpec.validate(OfficialWidgetKind.WEATHER, emptyMap()))
        assertNull(OfficialSettingsSpec.validate(OfficialWidgetKind.WEATHER_WEEK, WeatherPlaceSetting.write(fixed)))
        assertEquals(WeatherPlaceSetting.KEYS, OfficialSettingsSpec.keysOf(OfficialWidgetKind.WEATHER))
    }

    private fun client(now: () -> Long) = OpenMeteoClient(
        OkHttpClient(), server.url("/v1/forecast"), server.url("/v1/search"), now,
    )

    @Test
    fun `client asks the forecast once per place within the cache time`() = runTest {
        server.enqueue(MockResponse().setBody(forecastJson))
        server.enqueue(MockResponse().setBody(forecastJson))
        var now = 0L
        val c = client { now }
        val paris = GeoPlace("Paris", 48.8566, 2.3522)
        c.forecast(paris)
        now = OpenMeteoClient.TTL_MILLIS - 1
        c.forecast(paris.copy(name = "Paris centre", latitude = 48.857)) // same key at 0.01°
        assertEquals(1, server.requestCount)
        val url = server.takeRequest().requestUrl!!
        assertEquals("48.8566", url.queryParameter("latitude"))
        assertEquals("auto", url.queryParameter("timezone"))
        assertTrue(url.queryParameter("current")!!.contains("weather_code"))
        now = OpenMeteoClient.TTL_MILLIS
        c.forecast(paris)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `client reports HTTP errors and searches in French`() = runTest {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setBody("""{"results":[{"name":"Paris","latitude":48.85,"longitude":2.35,"country":"France"}]}"""))
        val c = client { 0L }
        try {
            c.forecast(GeoPlace("Paris", 48.85, 2.35))
            fail("expected an error")
        } catch (e: WeatherException) {
            assertEquals("Météo indisponible (HTTP 503)", e.message)
        }
        assertEquals("Paris", c.search(" Paris ").single().name)
        server.takeRequest()
        val search = server.takeRequest().requestUrl!!
        assertEquals("Paris", search.queryParameter("name"))
        assertEquals("fr", search.queryParameter("language"))
        assertEquals(emptyList<GeoPlace>(), c.search("  "))
    }
}
