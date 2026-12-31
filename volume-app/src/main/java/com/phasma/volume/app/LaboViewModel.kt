package com.phasma.volume.app

import android.app.Application
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.volume.diagnostic.Constat
import com.phasma.volume.diagnostic.Resultat
import com.phasma.volume.diagnostic.constatDuree
import com.phasma.volume.diagnostic.raisonsMuet
import com.phasma.volume.diagnostic.redigerRapport
import com.phasma.volume.lien.ConnexionShizuku
import com.phasma.volume.lien.EtatShizuku
import com.phasma.volume.lien.Lien
import com.phasma.volume.lien.Reponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class Appli(val uid: Int, val paquet: String, val nom: String)

data class EtatLabo(
    val shizuku: EtatShizuku = EtatShizuku.PAS_LANCE,
    val lien: String? = null,
    val erreurLien: String? = null,
    val occupe: Boolean = false,
    val telephone: List<String> = emptyList(),
    val applis: List<Appli> = emptyList(),
    val a: Appli? = null,
    val b: Appli? = null,
    /** Essai lancé, en attente de « Vérifier ». */
    val enCours: Essai? = null,
    val methodeEnsemble: Essai? = null,
    val resultats: Map<Essai, Resultat> = emptyMap(),
    val message: String? = null,
    val sonDeTest: String = "arrêté",
)

class LaboViewModel(application: Application) : AndroidViewModel(application) {
    private val connexion = ConnexionShizuku(application)
    private val memoire = Memoire(application)
    private val son = SonDeTest(application) { e -> _etat.update { it.copy(sonDeTest = e) } }
    private val audio = application.getSystemService(AudioManager::class.java)
    private val verrou = Mutex()
    @Volatile private var lien: Lien? = null

    private val _etat = MutableStateFlow(EtatLabo(resultats = memoire.resultats))
    val etat: StateFlow<EtatLabo> = _etat

    private val suivi = connexion.suivre(::rafraichir, ::surPerte)

    init {
        rafraichir()
        viewModelScope.launch {
            InstallationShizuku.resultat.filterNotNull().collect {
                InstallationShizuku.lu()
                dire(it)
                rafraichir()
            }
        }
    }

    fun installerShizuku() = travail { InstallationShizuku.installer(getApplication()) }

    override fun onCleared() {
        suivi.close()
        son.arreter()
        lien?.fermer()
    }

    /** À chaque retour dans l'appli : état de Shizuku, connexion si possible, applis entendues. */
    fun rafraichir() = travail {
        _etat.update { it.copy(shizuku = connexion.etat()) }
        if (_etat.value.shizuku == EtatShizuku.PAS_LANCE) connexion.reclamer()
        if (lien == null && _etat.value.shizuku == EtatShizuku.PRET) connecter()
        if (lien != null) relireApplis(commande("surveillance"))
    }

    fun autoriser() {
        runCatching { connexion.demanderAutorisation() }
            .onFailure { e -> _etat.update { it.copy(message = "Shizuku : ${e.message}") } }
    }

    fun choisirA(a: Appli) = _etat.update { it.copy(a = a, b = it.b.takeIf { b -> b?.uid != a.uid }) }
    fun choisirB(b: Appli) = _etat.update { it.copy(b = b, a = it.a.takeIf { a -> a?.uid != b.uid }) }

    fun jouerSonDeTest() = son.jouer(440)
    fun arreterSonDeTest() = son.arreter()
    fun messageLu() = _etat.update { it.copy(message = null) }

    fun repondre(essai: Essai, entendu: Boolean) {
        _etat.value.resultats[essai]?.let { noter(essai, it.copy(entendu = entendu)) }
        // La baisse à 20 % n'a plus de raison d'être une fois la réponse donnée.
        if (essai == Essai.VOLUME) travail { commande("volumes_fin") }
    }

    fun lancer(essai: Essai) = travail {
        val e = _etat.value
        if (!essai.materiel && (e.a == null || (essai != Essai.VOLUME && e.b == null))) {
            return@travail dire("Choisis d'abord tes applis, plus haut.")
        }
        when (essai) {
            Essai.VOLUME -> essaiVolume(e.a!!)
            Essai.MATERIEL, Essai.MATERIEL_VOIX -> essaiMateriel(essai)
            else -> demarrer(essai, e.a!!, e.b!!)
        }
    }

    fun verifier(essai: Essai) = travail { conclure(essai) }

    /** Le bouton exigé : tout rendre, et dire franchement ce qui n'a pas pu l'être. */
    fun toutRemettre() = travail {
        val restes = remettre()
        _etat.update { it.copy(enCours = null, methodeEnsemble = null) }
        dire(if (restes.isEmpty()) "Tout est remis par défaut." else "Pas tout remis : ${restes.joinToString(" ; ")}")
    }

    fun rapport(): String {
        val e = _etat.value
        val entete = e.telephone + listOfNotNull(
            "accès : ${e.lien ?: e.erreurLien ?: "aucun (${e.shizuku})"}",
            connexion.echecUserService?.let { "UserService en échec : $it" },
            e.a?.let { "A = ${it.nom} (${it.paquet})" },
            e.b?.let { "B = ${it.nom} (${it.paquet})" },
        )
        return redigerRapport(entete, Essai.entries.map { it.titre to e.resultats[it] })
    }

    // --- Essais

    private suspend fun essaiVolume(a: Appli) {
        fun JSONObject.actifs() = getJSONArray("lecteurs").objets().filter { it.getInt("uid") == a.uid && it.getInt("etat") == 2 }
        val avant = commande("lecteurs")
        if (avant.ok && avant.json.actifs().isEmpty()) return dire("${a.nom} ne joue pas en ce moment : lance un morceau, puis reviens.")
        val coupe = commande("volume", "uid" to a.uid, "volume" to 0.0)
        if (!coupe.ok) return noter(Essai.VOLUME, coupe.enEchec("setVolume refusé"))
        delay(1_200)
        val muets = commande("lecteurs")
        val baisse = commande("volume", "uid" to a.uid, "volume" to 0.2)
        noter(
            Essai.VOLUME,
            if (!muets.ok) muets.enEchec("lecture des lecteurs impossible")
            else if (!baisse.ok) baisse.enEchec("retour à 20 % refusé")
            else {
                val actifs = muets.json.actifs()
                val detail = "${coupe.json.getInt("touches")} lecteur(s) réglé(s) ; à 0 %, "
                when {
                    actifs.isEmpty() -> Resultat(Constat.INDETERMINE, detail + "l'appli ne jouait plus")
                    actifs.any { it.isNull("muetPar") } -> Resultat(Constat.INDETERMINE, detail + "cette version d'Android ne dit pas si le lecteur est muet")
                    actifs.all { it.getInt("muetPar") and MUET_PAR_VOLUME != 0 } -> Resultat(Constat.REUSSI, detail + "Android confirme que le lecteur est muet")
                    else -> Resultat(Constat.ECHEC, detail + "Android voit toujours le lecteur audible (muetPar = ${actifs.map { it.getInt("muetPar") }})")
                }
            },
        )
    }

    private suspend fun essaiMateriel(essai: Essai) {
        son.arreter()
        val hp = sortie(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        val bt = bluetooth()
        if (hp == null || bt == null) return dire("Aucune enceinte Bluetooth connectée pour le son.")
        val r = runCatching { withContext(Dispatchers.IO) { SondeMaterielle.jouer(hp, bt, voix = essai == Essai.MATERIEL_VOIX, dureeMs = 5_000) } }
        noter(
            essai,
            r.fold(
                { Resultat(if (it.reussi) Constat.REUSSI else Constat.ECHEC, it.detail) },
                { Resultat(Constat.ECHEC, "sonde interrompue", "${it.javaClass.simpleName}: ${it.message}") },
            ),
        )
    }

    private suspend fun demarrer(essai: Essai, a: Appli, b: Appli) {
        val r = when (essai.groupe) {
            Groupe.ENSEMBLE -> {
                val restes = remettre()
                if (restes.isNotEmpty()) return dire("Remise à zéro incomplète : ${restes.joinToString(" ; ")}")
                activerEnsemble(essai, b)
            }
            else -> {
                val hp = sortie(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
                val bt = bluetooth()
                if (hp == null || bt == null) return dire("Aucune enceinte Bluetooth connectée pour le son.")
                if (_etat.value.methodeEnsemble == null) {
                    return dire("Lance d'abord l'arbitre du focus (partie 2) : sans lui, ${a.nom} et ${b.nom} se coupent.")
                }
                activerSortie(essai, a, b, hp, bt)
            }
        }
        if (essai.groupe == Groupe.ENSEMBLE) _etat.update { it.copy(methodeEnsemble = essai.takeIf { r.ok }) }
        if (!r.ok) {
            _etat.update { it.copy(enCours = null) }
            return noter(essai, r.enEchec("Android a refusé la méthode"))
        }
        val concurrentes = r.json.optInt("concurrentes")
        if (concurrentes > 0) {
            commande("sortie_fin")
            _etat.update { it.copy(enCours = null) }
            return noter(
                essai,
                Resultat(
                    Constat.INDETERMINE,
                    "essai impossible : $concurrentes capture(s) audio d'une autre appli passent avant la règle. Redémarre le téléphone pour les effacer, puis relance Shizuku.",
                ),
            )
        }
        commande("surveillance_debut")
        _etat.update { it.copy(enCours = essai, resultats = it.resultats - essai) }
        dire("C'est actif. Va lancer ${a.nom} puis ${b.nom}, écoute 10 secondes, puis reviens toucher Vérifier.")
    }

    private suspend fun activerEnsemble(essai: Essai, b: Appli): Reponse = when (essai) {
        Essai.FOCUS_ARBITRE -> commande("focus_arbitre")
        Essai.FOCUS_ISOLE -> commande("focus_isoler", "uid" to b.uid)
        Essai.FOCUS_MULTI -> {
            memoire.multiAllume = true
            commande("focus_multi", "actif" to true).also {
                // Déjà allumé avant nous : ce n'est pas à nous de l'éteindre.
                if (it.json.optBoolean("avant")) memoire.multiAllume = false
            }
        }
        Essai.FOCUS_APPOP -> {
            val r = commande("appop", "uid" to b.uid, "paquet" to b.paquet, "mode" to APPOP_IGNORE)
            if (r.json.has("avant")) {
                memoire.appops = memoire.appops.filter { it.paquet != b.paquet } + Memoire.Appop(b.uid, b.paquet, r.json.getInt("avant"))
            }
            r
        }
        else -> error(essai)
    }

    private suspend fun activerSortie(essai: Essai, a: Appli, b: Appli, hp: AudioDeviceInfo, bt: AudioDeviceInfo): Reponse {
        fun regle(x: Appli, s: AudioDeviceInfo) = JSONObject().put("uid", x.uid).put("sortie", s.id)
        val deux = JSONArray(listOf(regle(a, bt), regle(b, hp)))
        val exception = JSONArray(listOf(regle(b, hp)))
        return when (essai) {
            Essai.SORTIE_EXCEPTION -> commande("sortie_uid", "regles" to exception)
            Essai.SORTIE_DEUX_REGLES -> commande("sortie_uid", "regles" to deux)
            Essai.SORTIE_AFFINITE -> commande("sortie_affinite", "regles" to deux, "defaut" to bt.id)
            Essai.SORTIE_CAPTURE -> commande("sortie_capture", "regles" to exception)
            else -> error(essai)
        }
    }

    private suspend fun conclure(essai: Essai) {
        val e = _etat.value
        val a = e.a ?: return
        val b = e.b ?: return
        val capture = essai == Essai.SORTIE_CAPTURE
        val sortieA = commande("etat").json.optJSONArray("sorties")?.objets()
            ?.firstOrNull { it.getInt("type") in TYPES_BLUETOOTH }?.getString("nom") ?: "Bluetooth"
        val sortieB = if (capture) "capture interne" else "haut-parleur"
        val r = commande("surveillance", "a" to a.uid, "b" to b.uid, "sortieA" to sortieA, "sortieB" to sortieB)
        if (!r.ok) return noter(essai, r.enEchec("surveillance impossible"))
        val relais = if (capture) commande("relais").json.optString("relais") else null
        relireApplis(r)
        val detail = listOf(a, b).joinToString(" ; ") { x ->
            val sorties = r.json.getJSONArray("applis").objets().firstOrNull { it.getInt("uid") == x.uid }?.getJSONObject("sorties")
            val muet = r.json.optJSONObject("muets")?.optInt("${x.uid}") ?: 0
            "${x.nom} : " + (sorties?.keys()?.asSequence()?.joinToString { "$it ${enSecondes(sorties.getLong(it))}" } ?: "aucun son") +
                if (muet != 0) " (rendue muette par moments : ${raisonsMuet(muet)})" else ""
        }
        val ensemble = r.json.getLong("ensembleMs")
        val erreurs = listOf("erreurSurveillance", "erreurVolume", "erreurFocus").mapNotNull { r.json.optString(it).ifEmpty { null } }
        val constat = when {
            essai.groupe == Groupe.ENSEMBLE -> constatDuree(ensemble)
            // Sans les deux sons à la fois, on ne peut rien conclure sur les sorties.
            constatDuree(ensemble) != Constat.REUSSI -> Constat.INDETERMINE
            capture && relais?.contains("sortie réelle : haut-parleur") != true -> Constat.ECHEC
            else -> constatDuree(r.json.getLong("separesMs"))
        }
        noter(
            essai,
            Resultat(
                constat,
                "ensemble ${enSecondes(ensemble)}" +
                    (if (essai.groupe == Groupe.SORTIES) ", séparées ${enSecondes(r.json.getLong("separesMs"))}" else "") +
                    " ; $detail" + (relais?.let { " ; relais : $it" } ?: "") +
                    r.json.optString("canaux").let { if (it.isEmpty()) "" else " ; canaux : $it" },
                erreurs.joinToString(" ; ").ifEmpty { null },
            ),
        )
        if (essai.groupe == Groupe.SORTIES) commande("sortie_fin")
        _etat.update { it.copy(enCours = null) }
    }

    // --- Remise par défaut

    /** Renvoie ce qui n'a pas pu être remis ; la mémoire garde ces réglages pour réessayer. */
    private suspend fun remettre(): List<String> {
        val restes = mutableListOf<String>()
        commande("tout_annuler").erreur?.let { restes += "volumes et sorties ($it)" }
        if (memoire.multiAllume) {
            val r = commande("focus_multi", "actif" to false)
            if (r.ok) memoire.multiAllume = false else restes += "multi-focus (${r.erreur}) ; un redémarrage l'éteint"
        }
        memoire.appops = memoire.appops.filterNot { op ->
            val r = commande("appop", "uid" to op.uid, "paquet" to op.paquet, "mode" to op.avant)
            // L'appli a pu être désinstallée : il n'y a alors plus rien à rendre.
            val disparue = runCatching { getApplication<Application>().packageManager.getPackageUid(op.paquet, 0) }.getOrNull() != op.uid
            if (!r.ok && !disparue) restes += "focus de ${op.paquet} (${r.erreur})"
            r.ok || disparue
        }
        return restes
    }

    // --- Connexion et outils

    private suspend fun connecter() {
        try {
            val nouveau = withContext(Dispatchers.IO) { connexion.connecter(::surPerte) }
            lien = nouveau
            commande("surveillance_debut")
            val etat = commande("etat")
            val j = etat.json
            val droits = j.optJSONObject("droits")
            val manquants = droits?.keys()?.asSequence()?.filterNot(droits::getBoolean)?.toList().orEmpty()
            _etat.update {
                it.copy(
                    lien = nouveau.nom,
                    erreurLien = etat.erreur,
                    telephone = if (!etat.ok) emptyList() else listOf(
                        j.getString("modele"),
                        "Android ${j.getString("android")} (SDK ${j.getInt("sdk")}), correctif ${j.getString("correctif")}",
                        "version : ${j.getString("version")}",
                        "Shizuku : ${connexion.description()}",
                        "droits : " + if (manquants.isEmpty()) "tous présents" else "manquants ${manquants.joinToString()}",
                    ),
                )
            }
            if (connexion.echecUserService != null) {
                commande("journal_shizuku").json.optString("journal").ifEmpty { null }?.let { l ->
                    _etat.update { it.copy(telephone = it.telephone + "journal de Shizuku : ${l.replace('\n', ' ')}") }
                }
            }
        } catch (e: Exception) {
            lien = null
            _etat.update { it.copy(lien = null, erreurLien = "${e.javaClass.simpleName}: ${e.message}") }
        }
    }

    private fun surPerte() {
        lien = null
        _etat.update {
            it.copy(
                lien = null, enCours = null, methodeEnsemble = null, shizuku = connexion.etat(),
                erreurLien = "Shizuku s'est arrêté : relance-le, puis reviens ici.",
            )
        }
    }

    private fun relireApplis(r: Reponse) {
        val pm = getApplication<Application>().packageManager
        val vues = r.json.optJSONArray("applis")?.objets().orEmpty().mapNotNull { o ->
            val paquet = o.getJSONArray("paquets").optString(0).ifEmpty { return@mapNotNull null }
            val nom = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(paquet, 0)).toString() }.getOrDefault(paquet)
            Appli(o.getInt("uid"), paquet, nom)
        }
        _etat.update { e -> e.copy(applis = (e.applis + vues).distinctBy { it.uid }) }
    }

    private suspend fun commande(nom: String, vararg args: Pair<String, Any>): Reponse = withContext(Dispatchers.IO) {
        val c = JSONObject().put("cmd", nom)
        args.forEach { (cle, v) -> c.put(cle, v) }
        lien?.executer(c) ?: Reponse.echec("pas de connexion à Shizuku")
    }

    private fun travail(action: suspend () -> Unit) {
        viewModelScope.launch {
            verrou.withLock {
                _etat.update { it.copy(occupe = true) }
                try {
                    action()
                } catch (e: Exception) {
                    dire("${e.javaClass.simpleName}: ${e.message}")
                } finally {
                    _etat.update { it.copy(occupe = false) }
                }
            }
        }
    }

    private fun noter(essai: Essai, r: Resultat) {
        _etat.update { it.copy(resultats = it.resultats + (essai to r)) }
        memoire.resultats = _etat.value.resultats
    }

    private fun dire(texte: String) = _etat.update { it.copy(message = texte) }

    private fun sortie(type: Int) = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == type }
    private fun bluetooth() = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type in TYPES_BLUETOOTH }

    private fun Reponse.enEchec(detail: String) = Resultat(Constat.ECHEC, detail, erreur, journal)

    private companion object {
        const val MUET_PAR_VOLUME = 1 shl 4
        const val APPOP_IGNORE = 1

        /** A2DP, puis Bluetooth LE (casque, enceinte). */
        val TYPES_BLUETOOTH = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26, 27)
    }
}

private fun JSONArray.objets(): List<JSONObject> = (0 until length()).map(::getJSONObject)

private fun enSecondes(ms: Long) = "%.1f s".format(java.util.Locale.FRANCE, ms / 1000.0)
