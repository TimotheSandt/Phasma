package com.phasma.launcher.screenstates

import com.phasma.launcher.testing.unused
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Characterizes the current trigger operators (T-45) before the evaluator loop is implemented. */
class ScreenStateTriggerEvaluatorTest {

    private val evaluator = ScreenStateTriggerEvaluator(
        ScreenStateManager(unused()),
        NavigationEngine(unused()),
    )

    private fun eval(op: String, actual: String, expected: String) =
        evaluator.evaluateCondition(op, actual, expected)

    @Test
    fun `eq is an exact, case-sensitive string match`() {
        assertTrue(eval("eq", "LIVE", "LIVE"))
        assertFalse(eval("eq", "live", "LIVE"))
        assertFalse(eval("eq", "1.0", "1"))
    }

    @Test
    fun `gt and lt compare numerically`() {
        assertTrue(eval("gt", "10", "9.5"))
        assertFalse(eval("gt", "9.5", "9.5"))
        assertTrue(eval("lt", "-2", "0"))
        assertFalse(eval("lt", "3", "2"))
    }

    @Test
    fun `non-numeric values count as zero in gt and lt`() {
        // Current behaviour, noted in docs/GAPS.md: "abc" is treated as 0.0.
        assertTrue(eval("gt", "abc", "-1"))
        assertTrue(eval("lt", "abc", "1"))
        assertFalse(eval("gt", "abc", "0"))
    }

    @Test
    fun `contains ignores case`() {
        assertTrue(eval("contains", "Safety Car deployed", "safety car"))
        assertFalse(eval("contains", "Green flag", "safety"))
    }

    @Test
    fun `unknown operator is false`() {
        assertFalse(eval("gte", "5", "1"))
        assertFalse(eval("", "5", "5"))
    }
}
