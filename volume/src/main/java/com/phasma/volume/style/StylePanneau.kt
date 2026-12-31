package com.phasma.volume.style

import org.json.JSONObject

enum class ThemePanneau(val nom: String) { SOMBRE("Sombre"), CLAIR("Clair"), MATRICE("Matrice"), SYSTEME("Couleurs du téléphone") }

enum class Disposition(val nom: String) { LIGNES("En lignes"), COLONNES("En colonnes") }

enum class Curseur(val nom: String) { FIN("Curseur"), BARRE("Barre pleine") }

enum class Cote(val nom: String) { GAUCHE("À gauche"), CENTRE("Au centre"), DROITE("À droite") }

enum class Hauteur(val nom: String) { HAUT("En haut"), MILIEU("Au milieu"), BAS("En bas") }

enum class AnimationPanneau(val nom: String) { AUCUNE("Aucune"), FONDU("Fondu"), GLISSEMENT("Glissement"), ZOOM("Zoom") }

/** Apparence du panneau de volume. Les bornes évitent un panneau illisible ou impossible à toucher. */
data class StylePanneau(
    val theme: ThemePanneau = ThemePanneau.SOMBRE,
    /** Couleur ARGB des curseurs ; null : celle du thème. */
    val couleur: Int? = null,
    val disposition: Disposition = Disposition.LIGNES,
    val curseur: Curseur = Curseur.FIN,
    val arrondiDp: Int = 28,
    val cote: Cote = Cote.DROITE,
    val hauteur: Hauteur = Hauteur.MILIEU,
    /** En pour cent. */
    val taille: Int = 100,
    val opacite: Int = 100,
    val animation: AnimationPanneau = AnimationPanneau.FONDU,
    val dureeS: Int = 3,
) {
    fun borne() = copy(
        arrondiDp = arrondiDp.coerceIn(ARRONDI),
        taille = taille.coerceIn(TAILLE),
        opacite = opacite.coerceIn(OPACITE),
        dureeS = dureeS.coerceIn(DUREE),
    )

    fun versJson(): String = JSONObject()
        .put("theme", theme.name).put("couleur", couleur ?: JSONObject.NULL)
        .put("disposition", disposition.name).put("curseur", curseur.name).put("arrondi", arrondiDp)
        .put("cote", cote.name).put("hauteur", hauteur.name)
        .put("taille", taille).put("opacite", opacite)
        .put("animation", animation.name).put("duree", dureeS)
        .toString()

    companion object {
        val ARRONDI = 0..40
        val TAILLE = 80..130
        val OPACITE = 40..100
        val DUREE = 1..10

        /** Lit champ par champ : une valeur absente ou inconnue garde son réglage par défaut. */
        fun depuisJson(texte: String?): StylePanneau {
            val o = runCatching { JSONObject(texte!!) }.getOrNull() ?: return StylePanneau()
            val d = StylePanneau()
            return StylePanneau(
                o.choix("theme", d.theme), if (o.isNull("couleur")) null else o.optInt("couleur"),
                o.choix("disposition", d.disposition), o.choix("curseur", d.curseur), o.optInt("arrondi", d.arrondiDp),
                o.choix("cote", d.cote), o.choix("hauteur", d.hauteur),
                o.optInt("taille", d.taille), o.optInt("opacite", d.opacite),
                o.choix("animation", d.animation), o.optInt("duree", d.dureeS),
            ).borne()
        }

        private inline fun <reified E : Enum<E>> JSONObject.choix(cle: String, defaut: E): E =
            enumValues<E>().firstOrNull { it.name == optString(cle) } ?: defaut
    }
}
