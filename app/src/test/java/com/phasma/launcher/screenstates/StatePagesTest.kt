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

    @Test
    fun `T-86 page count and buttons survive their stored form, older layouts get one page and the default buttons`() {
        val layout = StatePageLayout(page = 1002, pageCount = 3, buttons = StateButtons(0.25f, 0.5f, StateButtonStyle.GLASS))
        assertEquals(layout, StatePages.decode(StatePages.encode(layout)))
        val old = StatePages.decode("""{"page":1002,"title":{"x":0.5,"y":0.3,"style":"LARGE"}}""")
        assertEquals(1, old.pageCount)
        assertEquals(StateButtons(), old.buttons)
        assertEquals(StatePages.MAX_PAGES, StatePages.decode("""{"page":1002,"pageCount":50}""").pageCount)
        assertEquals(1, StatePages.decode("""{"page":1002,"pageCount":0}""").pageCount)
        assertEquals(StateButtons(), StatePages.decode("""{"buttons":{"style":"NEON"}}""").buttons)
    }

    @Test
    fun `T-86 every state has its own pages, the first one keeps its index, the others never meet another state's`() {
        assertEquals(listOf(1000), StatePageLayout(page = 1000).pages)
        assertEquals(listOf(1000, 100_001, 100_002), StatePageLayout(page = 1000, pageCount = 3).pages)
        assertEquals(listOf(1001, 100_010), StatePageLayout(page = 1001, pageCount = 2).pages)
        assertEquals(emptyList<Int>(), StatePageLayout(pageCount = 3).pages)
        val a = StatePageLayout(page = 1000, pageCount = StatePages.MAX_PAGES).pages
        val b = StatePageLayout(page = 1001, pageCount = StatePages.MAX_PAGES).pages
        assertTrue(a.intersect(b.toSet()).isEmpty())
        assertTrue((a + b).all(StatePages::isStatePage))
        // An extra page index is never read back as a first page.
        assertEquals(null, StatePages.decode("""{"page":100001}""").page)
    }

    @Test
    fun `T-86 the name and the buttons snap to the cells of the home grid, half cells included`() {
        // 4 columns: centres at 1/8, 2/8 (an edge), 3/8 … 7/8.
        assertEquals(0.5f to 0.5f, StatePages.snapToGrid(0.52f, 0.49f, 4, 6))
        assertEquals(0.375f, StatePages.snapToGrid(0.36f, 0.5f, 4, 6).first, 1e-6f)
        // Never closer to a side than half a cell.
        assertEquals(0.125f, StatePages.snapToGrid(0f, 0.5f, 4, 6).first, 1e-6f)
        assertEquals(1f - 1f / 12, StatePages.snapToGrid(0.5f, 1f, 4, 6).second, 1e-6f)
    }

    @Test
    fun `the name page grid never meets a page of any state (T-104)`() {
        val firsts = (StatePages.FIRST_PAGE until StatePages.FIRST_PAGE + 50).toList()
        val pages = firsts.flatMap { first -> (0 until StatePages.MAX_PAGES).map { StatePages.pageIndex(first, it) } }.toSet()
        val names = firsts.map(StatePages::namePageIndex)
        assertEquals(names.size, names.toSet().size)
        assertTrue(names.none { it in pages })
        assertTrue(names.all(StatePages::isStatePage))
        assertEquals(StatePages.namePageIndex(1003), StatePageLayout(page = 1003).namePage)
        assertEquals(null, StatePageLayout().namePage)
    }
}
