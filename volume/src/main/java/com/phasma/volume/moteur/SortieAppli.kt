package com.phasma.volume.moteur

import com.phasma.volume.diagnostic.GenreSortie

/**
 * Choix de sortie d'une appli dans le sélecteur : « comme le reste », un appareil branché, ou le PC
 * (OpenDesk). Logique pure : le bouton du panneau et la feuille de réglages s'en servent tous les deux.
 */
sealed interface SortieAppli {
    /** Suit la sortie générale du téléphone. */
    data object Auto : SortieAppli

    /** Une sortie matérielle branchée (haut-parleur, Bluetooth, casque, USB). */
    data class Appareil(val genre: GenreSortie) : SortieAppli

    /** Envoyée au PC par OpenDesk : l'appli est muette localement et joue sur le PC. */
    data object Pc : SortieAppli
}

/** Le choix enregistré pour cette appli. */
fun ReglageAppli.sortieAppli(): SortieAppli = when {
    versPc -> SortieAppli.Pc
    sortie != null -> SortieAppli.Appareil(sortie)
    else -> SortieAppli.Auto
}

/** Applique un choix : « PC » et une sortie matérielle s'excluent. */
fun ReglageAppli.avecSortie(choix: SortieAppli): ReglageAppli = when (choix) {
    SortieAppli.Auto -> copy(sortie = null, versPc = false)
    is SortieAppli.Appareil -> copy(sortie = choix.genre, versPc = false)
    SortieAppli.Pc -> copy(sortie = null, versPc = true)
}

/** Les choix proposés, dans l'ordre : « comme le reste », chaque sortie branchée, puis « PC » s'il est relié. */
fun choixSortie(sorties: List<GenreSortie>, pcDisponible: Boolean): List<SortieAppli> = buildList {
    add(SortieAppli.Auto)
    sorties.forEach { add(SortieAppli.Appareil(it)) }
    if (pcDisponible) add(SortieAppli.Pc)
}

/** Choix suivant dans la boucle ; si le choix courant n'est plus proposé, repart du premier. */
fun SortieAppli.suivante(choix: List<SortieAppli>): SortieAppli {
    if (choix.isEmpty()) return SortieAppli.Auto
    val i = choix.indexOf(this)
    // Choix courant retiré de la liste (PC débranché) : repartir du premier.
    return if (i < 0) choix.first() else choix[(i + 1) % choix.size]
}
