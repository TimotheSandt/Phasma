package com.phasma.launcher.widgets.official.common

import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.official.common.UsageEvent.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** T-132: pure logic of the usage widgets. */
class UsageLogicTest {
    private val m = 60_000L
    private fun ev(kind: Kind, min: Long, pkg: String = "") = UsageEvent(kind, pkg, min * m)

    @Test
    fun `screen time, apps, unlocks and longest break`() {
        // Day starts at minute 100, now is minute 300.
        val events = listOf(
            ev(Kind.SCREEN_ON, 90), ev(Kind.APP_SHOWN, 90, "maps"), // shown before the day starts
            ev(Kind.APP_HIDDEN, 110, "maps"), ev(Kind.SCREEN_OFF, 110),
            ev(Kind.SCREEN_ON, 170), ev(Kind.UNLOCKED, 171), ev(Kind.APP_SHOWN, 171, "chat"),
            ev(Kind.APP_HIDDEN, 201, "chat"), ev(Kind.APP_SHOWN, 201, "launcher"), ev(Kind.APP_HIDDEN, 205, "launcher"),
            ev(Kind.SCREEN_OFF, 205),
            ev(Kind.SCREEN_ON, 280), ev(Kind.UNLOCKED, 280), ev(Kind.APP_SHOWN, 280, "chat"), // still on at now
        )
        val day = UsageDay.of(events, from = 100 * m, now = 300 * m, exclude = setOf("launcher"))
        assertEquals(listOf("chat" to 50 * m, "maps" to 10 * m), day.apps)
        assertEquals(10 + 35 + 20L, day.screenMinutes)
        assertEquals(2, day.unlocks)
        assertEquals(75 * m, day.longestBreakMillis) // 205 → 280
        assertEquals("1 h 05", UsageDay.text(65 * m))
        assertEquals("42 min", UsageDay.text(42 * m))
    }

    @Test
    fun `a missing hidden event stops at screen off, and no screen events sum the apps`() {
        val events = listOf(ev(Kind.SCREEN_ON, 0), ev(Kind.APP_SHOWN, 10, "a"), ev(Kind.SCREEN_OFF, 20), ev(Kind.SCREEN_ON, 50))
        val day = UsageDay.of(events, 0, 60 * m)
        assertEquals(listOf("a" to 10 * m), day.apps)
        assertEquals(30L, day.screenMinutes)
        // Android 8: no screen events, the screen time is the apps' time.
        val old = UsageDay.of(listOf(ev(Kind.APP_SHOWN, 0, "a"), ev(Kind.APP_HIDDEN, 15, "a"), ev(Kind.APP_SHOWN, 20, "b")), 0, 30 * m)
        assertEquals(25L, old.screenMinutes)
        assertEquals(0, old.unlocks)
    }

    @Test
    fun `a break still going on at now counts (revue de #129)`() {
        val events = listOf(ev(Kind.SCREEN_ON, 0), ev(Kind.SCREEN_OFF, 10), ev(Kind.SCREEN_ON, 30), ev(Kind.SCREEN_OFF, 40))
        assertEquals(80 * m, UsageDay.of(events, 0, 120 * m).longestBreakMillis) // 40 → now
        assertEquals(20 * m, UsageDay.of(events, 0, 50 * m).longestBreakMillis) // 10 → 30 is longer than 40 → 50
    }

    @Test
    fun `an app stays shown while one of its screens is (revue de #129)`() {
        // Two screens of the same app open at once (split screen): closing the first keeps the app.
        val events = listOf(
            ev(Kind.SCREEN_ON, 0), ev(Kind.APP_SHOWN, 0, "a"), ev(Kind.APP_SHOWN, 5, "a"),
            ev(Kind.APP_HIDDEN, 10, "a"), ev(Kind.APP_HIDDEN, 30, "a"), ev(Kind.APP_SHOWN, 30, "b"),
        )
        assertEquals(listOf("a" to 30 * m, "b" to 10 * m), UsageDay.of(events, 0, 40 * m).apps)
        // Screen off closes every screen: the next « shown » starts afresh.
        val again = listOf(ev(Kind.SCREEN_ON, 0), ev(Kind.APP_SHOWN, 0, "a"), ev(Kind.APP_SHOWN, 5, "a"), ev(Kind.SCREEN_OFF, 10), ev(Kind.SCREEN_ON, 20), ev(Kind.APP_SHOWN, 20, "a"), ev(Kind.APP_HIDDEN, 25, "a"))
        assertEquals(listOf("a" to 15 * m), UsageDay.of(again, 0, 40 * m).apps)
    }

    @Test
    fun `only « paused » hides a screen, « stopped » comes after the next one is shown (revue de #129)`() {
        assertEquals(Kind.APP_SHOWN, UsageEvent.kindOf(1))
        assertEquals(Kind.APP_HIDDEN, UsageEvent.kindOf(2))
        assertNull(UsageEvent.kindOf(23)) // ACTIVITY_STOPPED
        assertEquals(Kind.SCREEN_ON, UsageEvent.kindOf(15))
        assertEquals(Kind.SCREEN_OFF, UsageEvent.kindOf(16))
        assertEquals(Kind.UNLOCKED, UsageEvent.kindOf(18))
        assertNull(UsageEvent.kindOf(7))
        // Android 10+: PAUSED(A1), RESUMED(A2), STOPPED(A1) within the same app.
        val raw = listOf(1 to 0L, 2 to 10L, 1 to 10L, 23 to 11L, 2 to 30L)
        val events = listOf(ev(Kind.SCREEN_ON, 0)) + raw.mapNotNull { (type, min) -> UsageEvent.kindOf(type)?.let { ev(it, min, "a") } }
        assertEquals(listOf("a" to 30 * m), UsageDay.of(events, 0, 40 * m).apps)
    }

    @Test
    fun `without screen events there is no break`() {
        val events = listOf(ev(Kind.APP_SHOWN, 10, "a"), ev(Kind.APP_HIDDEN, 20, "a"))
        assertEquals(0L, UsageDay.of(events, 0, 60 * m).longestBreakMillis)
    }

    @Test
    fun `the renewal day is read between 1 and 28 (revue de #129)`() {
        assertEquals(1, MobileData.cycleDay(null))
        assertEquals(1, MobileData.cycleDay("abc"))
        assertEquals(15, MobileData.cycleDay(" 15 "))
        assertEquals(28, MobileData.cycleDay("31"))
        assertEquals(1, MobileData.cycleDay("0"))
    }

    @Test
    fun `billing period, units and limit`() {
        assertEquals(LocalDate.of(2026, 11, 15), MobileData.cycleStart(LocalDate.of(2026, 12, 4), 15))
        assertEquals(LocalDate.of(2026, 12, 1), MobileData.cycleStart(LocalDate.of(2026, 12, 4), 1))
        assertEquals(LocalDate.of(2026, 12, 4), MobileData.cycleStart(LocalDate.of(2026, 12, 4), 4))
        assertEquals(LocalDate.of(2026, 2, 28), MobileData.cycleStart(LocalDate.of(2026, 3, 2), 31)) // clamped to 28
        assertEquals("840 Mo", MobileData.text(840_000_000))
        assertEquals("1,2 Go", MobileData.text(1_200_000_000))
        assertEquals("12 Go", MobileData.text(12_000_000_000))
        assertEquals(2_500_000_000L, MobileData.limitBytes("2,5"))
        assertNull(MobileData.limitBytes(""))
        assertNull(MobileData.limitBytes("-3"))
        assertNull(MobileData.limitBytes("abc"))
    }

    @Test
    fun `usage field values match their declared fields`() {
        val day = UsageDay(listOf("chat" to 50 * m), 65 * m, 4, 75 * m)
        val st = CommonFields.screenTime(day)
        assertEquals("65", st["screen_minutes"])
        assertEquals("4", st["unlocks"])
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.SCREEN_TIME).map { it.id }.toSet(), st.keys)
        val data = CommonFields.mobileData(120_000_000, 5_500_000_000, 5_000_000_000)
        assertEquals("120", data["mobile_today_mb"])
        assertEquals("5.5", data["mobile_period_gb"])
        assertEquals("110", data["limit_percent"])
        assertEquals("oui", data["over_limit"])
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.MOBILE_DATA).map { it.id }.toSet(), data.keys)
        assertFalse("limit_percent" in CommonFields.mobileData(1, 1, null))
        val top = CommonFields.topApp("Chat", 50 * m)
        assertEquals("50", top["top_app_minutes"])
        assertEquals(CommonFields.fieldsFor(OfficialWidgetKind.TOP_APPS).map { it.id }.toSet(), top.keys)
        assertTrue(CommonFields.topApp(null, 0).isEmpty())
    }
}
