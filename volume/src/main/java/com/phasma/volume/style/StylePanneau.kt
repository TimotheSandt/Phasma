package com.phasma.volume.style

import org.json.JSONObject

enum class Disposition(val nom: String) { COLONNES("En colonnes"), LIGNES("En lignes") }

/** [AUTO] : là où le fabricant place son propre panneau, donc près des boutons (voir [coteDuFabricant]). */
enum class Cote(val nom: String) { AUTO("Automatique"), GAUCHE("À gauche"), CENTRE("Au centre"), DROITE("À droite") }

enum class Hauteur(val nom: String) { HAUT("En haut"), MILIEU("Au milieu"), BAS("En bas") }

enum class AnimationPanneau(val nom: String) { AUCUNE("Aucune"), FONDU("Fondu"), GLISSEMENT("Glissement"), ZOOM("Zoom") }

/** Apparence du panneau de volume. Les bornes évitent un panneau illisible ou impossible à toucher. */
data class StylePanneau(
    /** null : le style de PHASMA, ou Matrice dans l'appli seule. */
    val style: StylePhasma? = null,
    /** Couleur ARGB des curseurs ; null : celle du style. */
    val couleur: Int? = null,
    /** null : celui du style. */
    val arrondiDp: Int? = null,
    val disposition: Disposition = Disposition.COLONNES,
    val cote: Cote = Cote.AUTO,
    val hauteur: Hauteur = Hauteur.MILIEU,
    /** En pour cent. */
    val taille: Int = 100,
    val opacite: Int = 100,
    val animation: AnimationPanneau = AnimationPanneau.FONDU,
    val dureeS: Int = 3,
) {
    fun borne() = copy(
        arrondiDp = arrondiDp?.coerceIn(ARRONDI),
        taille = taille.coerceIn(TAILLE),
        opacite = opacite.coerceIn(OPACITE),
        dureeS = dureeS.coerceIn(DUREE),
    )

    /** Ce qui sera dessiné ; [hote] est le style de PHASMA, absent dans l'appli seule. */
    fun apparence(hote: Apparence?): Apparence {
        val base = style?.let { Apparence(it) } ?: hote ?: Apparence()
        return base.copy(accent = couleur ?: base.accent, rayonDp = arrondiDp ?: base.rayonDp)
    }

    fun versJson(): String = JSONObject()
        .put("style", style?.name ?: JSONObject.NULL).put("couleur", couleur ?: JSONObject.NULL)
        .put("arrondi", arrondiDp ?: JSONObject.NULL)
        .put("disposition", disposition.name).put("cote", cote.name).put("hauteur", hauteur.name)
        .put("taille", taille).put("opacite", opacite)
        .put("animation", animation.name).put("duree", dureeS)
        .toString()

    companion object {
        val ARRONDI = 0..32
        val TAILLE = 80..130
        val OPACITE = 40..100
        val DUREE = 1..10

        /** Lit champ par champ : une valeur absente ou inconnue garde son réglage par défaut. */
        fun depuisJson(texte: String?): StylePanneau {
            val o = runCatching { JSONObject(texte!!) }.getOrNull() ?: return StylePanneau()
            val d = StylePanneau()
            return StylePanneau(
                StylePhasma.entries.firstOrNull { it.name == o.optString("style") },
                o.entier("couleur"), o.entier("arrondi"),
                o.choix("disposition", d.disposition), o.choix("cote", d.cote), o.choix("hauteur", d.hauteur),
                o.optInt("taille", d.taille), o.optInt("opacite", d.opacite),
                o.choix("animation", d.animation), o.optInt("duree", d.dureeS),
            ).borne()
        }

        private fun JSONObject.entier(cle: String): Int? = if (isNull(cle)) null else optInt(cle)

        private inline fun <reified E : Enum<E>> JSONObject.choix(cle: String, defaut: E): E =
            enumValues<E>().firstOrNull { it.name == optString(cle) } ?: defaut
    }
}
