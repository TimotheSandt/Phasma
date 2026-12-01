package com.phasma.launcher.screenstates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** T-43: pager index <-> axis index. */
class NavigationAxisTest {

    // Spec 01 §2.5: [SS_Bourse] <- [SS_F1] <- [Home] -> [Page 2] -> [Page 3], F1 suspended last.
    private val axis = NavigationAxis(listOf("bourse", "f1"), homePageCount = 3)

    @Test
    fun `without suspended states the pager index is the old page index and home is first`() {
        val plain = NavigationAxis(emptyList(), 3)
        assertEquals(4, plain.pagerPageCount)
        assertEquals(0, plain.homePagerIndex)
        assertEquals(listOf(AxisPage.Home(0), AxisPage.Home(1), AxisPage.Home(2), AxisPage.AllApps), (0..3).map(plain::pageAt))
        assertEquals((0..3).toList(), (0..3).map(plain::homeActionPage))
    }

    @Test
    fun `suspended states are negative, the most recent at -1, and home stays the initial page`() {
        assertEquals(6, axis.pagerPageCount)
        assertEquals(2, axis.homePagerIndex)
        assertEquals(
            listOf(
                AxisPage.Suspended("bourse"), AxisPage.Suspended("f1"),
                AxisPage.Home(0), AxisPage.Home(1), AxisPage.Home(2), AxisPage.AllApps,
            ),
            (0 until axis.pagerPageCount).map(axis::pageAt),
        )
        assertEquals(listOf(-2, -1, 0, 1, 2, 3), (0 until axis.pagerPageCount).map(axis::axisIndexOf))
        assertEquals(-1, axis.axisIndexOfState("f1"))
        assertEquals(-2, axis.axisIndexOfState("bourse"))
        assertNull(axis.axisIndexOfState("nope"))
    }

    @Test
    fun `axis to pager is the inverse and is clamped`() {
        for (pager in 0 until axis.pagerPageCount) assertEquals(pager, axis.pagerIndexOf(axis.axisIndexOf(pager)))
        assertEquals(0, axis.pagerIndexOf(-10))
        assertEquals(5, axis.pagerIndexOf(10))
        assertEquals(AxisPage.AllApps, axis.pageAt(99))
    }

    @Test
    fun `home actions never get a negative page`() {
        assertEquals(listOf(0, 0, 0, 1, 2, 3), (0 until axis.pagerPageCount).map(axis::homeActionPage))
    }

    @Test
    fun `keys are unique and follow the page, not the index`() {
        val keys = (0 until axis.pagerPageCount).map(axis::keyAt)
        assertEquals(keys.size, keys.toSet().size)
        val oneMore = NavigationAxis(listOf("bourse", "f1", "meteo"), 3)
        // Home keeps its key when a state is suspended: the pager keeps it on screen.
        assertEquals(axis.keyAt(axis.homePagerIndex), oneMore.keyAt(oneMore.homePagerIndex))
        assertEquals(axis.keyAt(1), oneMore.keyAt(1))
        assertEquals(axis.keyAt(axis.pagerPageCount - 1), NavigationAxis(listOf("f1"), 5).keyAt(6))
    }

    @Test
    fun `a page count below one is treated as one`() {
        val axis = NavigationAxis(listOf("f1"), 0)
        assertEquals(3, axis.pagerPageCount)
        assertEquals(AxisPage.Home(0), axis.pageAt(1))
        assertEquals(AxisPage.AllApps, axis.pageAt(2))
    }
}
