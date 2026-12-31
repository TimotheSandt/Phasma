package com.phasma.volume

import com.phasma.volume.diagnostic.GenreSortie.BLUETOOTH
import com.phasma.volume.diagnostic.GenreSortie.FILAIRE
import com.phasma.volume.diagnostic.GenreSortie.TELEPHONE
import com.phasma.volume.diagnostic.PlanSorties
import com.phasma.volume.diagnostic.SortieDispo
import com.phasma.volume.diagnostic.planifierSorties
import org.junit.Assert.assertEquals
import org.junit.Test

class PlanSortiesTest {
    private val hp = SortieDispo(2, TELEPHONE, "Téléphone")
    private val jbl = SortieDispo(40, BLUETOOTH, "JBL Flip 5")
    private val casque = SortieDispo(7, FILAIRE, "Casque")

    @Test
    fun `Deezer sur l'enceinte et Instagram sur le telephone ne demandent qu'une regle`() {
        val plan = planifierSorties(mapOf(1 to BLUETOOTH, 2 to TELEPHONE), listOf(hp, jbl), BLUETOOTH)
        assertEquals(PlanSorties(hp, setOf(2), emptySet()), plan)
    }

    @Test
    fun `rien a faire sans choix, sur la sortie habituelle ou sortie debranchee`() {
        assertEquals(PlanSorties.AUCUN, planifierSorties(emptyMap(), listOf(hp, jbl), BLUETOOTH))
        assertEquals(PlanSorties.AUCUN, planifierSorties(mapOf(1 to BLUETOOTH), listOf(hp, jbl), BLUETOOTH))
        assertEquals(PlanSorties.AUCUN, planifierSorties(mapOf(1 to BLUETOOTH, 2 to TELEPHONE), listOf(hp), TELEPHONE))
    }

    @Test
    fun `plusieurs applis partagent la meme regle`() {
        assertEquals(setOf(1, 2), planifierSorties(mapOf(1 to TELEPHONE, 2 to TELEPHONE), listOf(hp, jbl), BLUETOOTH).uids)
    }

    @Test
    fun `trois sorties, la plus demandee gagne et les autres sont signalees`() {
        val plan = planifierSorties(mapOf(1 to TELEPHONE, 2 to FILAIRE, 3 to FILAIRE), listOf(hp, jbl, casque), BLUETOOTH)
        assertEquals(PlanSorties(casque, setOf(2, 3), setOf(1)), plan)
    }
}
