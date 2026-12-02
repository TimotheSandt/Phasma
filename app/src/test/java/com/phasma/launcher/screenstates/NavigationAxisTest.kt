package com.phasma.launcher.screenstates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** T-43: pager index <-> axis index. No "Toutes les apps" page (Q-21); "+" page in edit mode (R-26). */
class NavigationAxisTest {

    // Spec 01 §2.5: [SS_Bourse] <- [SS_F1] <- [Home] -> [Page 2] -> [Page 3], F1 suspended last.
    private val axis = NavigationAxis(listOf("bourse", "f1"), homePageCount = 3)
    private val editing = NavigationAxis(listOf("bourse", "f1"), homePageCount = 3, showAddPage = true)

    @Test
    fun `without suspended states the pager index is the page index and home is first`() {
        val plain = NavigationAxis(emptyList(), 3)
        assertEquals(3, plain.pagerPageCount)
        assertEquals(0, plain.homePagerIndex)
        assertEquals(listOf(AxisPage.Home(0), AxisPage.Home(1), AxisPage.Home(2)), (0..2).map(plain::pageAt))
        assertEquals((0..2).toList(), (0..2).map(plain::homeActionPage))
    }

    @Test
    fun `suspended states are negative, the most recent at -1, and home stays the initial page`() {
        assertEquals(5, axis.pagerPageCount)
        assertEquals(2, axis.homePagerIndex)
        assertEquals(
            listOf(
                AxisPage.Suspended("bourse"), AxisPage.Suspended("f1"),
                AxisPage.Home(0), AxisPage.Home(1), AxisPage.Home(2),
            ),
            (0 until axis.pagerPageCount).map(axis::pageAt),
        )
        assertEquals(listOf(-2, -1, 0, 1, 2), (0 until axis.pagerPageCount).map(axis::axisIndexOf))
        assertEquals(-1, axis.axisIndexOfState("f1"))
        assertEquals(-2, axis.axisIndexOfState("bourse"))
        assertNull(axis.axisIndexOfState("nope"))
    }

    @Test
    fun `an active state has its name page left of home, the suspended ones one step further`() {
        val active = NavigationAxis(listOf("bourse"), homePageCount = 2, activeStateId = "f1")
        assertEquals(4, active.pagerPageCount)
        assertEquals(2, active.homePagerIndex)
        assertEquals(
            listOf(AxisPage.Suspended("bourse"), AxisPage.ActiveName("f1"), AxisPage.Home(0), AxisPage.Home(1)),
            (0 until active.pagerPageCount).map(active::pageAt),
        )
        assertEquals(-2, active.axisIndexOfState("bourse"))
        assertNull(active.axisIndexOfState("f1")) // not suspended
        assertEquals(listOf("suspended:bourse", "active:f1", "home:0", "home:1"), (0 until 4).map(active::keyAt))
        assertEquals(0, active.homeActionPage(1))
    }

    @Test
    fun `in edit mode the add page comes after the last home page`() {
        assertEquals(6, editing.pagerPageCount)
        assertEquals(2, editing.homePagerIndex)
        assertEquals(AxisPage.Home(2), editing.pageAt(4))
        assertEquals(AxisPage.AddPage, editing.pageAt(5))
        assertEquals(3, editing.axisIndexOf(5))
    }

    @Test
    fun `axis to pager is the inverse and is clamped`() {
        for (pager in 0 until axis.pagerPageCount) assertEquals(pager, axis.pagerIndexOf(axis.axisIndexOf(pager)))
        assertEquals(0, axis.pagerIndexOf(-10))
        assertEquals(4, axis.pagerIndexOf(10))
        assertEquals(AxisPage.Home(2), axis.pageAt(99))
        assertEquals(AxisPage.AddPage, editing.pageAt(99))
    }

    @Test
    fun `home actions never get a negative page, the add page targets the last home page`() {
        assertEquals(listOf(0, 0, 0, 1, 2), (0 until axis.pagerPageCount).map(axis::homeActionPage))
        assertEquals(2, editing.homeActionPage(5))
    }

    @Test
    fun `keys are unique and follow the page, not the index`() {
        val keys = (0 until editing.pagerPageCount).map(editing::keyAt)
        assertEquals(keys.size, keys.toSet().size)
        val oneMore = NavigationAxis(listOf("bourse", "f1", "meteo"), 3)
        // Home keeps its key when a state is suspended: the pager keeps it on screen.
        assertEquals(axis.keyAt(axis.homePagerIndex), oneMore.keyAt(oneMore.homePagerIndex))
        assertEquals(axis.keyAt(1), oneMore.keyAt(1))
    }

    @Test
    fun `the plus page has the key of the page it becomes, so the pager stays on a new page`() {
        val plus = editing.keyAt(editing.pagerPageCount - 1)
        val afterAdd = NavigationAxis(listOf("bourse", "f1"), homePageCount = 4, showAddPage = true)
        // The new page 4 (index 3) takes the key of the "+" page that was on screen (T-80).
        assertEquals(plus, afterAdd.keyAt(afterAdd.pagerIndexOf(3)))
        assertEquals(AxisPage.Home(3), afterAdd.pageAt(afterAdd.pagerIndexOf(3)))
    }

    @Test
    fun `a page count below one is treated as one`() {
        val axis = NavigationAxis(listOf("f1"), 0)
        assertEquals(2, axis.pagerPageCount)
        assertEquals(AxisPage.Home(0), axis.pageAt(1))
        assertEquals(AxisPage.AddPage, NavigationAxis(listOf("f1"), 0, showAddPage = true).pageAt(2))
    }
}
