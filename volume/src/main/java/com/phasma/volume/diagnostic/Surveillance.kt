package com.phasma.volume.diagnostic

/** Ce qu'une appli joue à un instant donné. */
data class SonJoue(val uid: Int, val sortie: String?)

/**
 * Cumule qui joue, sur quelle sortie et pendant combien de temps, à partir de relevés réguliers.
 * Logique pure : le relevé lui-même est fait par le service shell.
 */
class Surveillance {
    private var dernier: Pair<Long, Set<SonJoue>>? = null
    private val parAppli = LinkedHashMap<Int, LinkedHashMap<String, Long>>()
    private val ensemble = LinkedHashMap<Set<Int>, Long>()
    private val sortiesDifferentes = LinkedHashMap<Set<SonJoue>, Long>()

    /** L'état relevé à [tempsMs] est supposé avoir duré depuis le relevé précédent. */
    fun relever(tempsMs: Long, sons: Set<SonJoue>) {
        val precedent = dernier
        dernier = tempsMs to sons
        if (precedent == null) return
        val duree = (tempsMs - precedent.first).coerceAtLeast(0)
        // Seul ce qui jouait aux deux relevés compte : une bascule rapide n'est pas « en même temps ».
        val stables = sons intersect precedent.second
        stables.forEach { s ->
            val sorties = parAppli.getOrPut(s.uid) { LinkedHashMap() }
            sorties.merge(s.sortie ?: SORTIE_INCONNUE, duree, Long::plus)
        }
        val uids = stables.mapTo(sortedSetOf()) { it.uid }
        if (uids.size >= 2) {
            ensemble.merge(uids, duree, Long::plus)
            if (stables.mapNotNullTo(HashSet()) { it.sortie }.size >= 2) sortiesDifferentes.merge(stables, duree, Long::plus)
        }
    }

    fun uidsVus(): Set<Int> = parAppli.keys.toSet()

    fun dureesParSortie(uid: Int): Map<String, Long> = parAppli[uid].orEmpty()

    /** Durée pendant laquelle [a] et [b] ont joué en même temps. */
    fun ensembleMs(a: Int, b: Int): Long = ensemble.filterKeys { a in it && b in it }.values.sum()

    /** Plus longue durée cumulée d'un même groupe d'applis jouant ensemble. */
    fun plusLongEnsembleMs(): Long = ensemble.values.maxOrNull() ?: 0

    /** Durée pendant laquelle [a] sortait sur [sortieA] en même temps que [b] sur [sortieB]. */
    fun separesMs(a: Int, sortieA: String, b: Int, sortieB: String): Long =
        sortiesDifferentes.filterKeys { SonJoue(a, sortieA) in it && SonJoue(b, sortieB) in it }.values.sum()

    companion object {
        const val SORTIE_INCONNUE = "sortie inconnue"
    }
}
