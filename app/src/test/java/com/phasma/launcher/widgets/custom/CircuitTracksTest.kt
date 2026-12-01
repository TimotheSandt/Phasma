package com.phasma.launcher.widgets.custom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CircuitTracksTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val lap = OpenF1Parser.locations(OpenF1Fixtures.text("location_lap_63.json"))

    @Test
    fun `builds the Lusail outline from one recorded lap`() {
        val track = checkNotNull(CircuitTracks.build(lap))
        // Bounds of the lap as recorded (every other sample of a 3.7 Hz lap).
        assertEquals(lap.minOf { it.x }, track.minX)
        assertEquals(lap.maxOf { it.y }, track.maxY)
        // Simplified: far fewer points, first and last kept, still a closed loop.
        assertTrue("${track.points.size} points", track.points.size in 20 until lap.size)
        assertEquals(TrackPoint(lap.first().x, lap.first().y), track.points.first())
        assertTrue(CircuitTracks.isClosed(track))
    }

    @Test
    fun `too few points or no extent gives no track`() {
        assertNull(CircuitTracks.build(lap.take(10)))
        assertNull(CircuitTracks.build(List(50) { F1Sample(1, it.toLong(), 5f, 5f) }))
    }

    @Test
    fun `samples are sorted by time and repeated positions dropped`() {
        val square = (0 until 40).map { i ->
            val side = i / 10
            val t = (i % 10) / 10f * 100f
            when (side) {
                0 -> TrackPoint(t, 0f)
                1 -> TrackPoint(100f, t)
                2 -> TrackPoint(100f - t, 100f)
                else -> TrackPoint(0f, 100f - t)
            }
        }
        val samples = square.mapIndexed { i, p -> F1Sample(1, i * 10L, p.x, p.y) }
        val stopped = samples + samples.last().copy(timeMillis = 1_000L) // car stopped: same point
        val track = checkNotNull(CircuitTracks.build(stopped.shuffled(java.util.Random(1))))
        // A square simplifies to its corners (plus the first and last points).
        assertEquals(
            listOf(TrackPoint(0f, 0f), TrackPoint(100f, 0f), TrackPoint(100f, 100f), TrackPoint(0f, 100f), TrackPoint(0f, 10f)),
            track.points,
        )
    }

    @Test
    fun `simplify keeps points farther than epsilon`() {
        val points = listOf(TrackPoint(0f, 0f), TrackPoint(5f, 0.1f), TrackPoint(10f, 0f), TrackPoint(15f, 3f), TrackPoint(20f, 0f))
        assertEquals(
            listOf(TrackPoint(0f, 0f), TrackPoint(10f, 0f), TrackPoint(15f, 3f), TrackPoint(20f, 0f)),
            CircuitTracks.simplify(points, epsilon = 0.5f),
        )
        assertEquals(listOf(points.first(), points.last()), CircuitTracks.simplify(points, epsilon = 10f))
    }

    @Test
    fun `frame keeps proportions, centres and inverts the y axis`() {
        // 200 × 100 circuit in a 100 × 100 widget: scale 0.5, centred vertically.
        val track = CircuitTrack(listOf(TrackPoint(0f, 0f), TrackPoint(200f, 100f)), 0f, 200f, 0f, 100f)
        val frame = track.frame(100f, 100f)
        assertEquals(0.5f, frame.scale)
        assertEquals(TrackPoint(0f, 75f), frame.project(0f, 0f)) // bottom-left of the circuit
        assertEquals(TrackPoint(100f, 25f), frame.project(200f, 100f)) // top-right
        // With padding the circuit fits the inner rectangle.
        val padded = track.frame(120f, 100f, paddingPx = 10f)
        assertEquals(0.5f, padded.scale)
        assertEquals(TrackPoint(10f, 75f), padded.project(0f, 0f))
    }

    @Test
    fun `recorded lap fits the widget rectangle`() {
        val track = checkNotNull(CircuitTracks.build(lap))
        val frame = track.frame(300f, 180f, paddingPx = 8f)
        track.points.map(frame::project).forEach { p ->
            assertTrue("$p", p.x in 7.99f..292.01f && p.y in 7.99f..172.01f)
        }
    }

    @Test
    fun `cache round trip by circuit key, meeting key otherwise`() {
        val cache = F1TrackCache(File(tmp.root, "f1"))
        val track = checkNotNull(CircuitTracks.build(lap))
        val session = OpenF1Fixtures.qatar
        assertNull(cache.get(session))
        cache.put(session, track)
        assertEquals(track, cache.get(session))
        assertEquals("circuit-150.txt", cache.fileFor(session).name)
        assertEquals("meeting-1301.txt", cache.fileFor(session.copy(circuitKey = null)).name)
        assertNull(cache.get(session.copy(circuitKey = 151)))
    }

    @Test
    fun `a corrupt cache file is a miss`() {
        val dir = File(tmp.root, "f1").apply { mkdirs() }
        val cache = F1TrackCache(dir).apply { warn = { _, _ -> } }
        File(dir, "circuit-150.txt").writeText("v1 0 1 0 1\nnot a point\n")
        assertNull(cache.get(OpenF1Fixtures.qatar))
        File(dir, "circuit-150.txt").writeText("v0 0 1 0 1\n1 2\n3 4\n")
        assertNull(cache.get(OpenF1Fixtures.qatar))
        File(dir, "circuit-150.txt").writeText("v1 0 1 0 1\n1 2\n3 4\n")
        assertNotNull(cache.get(OpenF1Fixtures.qatar))
        assertFalse(F1TrackCache.parse(emptyList()) != null)
    }
}
