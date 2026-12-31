package com.phasma.volume

import com.phasma.volume.style.AnimationPanneau
import com.phasma.volume.style.Cote
import com.phasma.volume.style.Curseur
import com.phasma.volume.style.Disposition
import com.phasma.volume.style.Hauteur
import com.phasma.volume.style.StylePanneau
import com.phasma.volume.style.ThemePanneau
import org.junit.Assert.assertEquals
import org.junit.Test

class StylePanneauTest {
    @Test
    fun `aller et retour en JSON`() {
        val s = StylePanneau(
            ThemePanneau.MATRICE, 0xFFE5302A.toInt(), Disposition.COLONNES, Curseur.BARRE, 12,
            Cote.GAUCHE, Hauteur.BAS, 120, 60, AnimationPanneau.ZOOM, 7,
        )
        assertEquals(s, StylePanneau.depuisJson(s.versJson()))
        assertEquals(StylePanneau(), StylePanneau.depuisJson(StylePanneau().versJson()))
    }

    @Test
    fun `texte absent, abime ou d'une autre version`() {
        assertEquals(StylePanneau(), StylePanneau.depuisJson(null))
        assertEquals(StylePanneau(), StylePanneau.depuisJson("{"))
        assertEquals(StylePanneau(cote = Cote.GAUCHE), StylePanneau.depuisJson("""{"theme":"INCONNU","cote":"GAUCHE"}"""))
    }

    @Test
    fun `les valeurs hors bornes ne rendent pas le panneau illisible`() {
        val s = StylePanneau.depuisJson("""{"taille":5,"opacite":0,"duree":999,"arrondi":-3}""")
        assertEquals(StylePanneau(taille = 80, opacite = 40, dureeS = 10, arrondiDp = 0), s)
    }
}
