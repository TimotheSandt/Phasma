package com.phasma.launcher.widgets.official

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** T-125: the official widgets' settings picked, written in the format the widgets read. */
class SettingPickersTest {

    @Test
    fun `durations read as people say them`() {
        assertEquals("30 s", SettingPickers.durationLabel(30))
        assertEquals("5 min", SettingPickers.durationLabel(300))
        assertEquals("1 h", SettingPickers.durationLabel(3_600))
        assertEquals("1 h 30", SettingPickers.durationLabel(5_400))
    }

    @Test
    fun `a picked duration is added in minutes, read back by the timer`() {
        val text = SettingPickers.togglePreset("1, 5", 30)
        assertEquals("0.5, 1, 5", text)
        assertEquals(listOf(30, 60, 300), TimerState.parsePresets(text))
        assertEquals("1, 3, 5, 10, 15, 25, 90", SettingPickers.togglePreset("", 5_400))
    }

    @Test
    fun `a picked duration is taken away, but never the last one`() {
        assertEquals("5", SettingPickers.togglePreset("1, 5", 60))
        assertEquals("5", SettingPickers.togglePreset("5", 300))
    }

    @Test
    fun `no more presets than the timer shows`() {
        val full = "1, 2, 3, 5, 10, 15, 20, 25"
        assertEquals(full, SettingPickers.togglePreset(full, 3_600))
    }

    @Test
    fun `a countdown date is read from every format it accepted, and written back in ISO`() {
        assertEquals(LocalDate.of(2027, 7, 14) to LocalTime.of(18, 30), SettingPickers.readDateTime("14/07/2027 18:30"))
        assertEquals(LocalDate.of(2027, 7, 14) to null, SettingPickers.readDateTime("2027-07-14"))
        assertNull(SettingPickers.readDateTime(""))
        assertNull(SettingPickers.readDateTime("bientôt"))
        assertEquals("2027-07-14 08:05", SettingPickers.writeDateTime(LocalDate.of(2027, 7, 14), LocalTime.of(8, 5)))
        assertEquals("2027-07-14", SettingPickers.writeDateTime(LocalDate.of(2027, 7, 14), null))
        val written = SettingPickers.writeDateTime(LocalDate.of(2027, 7, 14), LocalTime.of(8, 5))
        assertEquals(null, OfficialSettingsSpec.validate(com.phasma.launcher.widgets.OfficialWidgetKind.COUNTDOWN, mapOf(OfficialSettingsSpec.TARGET to written)))
    }

    @Test
    fun `the chosen date is shown in words`() {
        assertEquals("mercredi 14 juillet 2027, 18:30", SettingPickers.describeDateTime(LocalDate.of(2027, 7, 14), LocalTime.of(18, 30)))
        assertEquals("mercredi 14 juillet 2027", SettingPickers.describeDateTime(LocalDate.of(2027, 7, 14), null))
    }
}
