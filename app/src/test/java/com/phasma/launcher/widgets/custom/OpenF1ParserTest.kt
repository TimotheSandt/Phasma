package com.phasma.launcher.widgets.custom

import com.phasma.launcher.widgets.custom.OpenF1Fixtures.millis
import com.phasma.launcher.widgets.custom.OpenF1Fixtures.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenF1ParserTest {

    @Test
    fun `parses a recorded session`() {
        val session = OpenF1Fixtures.qatar
        assertEquals(11428, session.sessionKey)
        assertEquals(1301, session.meetingKey)
        assertEquals(150, session.circuitKey)
        assertEquals("Race", session.sessionName)
        assertEquals("Qatar", session.countryName)
        assertEquals("Lusail", session.circuitName)
        assertEquals(2026, session.year)
        assertEquals(millis("2026-11-29T16:00:00Z"), session.startMillis)
        assertEquals(millis("2026-11-29T18:00:00Z"), session.endMillis)
    }

    @Test
    fun `parses drivers with their team colour`() {
        val drivers = OpenF1Parser.drivers(text("drivers.json")).associateBy { it.number }
        assertEquals(setOf(1, 44, 63, 81), drivers.keys)
        assertEquals(F1Driver(1, "NOR", "McLaren", 0xFFF47600L), drivers[1])
        assertEquals("RUS", drivers.getValue(63).acronym)
    }

    @Test
    fun `parses locations positions laps and race control`() {
        val lap = OpenF1Parser.locations(text("location_lap_63.json"))
        assertEquals(170, lap.size)
        assertEquals(F1Sample(63, millis("2026-11-29T16:05:02.426Z"), -1151f, -896f), lap.first())

        val positions = OpenF1Parser.positions(text("position.json"))
        assertEquals(40, positions.size)
        assertEquals(F1PositionChange(63, millis("2026-11-29T15:06:42.524Z"), 1), positions.first())

        val laps = OpenF1Parser.laps(text("laps_lap2.json"))
        assertEquals(F1Lap(63, 2, millis("2026-11-29T16:05:02.265Z"), 88.021), laps.first())

        val messages = OpenF1Parser.raceControl(text("race_control.json"))
        assertEquals(8, messages.size)
        assertEquals(F1RaceControl(millis("2026-11-29T15:20:01Z"), "Flag", "GREEN", "GREEN LIGHT - PIT EXIT OPEN", "Track"), messages.first())
    }

    @Test
    fun `rows missing required fields are skipped`() {
        val json = """[{"driver_number":1,"date":"2026-11-29T16:00:00+00:00","x":1,"y":2},
            {"driver_number":1,"x":1,"y":2},{"date":"2026-11-29T16:00:00+00:00","x":1,"y":2},
            {"driver_number":1,"date":"not a date","x":1,"y":2}]"""
        assertEquals(1, OpenF1Parser.locations(json).size)
    }

    @Test(expected = OpenF1Exception::class)
    fun `a body that is not a list is an error`() {
        OpenF1Parser.sessions("""{"detail":"Failed to retrieve information."}""")
    }

    @Test
    fun `dates and colours`() {
        assertEquals("2026-11-29T16:05:02.265", OpenF1Parser.formatDate(millis("2026-11-29T16:05:02.265Z")))
        assertNull(OpenF1Parser.parseDate(null))
        assertEquals(OpenF1Parser.DEFAULT_COLOUR, OpenF1Parser.parseColour(null))
        assertEquals(OpenF1Parser.DEFAULT_COLOUR, OpenF1Parser.parseColour("zzz"))
        assertEquals(0xFF00D7B6L, OpenF1Parser.parseColour("#00D7B6"))
        assertTrue(OpenF1Parser.sessions("[]").isEmpty())
    }
}
