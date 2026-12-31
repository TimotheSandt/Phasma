package com.phasma.volume.panneau

/** Situation du téléphone au moment où une touche de volume est enfoncée. */
data class Situation(
    val ecranAllume: Boolean,
    /** Appel, sonnerie ou appel par Internet (mode audio autre que normal). */
    val appel: Boolean,
    val alarme: Boolean,
    val panneauActif: Boolean,
)

/** Vrai si PHASMA prend la touche ; faux si Android la traite comme d'habitude. Logique pure. */
fun prendreTouche(s: Situation): Boolean = s.ecranAllume && s.panneauActif && !s.appel && !s.alarme
