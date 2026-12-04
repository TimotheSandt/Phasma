package com.phasma.launcher.lockscreen

import com.phasma.launcher.core.theme.AodLayout
import com.phasma.launcher.core.theme.LockLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** T-115, VE1: the info pills of the lock screen and the stored layouts. */
class LockPillsTest {

    private val zone = ZoneId.of("Europe/Paris")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `battery says the level and the charge`() {
        assertEquals("82 %", LockPills.battery(82, charging = false))
        assertEquals("100 % en charge", LockPills.battery(100, charging = true))
        assertNull(LockPills.battery(null, charging = false))
        assertNull(LockPills.battery(140, charging = false))
    }

    @Test
    fun `the alarm shows its hour within a day, its day further`() {
        val now = at("2026-12-03T23:10")
        assertEquals("Réveil 07:00", LockPills.alarm(at("2026-12-04T07:00"), now, zone))
        assertEquals("Réveil sam. 09:30", LockPills.alarm(at("2026-12-05T09:30"), now, zone))
        assertNull(LockPills.alarm(null, now, zone))
        assertNull(LockPills.alarm(now - 1, now, zone))
    }

    @Test
    fun `missing values leave their pill out`() {
        assertEquals(listOf("82 %", "Course F1"), LockPills.of("82 %", null, "Course F1"))
        assertEquals(emptyList<String>(), LockPills.of(null, null, " "))
    }

    @Test
    fun `layouts read back from their stored names, unknown ones are the defaults`() {
        assertEquals(LockLayout.BEHIND_SUBJECT, LockLayout.fromStored("BEHIND_SUBJECT"))
        assertEquals(LockLayout.CENTERED, LockLayout.fromStored("SIDEWAYS"))
        assertEquals(AodLayout.CONTOURS, AodLayout.fromStored("CONTOURS"))
        assertEquals(AodLayout.MINIMAL, AodLayout.fromStored(null))
    }
}
