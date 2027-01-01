package com.phasma.volume.style

import android.annotation.SuppressLint
import android.content.Context

/**
 * Android ne dit pas de quel côté sont les boutons de volume, mais l'interface système déclare où le
 * fabricant place son panneau (`volume_dialog_gravity`), c'est-à-dire en pratique à côté d'eux.
 * Vérifié sur Nothing Phone (3a) : 19, soit à gauche.
 */
@SuppressLint("DiscouragedApi") // Ressource d'une autre appli : le nom est la seule façon de la trouver.
internal fun coteDuFabricant(contexte: Context): Cote = coteDepuisGravite(
    runCatching {
        val res = contexte.packageManager.getResourcesForApplication(INTERFACE_SYSTEME)
        res.getInteger(res.getIdentifier("volume_dialog_gravity", "integer", INTERFACE_SYSTEME))
    }.getOrNull(),
)

/** Lit les bits horizontaux d'une valeur `Gravity`. Sans réponse : à gauche, choix de Timothe. Logique pure. */
fun coteDepuisGravite(gravite: Int?): Cote = when (gravite?.and(MASQUE_HORIZONTAL)) {
    DROITE -> Cote.DROITE
    else -> Cote.GAUCHE
}

private const val INTERFACE_SYSTEME = "com.android.systemui"

/** `HORIZONTAL_GRAVITY_MASK` et `RIGHT` d'`android.view.Gravity`, aussi valables pour `START` et `END`. */
private const val MASQUE_HORIZONTAL = 0x07
private const val DROITE = 0x05
