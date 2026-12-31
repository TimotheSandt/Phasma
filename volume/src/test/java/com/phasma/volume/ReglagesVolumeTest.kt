package com.phasma.volume

import com.phasma.volume.diagnostic.GenreSortie
import com.phasma.volume.moteur.ReglageAppli
import com.phasma.volume.moteur.ReglagesVolume
import com.phasma.volume.panneau.Situation
import com.phasma.volume.panneau.prendreTouche
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReglagesVolumeTest {
    @Test
    fun `aller et retour en JSON`() {
        val r = ReglagesVolume(panneauActif = false, sonsSimultanes = true)
            .avec("deezer", ReglageAppli(volume = 0.4f))
            .avec("instagram", ReglageAppli(muet = true, exclusive = true, sortie = GenreSortie.TELEPHONE))
        assertEquals(r, ReglagesVolume.depuisJson(r.versJson()))
    }

    @Test
    fun `reglages ecrits par la version 0_1, sans sortie`() {
        val ancien = """{"panneau":true,"simultanes":true,"applis":{"deezer":{"volume":0.5,"muet":false,"exclusive":false}}}"""
        assertEquals(ReglageAppli(volume = 0.5f), ReglagesVolume.depuisJson(ancien).pour("deezer"))
    }

    @Test
    fun `texte absent ou abime donne les reglages par defaut`() {
        listOf(null, "", "{", "{}").forEach { assertEquals(ReglagesVolume(), ReglagesVolume.depuisJson(it)) }
    }

    @Test
    fun `le muet garde le volume choisi`() {
        val muet = ReglageAppli(volume = 0.4f, muet = true)
        assertEquals(0f, muet.volumeEffectif)
        assertEquals(0.4f, muet.copy(muet = false).volumeEffectif)
    }

    @Test
    fun `un reglage revenu par defaut est oublie`() {
        val r = ReglagesVolume().avec("a", ReglageAppli(volume = 0.5f)).avec("a", ReglageAppli())
        assertTrue(r.applis.isEmpty())
    }

    @Test
    fun `Android garde les touches ecran eteint, en appel, pendant une alarme ou panneau coupe`() {
        val normal = Situation(ecranAllume = true, appel = false, alarme = false, panneauActif = true)
        assertTrue(prendreTouche(normal))
        assertFalse(prendreTouche(normal.copy(ecranAllume = false)))
        assertFalse(prendreTouche(normal.copy(appel = true)))
        assertFalse(prendreTouche(normal.copy(alarme = true)))
        assertFalse(prendreTouche(normal.copy(panneauActif = false)))
    }
}
