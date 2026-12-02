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

    @Test
    fun `the view and the open category survive their saved form, an unreadable one gives the tiles`() {
        assertEquals(DrawerView.CATEGORIES to 4L, DrawerNavigation.restore(DrawerNavigation.save(DrawerView.CATEGORIES, 4L)))
        assertEquals(DrawerView.LIST to null, DrawerNavigation.restore(DrawerNavigation.save(DrawerView.LIST, null)))
        assertEquals(DrawerView.CATEGORIES to null, DrawerNavigation.restore(listOf("GONE", 4L)))
        assertEquals(DrawerView.CATEGORIES to null, DrawerNavigation.restore(emptyList()))
    }

    @Test
    fun `Back goes up one level at a time, the full list first back to the tiles, then out of the drawer`() {
        assertEquals(DrawerMode.Back.CLEAR_SEARCH, DrawerMode.back(true, DrawerView.LIST, searching = true, openCategoryId = null))
        assertEquals(DrawerMode.Back.CLOSE_CATEGORY, DrawerMode.back(true, DrawerView.CATEGORIES, searching = false, openCategoryId = 4))
        assertEquals(DrawerMode.Back.SHOW_CATEGORIES, DrawerMode.back(true, DrawerView.LIST, searching = false, openCategoryId = null))
        assertEquals(DrawerMode.Back.CLOSE_DRAWER, DrawerMode.back(true, DrawerView.CATEGORIES, searching = false, openCategoryId = null))
        // Without categories the list is all there is: Back leaves the drawer.
        assertEquals(DrawerMode.Back.CLOSE_DRAWER, DrawerMode.back(false, DrawerView.LIST, searching = false, openCategoryId = null))
    }
}
