package com.phasma.volume.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

private const val TAUX = 48_000

/** Son continu d'une seconde répétée ; seules les API publiques d'Android sont utilisées. */
internal fun pisteDeTest(frequence: Int, mode: Int = AudioTrack.PERFORMANCE_MODE_NONE, usage: Int = AudioAttributes.USAGE_MEDIA): AudioTrack {
    val echantillons = ShortArray(TAUX) { i -> (sin(2 * PI * frequence * i / TAUX) * Short.MAX_VALUE * 0.25).toInt().toShort() }
    return AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(usage).build())
        .setAudioFormat(
            AudioFormat.Builder().setSampleRate(TAUX).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
        )
        .setPerformanceMode(mode)
        .setTransferMode(AudioTrack.MODE_STATIC)
        .setBufferSizeInBytes(echantillons.size * 2)
        .build()
        .apply {
            write(echantillons, 0, echantillons.size)
            setLoopPoints(0, echantillons.size, -1)
        }
}

/**
 * Joue un son comme une appli de musique ordinaire : demande le focus, ne joue pas s'il est refusé,
 * s'arrête quand une autre appli le prend.
 */
internal class SonDeTest(contexte: Context, private val surChangement: (String) -> Unit) {
    private val audio = contexte.getSystemService(AudioManager::class.java)
    private var piste: AudioTrack? = null
    private val demande = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        .setOnAudioFocusChangeListener { if (it < 0) couper("arrêté : une autre appli a pris le son") }
        .build()

    fun jouer(frequence: Int) {
        arreter()
        if (audio.requestAudioFocus(demande) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            surChangement("Android a refusé le focus audio, le son n'est pas joué")
            return
        }
        piste = pisteDeTest(frequence).apply { play() }
        surChangement("son en cours")
    }

    fun arreter() {
        audio.abandonAudioFocusRequest(demande)
        couper("arrêté")
    }

    private fun couper(raison: String) {
        piste?.release()
        piste = null
        surChangement(raison)
    }
}

/**
 * Le matériel sait-il jouer sur deux sorties à la fois ? Deux sons de cette seule appli, chacun
 * envoyé vers une sortie avec l'API publique, sans aucun droit spécial. Les deux modes de latence
 * les placent sur deux canaux matériels : sur un seul canal, ils sortiraient forcément ensemble.
 */
internal object SondeMaterielle {
    data class Resultat(val reussi: Boolean, val detail: String)

    /** [voix] : le son grave passe par le canal des appels sur Internet au lieu du canal rapide. */
    fun jouer(grave: AudioDeviceInfo, aigu: AudioDeviceInfo, voix: Boolean, dureeMs: Long): Resultat {
        val usageGrave = if (voix) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA
        val pistes = listOf(
            pisteDeTest(330, AudioTrack.PERFORMANCE_MODE_LOW_LATENCY, usageGrave) to grave,
            pisteDeTest(990, AudioTrack.PERFORMANCE_MODE_POWER_SAVING) to aigu,
        )
        try {
            pistes.forEach { (p, sortie) ->
                if (!p.setPreferredDevice(sortie)) return Resultat(false, "setPreferredDevice refusé pour ${sortie.productName}")
                p.play()
            }
            Thread.sleep(dureeMs)
            val reelles = pistes.map { (p, _) -> p.routedDevice }
            val reussi = pistes.indices.all { reelles[it]?.id == pistes[it].second.id }
            return Resultat(reussi, "son grave sorti sur ${nom(reelles[0])}, son aigu sur ${nom(reelles[1])}")
        } finally {
            pistes.forEach { (p, _) -> p.release() }
        }
    }

    private fun nom(d: AudioDeviceInfo?) = d?.let { "${it.productName} (type ${it.type})" } ?: "aucune sortie"
}
