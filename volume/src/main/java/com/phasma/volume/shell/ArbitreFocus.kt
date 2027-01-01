package com.phasma.volume.shell

import android.content.Context
import android.media.AudioFocusInfo
import android.media.AudioManager
import android.media.audiopolicy.AudioPolicy
import android.os.Looper
import com.phasma.volume.diagnostic.TableFocus

/**
 * Remplace l'arbitre du focus d'Android par [TableFocus], au moyen d'une politique audio externe
 * (AudioPolicy.Builder.setIsAudioFocusPolicy). Android reprend la main dès que ce processus meurt.
 */
internal class ArbitreFocus(private val contexte: Context, private val audio: AudioManager) {
    private val table = TableFocus<AudioFocusInfo>()
    private var politique: Any? = null
    /** Uids qui gardent le comportement d'origine : couper les autres et se faire couper. */
    @Volatile private var exclusives: Set<Int> = emptySet()
    @Volatile var erreur: String? = null
        private set

    // Appelé sur le Looper donné à la politique. L'appli attend la réponse 250 ms au plus.
    private val ecoute = object : AudioPolicy.AudioPolicyFocusListener() {
        override fun onAudioFocusRequest(afi: AudioFocusInfo, requestResult: Int) = proteger {
            Reflexion.appeler(audio, "setFocusRequestResult", afi, AudioManager.AUDIOFOCUS_REQUEST_GRANTED, politique)
            val exclusif = afi.clientUid in exclusives
            // Une appli de contenu (Instagram, vidéo, jeu) qui demande un focus passager ne coupe pas la musique.
            val gain = if (exclusif) afi.gainRequest else TableFocus.gainEffectif(afi.gainRequest, usage(afi))
            envoyer(table.demander(afi.clientId, afi, gain, exclusif))
        }

        override fun onAudioFocusAbandon(afi: AudioFocusInfo) = proteger { envoyer(table.retirer(afi.clientId)) }
    }

    /** Usage d'AudioAttributes de la demande, par réflexion (hors du SDK public) ; inconnu si illisible. */
    private fun usage(afi: AudioFocusInfo): Int =
        runCatching { Reflexion.appeler(Reflexion.appeler(afi, "getAttributes")!!, "getUsage") as Int }.getOrDefault(0)

    val actif: Boolean get() = politique != null

    fun demarrer(exclusives: Set<Int> = emptySet()) {
        this.exclusives = exclusives
        if (actif) return
        val constructeur = Class.forName("android.media.audiopolicy.AudioPolicy\$Builder")
            .getConstructor(Context::class.java).newInstance(contexte)
        Reflexion.appeler(constructeur, "setLooper", Looper.getMainLooper())
        Reflexion.appeler(constructeur, "setAudioPolicyFocusListener", ecoute)
        Reflexion.appeler(constructeur, "setIsAudioFocusPolicy", true)
        val p = Reflexion.appeler(constructeur, "build")!!
        politique = p
        val code = Reflexion.appeler(audio, "registerAudioPolicy", p) as Int
        if (code != 0) {
            politique = null
            throw IllegalStateException("registerAudioPolicy (arbitre du focus) a renvoyé $code")
        }
    }

    fun arreter() {
        politique?.let { Reflexion.appeler(audio, "unregisterAudioPolicy", it) }
        politique = null
    }

    private fun envoyer(avis: List<TableFocus.Avis<AudioFocusInfo>>) = avis.forEach {
        Reflexion.appeler(audio, "dispatchAudioFocusChange", it.destinataire, it.changement, politique)
    }

    private fun proteger(action: () -> Unit) {
        try {
            action()
        } catch (e: Exception) {
            erreur = Reflexion.decrire(e)
        }
    }
}
