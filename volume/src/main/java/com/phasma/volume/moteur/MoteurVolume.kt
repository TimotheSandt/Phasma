package com.phasma.volume.moteur

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.graphics.drawable.toBitmap
import com.phasma.volume.diagnostic.GenreSortie
import com.phasma.volume.diagnostic.SortieDispo
import com.phasma.volume.diagnostic.planifierSorties
import com.phasma.volume.lien.ConnexionShizuku
import com.phasma.volume.lien.EtatShizuku
import com.phasma.volume.lien.Lien
import com.phasma.volume.lien.Reponse
import com.phasma.volume.style.StylePanneau
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/** Une appli à montrer dans le panneau. */
data class AppliSon(val uid: Int, val paquet: String, val nom: String, val icone: Bitmap?)

data class EtatVolume(
    val shizuku: EtatShizuku = EtatShizuku.PAS_LANCE,
    val connecte: Boolean = false,
    val general: Int = 0,
    val generalMax: Int = 15,
    /** Applis qui jouent en ce moment. */
    val applis: List<AppliSon> = emptyList(),
    val reglages: ReglagesVolume = ReglagesVolume(),
    /** Sorties branchées ; un choix n'a de sens qu'à partir de deux. */
    val sorties: List<SortieDispo> = emptyList(),
    /** Pourquoi un choix de sortie n'est pas respecté, en une phrase. */
    val avisSorties: String? = null,
    val style: StylePanneau = StylePanneau(),
    val erreur: String? = null,
)

/**
 * Cœur partagé par PHASMA et l'appli seule : garde la connexion au service shell, mémorise les
 * réglages et les réapplique. Au repos, rien ne tourne : tout part d'un événement d'Android
 * (nouveau lecteur, touche) ou d'un geste.
 */
class MoteurVolume private constructor(private val contexte: Context) {
    private val portee = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val connexion = ConnexionShizuku(contexte)
    private val memoire = MemoireReglages(contexte)
    private val audio = contexte.getSystemService(AudioManager::class.java)
    private val verrou = Mutex()
    private val icones = HashMap<String, Pair<String, Bitmap?>>()
    @Volatile private var lien: Lien? = null
    @Volatile private var derniereRelance = -RELANCE_MS

    private val _etat = MutableStateFlow(EtatVolume(reglages = memoire.lire(), style = memoire.lireStyle()))
    val etat: StateFlow<EtatVolume> = _etat.asStateFlow()

    init {
        connexion.suivre(::rafraichir, ::surPerte)
        // Android prévient à chaque lecteur qui apparaît ou s'arrête, sans dire à qui il est :
        // c'est le signal pour demander la liste au service.
        audio.registerAudioPlaybackCallback(
            object : AudioManager.AudioPlaybackCallback() {
                override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                    // Sans connexion, un son qui démarre est aussi l'occasion de retrouver Shizuku.
                    if (listeVisible || lien == null) rafraichir()
                }
            },
            Handler(Looper.getMainLooper()),
        )
        audio.registerAudioDeviceCallback(
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(ajoutees: Array<out AudioDeviceInfo>?) = surSorties()
                override fun onAudioDevicesRemoved(retirees: Array<out AudioDeviceInfo>?) = surSorties()
            },
            Handler(Looper.getMainLooper()),
        )
        relireGeneral()
        rafraichir()
    }

    /** Pareil pour l'écran de réglages, que le panneau peut recouvrir puis quitter. */
    @Volatile var reglagesOuverts = false
        set(v) {
            field = v
            if (v) rafraichir()
        }

    private val listeVisible get() = panneauOuvert || reglagesOuverts

    /** Vrai tant que le panneau est affiché : la liste n'est tenue à jour que quand on la voit. */
    @Volatile var panneauOuvert = false
        set(v) {
            field = v
            if (v) rafraichir()
        }

    fun rafraichir() = travail {
        val shizuku = connexion.etat()
        _etat.update { it.copy(shizuku = shizuku) }
        if (shizuku == EtatShizuku.PAS_LANCE) connexion.reclamer()
        if (lien == null && shizuku == EtatShizuku.PRET) connecter() else envoyerSorties()
        relireGeneral()
        if (listeVisible && lien != null) relireApplis()
    }

    fun autoriser() {
        runCatching { connexion.demanderAutorisation() }.onFailure { e -> _etat.update { it.copy(erreur = e.message) } }
    }

    // --- Volume général

    fun relireGeneral() = _etat.update {
        it.copy(general = audio.getStreamVolume(FLUX), generalMax = audio.getStreamMaxVolume(FLUX))
    }

    /** Un cran de plus ou de moins. Renvoie faux si Android a refusé : il faut alors le laisser faire. */
    fun cran(sens: Int): Boolean = changerGeneral((audio.getStreamVolume(FLUX) + sens))

    fun changerGeneral(index: Int): Boolean {
        val voulu = index.coerceIn(0, audio.getStreamMaxVolume(FLUX))
        val avant = audio.getStreamVolume(FLUX)
        if (voulu == avant) return true
        val refuse = runCatching { audio.setStreamVolume(FLUX, voulu, 0) }.isFailure || audio.getStreamVolume(FLUX) == avant
        val service = lien
        if (refuse && service != null) {
            // Android 17 peut ignorer une appli en arrière-plan ; le compte shell, lui, passe.
            travail {
                executer("general", "index" to voulu)
                relireGeneral()
            }
            _etat.update { it.copy(general = voulu) }
            return true
        }
        relireGeneral()
        return !refuse
    }

    // --- Réglages par appli

    fun regler(paquet: String, changement: (ReglageAppli) -> ReglageAppli) {
        val avant = _etat.value.reglages.pour(paquet)
        val apres = changement(avant)
        enregistrer { it.avec(paquet, apres) }
        travail {
            if (apres.volumeEffectif != avant.volumeEffectif) envoyerVolumes()
            if (apres.exclusive != avant.exclusive) envoyerFocus()
            if (apres.sortie != avant.sortie) envoyerSorties()
        }
    }

    fun changerStyle(changement: (StylePanneau) -> StylePanneau) {
        _etat.update { it.copy(style = changement(it.style).borne()) }
        memoire.ecrireStyle(_etat.value.style)
    }

    /** Posé par le service d'accessibilité : montre le vrai panneau, avec le style en cours. */
    @Volatile var surApercu: (() -> Unit)? = null

    fun activerPanneau(actif: Boolean) = enregistrer { it.copy(panneauActif = actif) }

    fun activerSonsSimultanes(actif: Boolean) {
        enregistrer { it.copy(sonsSimultanes = actif) }
        travail { envoyerFocus() }
    }

    /** Annule tout : volumes, sorties et focus rendus à Android, réglages oubliés. */
    fun toutRemettre(surFin: (String) -> Unit) {
        val panneau = _etat.value.reglages.panneauActif
        enregistrer { ReglagesVolume(panneauActif = panneau) }
        travail {
            val r = if (lien == null) null else executer("tout_annuler")
            surFin(
                when {
                    r == null -> "Réglages effacés. Sans Shizuku, rien d'autre n'était modifié."
                    r.ok -> "Tout est remis par défaut.".also { _etat.update { e -> e.copy(avisSorties = null) } }
                    else -> "Réglages effacés, mais Android a répondu : ${r.erreur}"
                },
            )
        }
    }

    private fun enregistrer(changement: (ReglagesVolume) -> ReglagesVolume) {
        _etat.update { it.copy(reglages = changement(it.reglages)) }
        memoire.ecrire(_etat.value.reglages)
    }

    // --- Service shell

    private fun connecter() {
        try {
            lien = connexion.connecter(::surPerte)
            _etat.update { it.copy(connecte = true, erreur = null) }
            envoyerVolumes()
            envoyerFocus()
            envoyerSorties()
        } catch (e: Exception) {
            lien = null
            _etat.update { it.copy(connecte = false, erreur = "${e.javaClass.simpleName}: ${e.message}") }
        }
    }

    private fun surPerte() {
        lien = null
        _etat.update { it.copy(connecte = false, applis = emptyList(), shizuku = connexion.etat()) }
        // Service arrêté alors que Shizuku tourne encore : on le relance, sans insister s'il retombe.
        val maintenant = SystemClock.elapsedRealtime()
        if (_etat.value.shizuku == EtatShizuku.PRET && maintenant - derniereRelance > RELANCE_MS) {
            derniereRelance = maintenant
            rafraichir()
        }
    }

    private fun envoyerVolumes() {
        val t = JSONArray()
        _etat.value.reglages.applis.forEach { (paquet, r) ->
            uid(paquet)?.let { t.put(JSONObject().put("uid", it).put("volume", r.volumeEffectif.toDouble())) }
        }
        executer("volumes", "applis" to t)
    }

    private fun envoyerFocus() {
        val r = _etat.value.reglages
        if (!r.sonsSimultanes) {
            executer("focus_arbitre_fin")
            return
        }
        val exclusives = JSONArray()
        r.applis.filterValues { it.exclusive }.keys.forEach { p -> uid(p)?.let(exclusives::put) }
        executer("focus_arbitre", "exclusives" to exclusives)
    }

    // --- Sorties

    private fun surSorties() = travail {
        relireGeneral()
        envoyerSorties()
    }

    private fun sortiesBranchees(): List<SortieDispo> = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .mapNotNull { d -> genre(d.type)?.let { SortieDispo(d.id, it, if (it == GenreSortie.TELEPHONE) "Téléphone" else d.productName.toString()) } }
        .distinctBy { it.genre }
        .sortedBy { it.genre }

    /** Où va la musique sans règle de notre part. */
    private fun sortieHabituelle(branchees: List<SortieDispo>): GenreSortie {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val musique = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
            audio.getAudioDevicesForAttributes(musique).firstNotNullOfOrNull { genre(it.type) }?.let { return it }
        }
        return ORDRE_ANDROID.firstOrNull { g -> branchees.any { it.genre == g } } ?: GenreSortie.TELEPHONE
    }

    private fun envoyerSorties() {
        val branchees = sortiesBranchees()
        val voulues = _etat.value.reglages.applis.mapNotNull { (paquet, r) -> r.sortie?.let { s -> uid(paquet)?.to(s) } }.toMap()
        val plan = planifierSorties(voulues, branchees, sortieHabituelle(branchees))
        val r = lien?.let {
            executer("sorties", "uids" to JSONArray(plan.uids), "sortie" to (plan.sortie?.id ?: 0))
        }
        val avis = when {
            r == null || plan.sortie == null -> null
            !r.ok -> "Android a refusé la sortie choisie : ${r.erreur}"
            r.json.optInt("concurrentes") > 0 ->
                "Une autre appli capture le son du téléphone et peut bloquer le choix de sortie. Si c'est le cas, ferme-la ou redémarre le téléphone."
            plan.refuses.isNotEmpty() -> "Une seule sortie en plus de l'habituelle à la fois : ${plan.sortie.nom} est utilisée."
            else -> null
        }
        _etat.update { it.copy(sorties = branchees, avisSorties = avis) }
    }

    private fun relireApplis() {
        val r = executer("en_lecture")
        if (!r.ok) return
        val t = r.json.getJSONArray("applis")
        val vues = (0 until t.length()).mapNotNull { i ->
            val o = t.getJSONObject(i)
            val paquet = o.getJSONArray("paquets").optString(0).ifEmpty { return@mapNotNull null }
            val (nom, icone) = icones.getOrPut(paquet) { presenter(paquet) }
            AppliSon(o.getInt("uid"), paquet, nom, icone)
        }
        // Ordre stable : une ligne ne doit pas bouger sous le doigt.
        _etat.update { it.copy(applis = vues.sortedBy { a -> a.nom.lowercase() }) }
    }

    private fun presenter(paquet: String): Pair<String, Bitmap?> = runCatching {
        val pm = contexte.packageManager
        val info = pm.getApplicationInfo(paquet, 0)
        pm.getApplicationLabel(info).toString() to pm.getApplicationIcon(info).toBitmap(ICONE, ICONE)
    }.getOrDefault(paquet to null)

    private fun uid(paquet: String): Int? = runCatching { contexte.packageManager.getPackageUid(paquet, 0) }.getOrNull()

    private fun executer(nom: String, vararg args: Pair<String, Any>): Reponse {
        val service = lien ?: return Reponse.echec("pas de connexion à Shizuku")
        val c = JSONObject().put("cmd", nom)
        args.forEach { (cle, v) -> c.put(cle, v) }
        return service.executer(c).also { r -> if (!r.ok) _etat.update { it.copy(erreur = r.erreur) } }
    }

    private fun travail(action: () -> Unit) {
        portee.launch(Dispatchers.IO) { verrou.withLock { action() } }
    }

    companion object {
        private const val FLUX = AudioManager.STREAM_MUSIC
        private const val ICONE = 96
        private const val RELANCE_MS = 10_000L

        /** Priorité d'Android entre les sorties, avant Android 13 où il ne la dit pas. */
        private val ORDRE_ANDROID = listOf(GenreSortie.BLUETOOTH, GenreSortie.USB, GenreSortie.FILAIRE)

        private fun genre(type: Int): GenreSortie? = when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> GenreSortie.TELEPHONE
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26 /* BLE_HEADSET */, 27 /* BLE_SPEAKER */ -> GenreSortie.BLUETOOTH
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> GenreSortie.FILAIRE
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> GenreSortie.USB
            else -> null
        }

        @Volatile private var instance: MoteurVolume? = null

        /** Un seul moteur par processus : le service d'accessibilité et les écrans le partagent. */
        fun obtenir(contexte: Context): MoteurVolume = instance ?: synchronized(this) {
            instance ?: MoteurVolume(contexte.applicationContext).also { instance = it }
        }
    }
}
