package com.phasma.launcher.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** T-127, review #151: the failures that set LaMa aside, and the clean slate after a removal. */
class LamaStrikesTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun strikes() = LamaStrikes(folder.root.resolve("lama.tflite.failures"))

    @Test
    fun `a run counts as a failure until it ends well`() {
        val strikes = strikes()
        assertEquals(1, strikes.begin())
        // A new instance (the process killed, then started again) reads the same count.
        assertEquals(1, strikes().count())
        strikes.clear()
        assertEquals(0, strikes().count())
    }

    @Test
    fun `two failures in a row set LaMa aside, a clean slate brings it back`() {
        val strikes = strikes()
        strikes.begin()
        assertFalse(strikes.setAside())
        strikes.begin()
        assertTrue(strikes.setAside())
        // What remove() and retry() do: the next download starts usable.
        strikes.clear()
        assertFalse(strikes().setAside())
    }

    @Test
    fun `an unreadable count is read as no failure`() {
        folder.root.resolve("lama.tflite.failures").writeText("??")
        assertEquals(0, strikes().count())
        assertEquals(1, strikes().begin())
    }

    @Test
    fun `a failure that cannot be written gives no count, so LaMa does not run`() {
        // The parent is a file: nothing can be written there (a full disk does the same, review #159).
        val parent = folder.newFile("not-a-folder")
        assertNull(LamaStrikes(parent.resolve("lama.tflite.failures")).begin())
    }

    @Test
    fun `a count is written whole, through a file renamed in place`() {
        val strikes = strikes()
        strikes.begin()
        assertEquals(2, strikes.begin())
        // Review #160: no half-written file can read as 0, and no temporary file is left behind.
        assertEquals(listOf("lama.tflite.failures"), folder.root.list()!!.sorted())
    }
}
