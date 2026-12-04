package com.phasma.launcher.launcher

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

/** The date of the index page (AC3) turns over at midnight (review #119). */
class IndexDateTest {

    @Test
    fun `the next day starts at midnight`() {
        assertEquals(60 * 60 * 1_000L, IndexDate.millisUntilNextDay(LocalDateTime.of(2026, 12, 3, 23, 0)))
        assertEquals(24 * 60 * 60 * 1_000L, IndexDate.millisUntilNextDay(LocalDateTime.of(2026, 12, 31, 0, 0)))
    }

    @Test
    fun `just before midnight it still waits a second`() {
        assertEquals(1_000L, IndexDate.millisUntilNextDay(LocalDateTime.of(2026, 12, 3, 23, 59, 59, 999_000_000)))
    }
}
