package com.phasma.launcher.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** T-85: what each edge does during a drag, shown on it. */
class DragEdgeHintsTest {

    @Test
    fun `in the drawer every edge goes up one level`() {
        assertEquals("Sortir de la catégorie", DragEdgeHints.drawer(inCategory = true))
        assertEquals("Fermer le tiroir", DragEdgeHints.drawer(inCategory = false))
    }

    @Test
    fun `on home the previous page, the next one, then a new one`() {
        assertNull(DragEdgeHints.home(forward = false, homePage = 0, homeCount = 3, canAdd = true))
        assertEquals("Page précédente", DragEdgeHints.home(forward = false, homePage = 1, homeCount = 3, canAdd = true))
        assertEquals("Page suivante", DragEdgeHints.home(forward = true, homePage = 1, homeCount = 3, canAdd = true))
        assertEquals("Nouvelle page", DragEdgeHints.home(forward = true, homePage = 2, homeCount = 3, canAdd = true))
        assertNull(DragEdgeHints.home(forward = true, homePage = 2, homeCount = 3, canAdd = false))
    }

    @Test
    fun `nothing on a page that is not a home page`() {
        assertNull(DragEdgeHints.home(forward = true, homePage = null, homeCount = 3, canAdd = true))
    }

    @Test
    fun `holding an edge acts sooner than before`() {
        assertEquals(250L, EDGE_DWELL_MS)
        assertEquals(600L, EDGE_REPEAT_MS)
    }
}
