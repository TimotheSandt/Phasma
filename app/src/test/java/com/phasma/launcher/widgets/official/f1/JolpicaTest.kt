package com.phasma.launcher.widgets.official.f1

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Instant

/** T-94: Jolpica answers (real ones of 2026-12-02, shortened), formats and client cache. */
class JolpicaTest {

    private val server = MockWebServer()

    @After
    fun tearDown() = server.shutdown()

    private val drivers = """{"MRData": {"StandingsTable": {"season": "2026", "round": "22", "StandingsLists": [{"season": "2026", "round": "22", "DriverStandings": [{"position": "1", "positionText": "1", "points": "427", "wins": "10", "Driver": {"code": "ANT", "givenName": "Andrea Kimi", "familyName": "Antonelli"}, "Constructors": [{"constructorId": "mercedes", "name": "Mercedes"}]}, {"position": "2", "positionText": "2", "points": "316", "wins": "4", "Driver": {"code": "VER", "givenName": "Max", "familyName": "Verstappen"}, "Constructors": [{"constructorId": "red_bull", "name": "Red Bull"}]}, {"position": "3", "positionText": "3", "points": "282.5", "wins": "3", "Driver": {"givenName": "George", "familyName": "Russell"}, "Constructors": [{"constructorId": "mercedes", "name": "Mercedes"}]}]}]}}}"""
    private val next = """{"MRData": {"RaceTable": {"Races": [{"season": "2026", "round": "23", "raceName": "Abu Dhabi Grand Prix", "Circuit": {"circuitId": "yas_marina", "circuitName": "Yas Marina Circuit", "Location": {"lat": "24.4672", "long": "54.6031", "locality": "Abu Dhabi", "country": "UAE"}}, "date": "2026-12-06", "time": "13:00:00Z", "FirstPractice": {"date": "2026-12-04", "time": "09:30:00Z"}, "SecondPractice": {"date": "2026-12-04", "time": "13:00:00Z"}, "ThirdPractice": {"date": "2026-12-05", "time": "10:30:00Z"}, "Qualifying": {"date": "2026-12-05", "time": "14:00:00Z"}}]}}}"""
    private val last = """{"MRData": {"RaceTable": {"Races": [{"season": "2026", "round": "22", "raceName": "Qatar Grand Prix", "Circuit": {"circuitId": "losail", "circuitName": "Lusail International Circuit", "Location": {"locality": "Lusail", "country": "Qatar"}}, "date": "2026-11-29", "time": "16:00:00Z", "Results": [{"position": "2", "points": "18", "Driver": {"code": "RUS"}, "Constructor": {"constructorId": "mercedes"}, "status": "Finished", "Time": {"time": "+31.476"}, "FastestLap": {"rank": "5"}}, {"position": "1", "points": "25", "Driver": {"code": "ANT"}, "Constructor": {"constructorId": "mercedes"}, "status": "Finished", "Time": {"time": "1:23:58.209"}, "FastestLap": {"rank": "1"}}, {"position": "3", "points": "15", "Driver": {"code": "PIA"}, "Constructor": {"constructorId": "mclaren"}, "status": "+1 Lap"}]}]}}}"""

    @Test
    fun `drivers standings are parsed`() {
        val s = JolpicaParser.drivers(drivers)
        assertEquals("2026", s.season)
        assertEquals(22, s.round)
        assertEquals(DriverStanding(1, 427.0, 10, "ANT", "Andrea Kimi Antonelli", "mercedes", "Mercedes"), s.rows[0])
        assertEquals("RUS", s.rows[2].code) // no code: three first letters of the family name
        assertEquals(282.5, s.rows[2].points, 0.0)
    }

    @Test
    fun `next race has its sessions in order, the race last`() {
        val race = JolpicaParser.races(next).single()
        assertEquals("GP d'Abu Dhabi", race.name)
        assertEquals(listOf("Essais 1", "Essais 2", "Essais 3", "Qualifications", "Course"), race.sessions.map { it.name })
        assertEquals(Instant.parse("2026-12-06T13:00:00Z"), race.raceStart)
        assertEquals("Abu Dhabi", race.locality)
    }

    @Test
    fun `last race results are sorted and the fastest lap marked`() {
        val l = JolpicaParser.lastRace(last)!!
        assertEquals("GP du Qatar", l.race.name)
        assertEquals(listOf("ANT", "RUS", "PIA"), l.results.map { it.code })
        assertTrue(l.results[0].fastestLap)
        assertEquals("+1 Lap", l.results[2].status)
        assertNull(l.results[2].time)
    }

    @Test
    fun `broken answers are errors, empty races are null`() {
        listOf("not json", "{}", """{"MRData":{}}""").forEach {
            try {
                JolpicaParser.drivers(it)
                fail("expected an error for $it")
            } catch (e: F1DataException) {
                // expected
            }
        }
        assertNull(JolpicaParser.lastRace("""{"MRData":{"RaceTable":{"Races":[]}}}"""))
        assertEquals(emptyList<F1Race>(), JolpicaParser.races("""{"MRData":{"RaceTable":{}}}"""))
    }

    @Test
    fun `formats and names`() {
        assertEquals("427", F1Format.points(427.0))
        assertEquals("12,5", F1Format.points(12.5))
        assertEquals("—", F1Format.gap(427.0, 427.0))
        assertEquals("-111", F1Format.gap(316.0, 427.0))
        val now = Instant.parse("2026-12-02T12:00:00Z")
        assertEquals("dans 45 min", F1Format.until(now.plusSeconds(45 * 60), now))
        assertEquals("dans 5 h 20", F1Format.until(now.plusSeconds((5 * 60 + 20) * 60L), now))
        assertEquals("J-3", F1Format.until(now.plusSeconds(2 * 86_400L + 3_600), now))
        assertEquals("en cours", F1Format.until(now.minusSeconds(60), now))
        assertEquals("GP de Belgique", JolpicaParser.frenchName("Belgian Grand Prix"))
        assertEquals("GP Lunar", JolpicaParser.frenchName("Lunar Grand Prix"))
        assertEquals("Indy 500", JolpicaParser.frenchName("Indy 500"))
        assertEquals(0xFF9E9E9E, F1Teams.colour("unknown"))
    }

    @Test
    fun `client caches each answer and reports errors`() = runTest {
        server.enqueue(MockResponse().setBody(drivers))
        server.enqueue(MockResponse().setResponseCode(429))
        var now = 0L
        val client = JolpicaClient(OkHttpClient(), server.url("/ergast/f1/"), { now })
        client.drivers()
        client.drivers()
        assertEquals(1, server.requestCount)
        val request = server.takeRequest()
        assertEquals("/ergast/f1/current/driverstandings.json", request.path)
        assertEquals("PHASMA-launcher", request.getHeader("User-Agent"))
        now = JolpicaClient.TTL_MILLIS
        try {
            client.drivers()
            fail("expected an error")
        } catch (e: F1DataException) {
            assertEquals("Trop de demandes F1, réessai plus tard", e.message)
        }
    }
}
