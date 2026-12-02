package com.phasma.launcher.widgets.official.health

import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.official.OfficialSettingsSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

class HealthLogicTest {

    private val day = LocalDate.of(2026, 12, 2)

    @Test
    fun `step counter counts from the first reading of the day`() {
        var s = StepCounterDay.update(null, 12_000f, day)
        assertEquals(0, s.steps)
        s = StepCounterDay.update(s, 12_350f, day)
        assertEquals(350, s.steps)
        assertEquals(s, StepCounterDay.fromSettings(s.toSettings()))
    }

    @Test
    fun `step counter starts again on a new day`() {
        val s = StepCounterDay(day, 1_000f, 5_000f).next(5_200f, day.plusDays(1))
        assertEquals(StepCounterDay(day.plusDays(1), 5_200f, 5_200f), s)
        assertEquals(0, s.steps)
    }

    @Test
    fun `step counter keeps today's steps across a reboot`() {
        val before = StepCounterDay(day, 10_000f, 14_000f) // 4 000 steps
        val after = before.next(30f, day) // counter restarted at boot
        assertEquals(4_030, after.steps)
        assertEquals(4_130, after.next(130f, day).steps)
    }

    @Test
    fun `broken step counter settings are ignored`() {
        assertNull(StepCounterDay.fromSettings(emptyMap()))
        assertNull(StepCounterDay.fromSettings(mapOf("steps.date" to "x", "steps.base" to "1", "steps.last" to "2")))
    }

    @Test
    fun `formats`() {
        assertEquals("12 345", HealthFormat.steps(12_345))
        assertEquals("850 m", HealthFormat.distance(850.4))
        assertEquals("4,2 km", HealthFormat.distance(4_180.0))
        assertEquals("312 kcal", HealthFormat.kcal(311.6))
        assertEquals("7 h 05", HealthFormat.duration(Duration.ofMinutes(425)))
        assertEquals("45 min", HealthFormat.duration(Duration.ofMinutes(45)))
        assertEquals(0.5f, HealthFormat.progress(5_000, 10_000), 0.001f)
        assertEquals(1f, HealthFormat.progress(15_000, 10_000), 0.001f)
        assertEquals(LocalDateTime.of(2026, 12, 1, 18, 0), HealthFormat.nightWindowStart(day))
    }

    @Test
    fun `goal setting and its validation`() {
        assertEquals(8_000, HealthFormat.goal("8 000"))
        assertEquals(HealthFormat.DEFAULT_GOAL, HealthFormat.goal("12"))
        assertEquals(HealthFormat.DEFAULT_GOAL, HealthFormat.goal(null))
        assertNull(OfficialSettingsSpec.validate(OfficialWidgetKind.STEPS, mapOf("goal" to "8 000")))
        assertNotNull(OfficialSettingsSpec.validate(OfficialWidgetKind.STEPS, mapOf("goal" to "beaucoup")))
        assertNotNull(OfficialSettingsSpec.validate(OfficialWidgetKind.STEPS_WEEK, mapOf("goal" to "500")))
    }

    @Test
    fun `week bars are relative to the largest day or the goal`() {
        assertEquals(listOf(0.5f, 1f, 0f), HealthFormat.bars(listOf(5_000, 10_000, 0), 8_000))
        assertEquals(listOf(0.25f, 0.5f), HealthFormat.bars(listOf(5_000, 10_000), 20_000))
        assertEquals(listOf(0f), HealthFormat.bars(listOf(0), 0))
    }
}
