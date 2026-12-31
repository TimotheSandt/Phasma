package com.phasma.volume.app

import android.content.Context
import androidx.core.content.edit
import com.phasma.volume.diagnostic.Constat
import com.phasma.volume.diagnostic.Resultat
import org.json.JSONArray
import org.json.JSONObject

/**
 * Ce qui doit survivre si Android ferme l'appli pendant qu'on écoute ailleurs : les résultats, et la
 * liste des réglages durables à rendre (un appop reste en place même après un redémarrage).
 */
internal class Memoire(contexte: Context) {
    data class Appop(val uid: Int, val paquet: String, val avant: Int)

    private val prefs = contexte.getSharedPreferences("labo", Context.MODE_PRIVATE)

    /** Multi-focus allumé par nous, à éteindre. */
    var multiAllume: Boolean
        get() = prefs.getBoolean("multi", false)
        set(v) = prefs.edit(commit = true) { putBoolean("multi", v) }

    var appops: List<Appop>
        get() = tableau("appops") { Appop(it.getInt("uid"), it.getString("paquet"), it.getInt("avant")) }
        set(v) = prefs.edit(commit = true) {
            putString("appops", JSONArray(v.map { JSONObject().put("uid", it.uid).put("paquet", it.paquet).put("avant", it.avant) }).toString())
        }

    var resultats: Map<Essai, Resultat>
        get() = tableau("resultats") { o ->
            val essai = Essai.entries.firstOrNull { it.name == o.getString("essai") } ?: return@tableau null
            val journal = o.getJSONArray("journal")
            essai to Resultat(
                Constat.valueOf(o.getString("constat")), o.getString("detail"),
                if (o.isNull("erreur")) null else o.getString("erreur"),
                (0 until journal.length()).map(journal::getString),
                if (o.isNull("entendu")) null else o.getBoolean("entendu"),
            )
        }.toMap()
        set(v) = prefs.edit {
            putString("resultats", JSONArray(v.map { (e, r) ->
                JSONObject().put("essai", e.name).put("constat", r.constat.name).put("detail", r.detail)
                    .put("erreur", r.erreur ?: JSONObject.NULL).put("journal", JSONArray(r.journal))
                    .put("entendu", r.entendu ?: JSONObject.NULL)
            }).toString())
        }

    private fun <T : Any> tableau(cle: String, lire: (JSONObject) -> T?): List<T> = runCatching {
        val t = JSONArray(prefs.getString(cle, "[]"))
        (0 until t.length()).mapNotNull { lire(t.getJSONObject(it)) }
    }.getOrDefault(emptyList())
}
