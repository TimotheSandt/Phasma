package com.phasma.volume

import com.phasma.volume.style.AnimationPanneau
import com.phasma.volume.style.Apparence
import com.phasma.volume.style.Cote
import com.phasma.volume.style.Disposition
import com.phasma.volume.style.Hauteur
import com.phasma.volume.style.PoliceStyle
import com.phasma.volume.style.StylePanneau
import com.phasma.volume.style.StylePhasma
import com.phasma.volume.style.coteDepuisGravite
import org.junit.Assert.assertEquals
import org.junit.Test

class StylePanneauTest {
    @Test
    fun `aller et retour en JSON`() {
        val s = StylePanneau(
            StylePhasma.STRATA, 0xFFE5302A.toInt(), 12, Disposition.LIGNES,
            Cote.GAUCHE, Hauteur.BAS, 120, 60, AnimationPanneau.ZOOM, 7,
        )
        assertEquals(s, StylePanneau.depuisJson(s.versJson()))
        assertEquals(StylePanneau(), StylePanneau.depuisJson(StylePanneau().versJson()))
    }

    @Test
    fun `texte absent, abime ou d'une autre version`() {
        assertEquals(StylePanneau(), StylePanneau.depuisJson(null))
        assertEquals(StylePanneau(), StylePanneau.depuisJson("{"))
        // Écrit par la 0.3.0, dont les thèmes n'existent plus.
        assertEquals(StylePanneau(cote = Cote.CENTRE), StylePanneau.depuisJson("""{"theme":"SOMBRE","curseur":"FIN","cote":"CENTRE"}"""))
    }

    @Test
    fun `les valeurs hors bornes ne rendent pas le panneau illisible`() {
        val s = StylePanneau.depuisJson("""{"taille":5,"opacite":0,"duree":999,"arrondi":-3}""")
        assertEquals(StylePanneau(taille = 80, opacite = 40, dureeS = 10, arrondiDp = 0), s)
    }

    @Test
    fun `le panneau suit PHASMA sauf ce qui est choisi a la main`() {
        val phasma = Apparence(StylePhasma.INDEX, 0xFF81C784.toInt(), 5, PoliceStyle.SYSTEM)
        assertEquals(phasma, StylePanneau().apparence(phasma))
        assertEquals(phasma.copy(accent = 1, rayonDp = 30), StylePanneau(couleur = 1, arrondiDp = 30).apparence(phasma))
        // Un style choisi à la main apporte tout son habillage.
        assertEquals(Apparence(StylePhasma.SPECTRE), StylePanneau(StylePhasma.SPECTRE).apparence(phasma))
        assertEquals(Apparence(StylePhasma.MATRIX), StylePanneau().apparence(null))
    }

    @Test
    fun `cote du panneau d'Android`() {
        assertEquals(Cote.GAUCHE, coteDepuisGravite(19)) // Nothing Phone (3a)
        assertEquals(Cote.DROITE, coteDepuisGravite(21)) // AOSP
        assertEquals(Cote.GAUCHE, coteDepuisGravite(0x00800003 or 16)) // START
        assertEquals(Cote.DROITE, coteDepuisGravite(0x00800005 or 16)) // END
        assertEquals(Cote.GAUCHE, coteDepuisGravite(null))
    }
}
