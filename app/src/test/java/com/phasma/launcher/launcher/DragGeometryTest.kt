package com.phasma.launcher.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** T-78: edges, cells and dock slots under a dragged app. */
class DragGeometryTest {

    @Test
    fun `left and right edges always count, top and bottom only in the drawer`() {
        assertEquals(DragEdge.LEFT, DragGeometry.edgeAt(10f, 500f, 400f, 800f, 30f, vertical = false))
        assertEquals(DragEdge.RIGHT, DragGeometry.edgeAt(390f, 500f, 400f, 800f, 30f, vertical = false))
        assertNull(DragGeometry.edgeAt(200f, 10f, 400f, 800f, 30f, vertical = false))
        assertEquals(DragEdge.TOP, DragGeometry.edgeAt(200f, 10f, 400f, 800f, 30f, vertical = true))
        assertEquals(DragEdge.BOTTOM, DragGeometry.edgeAt(200f, 790f, 400f, 800f, 30f, vertical = true))
        assertNull(DragGeometry.edgeAt(200f, 400f, 400f, 800f, 30f, vertical = true))
        // A corner is a side: the page turns.
        assertEquals(DragEdge.LEFT, DragGeometry.edgeAt(5f, 5f, 400f, 800f, 30f, vertical = true))
        assertNull(DragGeometry.edgeAt(5f, 5f, 0f, 0f, 30f, vertical = true))
    }

    @Test
    fun `the cell under the finger, mirrored in RTL, none outside the grid`() {
        val bounds = Rect(100f, 200f, 500f, 1000f) // 400 × 800, 4 × 8 cells of 100
        val grid = GridSize(4, 8)
        assertEquals(0 to 0, DragGeometry.cellAt(101f, 201f, bounds, grid, rtl = false))
        assertEquals(2 to 3, DragGeometry.cellAt(350f, 560f, bounds, grid, rtl = false))
        assertEquals(1 to 3, DragGeometry.cellAt(350f, 560f, bounds, grid, rtl = true))
        assertEquals(3 to 7, DragGeometry.cellAt(499f, 999f, bounds, grid, rtl = false))
        assertNull(DragGeometry.cellAt(50f, 300f, bounds, grid, rtl = false))
        assertNull(DragGeometry.cellAt(300f, 1100f, bounds, grid, rtl = false))
    }

    @Test
    fun `the item covering a cell, large squares included`() {
        val items = mapOf("app:1" to GridRect(0, 0, 1, 1), "w" to GridRect(1, 1, 2, 2))
        assertEquals("app:1", DragGeometry.itemAt(0, 0, items))
        assertEquals("w", DragGeometry.itemAt(2, 2, items))
        assertNull(DragGeometry.itemAt(3, 3, items))
    }

    @Test
    fun `the pinned app under a cell is found by id, a widget or a free cell gives none`() {
        val items = mapOf("app:12" to GridRect(0, 0, 2, 2), "w" to GridRect(2, 0, 1, 1))
        assertEquals(12L, DragGeometry.pinnedIdAt(1, 1, items))
        assertNull(DragGeometry.pinnedIdAt(2, 0, items))
        assertNull(DragGeometry.pinnedIdAt(3, 3, items))
    }

    @Test
    fun `a dropped app goes after the dock apps on its left`() {
        val centers = listOf(50f, 150f, 250f)
        assertEquals(0, DragGeometry.insertionIndex(10f, centers))
        assertEquals(2, DragGeometry.insertionIndex(200f, centers))
        assertEquals(3, DragGeometry.insertionIndex(300f, centers))
        assertEquals(0, DragGeometry.insertionIndex(10f, emptyList()))
        // RTL: the list starts on the right.
        assertEquals(3, DragGeometry.insertionIndex(10f, centers, rtl = true))
        assertEquals(1, DragGeometry.insertionIndex(200f, centers, rtl = true))
    }

    @Test
    fun `an app from home, the dock or a folder let go on the Retirer zone is removed, one from the drawer never`() {
        val zone = Rect(100f, 50f, 300f, 110f)
        val home = DragSource.Home(com.phasma.launcher.core.data.entity.HomeAppEntity(page = 0, packageName = "p", className = "c", cellX = 0, cellY = 0))
        assertEquals(true, DragGeometry.isRemoveDrop(home, Offset(200f, 80f), zone))
        assertEquals(true, DragGeometry.isRemoveDrop(DragSource.Dock, Offset(200f, 80f), zone))
        assertEquals(true, DragGeometry.isRemoveDrop(DragSource.Folder(3), Offset(200f, 80f), zone))
        assertEquals(false, DragGeometry.isRemoveDrop(DragSource.Drawer, Offset(200f, 80f), zone))
        assertEquals(false, DragGeometry.isRemoveDrop(DragSource.Dock, Offset(200f, 200f), zone))
        assertEquals(false, DragGeometry.isRemoveDrop(DragSource.Dock, Offset(200f, 80f), null))
    }
}
