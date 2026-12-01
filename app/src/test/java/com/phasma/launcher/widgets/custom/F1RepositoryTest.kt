package com.phasma.launcher.widgets.custom

import com.phasma.launcher.widgets.custom.OpenF1Fixtures.millis
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class F1RepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val qatar = OpenF1Fixtures.qatar

    /** Two days after the 2026 Qatar race: it is the race replayed. */
    private val afterQatar = millis("2026-12-01T12:00:00Z")

    private fun cache() = F1TrackCache(File(tmp.root, "f1"))

    @Test
    fun `loader replays the last race, builds the track from lap 2 and caches it`() = runBlocking {
        val source = FakeF1Source()
        val cache = cache()
        val data = F1Loader(source, cache, clock = { afterQatar }).load()

        assertEquals(F1Mode.Replay(qatar, null), data.mode)
        assertEquals(setOf(1, 44, 63, 81), data.drivers.keys)
        assertEquals(40, data.positions.size)
        val track = checkNotNull(data.track)
        assertTrue(CircuitTracks.isClosed(track))
        // Track from RUS (fastest lap 2 of the fixture), lap 3 never asked.
        assertTrue("location/63" in source.calls)
        assertFalse("laps/3" in source.calls)
        assertEquals(track, cache.get(qatar))

        // Second load: the outline comes from the disk cache, no lap nor location call.
        val again = FakeF1Source()
        assertEquals(track, F1Loader(again, cache, clock = { afterQatar }).load().track)
        assertEquals(listOf("sessions/latest", "races/2026", "drivers", "position", "race_control"), again.calls)
    }

    @Test
    fun `loader falls back to the previous season and reports a session in progress`() = runBlocking {
        val source = FakeF1Source(racesByYear = mapOf(2025 to OpenF1Parser.sessions(OpenF1Fixtures.text("sessions_races_2025_tail.json"))))
        val during = millis("2026-11-29T16:30:00Z")
        val data = F1Loader(source, cache(), clock = { during }).load()
        val mode = data.mode as F1Mode.Replay
        assertEquals(9839, mode.session.sessionKey)
        assertEquals(qatar, mode.sessionInProgress)
        assertTrue(source.calls.containsAll(listOf("races/2026", "races/2025")))
    }

    @Test
    fun `an outline that cannot be fetched leaves the track empty, nothing cached`() = runBlocking {
        val source = FakeF1Source().apply { failTrack = OpenF1Exception("HTTP 422", httpCode = 422) }
        val cache = cache()
        val data = F1Loader(source, cache, clock = { afterQatar }).apply { warn = { _, _ -> } }.load()
        assertEquals(F1Mode.Replay(qatar, null), data.mode)
        assertEquals(null, data.track)
        assertEquals(4, data.drivers.size)
        assertEquals(null, cache.get(qatar))
    }

    @Test
    fun `no race at all loads nothing else`() = runBlocking {
        val source = FakeF1Source(latest = null, racesByYear = emptyMap())
        val data = F1Loader(source, cache(), clock = { afterQatar }).load()
        assertEquals(F1Mode.None, data.mode)
        assertEquals(listOf("sessions/latest", "races/2026", "races/2025"), source.calls)
    }

    @Test
    fun `frame is labelled replay with cars in team colours and the classification`() {
        val drivers = OpenF1Parser.drivers(OpenF1Fixtures.text("drivers.json")).associateBy { it.number }
        val positions = OpenF1Parser.positions(OpenF1Fixtures.text("position.json"))
        val samples = OpenF1Parser.locations(OpenF1Fixtures.text("location_window.json")).groupBy { it.driver }
        val during = millis("2026-11-29T16:30:00Z")
        val data = F1SessionData(F1Mode.Replay(qatar, sessionInProgress = qatar.copy(sessionName = "Sprint")), drivers, positions, loadedAt = 0L)
        val frame = F1Repository.frameAt(data, millis("2026-11-29T16:30:01Z"), samples)

        assertFalse(frame.live)
        assertEquals("Qatar · Race · 2026", frame.title)
        assertEquals("+30:01", frame.elapsed)
        assertEquals(listOf("NOR", "RUS"), frame.cars.map { it.driver.acronym }) // leader (RUS) drawn last
        assertEquals(0xFF00D7B6L, frame.cars.last().driver.teamColour)
        assertEquals(listOf("HAM", "RUS", "NOR", "PIA"), frame.standings.map { it.acronym })
        assertEquals("Sprint Qatar en cours : direct réservé aux abonnés OpenF1", frame.inProgress)
        assertTrue(during < qatar.endMillis)
    }

    private fun TestScope.repository(source: FakeF1Source): F1Repository {
        val clock = { afterQatar + testScheduler.currentTime }
        return F1Repository(source, F1Loader(source, cache(), clock), clock).apply { warn = { _, _ -> } }
    }

    @Test
    fun `fast replay fetches chunks ahead and never says live`() = runTest {
        val source = FakeF1Source()
        val states = repository(source).framesOn(fast = true).take(1 + 150).toList() // 15 s of frames
        assertEquals(F1UiState.Loading, states.first())
        val frames = states.drop(1).map { (it as F1UiState.Ready).frame }
        assertTrue(frames.none { it.live })
        // Session start (16:00) + 15 s of replay: about one 20 s chunk, then one prefetch.
        val chunks = source.calls.count { it == "location/all" }
        assertTrue("$chunks chunks", chunks in 1..2)
        assertEquals("+00:14", frames.last().elapsed)
    }

    @Test
    fun `standby takes one snapshot a minute`() = runTest {
        val source = FakeF1Source()
        repository(source).framesOn(fast = false).take(1 + 3).toList()
        assertEquals(3, source.calls.count { it == "location/all" })
        assertEquals(2 * 60_000L, testScheduler.currentTime)
    }

    @Test
    fun `a failed chunk keeps the frames going and waits before retrying`() = runTest {
        val source = FakeF1Source().apply { failLocations = OpenF1Exception("down") }
        val states = repository(source).framesOn(fast = true).take(1 + 50).toList()
        assertTrue(states.drop(1).all { it is F1UiState.Ready })
        // 5 s of frames, one attempt, then a 10 s pause.
        assertEquals(1, source.calls.count { it == "location/all" })
    }

    @Test
    fun `unreachable OpenF1 says so and retries a minute later`() = runTest {
        val source = object : F1DataSource by FakeF1Source() {
            var attempts = 0
            override suspend fun latestSession(): F1Session? {
                attempts++
                throw OpenF1Exception("offline")
            }
        }
        val clock = { afterQatar + testScheduler.currentTime }
        val repo = F1Repository(source, F1Loader(source, cache(), clock), clock).apply { warn = { _, _ -> } }
        val states = repo.framesOn(fast = false).take(3).toList()
        assertEquals(F1UiState.Unavailable("OpenF1 injoignable, nouvel essai dans une minute"), states[1])
        assertEquals(2, source.attempts)
        assertEquals(F1Repository.RETRY_MILLIS, testScheduler.currentTime)
    }
}
