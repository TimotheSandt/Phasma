package com.phasma.volume.lien

import org.json.JSONObject

/** Réponse du service : [ok], les données, et en cas d'échec l'erreur exacte et le journal d'Android. */
class Reponse(val json: JSONObject) {
    val ok: Boolean = json.optBoolean("ok")
    val erreur: String? = if (ok) null else json.optString("erreur", "réponse illisible")
    val journal: List<String> = json.optJSONArray("journal")?.let { t -> (0 until t.length()).map(t::getString) }.orEmpty()

    companion object {
        fun echec(message: String) = Reponse(JSONObject().put("ok", false).put("erreur", message))
    }
}

/** Accès au service shell, quel que soit le moyen de le lancer. */
interface Lien {
    val nom: String

    /** Bloquant : à appeler hors du fil principal. */
    fun executer(commande: JSONObject): Reponse

    fun fermer()
}
