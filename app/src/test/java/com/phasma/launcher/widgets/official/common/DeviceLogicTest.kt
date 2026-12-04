package com.phasma.launcher.widgets.official.common

import com.phasma.launcher.widgets.OfficialWidgetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-131: pure logic of the device widgets. */
class DeviceLogicTest {
    @Test
    fun `storage memory and uptime`() {
        val s = DeviceStats(
            storageTotal = 128_000_000_000,
            storageFree = 32_000_000_000,
            ramTotal = 8_000_000_000,
            ramAvailable = 2_000_000_000,
            uptimeMillis = (3 * 24 * 60 + 4 * 60 + 5) * 60_000L,
        )
        assertEquals(75, s.storageUsedPercent)
        assertEquals(75, s.ramUsedPercent)
        assertEquals(76, s.uptimeHours)
        assertEquals("3 j 4 h", s.uptimeText)
        assertEquals("5 h 07", s.copy(uptimeMillis = 307 * 60_000L).uptimeText)
        assertEquals("12 min", s.copy(uptimeMillis = 12 * 60_000L).uptimeText)
        assertEquals("32", DeviceStats.gb(32_000_000_000))
        assertEquals("7,4", DeviceStats.gb(7_400_000_000))
        assertEquals("7.4", DeviceStats.gbPlain(7_400_000_000))
        assertEquals(0, s.copy(storageTotal = 0).storageUsedPercent)
    }

    @Test
    fun `network type from transports`() {
        val wifi = ConnectionInfo.of(true, wifi = true, cellular = false, ethernet = false, vpn = true, notMetered = true, airplane = false)
        assertEquals(ConnectionInfo.NetType.WIFI, wifi.type)
        assertTrue(wifi.vpn)
        assertFalse(wifi.metered)
        val mobile = ConnectionInfo.of(true, wifi = false, cellular = true, ethernet = false, vpn = false, notMetered = false, airplane = false)
        assertEquals(ConnectionInfo.NetType.MOBILE, mobile.type)
        assertTrue(mobile.metered)
        val none = ConnectionInfo.of(false, wifi = false, cellular = false, ethernet = false, vpn = false, notMetered = false, airplane = true)
        assertFalse(none.connected)
        assertFalse(none.metered)
        assertTrue(none.airplane)
    }

    @Test
    fun `ringer cycle skips silent without the access`() {
        assertEquals(Ringer.VIBRATE, Ringer.NORMAL.next(false))
        assertEquals(Ringer.NORMAL, Ringer.VIBRATE.next(false))
        assertEquals(Ringer.SILENT, Ringer.VIBRATE.next(true))
        assertEquals(Ringer.NORMAL, Ringer.SILENT.next(true))
    }

    @Test
    fun `compass directions and smoothing`() {
        assertEquals("N", Compass.direction(0f))
        assertEquals("N", Compass.direction(350f))
        assertEquals("NE", Compass.direction(30f))
        assertEquals("O", Compass.direction(-90f))
        assertEquals(270f, Compass.normalize(-90f), 0.001f)
        // A tiny negative angle wraps to 0, never to 360 (revue de #126).
        assertTrue(Compass.normalize(-1e-6f) in 0f..359.99f)
        assertEquals("N", Compass.direction(-1e-6f))
        // From 350° toward 10°, the short way crosses north.
        assertEquals(354f, Compass.smooth(350f, 10f), 0.001f)
        assertEquals(10f, Compass.smooth(null, 10f), 0.001f)
    }

    @Test
    fun `device field values match their declared fields`() {
        val s = DeviceStats(64_000_000_000, 9_000_000_000, 4_000_000_000, 1_000_000_000, 7_200_000)
        val values = CommonFields.device(s)
        assertEquals("9.0", values["free_storage_gb"])
        assertEquals("86", values["storage_percent"])
        assertEquals("2", values["uptime_hours"])
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.DEVICE_INFO).map { it.id }.toSet(), values.keys)
        val c = CommonFields.connection(ConnectionInfo(ConnectionInfo.NetType.WIFI, metered = false, vpn = false, airplane = false))
        assertEquals("oui", c["connected"])
        assertEquals("Wi-Fi", c["network_type"])
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.CONNECTION).map { it.id }.toSet(), c.keys)
        val q = CommonFields.quick(QuickState(torch = true, dnd = false, ringer = Ringer.VIBRATE, rotation = true))
        assertEquals("oui", q["torch_on"])
        assertEquals("vibreur", q["ringer"])
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.QUICK_SETTINGS).map { it.id }.toSet(), q.keys)
        val h = CommonFields.compass(30f)
        assertEquals("NE", h["direction"])
        assertEquals("30", h["heading"])
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.COMPASS).map { it.id }.toSet(), h.keys)
    }
}
