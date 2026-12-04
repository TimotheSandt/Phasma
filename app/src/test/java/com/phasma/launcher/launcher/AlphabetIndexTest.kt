package com.phasma.launcher.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

/** T-113 (TI2): letters, order and sections of the A to Z list. */
class AlphabetIndexTest {

    @Test
    fun `a label's letter has no accent and no case, anything else is the other section`() {
        assertEquals("E", AlphabetIndex.letterOf("écran"))
        assertEquals("E", AlphabetIndex.letterOf("Égalité"))
        assertEquals("C", AlphabetIndex.letterOf("  ça marche"))
        assertEquals("#", AlphabetIndex.letterOf("1Password"))
        assertEquals("#", AlphabetIndex.letterOf("@Home"))
        assertEquals("#", AlphabetIndex.letterOf(""))
    }

    @Test
    fun `the list puts the other section first, then each letter, accents ignored`() {
        val labels = listOf("Zoom", "écrans", "Agenda", "1Password", "Éditeur", "banque", "Appareil photo")
        val sorted = AlphabetIndex.sorted(labels) { it }
        assertEquals(listOf("1Password", "Agenda", "Appareil photo", "banque", "écrans", "Éditeur", "Zoom"), sorted)
        assertEquals(
            listOf(
                AlphabetIndex.Section("#", 0),
                AlphabetIndex.Section("A", 1),
                AlphabetIndex.Section("B", 3),
                AlphabetIndex.Section("E", 4),
                AlphabetIndex.Section("Z", 6),
            ),
            AlphabetIndex.sections(sorted),
        )
    }

    @Test
    fun `a finger on the index picks the letter under it`() {
        assertEquals(0, AlphabetIndex.sectionAt(0f, 5))
        assertEquals(2, AlphabetIndex.sectionAt(0.5f, 5))
        assertEquals(4, AlphabetIndex.sectionAt(1f, 5))
        assertEquals(0, AlphabetIndex.sectionAt(-0.3f, 5))
        assertEquals(4, AlphabetIndex.sectionAt(7f, 5))
        assertEquals(-1, AlphabetIndex.sectionAt(0.5f, 0))
    }

    @Test
    fun `an index page reads the grid row by row`() {
        // T-113 (AC3): (x, y) cells.
        val cells = listOf(2 to 1, 0 to 0, 3 to 0, 0 to 1, 1 to 3)
        assertEquals(listOf(0 to 0, 3 to 0, 0 to 1, 2 to 1, 1 to 3), HomeIndexOrder.of(cells, { it.second }, { it.first }))
    }
}
