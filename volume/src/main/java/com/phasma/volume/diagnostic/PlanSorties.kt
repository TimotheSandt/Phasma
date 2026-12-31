package com.phasma.volume.diagnostic

/** Familles de sorties qu'on peut choisir pour une appli. L'ordre est celui de l'affichage. */
enum class GenreSortie { TELEPHONE, BLUETOOTH, FILAIRE, USB }

/** Une sortie branchée. [id] change à chaque branchement : seul le genre est mémorisé. */
data class SortieDispo(val id: Int, val genre: GenreSortie, val nom: String)

/**
 * Ce qu'il faut demander à Android. Une seule règle : sur un téléphone comme le Nothing Phone (3a),
 * deux règles partagent le même canal matériel et envoient tout au même endroit.
 */
data class PlanSorties(
    val sortie: SortieDispo?,
    val uids: Set<Int>,
    /** Applis dont le choix ne peut pas être respecté en même temps que celui des autres. */
    val refuses: Set<Int>,
) {
    companion object {
        val AUCUN = PlanSorties(null, emptySet(), emptySet())
    }
}

/**
 * [voulues] : genre choisi par uid. Une appli déjà sur la sortie [habituelle], ou dont la sortie
 * n'est pas branchée, n'a pas besoin de règle. Entre deux sorties demandées, la plus demandée gagne.
 */
fun planifierSorties(voulues: Map<Int, GenreSortie>, disponibles: List<SortieDispo>, habituelle: GenreSortie): PlanSorties {
    val parGenre = disponibles.associateBy { it.genre }
    val exceptions = voulues.filterValues { it != habituelle && it in parGenre }
    if (exceptions.isEmpty()) return PlanSorties.AUCUN
    val retenu = GenreSortie.entries.maxBy { g -> exceptions.values.count { it == g } }
    val (gardees, refusees) = exceptions.entries.partition { it.value == retenu }
    return PlanSorties(parGenre.getValue(retenu), gardees.mapTo(HashSet()) { it.key }, refusees.mapTo(HashSet()) { it.key })
}
