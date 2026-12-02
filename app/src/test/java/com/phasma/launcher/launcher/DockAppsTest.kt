package com.phasma.launcher.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class DockAppsTest {

    private fun k(n: Int) = ComponentKey("pkg$n", "pkg$n.Main")
    private val seven = (1..7).map(::k)

    @Test
    fun `initial dock is the first five drawer apps, as before the update`() {
        assertEquals(seven.take(5), DockApps.initial(seven))
        assertEquals(seven.take(2), DockApps.initial(seven.take(2)))
        assertEquals(emptyList<ComponentKey>(), DockApps.initial(emptyList()))
    }

    @Test
    fun `add appends at the end, refuses a duplicate and a sixth app`() {
        assertEquals(DockAdd.Added(listOf(k(1), k(2))), DockApps.add(listOf(k(1)), k(2)))
        assertEquals(DockAdd.AlreadyIn, DockApps.add(listOf(k(1), k(2)), k(1)))
        assertEquals(DockAdd.Full, DockApps.add(seven.take(DockApps.MAX), k(7)))
        assertEquals(5, DockApps.MAX)
    }

    @Test
    fun `remove keeps the order of the others`() {
        assertEquals(listOf(k(1), k(3)), DockApps.remove(listOf(k(1), k(2), k(3)), k(2)))
        assertEquals(listOf(k(1)), DockApps.remove(listOf(k(1)), k(9)))
    }

    @Test
    fun `move puts the app at the index, clamped`() {
        val dock = listOf(k(1), k(2), k(3), k(4))
        assertEquals(listOf(k(2), k(3), k(1), k(4)), DockApps.move(dock, k(1), 2))
        assertEquals(listOf(k(4), k(1), k(2), k(3)), DockApps.move(dock, k(4), 0))
        assertEquals(listOf(k(2), k(3), k(4), k(1)), DockApps.move(dock, k(1), 99))
        assertEquals(listOf(k(1), k(2), k(3), k(4)), DockApps.move(dock, k(1), -3))
        assertEquals(dock, DockApps.move(dock, k(9), 0))
    }

    @Test
    fun `move from the shown index keeps hidden apps in place`() {
        val (a, b, c) = Triple(k(1), k(2), k(3))
        val saved = listOf(a, b, c) // b is disabled: the dock shows a, c
        val visible = listOf(a, c)
        val right = DockApps.moveVisible(saved, visible, a, 1)
        assertEquals(listOf(c, a), right.filter { it in visible })
        assertEquals(3, right.size)
        val left = DockApps.moveVisible(saved, visible, c, 0)
        assertEquals(listOf(c, a), left.filter { it in visible })
        assertEquals(3, left.size)
        assertEquals(saved, DockApps.moveVisible(saved, visible, a, 0))
        assertEquals(saved, DockApps.moveVisible(saved, visible, k(9), 0))
    }

    @Test
    fun `prune drops uninstalled apps, keeps disabled ones, ignores a failed query`() {
        val dock = listOf(k(1), k(2), k(3))
        val launchable = setOf(k(1))
        assertEquals(listOf(k(1), k(3)), DockApps.prune(dock, launchable) { it == k(3) })
        assertEquals(dock, DockApps.prune(dock, emptySet()) { false })
    }

    @Test
    fun `stored form keeps the order and reads ComponentName strings`() {
        val dock = listOf(k(3), k(1), ComponentKey("solo", ""))
        assertEquals("pkg3/pkg3.Main\npkg1/pkg1.Main\nsolo", DockApps.encode(dock))
        assertEquals(dock, DockApps.decode(DockApps.encode(dock)))
        assertEquals(emptyList<ComponentKey>(), DockApps.decode(""))
        // flattenToShortString form, blank lines, duplicates and extra apps.
        assertEquals(
            listOf(ComponentKey("com.a", "com.a.Main"), k(1), k(2), k(3), k(4)),
            DockApps.decode("com.a/.Main\n\npkg1/pkg1.Main\npkg1/pkg1.Main\npkg2/pkg2.Main\npkg3/pkg3.Main\npkg4/pkg4.Main\npkg5/pkg5.Main"),
        )
    }
}

class DockLayoutTest {

    private fun k(n: Int) = ComponentKey("pkg$n", "pkg$n.Main")
    private val seven = (1..7).map(::k)

    private fun assertFloats(expected: List<Float>, actual: List<Float>) {
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEach { (e, a) -> assertEquals(e, a, 0.01f) }
    }

    @Test
    fun `gaps are equal and the row is centred, whatever the number of apps`() {
        val width = 340f
        val item = 52f
        for (count in 1..DockApps.MAX) {
            val xs = DockLayout.positions(count, width, item)
            assertEquals(count, xs.size)
            val gaps = buildList {
                add(xs.first())
                xs.zipWithNext { a, b -> add(b - a - item) }
                add(width - (xs.last() + item))
            }
            gaps.forEach { assertEquals("count $count", gaps.first(), it, 0.01f) }
            assertEquals("count $count centred", width / 2f, (xs.first() + xs.last() + item) / 2f, 0.01f)
        }
    }

    @Test
    fun `one app sits in the middle, two split the row in thirds`() {
        assertFloats(listOf(124f), DockLayout.positions(1, 300f, 52f))
        assertFloats(listOf(65.33f, 182.67f), DockLayout.positions(2, 300f, 52f))
        assertEquals(emptyList<Float>(), DockLayout.positions(0, 300f, 52f))
    }

    @Test
    fun `too narrow a row packs the items and keeps them centred`() {
        assertFloats(listOf(-5f, 47f, 99f), DockLayout.positions(3, 146f, 52f))
    }

    @Test
    fun `dropped item takes the nearest slot`() {
        val xs = DockLayout.positions(4, 400f, 50f) // gaps of 40: slots 90 apart
        assertEquals(0, DockLayout.dropIndex(0, 40f, xs, 50f))
        assertEquals(1, DockLayout.dropIndex(0, 50f, xs, 50f))
        assertEquals(3, DockLayout.dropIndex(0, 1000f, xs, 50f))
        assertEquals(0, DockLayout.dropIndex(3, -1000f, xs, 50f))
        assertEquals(2, DockLayout.dropIndex(3, -100f, xs, 50f))
    }

    @Test
    fun `right to left, a drag to the left of the screen moves the item towards the end`() {
        val xs = DockLayout.positions(4, 400f, 50f)
        // Slot 0 is on the right of the screen: dragging left goes to slot 1, dragging right stays.
        assertEquals(1, DockLayout.dropIndex(0, -90f, xs, 50f, rtl = true))
        assertEquals(0, DockLayout.dropIndex(0, 90f, xs, 50f, rtl = true))
        assertEquals(2, DockLayout.dropIndex(3, 90f, xs, 50f, rtl = true))
    }

    @Test
    fun `left and right commands follow the screen, mirrored in right to left`() {
        assertEquals(DockLayout.SideTargets(left = 0, right = 2), DockLayout.sideTargets(1, 4, rtl = false))
        assertEquals(DockLayout.SideTargets(left = null, right = 1), DockLayout.sideTargets(0, 4, rtl = false))
        assertEquals(DockLayout.SideTargets(left = 2, right = null), DockLayout.sideTargets(3, 4, rtl = false))
        // Right to left: index 0 is on the right of the screen.
        assertEquals(DockLayout.SideTargets(left = 2, right = 0), DockLayout.sideTargets(1, 4, rtl = true))
        assertEquals(DockLayout.SideTargets(left = 1, right = null), DockLayout.sideTargets(0, 4, rtl = true))
        assertEquals(DockLayout.SideTargets(left = null, right = 2), DockLayout.sideTargets(3, 4, rtl = true))
        assertEquals(DockLayout.SideTargets(left = null, right = null), DockLayout.sideTargets(0, 1, rtl = true))
    }

    @Test
    fun `an app dropped into the dock goes before the shown app at that index`() {
        val saved = listOf(k(1), k(2), k(3))
        assertEquals(DockAdd.Added(listOf(k(9), k(1), k(2), k(3))), DockApps.insertVisible(saved, saved, k(9), 0))
        assertEquals(DockAdd.Added(listOf(k(1), k(9), k(2), k(3))), DockApps.insertVisible(saved, saved, k(9), 1))
        assertEquals(DockAdd.Added(listOf(k(1), k(2), k(3), k(9))), DockApps.insertVisible(saved, saved, k(9), 3))
        assertEquals(DockAdd.Added(listOf(k(9))), DockApps.insertVisible(emptyList(), emptyList(), k(9), 0))
    }

    @Test
    fun `a hidden app keeps its saved place, a full dock or a duplicate is refused`() {
        val saved = listOf(k(1), k(2), k(3))
        val visible = listOf(k(1), k(3)) // k(2) disabled
        assertEquals(DockAdd.Added(listOf(k(1), k(2), k(9), k(3))), DockApps.insertVisible(saved, visible, k(9), 1))
        assertEquals(DockAdd.Added(listOf(k(1), k(2), k(3), k(9))), DockApps.insertVisible(saved, visible, k(9), 2))
        assertEquals(DockAdd.AlreadyIn, DockApps.insertVisible(saved, visible, k(2), 0))
        assertEquals(DockAdd.Full, DockApps.insertVisible(seven.take(5), seven.take(5), k(9), 0))
    }
}
