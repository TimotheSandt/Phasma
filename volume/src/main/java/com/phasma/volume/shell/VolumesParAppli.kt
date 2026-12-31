package com.phasma.volume.shell

import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler

/** Volume voulu pour chaque uid, réappliqué dès qu'un nouveau lecteur apparaît. */
internal class VolumesParAppli(private val audio: AudioManager, private val fil: Handler) {
    private val voulus = HashMap<Int, Float>()
    private val dejaRegles = HashSet<Int>()
    private var erreurReapplication: String? = null

    private val suivi = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            try {
                reappliquer(configs.map(::Lecteur))
            } catch (e: Exception) {
                erreurReapplication = Reflexion.decrire(e)
            }
        }
    }
    private var suiviActif = false

    /** Règle tous les lecteurs actuels de [uid] et renvoie le nombre de lecteurs touchés. */
    @Synchronized
    fun regler(uid: Int, volume: Float): Int {
        voulus[uid] = volume
        if (!suiviActif) {
            audio.registerAudioPlaybackCallback(suivi, fil)
            suiviActif = true
        }
        val lecteurs = Lecteur.tous(audio).filter { it.uid == uid }
        lecteurs.forEach { l ->
            // Un lecteur peut se fermer entre la liste et le réglage : ce n'est pas une erreur.
            val refus = runCatching { l.regler(volume) }.exceptionOrNull()
            if (refus == null) dejaRegles += l.piid else if (refus !is IllegalStateException) throw refus
        }
        return lecteurs.size
    }

    /** Remplace tous les volumes voulus : ce qui n'y est plus revient à 100 %. */
    @Synchronized
    fun definir(nouveaux: Map<Int, Float>) {
        val rendus = voulus.keys - nouveaux.keys
        val changes = nouveaux.filter { (uid, v) -> voulus[uid] != v }
        voulus.keys.removeAll(rendus)
        if (rendus.isNotEmpty()) {
            Lecteur.tous(audio).filter { it.uid in rendus }.forEach { runCatching { it.regler(1f) }; dejaRegles -= it.piid }
        }
        changes.forEach { (uid, v) -> regler(uid, v) }
    }

    fun derniereErreur(): String? = erreurReapplication

    @Synchronized
    private fun reappliquer(lecteurs: List<Lecteur>) {
        dejaRegles.retainAll(lecteurs.mapTo(HashSet()) { it.piid })
        lecteurs.forEach { l ->
            val volume = voulus[l.uid] ?: return@forEach
            if (dejaRegles.add(l.piid)) l.regler(volume)
        }
    }

    /** Remet à 100 % tous les lecteurs touchés. Un lecteur déjà fermé n'est pas une erreur. */
    @Synchronized
    fun toutRemettre() {
        if (suiviActif) audio.unregisterAudioPlaybackCallback(suivi)
        suiviActif = false
        val uids = voulus.keys.toSet()
        voulus.clear()
        dejaRegles.clear()
        erreurReapplication = null
        Lecteur.tous(audio).filter { it.uid in uids }.forEach { runCatching { it.regler(1f) } }
    }
}
