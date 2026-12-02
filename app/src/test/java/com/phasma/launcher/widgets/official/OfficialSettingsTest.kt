package com.phasma.launcher.widgets.official

import android.os.BatteryManager
import com.phasma.launcher.widgets.OfficialCategory
import com.phasma.launcher.widgets.OfficialWidgetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class OfficialSettingsTest {

    @Test
    fun `settings round trip and drop empty values`() {
        val json = OfficialSettingsCodec.encode(mapOf("b" to "2", "a" to "1", "empty" to ""))
        assertEquals("""{"a":"1","b":"2"}""", json)
        assertEquals(mapOf("a" to "1", "b" to "2"), OfficialSettingsCodec.decode(json))
    }

    @Test
    fun `broken settings read as empty`() {
        assertEquals(emptyMap<String, String>(), OfficialSettingsCodec.decode(null))
        assertEquals(emptyMap<String, String>(), OfficialSettingsCodec.decode("not json"))
        assertEquals(emptyMap<String, String>(), OfficialSettingsCodec.decode("[1,2]"))
        assertEquals(mapOf("a" to "1"), OfficialSettingsCodec.decode("""{"a":"1","b":null}"""))
    }

    @Test
    fun `long values are cut`() {
        val decoded = OfficialSettingsCodec.decode(OfficialSettingsCodec.encode(mapOf("text" to "x".repeat(10_000))))
        assertEquals(OfficialSettingsCodec.MAX_VALUE_LENGTH, decoded.getValue("text").length)
        assertEquals("official_settings.official-clock-1", OfficialSettingsCodec.keyName("official-clock-1"))
    }

    @Test
    fun `every configurable kind has fields, the others none`() {
        OfficialWidgetKind.entries.filter { it != OfficialWidgetKind.F1_LIVE }.forEach { kind ->
            assertEquals(kind.name, kind.configurable, OfficialSettingsSpec.fieldsFor(kind).isNotEmpty())
        }
    }

    @Test
    fun `official ids are unique, without dash at the end, and every category is used`() {
        val ids = OfficialWidgetKind.entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.none { it.endsWith('-') || it.isBlank() })
        OfficialCategory.entries.forEach { c -> assertTrue(c.name, OfficialWidgetKind.entries.any { it.category == c }) }
        OfficialWidgetKind.entries.forEach { assertTrue(it.name, it.sizes.isNotEmpty()) }
    }

    @Test
    fun `the keys of a dialog are those of its fields, so a switch turned off is cleared`() {
        assertEquals(setOf("seconds", "dateLine", "zone"), OfficialSettingsSpec.keysOf(OfficialWidgetKind.CLOCK))
        assertEquals(emptySet<String>(), OfficialSettingsSpec.keysOf(OfficialWidgetKind.STOPWATCH))
    }

    @Test
    fun `validation messages`() {
        assertNull(OfficialSettingsSpec.validate(OfficialWidgetKind.CLOCK, mapOf("zone" to "Asia/Tokyo")))
        assertNotNull(OfficialSettingsSpec.validate(OfficialWidgetKind.CLOCK, mapOf("zone" to "Mars/Olympus")))
        assertNull(OfficialSettingsSpec.validate(OfficialWidgetKind.CLOCK, mapOf("zone" to " ")))
        assertNotNull(OfficialSettingsSpec.validate(OfficialWidgetKind.COUNTDOWN, emptyMap()))
        assertNotNull(OfficialSettingsSpec.validate(OfficialWidgetKind.COUNTDOWN, mapOf("target" to "bientôt")))
        assertNull(OfficialSettingsSpec.validate(OfficialWidgetKind.COUNTDOWN, mapOf("target" to "14/07/2027")))
        assertNotNull(OfficialSettingsSpec.validate(OfficialWidgetKind.TIMER, mapOf("presets" to "cinq")))
        assertNull(OfficialSettingsSpec.validate(OfficialWidgetKind.TIMER, mapOf("presets" to "1, 5")))
        assertTrue(OfficialSettingsSpec.needsSetupFirst(OfficialWidgetKind.COUNTDOWN, emptyMap()))
        assertFalse(OfficialSettingsSpec.needsSetupFirst(OfficialWidgetKind.CLOCK, emptyMap()))
    }

    @Test
    fun `clock zone falls back to the default`() {
        val paris = ZoneId.of("Europe/Paris")
        assertEquals(ZoneId.of("Asia/Tokyo"), OfficialSettingsSpec.zoneOf(mapOf("zone" to "Asia/Tokyo"), paris))
        assertEquals(paris, OfficialSettingsSpec.zoneOf(mapOf("zone" to "bad"), paris))
        assertEquals(paris, OfficialSettingsSpec.zoneOf(emptyMap(), paris))
    }

    @Test
    fun `battery info from the sticky intent extras`() {
        val info = BatteryInfo.from(level = 45, scale = 50, status = BatteryManager.BATTERY_STATUS_CHARGING, plugged = BatteryManager.BATTERY_PLUGGED_USB, temperatureTenths = 312)!!
        assertEquals(BatteryInfo(90, true, "USB", 31.2f), info)
        assertNull(BatteryInfo.from(-1, 100, 0, 0, 0))
        assertFalse(BatteryInfo.from(10, 100, BatteryManager.BATTERY_STATUS_DISCHARGING, 0, Int.MIN_VALUE)!!.charging)
        assertNull(BatteryInfo.from(10, 100, 0, 0, Int.MIN_VALUE)!!.temperatureC)
        assertEquals("1 h 05 avant 100 %", BatteryInfo.chargeTimeText(65 * 60_000L))
        assertEquals("12 min avant 100 %", BatteryInfo.chargeTimeText(12 * 60_000L))
        assertNull(BatteryInfo.chargeTimeText(-1))
    }
}
