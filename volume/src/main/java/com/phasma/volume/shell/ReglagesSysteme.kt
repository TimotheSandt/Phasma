package com.phasma.volume.shell

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import org.json.JSONObject

/**
 * Réglages du panneau d'Android que seule son interface système peut changer : mode sonnerie,
 * « Ne pas déranger », sous-titres instantanés et sortie générale. Le compte shell a les mêmes droits.
 */
@SuppressLint("PrivateApi")
internal class ReglagesSysteme(private val audio: AudioManager) {
    /** Sortie générale imposée par nous ; Android la garderait après notre mort, d'où [rendreSortie]. */
    private var imposee = false

    fun lire(r: JSONObject) {
        r.put("sonnerie", Reflexion.appeler(audio, "getRingerModeInternal"))
        // Android ne montre l'icône des sous-titres que si le téléphone sait les faire.
        if (secure("odi_captions_volume_ui_enabled") == "1") r.put("sousTitres", secure("odi_captions_enabled") == "1")
    }

    /** Mode « interne », celui du bouton d'Android : le mode public activerait Ne pas déranger avec le silence. */
    fun sonnerie(mode: Int) {
        Reflexion.appeler(audio, "setRingerModeInternal", mode)
    }

    fun nePasDeranger(actif: Boolean) {
        val sortie = commande("cmd", "notification", "set_dnd", if (actif) "priority" else "off").trim()
        check(sortie.isEmpty()) { sortie }
    }

    fun sousTitres(actif: Boolean) {
        commande("settings", "put", "secure", "odi_captions_enabled", if (actif) "1" else "0")
        check((secure("odi_captions_enabled") == "1") == actif) { "odi_captions_enabled n'a pas changé" }
    }

    /** Envoie tout le son multimédia sur [sortie] ; null : laisse Android choisir. */
    fun sortieGenerale(sortie: AudioDeviceInfo?) {
        rendreSortie()
        if (sortie == null) return
        val appareil = Class.forName("android.media.AudioDeviceAttributes").getConstructor(AudioDeviceInfo::class.java).newInstance(sortie)
        check(Reflexion.appeler(audio, "setPreferredDeviceForStrategy", strategie(), appareil) as Boolean) {
            "setPreferredDeviceForStrategy(${nomSortie(sortie)}) a renvoyé false"
        }
        imposee = true
    }

    fun rendreSortie() {
        if (!imposee) return
        Reflexion.appeler(audio, "removePreferredDeviceForStrategy", strategie())
        imposee = false
    }

    private fun strategie(): Any {
        val musique = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
        val toutes = Reflexion.appelerStatique(AudioManager::class.java, "getAudioProductStrategies") as List<*>
        return toutes.filterNotNull().firstOrNull { Reflexion.appeler(it, "supportsAudioAttributes", musique) as Boolean }
            ?: throw IllegalStateException("aucune stratégie audio pour la musique")
    }

    private fun secure(cle: String) = commande("settings", "get", "secure", cle).trim()
}
