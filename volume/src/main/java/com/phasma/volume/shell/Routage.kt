package com.phasma.volume.shell

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.os.Build
import android.os.Looper
import kotlin.concurrent.thread

/**
 * Sortie par appli. Une seule politique audio à la fois ; Android l'annule tout seul si ce
 * processus meurt (AudioPolicyProxy.binderDied dans AudioService).
 */
@SuppressLint("PrivateApi")
internal class Routage(private val contexte: Context, private val audio: AudioManager) {
    private var politique: Any? = null
    @Volatile private var relais: Relais? = null

    fun sorties(): List<AudioDeviceInfo> = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()

    private var enPlace: Pair<Int, Set<Int>>? = null

    /** Mélange de la règle unique, gardé pour changer ses applis sans la retirer. */
    private var melangeUnique: Any? = null

    /**
     * Toutes les applis de [uids] sortent sur [sortie], par une règle unique. Sans effet si la même
     * règle est déjà posée : la reposer couperait brièvement le son. Renvoie vrai si elle a changé.
     */
    fun exception(sortie: AudioDeviceInfo, uids: Set<Int>): Boolean {
        if (enPlace == sortie.id to uids) return false
        val regle = regleUid(*uids.toIntArray())
        if (enPlace?.first != sortie.id || !changerRegle(regle)) {
            remplacer {
                val m = melange(regle, RENDER, sortie)
                enregistrer(listOf(m))
                melangeUnique = m
            }
        }
        enPlace = sortie.id to uids
        return true
    }

    /**
     * Change les applis de la règle posée (Android 14 et plus). La retirer pour la reposer la ferait
     * passer derrière les captures arrivées entre-temps, et Android ne la regarderait plus.
     */
    private fun changerRegle(regle: Any): Boolean {
        val p = politique ?: return false
        val m = melangeUnique ?: return false
        return runCatching { Reflexion.appeler(p, "updateMixingRules", listOf(android.util.Pair(m, regle))) as Int == 0 }.getOrDefault(false)
    }

    /** Une règle « cet uid sort ici » par couple ; les autres applis ne sont pas touchées. */
    fun parUid(regles: List<Pair<Int, AudioDeviceInfo>>) = remplacer {
        enregistrer(regles.map { (uid, sortie) -> melange(regleUid(uid), RENDER, sortie) })
    }

    /** AudioPolicy.setUidDeviceAffinity : un mélange média par sortie, puis une affinité par uid. */
    fun parAffinite(regles: List<Pair<Int, AudioDeviceInfo>>, parDefaut: AudioDeviceInfo) = remplacer {
        // Les applis sans affinité prennent le premier mélange : la sortie par défaut passe devant.
        val sorties = (listOf(parDefaut) + regles.map { it.second }).distinctBy { it.id }
        val p = enregistrer(sorties.map { melange(regleMedia(), RENDER, it) })
        regles.forEach { (uid, sortie) ->
            check(Reflexion.appeler(p, "setUidDeviceAffinity", uid, listOf(sortie)) as Boolean) {
                "setUidDeviceAffinity(uid $uid, ${nomSortie(sortie)}) a renvoyé false"
            }
        }
    }

    /** Capture le son de l'uid et le rejoue sur [sortie] : ajoute du retard, mais sans règle de rendu. */
    fun parCapture(uid: Int, sortie: AudioDeviceInfo) = remplacer {
        val m = melange(regleUid(uid), LOOP_BACK, null)
        val p = enregistrer(listOf(m))
        val source = capteur(p, m) ?: throw IllegalStateException("createAudioRecordSink a renvoyé null")
        relais = try {
            Relais(contexte, source, sortie)
        } catch (e: Exception) {
            source.release()
            throw e
        }
        relais?.demarrer()
    }

    /** Android 17 refuse un enregistreur sans nom de paquet : on lui donne notre contexte. */
    @SuppressLint("NewApi", "MissingPermission") // Compte shell : RECORD_AUDIO accordée.
    private fun capteur(politique: Any, melange: Any): AudioRecord? =
        if (Reflexion.existe(politique.javaClass, "createAudioRecordSink", 2)) {
            Reflexion.appeler(politique, "createAudioRecordSink", melange, AudioRecord.Builder().setContext(contexte))
        } else {
            Reflexion.appeler(politique, "createAudioRecordSink", melange)
        } as AudioRecord?

    /** Coupe l'ancien routage, puis pose le nouveau ; un échec ne laisse rien à moitié posé. */
    private fun remplacer(poser: () -> Unit) {
        arreter()
        try {
            poser()
        } catch (e: Throwable) {
            runCatching { arreter() }
            throw e
        }
    }

    /** État du relais de capture : nombre d'échantillons non nuls reçus et sortie réelle. */
    fun etatRelais(): String? = relais?.etat()

    fun arreter() {
        relais?.arreter()
        relais = null
        politique?.let { Reflexion.appeler(audio, "unregisterAudioPolicy", it) }
        politique = null
        melangeUnique = null
        enPlace = null
    }

    private fun enregistrer(melanges: List<Any>): Any {
        val constructeur = Class.forName("android.media.audiopolicy.AudioPolicy\$Builder")
            .getConstructor(Context::class.java).newInstance(contexte)
        Reflexion.appeler(constructeur, "setLooper", Looper.getMainLooper())
        melanges.forEach { Reflexion.appeler(constructeur, "addMix", it) }
        val p = Reflexion.appeler(constructeur, "build")!!
        val code = Reflexion.appeler(audio, "registerAudioPolicy", p) as Int
        check(code == 0) { "registerAudioPolicy a renvoyé $code" }
        politique = p
        return p
    }

    private fun regleUid(vararg uids: Int): Any {
        val b = constructeurRegle()
        uids.forEach { Reflexion.appeler(b, "addMixRule", REGLE_UID, Integer.valueOf(it)) }
        return Reflexion.appeler(b, "build")!!
    }

    private fun regleMedia(): Any {
        val b = constructeurRegle()
        listOf(AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_GAME, AudioAttributes.USAGE_UNKNOWN).forEach {
            Reflexion.appeler(b, "addRule", AudioAttributes.Builder().setUsage(it).build(), REGLE_USAGE)
        }
        return Reflexion.appeler(b, "build")!!
    }

    private fun constructeurRegle(): Any =
        Class.forName("android.media.audiopolicy.AudioMixingRule\$Builder").getConstructor().newInstance()

    private fun melange(regle: Any, drapeau: Int, sortie: AudioDeviceInfo?): Any {
        val b = Class.forName("android.media.audiopolicy.AudioMix\$Builder")
            .getConstructor(Class.forName("android.media.audiopolicy.AudioMixingRule")).newInstance(regle)
        Reflexion.appeler(b, "setFormat", FORMAT)
        Reflexion.appeler(b, "setRouteFlags", drapeau)
        sortie?.let { Reflexion.appeler(b, "setDevice", it) }
        return Reflexion.appeler(b, "build")!!
    }

    private class Relais(contexte: Context, private val source: AudioRecord, private val sortie: AudioDeviceInfo) {
        @Volatile private var actif = true
        @Volatile private var nonNuls = 0L
        @Volatile private var erreur: String? = null
        private val tampon = ShortArray(TAUX / 50 * 2)
        private val piste = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(FORMAT)
            // Autre canal matériel que la musique (deep buffer), sinon les deux sons partagent la sortie.
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setBufferSizeInBytes(
                AudioTrack.getMinBufferSize(TAUX, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT) * 2,
            )
            .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) setContext(contexte) }
            .build()

        fun demarrer() {
            check(source.state == AudioRecord.STATE_INITIALIZED) { "AudioRecord de capture non initialisé" }
            check(piste.setPreferredDevice(sortie)) { "setPreferredDevice(${nomSortie(sortie)}) refusé" }
            source.startRecording()
            piste.play()
            thread(name = "relais-audio") {
                try {
                    while (actif) {
                        val lus = source.read(tampon, 0, tampon.size)
                        check(lus >= 0) { "AudioRecord.read a renvoyé $lus" }
                        for (i in 0 until lus) if (tampon[i].toInt() != 0) nonNuls++
                        piste.write(tampon, 0, lus)
                    }
                } catch (e: Exception) {
                    if (actif) erreur = Reflexion.decrire(e)
                }
            }
        }

        fun etat() = erreur ?: "échantillons non nuls : $nonNuls, sortie réelle : ${piste.routedDevice?.let(::nomSortie)}"

        fun arreter() {
            actif = false
            runCatching { source.stop() }
            runCatching { piste.stop() }
            source.release()
            piste.release()
        }
    }

    private companion object {
        const val TAUX = 48_000
        const val RENDER = 0x1
        const val LOOP_BACK = 0x1 shl 1
        const val REGLE_USAGE = 0x1
        const val REGLE_UID = 0x1 shl 2
        val FORMAT: AudioFormat = AudioFormat.Builder().setSampleRate(TAUX)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
    }
}
