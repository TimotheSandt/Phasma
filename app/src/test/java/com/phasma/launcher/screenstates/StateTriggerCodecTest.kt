package com.phasma.launcher.screenstates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY

class StateTriggerCodecTest {

    private val condition = ApiCondition("w1", "status", "eq", "active")
    private val schedule = Schedule(listOf(TimeSlot(setOf(SUNDAY, SATURDAY), 13 * 60 + 30, 16 * 60)))

    @Test
    fun `every valid trigger survives a round trip`() {
        for (trigger in listOf(
            StateTrigger.Manual,
            StateTrigger.Api(condition),
            StateTrigger.Scheduled(schedule),
            StateTrigger.Combined(schedule, condition),
        )) {
            assertEquals(trigger, StateTriggerCodec.decode(StateTriggerCodec.encode(trigger)))
        }
    }

    @Test
    fun `documented format is read`() {
        val json = """{"type":"combined","slots":[{"days":["saturday","SUNDAY"],"start":"13:30","end":"16:00"}],
            "condition":{"widgetId":"w1","field":"status","operator":"eq","value":"active"}}"""
        assertEquals(StateTrigger.Combined(schedule, condition), StateTriggerCodec.decode(json))
    }

    @Test
    fun `legacy empty object and blank text are manual`() {
        assertEquals(StateTrigger.Manual, StateTriggerCodec.decode("{}"))
        assertEquals(StateTrigger.Manual, StateTriggerCodec.decode(""))
    }

    @Test
    fun `broken triggers are invalid, never automatic`() {
        val broken = listOf(
            "not json {",
            "[]",
            """{"type":"weather"}""",
            """{"foo":1}""",
            """{"type":"api"}""",
            """{"type":"api","condition":{"widgetId":"w1","field":"s","operator":"gte","value":"1"}}""",
            """{"type":"api","condition":{"widgetId":"","field":"s","operator":"eq","value":"1"}}""",
            """{"type":"schedule","slots":[{"days":["MONDAY"],"start":"25:00","end":"10:00"}]}""",
            """{"type":"schedule","slots":[{"days":["MOONDAY"],"start":"09:00","end":"10:00"}]}""",
            """{"type":"schedule","slots":[{"days":[{}],"start":"09:00","end":"10:00"}]}""",
            """{"type":"schedule","slots":[{"days":["MONDAY"],"start":"9h","end":"10:00"}]}""",
        )
        for (json in broken) {
            val trigger = StateTriggerCodec.decode(json)
            assertTrue("$json → $trigger", trigger is StateTrigger.Invalid && !trigger.isAutomatic)
        }
    }
}
