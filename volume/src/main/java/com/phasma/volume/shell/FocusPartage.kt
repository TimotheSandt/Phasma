package com.phasma.volume.shell

import android.app.AppOpsManager
import android.content.Context
import android.media.AudioManager

/**
 * Façons d'empêcher une appli de couper l'autre, lues dans AOSP 15 à 17 (voir aussi [ArbitreFocus]) :
 *  - multi-focus : réglage global d'Android, chaque demande AUDIOFOCUS_GAIN est accordée. Sur
 *    Android 17, l'appel écrit d'abord un réglage au nom du paquet « android », ce qui est refusé
 *    au compte shell : le changement ne devrait pas prendre ;
 *  - isolement : propre à une appli, Android 17 seulement, et derrière un drapeau de compilation ;
 *  - appops : TAKE_AUDIO_FOCUS ignoré, la demande de l'appli ÉCHOUE (elle peut refuser de jouer).
 */
internal class FocusPartage(private val contexte: Context, private val audio: AudioManager) {
    private val jetons = HashMap<Int, Any>()

    fun multiActif(): Boolean =
        if (Reflexion.existe(audio.javaClass, "isMultiAudioFocusEnabled", 0)) {
            Reflexion.appeler(audio, "isMultiAudioFocusEnabled") as Boolean
        } else {
            // Avant Android 16, l'état n'est lisible que dans le rapport d'AudioService.
            "Multi Audio Focus enabled :true" in commande("dumpsys", "audio")
        }

    /** L'appel système est asynchrone et muet : seule la relecture prouve qu'il a pris. */
    fun multi(actif: Boolean): Boolean {
        Reflexion.appeler(audio, "setMultiAudioFocusEnabled", actif)
        repeat(10) {
            if (multiActif() == actif) return true
            Thread.sleep(100)
        }
        return false
    }

    fun isolementConnu(): Boolean = Reflexion.existe(audio.javaClass, "enterFocusIsolation", 1)

    fun isoler(uid: Int): Boolean {
        if (uid in jetons) return true
        val jeton = Reflexion.appeler(audio, "enterFocusIsolation", uid) ?: return false
        jetons[uid] = jeton
        return true
    }

    fun finIsolement() {
        jetons.values.forEach { runCatching { Reflexion.appeler(audio, "exitFocusIsolation", it, SORTIE_SANS_FOCUS) } }
        jetons.clear()
    }

    fun modeAppop(uid: Int, paquet: String): Int =
        Reflexion.appeler(appops(), "unsafeCheckOpRawNoThrow", OP, uid, paquet) as Int

    fun modeAppop(uid: Int, paquet: String, mode: Int) {
        val code = Reflexion.appelerStatique(AppOpsManager::class.java, "strOpToOp", OP) as Int
        Reflexion.appeler(appops(), "setMode", code, uid, paquet, mode)
    }

    private fun appops() = contexte.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager

    private companion object {
        const val OP = "android:take_audio_focus"
        const val SORTIE_SANS_FOCUS = 2
    }
}

internal fun commande(vararg args: String): String {
    val p = ProcessBuilder(*args).redirectErrorStream(true).start()
    return p.inputStream.bufferedReader().readText().also { p.waitFor() }
}
