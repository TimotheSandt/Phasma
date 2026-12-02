package com.phasma.launcher.screenstates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-81: pages of a Screen State, stored in `pagesJson`. */
class StatePagesTest {

    @Test
    fun `the layout survives its stored form`() {
        val layout = StatePageLayout(page = 1003, title = StateTitle(0.25f, 0.75f, StateTitleStyle.BANNER))
        assertEquals(layout, StatePages.decode(StatePages.encode(layout)))
        assertEquals(StatePageLayout(), StatePages.decode(StatePages.encode(StatePageLayout())))
    }

    @Test
    fun `the old empty list, broken JSON or odd values give the default layout`() {
        assertEquals(StatePageLayout(), StatePages.decode("[]"))
        assertEquals(StatePageLayout(), StatePages.decode("{"))
        assertEquals(StatePageLayout(), StatePages.decode(""))
        val odd = StatePages.decode("""{"page":3,"title":{"x":4,"y":-1,"style":"NEON"}}""")
        assertEquals(null, odd.page) // a home page index is never a state's page
        assertEquals(StateTitle(1f, 0f, StateTitleStyle.LARGE), odd.title)
        assertEquals(null, StatePages.decode("""{"page":1000.5}""").page)
    }

    @Test
    fun `state pages are far above the home pages`() {
        assertTrue(StatePages.isStatePage(StatePages.FIRST_PAGE))
        assertFalse(StatePages.isStatePage(8))
    }

    @Test
    fun `a new page comes after every page ever given`() {
        assertEquals(1000, StatePages.nextPage(null, emptyList()))
        assertEquals(1003, StatePages.nextPage(null, listOf(1000, 1002, 4)))
        // A deleted state's page (1005, counted by the counter) is never given again.
        assertEquals(1006, StatePages.nextPage(1006, listOf(1000)))
        assertEquals(1001, StatePages.nextPage(900, listOf(1000)))
    }

    @Test
    fun `saving from an editor opened before the page was given keeps the page`() {
        val stored = StatePages.encode(StatePageLayout(page = 1001, title = StateTitle(0.1f, 0.2f)))
        assertEquals(stored, StatePages.keepPage(stored, "[]"))
        val moved = StatePages.encode(StatePageLayout(page = 1001, title = StateTitle(0.9f, 0.9f)))
        assertEquals(moved, StatePages.keepPage(stored, moved))
        assertEquals("[]", StatePages.keepPage(null, "[]"))
        assertEquals("[]", StatePages.keepPage("[]", "[]"))
    }

    @Test
    fun `the title stays on the page`() {
        assertEquals(StateTitle(0f, 1f), StatePages.moveTitle(StateTitle(), -0.4f, 1.7f))
    }

    @Test
    fun `a state's widgets are those of its page, in reading order, else the ones chosen before`() {
        val order = StatePages.pageWidgetOrder(listOf(Triple("b", 2f, 0f), Triple("c", 0f, 3f), Triple("a", 0f, 1f)))
        assertEquals(listOf("a", "c", "b"), order)
        assertEquals(listOf("a", "c", "b"), StatePages.effectiveWidgetIds(order, listOf("old")))
        assertEquals(listOf("old"), StatePages.effectiveWidgetIds(emptyList(), listOf("old")))
    }
}
