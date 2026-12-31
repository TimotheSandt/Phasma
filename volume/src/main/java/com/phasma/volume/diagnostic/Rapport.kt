package com.phasma.volume.diagnostic

/** Ce que la machine a pu constater, séparé de ce que la personne a entendu. */
enum class Constat { REUSSI, ECHEC, INDETERMINE }

data class Resultat(
    val constat: Constat,
    val detail: String,
    val erreur: String? = null,
    val journal: List<String> = emptyList(),
    /** Réponse de la personne : true = « oui, j'ai entendu ce qu'il fallait » ; null = pas répondu. */
    val entendu: Boolean? = null,
) {
    /** Une fonction n'est validée que si la mesure et l'oreille sont d'accord. */
    val conclusion: String
        get() = when {
            constat == Constat.ECHEC && entendu == true -> "CONTRADICTOIRE (mesure négative, mais entendu)"
            constat == Constat.ECHEC -> "NE MARCHE PAS"
            entendu == false -> "NE MARCHE PAS À L'OREILLE"
            constat == Constat.REUSSI && entendu == true -> "MARCHE"
            entendu == true -> "ENTENDU, non mesuré"
            constat == Constat.REUSSI -> "MESURÉ, à confirmer à l'oreille"
            else -> "INDÉTERMINÉ"
        }
}

/** Seuil au-delà duquel « en même temps » est tenu pour établi. */
const val DUREE_PREUVE_MS = 3_000L

fun constatDuree(ms: Long): Constat = if (ms >= DUREE_PREUVE_MS) Constat.REUSSI else Constat.ECHEC

fun redigerRapport(entete: List<String>, essais: List<Pair<String, Resultat?>>): String = buildString {
    appendLine("PHASMA Volume, rapport de l'étape 0")
    entete.forEach(::appendLine)
    essais.forEach { (titre, r) ->
        appendLine()
        if (r == null) {
            appendLine("[$titre] PAS FAIT")
            return@forEach
        }
        appendLine("[$titre] ${r.conclusion}")
        appendLine("  mesure : ${r.detail}")
        appendLine("  oreille : ${when (r.entendu) { true -> "oui"; false -> "non"; null -> "pas de réponse" }}")
        r.erreur?.let { appendLine("  erreur : $it") }
        r.journal.forEach { appendLine("  journal : $it") }
    }
}.trimEnd()

private val RAISONS_MUET = listOf(
    "volume général coupé", "volume du flux à zéro", "flux coupé", "lecture interdite (PLAY_AUDIO)",
    "volume du lecteur à zéro", "fondu du lecteur", "volume du port à zéro",
    "appli en arrière-plan sans service actif (règle d'Android 17)",
)

/** Traduit les bits AudioPlaybackConfiguration.MUTED_BY_*. */
fun raisonsMuet(bits: Int): String =
    RAISONS_MUET.filterIndexed { i, _ -> bits and (1 shl i) != 0 }.joinToString().ifEmpty { "code $bits" }
