package com.phasma.volume

import com.phasma.volume.diagnostic.GenreSortie
import com.phasma.volume.moteur.ReglageAppli
import com.phasma.volume.moteur.SortieAppli
import com.phasma.volume.moteur.avecSortie
import com.phasma.volume.moteur.choixSortie
import com.phasma.volume.moteur.sortieAppli
import com.phasma.volume.moteur.suivante
import org.junit.Assert.assertEquals
import org.junit.Test

class SortieAppliTest {
    @Test
    fun `le choix et le reglage se correspondent`() {
        assertEquals(SortieAppli.Auto, ReglageAppli().sortieAppli())
        assertEquals(SortieAppli.Appareil(GenreSortie.BLUETOOTH), ReglageAppli(sortie = GenreSortie.BLUETOOTH).sortieAppli())
        assertEquals(SortieAppli.Pc, ReglageAppli(versPc = true).sortieAppli())
    }

    @Test
    fun `PC et une sortie materielle s'excluent`() {
        val r = ReglageAppli(sortie = GenreSortie.BLUETOOTH)
        val surPc = r.avecSortie(SortieAppli.Pc)
        assertEquals(true, surPc.versPc)
        assertEquals(null, surPc.sortie)
        val surAppareil = surPc.avecSortie(SortieAppli.Appareil(GenreSortie.TELEPHONE))
        assertEquals(false, surAppareil.versPc)
        assertEquals(GenreSortie.TELEPHONE, surAppareil.sortie)
        assertEquals(ReglageAppli(), surPc.avecSortie(SortieAppli.Auto))
    }

    @Test
    fun `la boucle ajoute PC seulement s'il est disponible`() {
        val sans = choixSortie(listOf(GenreSortie.TELEPHONE), pcDisponible = false)
        assertEquals(listOf(SortieAppli.Auto, SortieAppli.Appareil(GenreSortie.TELEPHONE)), sans)
        val avec = choixSortie(listOf(GenreSortie.TELEPHONE), pcDisponible = true)
        assertEquals(SortieAppli.Pc, avec.last())
        // Boucle : Auto -> Téléphone -> PC -> Auto.
        assertEquals(SortieAppli.Appareil(GenreSortie.TELEPHONE), SortieAppli.Auto.suivante(avec))
        assertEquals(SortieAppli.Pc, SortieAppli.Appareil(GenreSortie.TELEPHONE).suivante(avec))
        assertEquals(SortieAppli.Auto, SortieAppli.Pc.suivante(avec))
        // Un choix qui n'est plus proposé (PC débranché) repart du premier.
        assertEquals(SortieAppli.Auto, SortieAppli.Pc.suivante(sans))
    }

    @Test
    fun `aller et retour en JSON garde le PC`() {
        val r = com.phasma.volume.moteur.ReglagesVolume(applis = mapOf("a" to ReglageAppli(versPc = true), "b" to ReglageAppli(sortie = GenreSortie.USB)))
        assertEquals(r, com.phasma.volume.moteur.ReglagesVolume.depuisJson(r.versJson()))
    }
}
