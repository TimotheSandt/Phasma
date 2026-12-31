package com.phasma.volume

import com.phasma.volume.diagnostic.SonJoue
import com.phasma.volume.diagnostic.Surveillance
import org.junit.Assert.assertEquals
import org.junit.Test

class SurveillanceTest {
    private val musique = SonJoue(10_001, "Bluetooth")
    private val video = SonJoue(10_002, "haut-parleur")

    @Test
    fun `deux applis en continu comptent ensemble`() {
        val s = Surveillance()
        (0..5).forEach { s.relever(it * 400L, setOf(musique, video)) }
        assertEquals(2_000, s.ensembleMs(musique.uid, video.uid))
        assertEquals(2_000, s.ensembleMs(video.uid, musique.uid))
        assertEquals(mapOf("Bluetooth" to 2_000L), s.dureesParSortie(musique.uid))
    }

    @Test
    fun `une appli qui remplace l'autre ne compte pas ensemble`() {
        val s = Surveillance()
        s.relever(0, setOf(musique))
        s.relever(400, setOf(musique))
        s.relever(800, setOf(video))
        s.relever(1_200, setOf(video))
        assertEquals(0, s.ensembleMs(musique.uid, video.uid))
        assertEquals(setOf(musique.uid, video.uid), s.uidsVus())
    }

    @Test
    fun `les sorties separees exigent la bonne sortie pour chacune`() {
        val s = Surveillance()
        val videoBluetooth = video.copy(sortie = "Bluetooth")
        s.relever(0, setOf(musique, videoBluetooth))
        s.relever(400, setOf(musique, videoBluetooth))
        assertEquals(400, s.ensembleMs(musique.uid, video.uid))
        assertEquals(0, s.separesMs(musique.uid, "Bluetooth", video.uid, "haut-parleur"))
        s.relever(800, setOf(musique, video))
        s.relever(1_800, setOf(musique, video))
        assertEquals(1_000, s.separesMs(musique.uid, "Bluetooth", video.uid, "haut-parleur"))
        assertEquals(0, s.separesMs(musique.uid, "haut-parleur", video.uid, "Bluetooth"))
    }

    @Test
    fun `une sortie inconnue n'est jamais une preuve de separation`() {
        val s = Surveillance()
        val inconnue = video.copy(sortie = null)
        s.relever(0, setOf(musique, inconnue))
        s.relever(400, setOf(musique, inconnue))
        assertEquals(400, s.ensembleMs(musique.uid, video.uid))
        assertEquals(0, s.separesMs(musique.uid, "Bluetooth", video.uid, Surveillance.SORTIE_INCONNUE))
    }
}
