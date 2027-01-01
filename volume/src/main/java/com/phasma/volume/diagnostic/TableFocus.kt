package com.phasma.volume.diagnostic

/**
 * Règles d'un arbitre du focus audio qui laisse plusieurs applis jouer ensemble. Logique pure.
 *  - Demande durable (musique, vidéo) : accordée ; les autres continuent, sauf si l'une des deux est
 *    « exclusive » (réglage par appli) : elle coupe et se fait couper, comme Android d'origine.
 *  - Demande passagère (appel, sonnerie, guidage, message vocal) : accordée, et les autres sont mis
 *    en pause ou baissés comme d'habitude, puis reprennent quand elle se termine.
 */
class TableFocus<T> {
    private data class Demande<T>(val client: String, val info: T, val gain: Int, val exclusif: Boolean)

    data class Avis<T>(val destinataire: T, val changement: Int)

    private val demandes = LinkedHashMap<String, Demande<T>>()

    /** Enregistre la demande et renvoie les avis à envoyer aux autres applis. */
    fun demander(client: String, info: T, gain: Int, exclusif: Boolean = false): List<Avis<T>> {
        // Un client qui redemande remplace sa demande : une pause qu'il causait doit être levée.
        val leves = retirer(client)
        val nouvelle = Demande(client, info, gain, exclusif)
        val coupes = if (passagere(gain)) emptyList() else demandes.values.filter { !passagere(it.gain) && (exclusif || it.exclusif) }
        // Une perte définitive retire l'appli de la liste, comme le fait Android.
        coupes.forEach { demandes.remove(it.client) }
        demandes[client] = nouvelle
        val perte = perte(gain) ?: return leves.filter { a -> coupes.none { it.info == a.destinataire } } + coupes.map { Avis(it.info, PERTE) }
        // Déjà en pause à cause d'une autre demande passagère : inutile de prévenir deux fois.
        val dejaPrevenus = demandes.values.any { it.client != client && passagere(it.gain) } && leves.isEmpty()
        return if (dejaPrevenus) emptyList() else durables(sauf = client).map { Avis(it, perte) }
    }

    fun retirer(client: String): List<Avis<T>> {
        val retiree = demandes.remove(client) ?: return emptyList()
        val encorePassagere = demandes.values.any { passagere(it.gain) }
        return if (!passagere(retiree.gain) || encorePassagere) emptyList() else durables(sauf = null).map { Avis(it, GAIN) }
    }

    private fun durables(sauf: String?) = demandes.values.filter { it.client != sauf && !passagere(it.gain) }.map { it.info }

    private fun passagere(gain: Int) = perte(gain) != null

    private fun perte(gain: Int): Int? = when (gain) {
        GAIN_PASSAGER, GAIN_PASSAGER_EXCLUSIF -> PERTE_PASSAGERE
        GAIN_PASSAGER_BAISSE -> PERTE_BAISSE
        else -> null
    }

    /** Valeurs des constantes AUDIOFOCUS_* d'AudioManager. */
    companion object {
        /** Usages d'AudioAttributes d'un son de contenu : inconnu, multimédia, jeu. */
        private val USAGES_CONTENU = setOf(0, 1, 14)

        /**
         * Sous « sons simultanés », une demande passagère venue d'une appli de contenu (Instagram,
         * une appli vidéo, un jeu) ne doit pas mettre la musique en pause : on la traite comme une
         * demande durable. Les voix (appel, sonnerie, guidage, assistant, alarme) gardent la priorité.
         */
        fun gainEffectif(gain: Int, usage: Int): Int = if (gain != GAIN && usage in USAGES_CONTENU) GAIN else gain

        const val GAIN = 1
        const val GAIN_PASSAGER = 2
        const val GAIN_PASSAGER_BAISSE = 3
        const val GAIN_PASSAGER_EXCLUSIF = 4
        const val PERTE = -1
        const val PERTE_PASSAGERE = -2
        const val PERTE_BAISSE = -3
    }
}
