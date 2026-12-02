package com.phasma.launcher.aod

import com.phasma.launcher.aod.BurnInShift.MAX_SHIFT_DP
import com.phasma.launcher.aod.BurnInShift.PERIOD_MS
import com.phasma.launcher.aod.BurnInShift.TRANSITION_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BurnInShiftTest {

    private val seed = 1_733_000_000_000L
    private val hours = 3 * 60 * PERIOD_MS

    @Test
    fun `the shift never leaves plus or minus 8 dp`() {
        var t = 0L
        while (t <= hours) {
            val s = BurnInShift.offsetAt(t, seed)
            assertTrue("x=${s.x} at $t", abs(s.x) <= MAX_SHIFT_DP)
            assertTrue("y=${s.y} at $t", abs(s.y) <= MAX_SHIFT_DP)
            t += 250
        }
        for (period in 0L..10_000L) {
            val s = BurnInShift.target(period, seed xor period)
            assertTrue(abs(s.x) <= MAX_SHIFT_DP && abs(s.y) <= MAX_SHIFT_DP)
        }
    }

    @Test
    fun `the first minute stays at zero, then the content moves once per minute`() {
        assertEquals(BurnInShift.Shift.ZERO, BurnInShift.offsetAt(0, seed))
        assertEquals(BurnInShift.Shift.ZERO, BurnInShift.offsetAt(PERIOD_MS - 1, seed))
        for (period in 1L..30L) {
            val start = period * PERIOD_MS
            val rest = BurnInShift.offsetAt(start + TRANSITION_MS, seed)
            assertEquals(BurnInShift.target(period, seed), rest)
            // Still from the end of the glide to the end of the minute.
            assertEquals(rest, BurnInShift.offsetAt(start + PERIOD_MS - 1, seed))
            assertEquals(rest, BurnInShift.offsetAt(start + 30_000, seed))
            assertNotEquals("period $period does not move", BurnInShift.target(period - 1, seed), rest)
        }
    }

    @Test
    fun `no jump - the content glides over 5 seconds`() {
        val step = 50L
        val maxPerStep = 2 * MAX_SHIFT_DP * step / TRANSITION_MS + 1e-4f
        var previous = BurnInShift.offsetAt(0, seed)
        var t = step
        while (t <= hours) {
            val s = BurnInShift.offsetAt(t, seed)
            assertTrue("x jumps at $t", abs(s.x - previous.x) <= maxPerStep)
            assertTrue("y jumps at $t", abs(s.y - previous.y) <= maxPerStep)
            previous = s
            t += step
        }
        // Half-way through a glide: the middle of the two resting places.
        val from = BurnInShift.target(4, seed)
        val to = BurnInShift.target(5, seed)
        val mid = BurnInShift.offsetAt(5 * PERIOD_MS + TRANSITION_MS / 2, seed)
        assertEquals((from.x + to.x) / 2, mid.x, 1e-4f)
        assertEquals((from.y + to.y) / 2, mid.y, 1e-4f)
    }

    @Test
    fun `same time and seed give the same shift, another seed another path`() {
        for (t in listOf(61_000L, 125_000L, 3_600_000L)) {
            assertEquals(BurnInShift.offsetAt(t, seed), BurnInShift.offsetAt(t, seed))
        }
        assertNotEquals(BurnInShift.offsetAt(3_600_000L, seed), BurnInShift.offsetAt(3_600_000L, seed + 1))
        assertEquals(BurnInShift.Shift.ZERO, BurnInShift.offsetAt(-5_000, seed))
    }

    @Test
    fun `updates - small steps while gliding, then nothing until the next minute`() {
        assertEquals(PERIOD_MS, BurnInShift.nextUpdateDelay(0))
        assertEquals(PERIOD_MS - 1_000, BurnInShift.nextUpdateDelay(1_000))
        assertEquals(BurnInShift.GLIDE_STEP_MS, BurnInShift.nextUpdateDelay(PERIOD_MS))
        assertEquals(BurnInShift.GLIDE_STEP_MS, BurnInShift.nextUpdateDelay(PERIOD_MS + TRANSITION_MS - 1))
        assertEquals(PERIOD_MS - TRANSITION_MS, BurnInShift.nextUpdateDelay(PERIOD_MS + TRANSITION_MS))
        // Following the delays lands exactly on each period start.
        var t = 0L
        val visited = mutableListOf<Long>()
        while (t < 3 * PERIOD_MS) {
            t += BurnInShift.nextUpdateDelay(t)
            visited += t
        }
        assertTrue(PERIOD_MS in visited && 2 * PERIOD_MS in visited && 3 * PERIOD_MS in visited)
        assertTrue(PERIOD_MS + TRANSITION_MS in visited)
    }
}
