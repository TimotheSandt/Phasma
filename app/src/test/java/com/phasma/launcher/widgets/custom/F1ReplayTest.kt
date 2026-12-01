package com.phasma.launcher.widgets.custom

import com.phasma.launcher.widgets.custom.OpenF1Fixtures.millis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class F1ReplayTest {

    private val qatar = OpenF1Fixtures.qatar
    private val races2025 = OpenF1Parser.sessions(OpenF1Fixtures.text("sessions_races_2025_tail.json"))
    private val abuDhabi = races2025.last()

    // ── Live or replay ─────────────────────────────────────────────────

    @Test
    fun `free tier during a session replays the last finished race and says a session is running`() {
        val duringQatar = millis("2026-11-29T16:30:00Z")
        val mode = F1ModeDecision.choose(duringQatar, latest = qatar, races = races2025, liveAccess = false)
        assertEquals(F1Mode.Replay(abuDhabi, sessionInProgress = qatar), mode)
    }

    @Test
    fun `live only with live access, during the session`() {
        val duringQatar = millis("2026-11-29T16:30:00Z")
        assertEquals(F1Mode.Live(qatar), F1ModeDecision.choose(duringQatar, qatar, races2025, liveAccess = true))
        val after = millis("2026-12-01T12:00:00Z")
        assertEquals(F1Mode.Replay(qatar, null), F1ModeDecision.choose(after, qatar, listOf(qatar) + races2025, liveAccess = true))
    }

    @Test
    fun `a race ended less than an hour ago is not replayed yet`() {
        val justAfter = qatar.endMillis + 10 * 60 * 1000L
        assertEquals(F1Mode.Replay(abuDhabi, null), F1ModeDecision.choose(justAfter, qatar, races2025 + qatar, false))
        val later = qatar.endMillis + F1ModeDecision.REPLAY_DELAY_MILLIS
        assertEquals(F1Mode.Replay(qatar, null), F1ModeDecision.choose(later, qatar, races2025 + qatar, false))
    }

    @Test
    fun `cancelled races are skipped, none left gives None`() {
        val now = millis("2026-12-01T12:00:00Z")
        assertEquals(F1Mode.Replay(abuDhabi, null), F1ModeDecision.choose(now, null, races2025 + qatar.copy(cancelled = true), false))
        assertEquals(F1Mode.None, F1ModeDecision.choose(now, null, emptyList(), false))
        assertEquals(2026, F1ModeDecision.seasonOf(now))
    }

    // ── Replay clock ───────────────────────────────────────────────────

    @Test
    fun `replay starts at the session start and loops`() {
        val clock = ReplayClock(anchorMillis = 1_000L, sessionStart = 50_000L, sessionEnd = 60_000L)
        assertEquals(50_000L, clock.sessionTimeAt(1_000L))
        assertEquals(53_500L, clock.sessionTimeAt(4_500L))
        assertEquals(50_000L, clock.sessionTimeAt(11_000L)) // looped
        assertEquals(59_000L, clock.sessionTimeAt(0L)) // clock set back: still inside the session
    }

    // ── Car positions ──────────────────────────────────────────────────

    @Test
    fun `positions are interpolated between recorded samples`() {
        val samples = OpenF1Parser.locations(OpenF1Fixtures.text("location_window.json"))
            .groupBy { it.driver }.mapValues { (_, l) -> l.sortedBy { it.timeMillis } }
        val russell = samples.getValue(63)
        val a = russell[0]
        val b = russell[1]
        val mid = a.timeMillis + (b.timeMillis - a.timeMillis) / 2
        val cars = F1Frames.carsAt(mid, samples)
        val p = cars.getValue(63)
        assertEquals((a.x + b.x) / 2, p.x, 1f)
        assertEquals((a.y + b.y) / 2, p.y, 1f)
        assertEquals(setOf(1, 63), cars.keys)
        assertEquals(TrackPoint(a.x, a.y), F1Frames.interpolate(a.timeMillis, russell))
    }

    @Test
    fun `a car holds its last sample for a while, then disappears`() {
        val samples = listOf(F1Sample(1, 1_000L, 0f, 0f), F1Sample(1, 2_000L, 10f, 20f))
        assertEquals(TrackPoint(10f, 20f), F1Frames.interpolate(2_000L + F1Frames.MAX_HOLD_MILLIS, samples))
        assertNull(F1Frames.interpolate(2_001L + F1Frames.MAX_HOLD_MILLIS, samples))
        assertEquals(TrackPoint(0f, 0f), F1Frames.interpolate(500L, samples))
        assertNull(F1Frames.interpolate(1_000L - F1Frames.MAX_HOLD_MILLIS - 1, samples))
        assertNull(F1Frames.interpolate(0L, emptyList()))
    }

    @Test
    fun `a gap longer than the hold limit is not bridged by a straight line`() {
        val samples = listOf(F1Sample(1, 0L, 0f, 0f), F1Sample(1, 19_000L, 100f, 0f))
        // Middle of a 19 s gap: no sample within 5 s, the car is not drawn.
        assertNull(F1Frames.interpolate(10_000L, samples))
        // Near either end of the gap, the nearest sample is held.
        assertEquals(TrackPoint(0f, 0f), F1Frames.interpolate(3_000L, samples))
        assertEquals(TrackPoint(100f, 0f), F1Frames.interpolate(16_000L, samples))
        // A short gap is still interpolated.
        assertEquals(TrackPoint(50f, 0f), F1Frames.interpolate(2_000L, listOf(F1Sample(1, 0L, 0f, 0f), F1Sample(1, 4_000L, 100f, 0f))))
    }

    @Test
    fun `buffer keeps a silent car for the whole hold time`() {
        val buffer = LocationBuffer()
        buffer.add(listOf(F1Sample(7, 10_000L, 1f, 2f), F1Sample(8, 10_000L, 0f, 0f)), to = 10_500L, keepFrom = 0L)
        // Next chunk at frame time 12 200 has no sample of car 7.
        val time = 12_200L
        buffer.add(listOf(F1Sample(8, 12_000L, 0f, 0f)), to = 30_000L, keepFrom = time - F1Cadence.KEEP_BEHIND_MILLIS)
        assertEquals(TrackPoint(1f, 2f), F1Frames.carsAt(time, buffer.samples)[7])
        assertTrue(F1Cadence.KEEP_BEHIND_MILLIS >= F1Frames.MAX_HOLD_MILLIS)
    }

    // ── Classification and track status ────────────────────────────────

    @Test
    fun `standings follow the recorded position changes`() {
        val changes = OpenF1Parser.positions(OpenF1Fixtures.text("position.json"))
        // On the grid (recorded before the start): RUS 1, NOR 3, PIA 4, HAM 9.
        assertEquals(listOf(63, 1, 81, 44), F1Frames.standingsAt(millis("2026-11-29T15:30:00Z"), changes))
        // Before the first change, the first known position is used.
        assertEquals(listOf(63, 1, 81, 44), F1Frames.standingsAt(0L, changes))
        // At 16:03:42.1: HAM 4, RUS 13, NOR 15 (changed at .014) ahead of PIA 15 (changed at .935).
        assertEquals(listOf(44, 63, 1, 81), F1Frames.standingsAt(millis("2026-11-29T16:03:42.100Z"), changes))
    }

    @Test
    fun `track status is the latest flag or safety car message`() {
        val messages = OpenF1Parser.raceControl(OpenF1Fixtures.text("race_control.json"))
        assertNull(F1Frames.statusAt(millis("2026-11-29T15:00:00Z"), messages))
        assertEquals("GREEN LIGHT - PIT EXIT OPEN", F1Frames.statusAt(millis("2026-11-29T16:30:00Z"), messages)?.message)
        val sc = F1RaceControl(millis("2026-11-29T16:40:00Z"), "SafetyCar", null, "SAFETY CAR DEPLOYED")
        val blue = F1RaceControl(millis("2026-11-29T16:41:00Z"), "Flag", "BLUE", "WAVED BLUE FLAG FOR CAR 1")
        assertEquals(sc, F1Frames.statusAt(millis("2026-11-29T16:45:00Z"), messages + sc + blue))
    }

    @Test
    fun `driver or sector flags do not replace the track status`() {
        val sc = F1RaceControl(millis("2026-11-29T16:40:00Z"), "SafetyCar", null, "SAFETY CAR DEPLOYED", scope = "Track")
        val bw = F1RaceControl(millis("2026-11-29T16:41:00Z"), "Flag", "BLACK AND WHITE", "BLACK AND WHITE FLAG FOR CAR 1", scope = "Driver")
        val yellow = F1RaceControl(millis("2026-11-29T16:42:00Z"), "Flag", "YELLOW", "YELLOW IN TRACK SECTOR 3", scope = "Sector")
        assertEquals(sc, F1Frames.statusAt(millis("2026-11-29T16:45:00Z"), listOf(sc, bw, yellow)))
        val red = F1RaceControl(millis("2026-11-29T16:43:00Z"), "Flag", "RED", "RED FLAG", scope = "Track")
        assertEquals(red, F1Frames.statusAt(millis("2026-11-29T16:45:00Z"), listOf(sc, bw, yellow, red)))
        // The recorded message keeps its scope.
        assertEquals("Track", OpenF1Parser.raceControl(OpenF1Fixtures.text("race_control.json")).first().scope)
    }

    @Test
    fun `elapsed label`() {
        assertEquals("+00:00", F1Frames.elapsedLabel(0L, 1_000L))
        assertEquals("+12:34", F1Frames.elapsedLabel(754_000L, 0L))
        assertEquals("+1:02:03", F1Frames.elapsedLabel(3_723_000L, 0L))
    }

    // ── Buffer and cadence ─────────────────────────────────────────────

    @Test
    fun `buffer merges chunks per driver and drops old samples`() {
        val buffer = LocationBuffer()
        buffer.add(listOf(F1Sample(1, 200L, 0f, 0f), F1Sample(1, 100L, 0f, 0f), F1Sample(2, 150L, 0f, 0f)), to = 300L, keepFrom = 0L)
        buffer.add(listOf(F1Sample(1, 350L, 0f, 0f), F1Sample(1, 200L, 0f, 0f)), to = 400L, keepFrom = 160L)
        assertEquals(listOf(200L, 350L), buffer.samples.getValue(1).map { it.timeMillis })
        assertEquals(setOf(1), buffer.samples.keys) // driver 2 only had older samples
        assertEquals(400L, buffer.coveredUntil)
        buffer.clear()
        assertNull(buffer.coveredUntil)
    }

    @Test
    fun `fast cadence fetches ahead by chunks, standby a short window each time`() {
        val t = 1_000_000L
        assertEquals(t until t + F1Cadence.FAST_CHUNK_MILLIS, F1Cadence.nextFetch(t, null, fast = true))
        // Enough ahead: nothing to fetch.
        assertNull(F1Cadence.nextFetch(t, t + F1Cadence.FAST_LOOKAHEAD_MILLIS, fast = true))
        // Running low: the next chunk starts where the buffer ends.
        val covered = t + F1Cadence.FAST_LOOKAHEAD_MILLIS - 1
        assertEquals(covered until covered + F1Cadence.FAST_CHUNK_MILLIS, F1Cadence.nextFetch(t, covered, fast = true))
        // Clock jumped (replay looped): start again at the frame time.
        assertEquals(t until t + F1Cadence.FAST_CHUNK_MILLIS, F1Cadence.nextFetch(t, t - 5_000L, fast = true))
        // Standby: always a short snapshot window.
        assertEquals(t until t + F1Cadence.STANDBY_WINDOW_MILLIS, F1Cadence.nextFetch(t, t + 50_000L, fast = false))
        // Request rates under OpenF1's 30/min: about 3/min fast, 1/min standby.
        assertTrue(60_000L / (F1Cadence.FAST_CHUNK_MILLIS) <= 3)
        assertEquals(60_000L, F1Cadence.STANDBY_PERIOD_MILLIS)
    }
}
