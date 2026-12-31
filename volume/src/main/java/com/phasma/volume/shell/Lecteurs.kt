package com.phasma.volume.shell

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

/** Un lecteur audio d'une appli, tel que le voit AudioService pour un appelant privilégié. */
internal class Lecteur(private val config: AudioPlaybackConfiguration) {
    val uid: Int = Reflexion.appeler(config, "getClientUid") as Int
    val pid: Int = Reflexion.appeler(config, "getClientPid") as Int
    val piid: Int = Reflexion.appeler(config, "getPlayerInterfaceId") as Int
    val etat: Int = Reflexion.appeler(config, "getPlayerState") as Int
    val usage: Int = config.audioAttributes.usage
    val type: Int = Reflexion.appeler(config, "getPlayerType") as Int

    /** Raisons pour lesquelles Android rend ce lecteur muet ; null si la version ne le dit pas. */
    val muetPar: Int? =
        if (Reflexion.existe(config.javaClass, "getMutedBy", 0)) Reflexion.appeler(config, "getMutedBy") as Int else null

    val sortie: AudioDeviceInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) config.audioDeviceInfo else null

    val enLecture: Boolean get() = etat == ETAT_EN_LECTURE

    /** Passe par le lecteur de l'appli elle-même : c'est un multiplicateur, invisible pour elle. */
    fun regler(volume: Float) {
        val mandataire = Reflexion.appeler(config, "getPlayerProxy")
            ?: throw IllegalStateException("getPlayerProxy() a renvoyé null pour le lecteur $piid")
        Reflexion.appeler(mandataire, "setVolume", volume)
    }

    fun json(): JSONObject = JSONObject()
        .put("piid", piid).put("uid", uid).put("pid", pid)
        .put("etat", etat).put("usage", usage).put("type", type)
        .put("muetPar", muetPar ?: JSONObject.NULL)
        .put("sortie", sortie?.let(::nomSortie) ?: JSONObject.NULL)

    companion object {
        const val ETAT_EN_LECTURE = 2

        fun tous(audio: AudioManager): List<Lecteur> = audio.activePlaybackConfigurations.map(::Lecteur)
    }
}

internal fun List<Lecteur>.json(): JSONArray = JSONArray().also { t -> forEach { t.put(it.json()) } }

internal fun nomSortie(d: AudioDeviceInfo): String = when (d.type) {
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "haut-parleur"
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> "haut-parleur (sûr)"
    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "écouteur"
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth"
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth (appel)"
    26 /* BLE_HEADSET */, 27 /* BLE_SPEAKER */, 30 /* BLE_BROADCAST */ -> "Bluetooth LE"
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "casque filaire"
    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB"
    AudioDeviceInfo.TYPE_TELEPHONY -> "téléphonie"
    25 /* REMOTE_SUBMIX */ -> "capture interne"
    else -> "type ${d.type}"
}
