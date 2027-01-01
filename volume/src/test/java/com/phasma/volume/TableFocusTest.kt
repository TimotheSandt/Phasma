package com.phasma.volume

import com.phasma.volume.diagnostic.TableFocus
import com.phasma.volume.diagnostic.TableFocus.Avis
import com.phasma.volume.diagnostic.TableFocus.Companion.GAIN
import com.phasma.volume.diagnostic.TableFocus.Companion.GAIN_PASSAGER_EXCLUSIF
import com.phasma.volume.diagnostic.TableFocus.Companion.GAIN_PASSAGER
import com.phasma.volume.diagnostic.TableFocus.Companion.GAIN_PASSAGER_BAISSE
import com.phasma.volume.diagnostic.TableFocus.Companion.PERTE
import com.phasma.volume.diagnostic.TableFocus.Companion.PERTE_BAISSE
import com.phasma.volume.diagnostic.TableFocus.Companion.PERTE_PASSAGERE
import org.junit.Assert.assertEquals
import org.junit.Test

class TableFocusTest {
    private val table = TableFocus<String>()
    private val rien = emptyList<Avis<String>>()

    @Test
    fun `deux musiques ne se coupent pas`() {
        assertEquals(rien, table.demander("a", "Deezer", GAIN))
        assertEquals(rien, table.demander("b", "Instagram", GAIN))
        assertEquals(rien, table.retirer("b"))
    }

    @Test
    fun `une appli de contenu en demande passagere ne coupe pas la musique`() {
        // Instagram demande un focus passager exclusif (req=4) pour ses vidéos, usage multimédia.
        assertEquals(GAIN, TableFocus.gainEffectif(GAIN_PASSAGER_EXCLUSIF, 1))
        assertEquals(GAIN, TableFocus.gainEffectif(GAIN_PASSAGER, 14))
        // Un appel (usage voix) garde la priorité.
        assertEquals(GAIN_PASSAGER, TableFocus.gainEffectif(GAIN_PASSAGER, 2))
        assertEquals(GAIN, TableFocus.gainEffectif(GAIN, 2))

        table.demander("deezer", "Deezer", GAIN)
        assertEquals(rien, table.demander("insta", "Instagram", TableFocus.gainEffectif(GAIN_PASSAGER_EXCLUSIF, 1)))
        assertEquals(rien, table.retirer("insta"))
    }

    @Test
    fun `un appel met tout en pause puis tout reprend`() {
        table.demander("a", "Deezer", GAIN)
        table.demander("b", "Instagram", GAIN)
        assertEquals(
            listOf(Avis("Deezer", PERTE_PASSAGERE), Avis("Instagram", PERTE_PASSAGERE)),
            table.demander("appel", "Téléphone", GAIN_PASSAGER),
        )
        assertEquals(listOf(Avis("Deezer", GAIN), Avis("Instagram", GAIN)), table.retirer("appel"))
    }

    @Test
    fun `le guidage baisse la musique`() {
        table.demander("a", "Deezer", GAIN)
        assertEquals(listOf(Avis("Deezer", PERTE_BAISSE)), table.demander("gps", "Maps", GAIN_PASSAGER_BAISSE))
        assertEquals(listOf(Avis("Deezer", GAIN)), table.retirer("gps"))
    }

    @Test
    fun `la musique ne reprend qu'apres la derniere demande passagere`() {
        table.demander("a", "Deezer", GAIN)
        table.demander("sonnerie", "Téléphone", GAIN_PASSAGER)
        assertEquals(rien, table.demander("gps", "Maps", GAIN_PASSAGER_BAISSE))
        assertEquals(rien, table.retirer("sonnerie"))
        assertEquals(listOf(Avis("Deezer", GAIN)), table.retirer("gps"))
    }

    @Test
    fun `une demande passagere renouvelee ne laisse pas la musique jouer`() {
        table.demander("a", "Deezer", GAIN)
        table.demander("appel", "Téléphone", GAIN_PASSAGER)
        assertEquals(PERTE_PASSAGERE, table.demander("appel", "Téléphone", GAIN_PASSAGER).last().changement)
    }

    @Test
    fun `client inconnu`() {
        assertEquals(rien, table.retirer("x"))
    }

    @Test
    fun `une appli exclusive coupe les autres et se fait couper`() {
        table.demander("a", "Deezer", GAIN)
        table.demander("b", "Instagram", GAIN)
        assertEquals(
            listOf(Avis("Deezer", PERTE), Avis("Instagram", PERTE)),
            table.demander("c", "Podcasts", GAIN, exclusif = true),
        )
        assertEquals(listOf(Avis("Podcasts", PERTE)), table.demander("a", "Deezer", GAIN))
        // Podcasts a perdu le focus pour de bon : un appel ne le concerne plus.
        assertEquals(listOf(Avis("Deezer", PERTE_PASSAGERE)), table.demander("appel", "Téléphone", GAIN_PASSAGER))
    }

    @Test
    fun `une exclusive n'est pas coupee par un appel mais mise en pause`() {
        table.demander("c", "Podcasts", GAIN, exclusif = true)
        assertEquals(listOf(Avis("Podcasts", PERTE_PASSAGERE)), table.demander("appel", "Téléphone", GAIN_PASSAGER))
        assertEquals(listOf(Avis("Podcasts", GAIN)), table.retirer("appel"))
    }
}
