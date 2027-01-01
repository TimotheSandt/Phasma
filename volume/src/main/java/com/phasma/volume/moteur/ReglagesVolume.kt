package com.phasma.volume.moteur

import android.content.Context
import androidx.core.content.edit
import com.phasma.volume.diagnostic.GenreSortie
import com.phasma.volume.style.StylePanneau
import org.json.JSONObject

/** Réglage mémorisé d'une appli. */
data class ReglageAppli(
    /** De 0 à 1 : multiplie le volume général. */
    val volume: Float = 1f,
    val muet: Boolean = false,
    /** Coupe les autres applis et se fait couper, même quand les sons simultanés sont activés. */
    val exclusive: Boolean = false,
    /** Sortie choisie ; null : celle qu'Android utilise d'habitude. */
    val sortie: GenreSortie? = null,
    /** Envoyée au PC par OpenDesk (sortie exclusive) : PHASMA ne la route pas lui-même. */
    val versPc: Boolean = false,
) {
    val volumeEffectif: Float get() = if (muet) 0f else volume
    val parDefaut: Boolean get() = this == ReglageAppli()
}

data class ReglagesVolume(
    val panneauActif: Boolean = true,
    val sonsSimultanes: Boolean = false,
    val applis: Map<String, ReglageAppli> = emptyMap(),
) {
    fun pour(paquet: String): ReglageAppli = applis[paquet] ?: ReglageAppli()

    /** Un réglage revenu par défaut est oublié : la liste ne garde que ce qui a été changé. */
    fun avec(paquet: String, reglage: ReglageAppli): ReglagesVolume =
        copy(applis = if (reglage.parDefaut) applis - paquet else applis + (paquet to reglage))

    fun versJson(): String = JSONObject()
        .put("panneau", panneauActif)
        .put("simultanes", sonsSimultanes)
        .put("applis", JSONObject().also { o ->
            applis.forEach { (paquet, r) ->
                o.put(paquet, JSONObject().put("volume", r.volume.toDouble()).put("muet", r.muet).put("exclusive", r.exclusive).put("sortie", r.sortie?.name ?: JSONObject.NULL).put("pc", r.versPc))
            }
        })
        .toString()

    companion object {
        /** Un texte absent ou illisible donne les réglages par défaut. */
        fun depuisJson(texte: String?): ReglagesVolume = runCatching {
            val o = JSONObject(texte!!)
            val a = o.getJSONObject("applis")
            ReglagesVolume(
                o.getBoolean("panneau"),
                o.getBoolean("simultanes"),
                a.keys().asSequence().associateWith { p ->
                    val r = a.getJSONObject(p)
                    ReglageAppli(
                        r.getDouble("volume").toFloat().coerceIn(0f, 1f), r.getBoolean("muet"), r.getBoolean("exclusive"),
                        // Absente des réglages écrits par la 0.1.
                        GenreSortie.entries.firstOrNull { it.name == r.optString("sortie") },
                        r.optBoolean("pc", false),
                    )
                },
            )
        }.getOrDefault(ReglagesVolume())
    }
}

internal class MemoireReglages(contexte: Context) {
    private val prefs = contexte.getSharedPreferences("phasma_volume", Context.MODE_PRIVATE)

    fun lire(): ReglagesVolume = ReglagesVolume.depuisJson(prefs.getString(CLE, null))
    fun ecrire(r: ReglagesVolume) = prefs.edit { putString(CLE, r.versJson()) }

    fun lireStyle(): StylePanneau = StylePanneau.depuisJson(prefs.getString(CLE_STYLE, null))
    fun ecrireStyle(s: StylePanneau) = prefs.edit { putString(CLE_STYLE, s.versJson()) }

    private companion object {
        const val CLE = "reglages"
        const val CLE_STYLE = "style"
    }
}
