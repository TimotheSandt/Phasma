package com.phasma.launcher.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

/** T-77: what the drawer shows (revue #76). */
class DrawerModeTest {

    @Test
    fun `the tiles first, then the apps of the category opened`() {
        assertEquals(DrawerMode.Shown(overview = true, categoryId = null), DrawerMode.of(true, DrawerView.CATEGORIES, searching = false, openCategoryId = null))
        assertEquals(DrawerMode.Shown(overview = false, categoryId = 4), DrawerMode.of(true, DrawerView.CATEGORIES, searching = false, openCategoryId = 4))
    }

    @Test
    fun `a search, the full list or no category at all give the flat list of every app`() {
        val flat = DrawerMode.Shown(overview = false, categoryId = null)
        assertEquals(flat, DrawerMode.of(true, DrawerView.CATEGORIES, searching = true, openCategoryId = 4))
        assertEquals(flat, DrawerMode.of(true, DrawerView.LIST, searching = false, openCategoryId = 4))
        assertEquals(flat, DrawerMode.of(false, DrawerView.CATEGORIES, searching = false, openCategoryId = null))
    }
}
