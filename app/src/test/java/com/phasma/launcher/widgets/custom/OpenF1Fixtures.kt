package com.phasma.launcher.widgets.custom

/**
 * Real OpenF1 responses recorded on 2026-12-01 (`app/src/test/resources/openf1/`), cut down to a few
 * drivers: 2026 Qatar GP race (session 11428, meeting 1301, circuit 150) and the last 2025 races.
 */
object OpenF1Fixtures {
    fun text(name: String): String =
        checkNotNull(OpenF1Fixtures::class.java.getResource("/openf1/$name")) { "fixture $name" }.readText()

    val qatar: F1Session by lazy { OpenF1Parser.sessions(text("sessions_latest.json")).single() }

    fun millis(iso: String): Long = checkNotNull(OpenF1Parser.parseDate(iso))
}

/** In-memory [F1DataSource] built on the fixtures; counts calls per endpoint. */
class FakeF1Source(
    var latest: F1Session? = OpenF1Fixtures.qatar,
    var racesByYear: Map<Int, List<F1Session>> = mapOf(
        2026 to listOf(OpenF1Fixtures.qatar),
        2025 to OpenF1Parser.sessions(OpenF1Fixtures.text("sessions_races_2025_tail.json")),
    ),
) : F1DataSource {
    val calls = mutableListOf<String>()

    /** Thrown by the all-cars `/location` calls (the replay chunks). */
    var failLocations: OpenF1Exception? = null

    /** Thrown by the one-car `/location` call (the circuit outline). */
    var failTrack: OpenF1Exception? = null

    override suspend fun latestSession(): F1Session? = latest.also { calls += "sessions/latest" }
    override suspend fun races(year: Int): List<F1Session> = racesByYear[year].orEmpty().also { calls += "races/$year" }
    override suspend fun drivers(sessionKey: Int) = OpenF1Parser.drivers(OpenF1Fixtures.text("drivers.json")).also { calls += "drivers" }
    override suspend fun positions(sessionKey: Int) = OpenF1Parser.positions(OpenF1Fixtures.text("position.json")).also { calls += "position" }
    override suspend fun raceControl(sessionKey: Int) = OpenF1Parser.raceControl(OpenF1Fixtures.text("race_control.json")).also { calls += "race_control" }
    override suspend fun laps(sessionKey: Int, lapNumber: Int): List<F1Lap> {
        calls += "laps/$lapNumber"
        return if (lapNumber == 2) OpenF1Parser.laps(OpenF1Fixtures.text("laps_lap2.json")) else emptyList()
    }

    override suspend fun locations(sessionKey: Int, fromMillis: Long, toMillis: Long, driver: Int?): List<F1Sample> {
        calls += "location/${driver ?: "all"}"
        (if (driver == null) failLocations else failTrack)?.let { throw it }
        val file = if (driver != null) "location_lap_63.json" else "location_window.json"
        return OpenF1Parser.locations(OpenF1Fixtures.text(file))
            .filter { (driver == null || it.driver == driver) && it.timeMillis >= fromMillis && it.timeMillis < toMillis }
    }
}
