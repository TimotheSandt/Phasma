package com.phasma.launcher.core.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-116: timings and shapes of the motions. */
class MotionSpecTest {

    @Test
    fun `entrances are short and their wave ends within the window`() {
        assertEquals(150, MotionSpec.enterMillis(MotionStyle.SOBER))
        assertEquals(300, MotionSpec.enterMillis(MotionStyle.MATRIX))
        MotionStyle.entries.forEach { motion ->
            assertEquals(0L, MotionSpec.enterDelayMillis(motion, 0))
            val last = MotionSpec.enterDelayMillis(motion, 500)
            assertTrue("$motion", last + MotionSpec.enterMillis(motion) <= 600)
            assertTrue("$motion", MotionSpec.enterDelayMillis(motion, 3) >= MotionSpec.enterDelayMillis(motion, 2))
        }
        assertEquals(0L, MotionSpec.enterDelayMillis(MotionStyle.SOBER, 20))
    }

    @Test
    fun `only the spring sinks a pressed item`() {
        assertEquals(0.9f, MotionSpec.pressedScale(MotionStyle.SPRING))
        listOf(MotionStyle.MATRIX, MotionStyle.APPEAR, MotionStyle.SOBER).forEach { assertEquals(1f, MotionSpec.pressedScale(it)) }
    }

    @Test
    fun `transitions last under 700 ms, the crossfade 300`() {
        assertEquals(300, MotionSpec.transitionMillis(StateChangeStyle.CROSSFADE))
        StateChangeStyle.entries.forEach { assertTrue("$it", MotionSpec.transitionMillis(it) in 300..700) }
    }

    @Test
    fun `the dot wave starts empty, ends full and moves along`() {
        assertEquals(0f, MotionSpec.waveDot(0f, 0f, 0.3f))
        assertEquals(1f, MotionSpec.waveDot(1f, 1f, 0.3f))
        assertEquals(1f, MotionSpec.waveDot(1f, 0f, 0.3f))
        // Halfway, the left is shown, the right not yet.
        assertEquals(1f, MotionSpec.waveDot(0.5f, 0.1f, 0.3f))
        assertEquals(0f, MotionSpec.waveDot(0.5f, 0.9f, 0.3f))
        val front = MotionSpec.waveDot(0.5f, 0.55f, 0.3f)
        assertTrue(front > 0f && front < 1f)
    }

    @Test
    fun `the ink reaches the farthest corner`() {
        assertEquals(0f, MotionSpec.inkRadius(0f, 1080f, 2400f, 540f, 2400f))
        assertEquals(kotlin.math.hypot(540f, 2400f), MotionSpec.inkRadius(1f, 1080f, 2400f, 540f, 2400f), 0.01f)
        assertEquals(MotionSpec.inkRadius(1f, 100f, 100f, 0f, 0f), MotionSpec.inkRadius(2f, 100f, 100f, 0f, 0f))
    }
}
