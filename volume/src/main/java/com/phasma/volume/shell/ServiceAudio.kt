package com.phasma.volume.shell

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import com.phasma.volume.diagnostic.SonJoue
import com.phasma.volume.diagnostic.Surveillance
import com.phasma.volume.diagnostic.auteurs
import com.phasma.volume.diagnostic.capturesDevant
import com.phasma.volume.diagnostic.decrireCanaux
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** Exécute les commandes JSON de l'appli avec les droits du compte shell. */
internal class ServiceAudio(private val contexte: Context) {
    private val audio: AudioManager = AudioManager::class.java
        .getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(contexte)
    private val volumes = VolumesParAppli(audio, Handler(Looper.getMainLooper()))
    private val focus = FocusPartage(contexte, audio)
    private val arbitre = ArbitreFocus(contexte, audio)
    private val routage = Routage(contexte, audio)
    private val systeme = ReglagesSysteme(audio)

    /** Captures d'autres applis passées avant notre règle de sortie, au dernier compte. */
    private var concurrentes = emptyList<String>()

    private val verrou = Any()
    private var surveillance = Surveillance()
    private var erreurSurveillance: String? = null

    /** Pour chaque uid, raisons (cumulées) pour lesquelles Android a rendu muet un son en cours. */
    private val raisonsMuet = HashMap<Int, Int>()

    /** Canaux matériels et leur sortie, relevés une fois pendant que deux applis jouent. */
    private var canaux: String? = null

    /** Relevés réguliers, pour l'écran de diagnostic seulement : rien ne tourne au repos. */
    @Volatile private var releves: Thread? = null

    private fun demarrerReleves() {
        if (releves?.isAlive == true) return
        releves = thread(name = "surveillance", isDaemon = true) {
            while (releves === Thread.currentThread()) {
                try {
                    val (audibles, muets) = Lecteur.tous(audio)
                        .filter { it.enLecture && it.uid >= Process.FIRST_APPLICATION_UID }
                        .partition { (it.muetPar ?: 0) == 0 }
                    val sons = audibles.mapTo(HashSet()) { SonJoue(it.uid, it.sortie?.let(::nomSortie)) }
                    synchronized(verrou) {
                        surveillance.relever(SystemClock.elapsedRealtime(), sons)
                        muets.forEach { raisonsMuet.merge(it.uid, it.muetPar!!, Int::or) }
                    }
                    if (synchronized(verrou) { canaux == null && surveillance.plusLongEnsembleMs() >= AVANT_CANAUX_MS }) {
                        val releves = decrireCanaux(commande("dumpsys", "media.audio_policy"))
                        synchronized(verrou) { canaux = releves }
                    }
                } catch (e: Exception) {
                    synchronized(verrou) { erreurSurveillance = Reflexion.decrire(e) }
                }
                Thread.sleep(PAS_MS)
            }
        }
    }

    fun executer(texte: String): String {
        val reponse = JSONObject()
        val debut = System.currentTimeMillis()
        try {
            traiter(JSONObject(texte), reponse)
            reponse.put("ok", true)
        } catch (e: Throwable) {
            reponse.put("ok", false).put("erreur", Reflexion.decrire(e)).put("journal", JSONArray(journal(debut)))
        }
        return reponse.toString()
    }

    private fun traiter(c: JSONObject, r: JSONObject) {
        when (val nom = c.getString("cmd")) {
            "etat" -> etat(r)
            "lecteurs" -> r.put("lecteurs", Lecteur.tous(audio).json())
            "volume" -> r.put("touches", volumes.regler(c.getInt("uid"), c.getDouble("volume").toFloat()))
            "volumes_fin" -> volumes.toutRemettre()
            "surveillance_debut" -> {
                synchronized(verrou) { surveillance = Surveillance(); erreurSurveillance = null; raisonsMuet.clear(); canaux = null }
                demarrerReleves()
            }
            "surveillance_fin" -> releves = null
            "en_lecture" -> enLecture(r)
            "volumes" -> volumes.definir(volumesVoulus(c))
            "flux" -> audio.setStreamVolume(c.getInt("flux"), c.getInt("index"), 0)
            "reglages_son" -> systeme.lire(r)
            "sonnerie" -> systeme.sonnerie(c.getInt("mode"))
            "ne_pas_deranger" -> systeme.nePasDeranger(c.getBoolean("actif"))
            "sous_titres" -> systeme.sousTitres(c.getBoolean("actif"))
            "sortie_generale" -> systeme.sortieGenerale(c.getInt("sortie").takeIf { it != 0 }?.let(::sortie))
            "surveillance" -> releve(c, r)
            "focus_multi" -> {
                val voulu = c.getBoolean("actif")
                r.put("avant", focus.multiActif())
                check(focus.multi(voulu)) { "setMultiAudioFocusEnabled($voulu) n'a pas pris : la relecture donne ${!voulu}" }
            }
            "focus_arbitre" -> arbitre.demarrer(entiers(c.optJSONArray("exclusives")))
            "focus_arbitre_fin" -> arbitre.arreter()
            "focus_isoler" -> check(focus.isoler(c.getInt("uid"))) {
                "enterFocusIsolation a renvoyé null : fonction désactivée dans cette version, ou refusée"
            }
            "focus_isoler_fin" -> focus.finIsolement()
            "appop" -> {
                val uid = c.getInt("uid")
                val paquet = c.getString("paquet")
                val avant = focus.modeAppop(uid, paquet)
                r.put("avant", avant)
                focus.modeAppop(uid, paquet, c.getInt("mode"))
                val apres = focus.modeAppop(uid, paquet)
                check(apres == c.getInt("mode")) { "TAKE_AUDIO_FOCUS relu à $apres au lieu de ${c.getInt("mode")}" }
            }
            "sorties" -> {
                val uids = entiers(c.getJSONArray("uids"))
                if (uids.isEmpty()) {
                    routage.arreter()
                    concurrentes = emptyList()
                } else if (routage.exception(sortie(c.getInt("sortie")), uids) || concurrentes.isNotEmpty()) {
                    // Une capture arrivée après la règle ne la gêne pas : inutile de recompter à chaque fois.
                    concurrentes = capturesDevant(commande("dumpsys", "media.audio_policy"))
                }
                r.put("concurrentes", concurrentes.size)
                if (concurrentes.isNotEmpty()) auteursGenants().keys.firstOrNull()?.let { r.put("genant", it) }
            }
            "liberer" -> {
                val genants = auteursGenants()
                check(genants.isNotEmpty()) { "auteur de la capture introuvable" }
                // Même compte que nous : le noyau l'autorise, et Android retire ses captures à sa mort.
                genants.values.flatten().forEach { Process.killProcess(it) }
                r.put("arretes", JSONArray(genants.keys))
            }
            "sortie_uid" -> avecConcurrence(r) { routage.parUid(regles(c)) }
            "sortie_affinite" -> avecConcurrence(r) { routage.parAffinite(regles(c), sortie(c.getInt("defaut"))) }
            "sortie_capture" -> avecConcurrence(r) { regles(c).single().let { (uid, s) -> routage.parCapture(uid, s) } }
            "sortie_fin" -> routage.arreter()
            "relais" -> r.put("relais", routage.etatRelais() ?: JSONObject.NULL)
            "journal_shizuku" -> r.put("journal", commande("logcat", "-d", "-v", "tag", "-s", "ShizukuServiceStarter:W").trim().takeLast(1500))
            "tout_annuler" -> toutAnnuler()
            else -> throw IllegalArgumentException("commande inconnue : $nom")
        }
    }

    /** Applis qui jouent un son de contenu : ni notification, ni alarme, ni voix d'appel. */
    private fun enLecture(r: JSONObject) {
        val applis = JSONArray()
        Lecteur.tous(audio)
            .filter { it.enLecture && it.uid >= Process.FIRST_APPLICATION_UID && it.usage in USAGES_CONTENU }
            .map { it.uid }.distinct()
            .forEach { uid ->
                applis.put(JSONObject().put("uid", uid).put("paquets", JSONArray(contexte.packageManager.getPackagesForUid(uid)?.toList().orEmpty())))
            }
        r.put("applis", applis)
    }

    /** Paquet vers processus des applis dont la capture passe devant nous, comme OpenDesk (qui passe aussi par Shizuku). */
    private fun auteursGenants(): Map<String, List<Int>> = auteurs(concurrentes, commande("dumpsys", "audio"), Process.myUid())
        .filter { it != Process.myPid() }
        .mapNotNull { pid ->
            val nom = runCatching { File("/proc/$pid/cmdline").readText().substringBefore('\u0000') }.getOrDefault("")
            // Un service lancé par Shizuku s'appelle « paquet:suffixe ». Tout le reste (serveur, adb) est intouchable.
            if (':' in nom) nom.substringBefore(':') to pid else null
        }
        .groupBy({ it.first }, { it.second })

    private fun volumesVoulus(c: JSONObject): Map<Int, Float> {
        val t = c.getJSONArray("applis")
        return (0 until t.length()).associate { i -> t.getJSONObject(i).let { it.getInt("uid") to it.getDouble("volume").toFloat() } }
    }

    private fun entiers(t: JSONArray?): Set<Int> = t?.let { (0 until it.length()).mapTo(HashSet(), it::getInt) }.orEmpty()

    /** Pose une règle de sortie, en signalant les captures d'autres applis qui l'empêcheraient d'agir. */
    private fun avecConcurrence(r: JSONObject, poser: () -> Unit) {
        routage.arreter()
        r.put("concurrentes", capturesDevant(commande("dumpsys", "media.audio_policy")).size)
        poser()
    }

    private fun regles(c: JSONObject): List<Pair<Int, AudioDeviceInfo>> {
        val t = c.getJSONArray("regles")
        return (0 until t.length()).map { i -> t.getJSONObject(i).let { it.getInt("uid") to sortie(it.getInt("sortie")) } }
    }

    private fun sortie(id: Int): AudioDeviceInfo = routage.sorties().firstOrNull { it.id == id }
        ?: throw IllegalStateException("sortie $id absente (débranchée ?)")

    private fun etat(r: JSONObject) {
        r.put("uid", Process.myUid())
            .put("android", Build.VERSION.RELEASE).put("sdk", Build.VERSION.SDK_INT)
            .put("modele", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("version", Build.DISPLAY)
            .put("correctif", Build.VERSION.SECURITY_PATCH)
        val droits = JSONObject()
        DROITS.forEach { droits.put(it, contexte.checkPermission("android.permission.$it", Process.myPid(), Process.myUid()) == PackageManager.PERMISSION_GRANTED) }
        r.put("droits", droits)
        r.put("multiFocus", runCatching { focus.multiActif() }.getOrElse { JSONObject.NULL })
        r.put("isolementConnu", focus.isolementConnu())
        val sorties = JSONArray()
        routage.sorties().forEach {
            sorties.put(JSONObject().put("id", it.id).put("type", it.type).put("nom", nomSortie(it)).put("produit", it.productName))
        }
        r.put("sorties", sorties)
    }

    private fun releve(c: JSONObject, r: JSONObject) = synchronized(verrou) {
        erreurSurveillance?.let { r.put("erreurSurveillance", it) }
        volumes.derniereErreur()?.let { r.put("erreurVolume", it) }
        arbitre.erreur?.let { r.put("erreurFocus", it) }
        val applis = JSONArray()
        surveillance.uidsVus().forEach { uid ->
            applis.put(
                JSONObject().put("uid", uid).put("sorties", JSONObject(surveillance.dureesParSortie(uid)))
                    .put("paquets", JSONArray(contexte.packageManager.getPackagesForUid(uid)?.toList().orEmpty())),
            )
        }
        r.put("applis", applis)
        r.put("canaux", canaux.orEmpty())
        r.put("muets", JSONObject().also { m -> raisonsMuet.forEach { (uid, raisons) -> m.put("$uid", raisons) } })
        if (c.has("a") && c.has("b")) {
            val a = c.getInt("a")
            val b = c.getInt("b")
            r.put("ensembleMs", surveillance.ensembleMs(a, b))
            if (c.has("sortieA")) {
                r.put("separesMs", surveillance.separesMs(a, c.getString("sortieA"), b, c.getString("sortieB")))
            }
        }
    }

    /** Volumes, sorties et isolement. Le multi-focus et l'appop, durables, sont rendus par l'appli. */
    fun toutAnnuler() {
        val erreurs = listOf(routage::arreter, systeme::rendreSortie, arbitre::arreter, focus::finIsolement, volumes::toutRemettre)
            .mapNotNull { runCatching { it() }.exceptionOrNull() }
        erreurs.firstOrNull()?.let { throw it }
    }

    fun finir(): Nothing {
        releves = null
        runCatching { toutAnnuler() }
        exitProcess(0)
    }

    /** Lignes du journal d'Android liées à l'échec ; les adresses Bluetooth sont masquées. */
    private fun journal(depuisMs: Long): List<String> = runCatching {
        val depuis = "%d.%03d".format(depuisMs / 1000, depuisMs % 1000)
        commande("logcat", "-d", "-v", "tag", "-T", depuis).lines()
            .filter { ligne -> JOURNAL_AUDIO.containsMatchIn(ligne) && "\tat " !in ligne }
            .map { ADRESSE.replace(it, "XX:XX:XX:XX:$1") }
            .takeLast(12)
    }.getOrDefault(emptyList())

    private companion object {
        const val PAS_MS = 400L
        val USAGES_CONTENU = setOf(AudioAttributes.USAGE_UNKNOWN, AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_GAME, AudioAttributes.USAGE_ASSISTANT)
        const val AVANT_CANAUX_MS = 1_500L
val JOURNAL_AUDIO = Regex("^[WEF]/((Audio|APM|AS\\.|MediaFocus)[^:]*:|Binder *: .*Exception)")
        val ADRESSE = Regex("(?:[0-9A-Fa-f]{2}:){4}([0-9A-Fa-f]{2}:[0-9A-Fa-f]{2})")
        val DROITS = listOf(
            "MODIFY_AUDIO_ROUTING", "MODIFY_AUDIO_SETTINGS_PRIVILEGED", "MEDIA_CONTENT_CONTROL",
            "MANAGE_APP_OPS_MODES", "RECORD_AUDIO", "BLUETOOTH_CONNECT",
        )
    }
}
