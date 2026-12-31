package com.phasma.volume

import com.phasma.volume.diagnostic.Constat
import com.phasma.volume.diagnostic.Resultat
import com.phasma.volume.diagnostic.constatDuree
import com.phasma.volume.diagnostic.raisonsMuet
import com.phasma.volume.diagnostic.redigerRapport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RapportTest {
    @Test
    fun `marche exige la mesure et l'oreille`() {
        assertEquals("MARCHE", Resultat(Constat.REUSSI, "", entendu = true).conclusion)
        Constat.entries.forEach { c ->
            listOf(true, false, null).filterNot { c == Constat.REUSSI && it == true }.forEach { o ->
                assertTrue("$c/$o", Resultat(c, "", entendu = o).conclusion != "MARCHE")
            }
        }
    }

    @Test
    fun `trois secondes ensemble font preuve`() {
        assertEquals(Constat.ECHEC, constatDuree(2_999))
        assertEquals(Constat.REUSSI, constatDuree(3_000))
    }

    @Test
    fun `le rapport garde l'erreur exacte et dit ce qui n'a pas ete fait`() {
        val texte = redigerRapport(
            listOf("Android 17"),
            listOf("Volume" to Resultat(Constat.ECHEC, "refusé", "SecurityException: non", listOf("W/AS.AudioService: x")), "Sorties" to null),
        )
        assertTrue(texte, "[Volume] NE MARCHE PAS" in texte)
        assertTrue(texte, "erreur : SecurityException: non" in texte)
        assertTrue(texte, "journal : W/AS.AudioService: x" in texte)
        assertTrue(texte, "[Sorties] PAS FAIT" in texte)
    }

    @Test
    fun `les raisons du silence sont traduites`() {
        assertEquals("volume du lecteur à zéro", raisonsMuet(16))
        assertEquals("volume du lecteur à zéro, appli en arrière-plan sans service actif (règle d'Android 17)", raisonsMuet(144))
        assertEquals("code 1024", raisonsMuet(1024))
    }
}
