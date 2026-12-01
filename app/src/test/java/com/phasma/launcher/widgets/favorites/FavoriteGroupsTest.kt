package com.phasma.launcher.widgets.favorites

import com.phasma.launcher.core.data.entity.FavoriteGroupEntity
import com.phasma.launcher.core.data.entity.FavoriteWidgetEntity
import com.phasma.launcher.widgets.OfficialWidgetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteGroupsTest {

    private fun entry(id: Long, position: Int, kind: String = "OFFICIAL", ref: String = "f1", json: String? = null) =
        FavoriteWidgetEntity(id = id, groupId = 1, position = position, kind = kind, ref = ref, label = "w$id", width = 2, height = 2, jsonText = json)

    @Test
    fun `group names are trimmed, collapsed and cut, blank is refused`() {
        assertEquals("Matin au bureau", FavoriteGroups.cleanName("  Matin   au\tbureau "))
        assertNull(FavoriteGroups.cleanName("   "))
        assertEquals(FavoriteGroups.MAX_NAME_LENGTH, FavoriteGroups.cleanName("x".repeat(100))!!.length)
    }

    @Test
    fun `default name is the first Favoris name not taken`() {
        assertEquals("Favoris", FavoriteGroups.defaultName(emptyList()))
        val taken = listOf(FavoriteGroupEntity(1, "Favoris", 0), FavoriteGroupEntity(2, "Favoris 2", 1))
        assertEquals("Favoris 3", FavoriteGroups.defaultName(taken))
    }

    @Test
    fun `a new widget goes after the last one`() {
        val template = FavoriteTemplates.official(OfficialWidgetKind.F1_LIVE)
        val added = FavoriteGroups.newEntry(7, listOf(entry(1, 0), entry(2, 4)), template)
        assertEquals(5, added.position)
        assertEquals(7, added.groupId)
        assertEquals("OFFICIAL", added.kind)
        assertEquals("f1", added.ref)
        assertEquals(4 to 3, added.width to added.height)
        assertEquals(0, FavoriteGroups.newEntry(7, emptyList(), template).position)
    }

    @Test
    fun `the same widget is not added twice to a group, JSON compared by file`() {
        val entries = listOf(entry(1, 0), entry(2, 1, kind = "JSON", ref = "meteo", json = "{a}"))
        assertTrue(FavoriteGroups.contains(entries, FavoriteTemplates.official(OfficialWidgetKind.F1_LIVE)))
        assertTrue(FavoriteGroups.contains(entries, FavoriteTemplates.json("meteo", "Météo", "{a}", 4, 2)))
        assertFalse(FavoriteGroups.contains(entries, FavoriteTemplates.json("meteo", "Météo", "{b}", 4, 2)))
        assertFalse(FavoriteGroups.contains(entries, FavoriteTemplates.system("a/.W", "A", "W", 2 to 2)))
    }

    @Test
    fun `moving a widget renumbers the whole group`() {
        val entries = listOf(entry(1, 0), entry(2, 1), entry(3, 2))
        val down = FavoriteGroups.move(entries, 1, 1)!!
        assertEquals(listOf(2L, 1L, 3L), down.map { it.id })
        assertEquals(listOf(0, 1, 2), down.map { it.position })
        assertEquals(listOf(3L, 1L, 2L), FavoriteGroups.move(entries, 3, -5)!!.map { it.id })
    }

    @Test
    fun `a move that changes nothing, or an unknown widget, gives null`() {
        val entries = listOf(entry(1, 0), entry(2, 1))
        assertNull(FavoriteGroups.move(entries, 1, -1))
        assertNull(FavoriteGroups.move(entries, 2, 1))
        assertNull(FavoriteGroups.move(entries, 9, 1))
    }

    @Test
    fun `renumber keeps the order and fills the gaps, changed lists only rows to write`() {
        val entries = listOf(entry(3, 5), entry(1, 0), entry(2, 5))
        val renumbered = FavoriteGroups.renumber(entries)
        assertEquals(listOf(1L, 2L, 3L), renumbered.map { it.id })
        assertEquals(listOf(0, 1, 2), renumbered.map { it.position })
        assertEquals(listOf(2L, 3L), FavoriteGroups.changed(entries, renumbered).map { it.id })
    }

    @Test
    fun `a kind written by a newer version is unknown, not a crash`() {
        assertNull(FavoriteGroups.kindOf(entry(1, 0, kind = "SDK")))
        assertNull(FavoriteGroups.officialKindOf(entry(1, 0, ref = "tennis")))
        assertEquals(OfficialWidgetKind.F1_LIVE, FavoriteGroups.officialKindOf(entry(1, 0)))
        assertNull(FavoriteGroups.officialKindOf(entry(1, 0, kind = "SYSTEM")))
    }

    @Test
    fun `system template names the app and the widget once`() {
        assertEquals("Agenda · Mois", FavoriteTemplates.system("a/.M", "Agenda", "Mois", 4 to 3).label)
        assertEquals("Horloge", FavoriteTemplates.system("c/.C", "Horloge", "Horloge", 2 to 1).label)
    }

    @Test
    fun `page message says what was placed and what was left out`() {
        assertEquals("Page 3 créée : 2 widgets placés", FavoritePageMessages.summary(2, FavoritePageFill(2, emptyList())))
        assertEquals(
            "Page 1 créée : 1 widget placé. Non placés : Météo (pas de place), Agenda (à configurer)",
            FavoritePageMessages.summary(0, FavoritePageFill(1, listOf("Météo (pas de place)", "Agenda (à configurer)"))),
        )
        assertEquals("Page 2 créée : aucun widget placé", FavoritePageMessages.summary(1, FavoritePageFill(0, emptyList())))
    }
}
