package com.phasma.launcher.core.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime

/** T-125: pickers in place of typed formats, the stored texts unchanged. */
class PickerValuesTest {

    @Test
    fun `times typed before still read`() {
        assertEquals(LocalTime.of(13, 30), PickerValues.parseTime("13:30"))
        assertEquals(LocalTime.of(7, 5), PickerValues.parseTime(" 7:05 "))
        assertEquals(LocalTime.of(18, 0), PickerValues.parseTime("18h"))
        assertEquals(LocalTime.of(18, 45), PickerValues.parseTime("18h45"))
        assertNull(PickerValues.parseTime("24:00"))
        assertNull(PickerValues.parseTime("12:345"))
        assertNull(PickerValues.parseTime(""))
        assertNull(PickerValues.parseTime(null))
    }

    @Test
    fun `a picked time is written HH colon mm`() {
        assertEquals("07:05", PickerValues.formatTime(7, 5))
        assertEquals("23:59", PickerValues.formatTime(23, 59))
    }

    @Test
    fun `plus and minus stay on the grid and within the bounds`() {
        assertEquals(10_500L, PickerValues.stepNumber(10_000, 1, 1_000, 100_000, 500))
        assertEquals(9_500L, PickerValues.stepNumber(10_000, -1, 1_000, 100_000, 500))
        assertEquals(10_500L, PickerValues.stepNumber(10_250, 1, 1_000, 100_000, 500))
        assertEquals(10_000L, PickerValues.stepNumber(10_250, -1, 1_000, 100_000, 500))
        assertEquals(100_000L, PickerValues.stepNumber(100_000, 1, 1_000, 100_000, 500))
        assertEquals(1_000L, PickerValues.stepNumber(1_000, -1, 1_000, 100_000, 500))
        assertEquals(1_500L, PickerValues.stepNumber(50, 1, 1_000, 100_000, 500))
    }

    @Test
    fun `numbers are written with spaced thousands`() {
        assertEquals("10 000", PickerValues.formatNumber(10_000))
        assertEquals("950", PickerValues.formatNumber(950))
        assertEquals("100 000", PickerValues.formatNumber(100_000))
        assertEquals("-1 200", PickerValues.formatNumber(-1_200))
    }
}
