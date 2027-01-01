package com.phasma.volume.moteur

import android.app.NotificationManager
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
import com.phasma.volume.style.Apparence
import com.phasma.volume.style.Cote
import com.phasma.volume.pc.LiaisonOpenDesk
import com.phasma.volume.style.StylePanneau
import com.phasma.volume.style.coteDuFabricant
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
import java.util.concurrent.ConcurrentHashMap

/** Une appli à montrer dans le panneau. */
data class AppliSon(val uid: Int, val paquet: String, val nom: String, val icone: Bitmap?)

data class EtatVolume(
    val shizuku: EtatShizuku = EtatShizuku.PAS_LANCE,
    val connecte: Boolean = false,
    val son: ReglagesSon = ReglagesSon(),
    /** Dernier réglage du son qui n'a pas pu être changé, en une phrase. */
    val avisSon: String? = null,
    /** Applis qui jouent en ce moment. */
    val applis: List<AppliSon> = emptyList(),
    val reglages: ReglagesVolume = ReglagesVolume(),
    /** Sorties branchées ; un choix n'a de sens qu'à partir de deux. */
    val sorties: List<SortieDispo> = emptyList(),
    /** Où va le son sans règle par appli. */
    val sortieGenerale: SortieDispo? = null,
    /** Pourquoi un choix de sortie n'est pas respecté, en une phrase. */
    val avisSorties: String? = null,
    /** Nom de l'appli dont la capture bloque le choix de sortie, si on sait l'arrêter. */
    val capturePar: String? = null,
    val style: StylePanneau = StylePanneau(),
    /** Style de PHASMA, absent dans l'appli seule. */
    val styleHote: Apparence? = null,
    /** Côté où le fabricant place le panneau d'Android. */
    val coteFabricant: Cote = Cote.GAUCHE,
    /** Vrai si un PC (OpenDesk) est relié et peut recevoir le son : « PC » apparaît alors dans le sélecteur de sortie. */
    val pcDisponible: Boolean = false,
    val erreur: String? = null,
) {
    val apparence: Apparence get() = style.apparence(styleHote)
    val cote: Cote get() = if (style.cote == Cote.AUTO) coteFabricant else style.cote
}

/**
 * Cœur partagé par PHASMA et l'appli seule : garde la connexion au service shell, mémorise les
 * réglages et les réapplique. Au repos, rien ne tourne : tout part d'un événement d'Android
 * (nouveau lecteur, touche) ou d'un geste.
 */
class MoteurVolume private constructor(private val contexte: Context) {
    private val portee = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val connexion = ConnexionShizuku(contexte)
    private val memoire = MemoireReglages(contexte)
    private val opendesk = LiaisonOpenDesk(contexte)
    private val audio = contexte.getSystemService(AudioManager::class.java)
    private val notifications = contexte.getSystemService(NotificationManager::class.java)
    private val verrou = Mutex()
    private val icones = HashMap<String, Pair<String, Bitmap?>>()
    @Volatile private var lien: Lien? = null
    @Volatile private var derniereRelance = -RELANCE_MS

    /** Dernier niveau demandé par flux : un curseur qui glisse n'envoie que le plus récent. */
    private val demandes = ConcurrentHashMap<Flux, Int>()

    /** Vrai quand la sortie générale vient de nous : on la rend dès qu'un appareil change. */
    private var sortieImposee = false

    private val _etat = MutableStateFlow(
        EtatVolume(reglages = memoire.lire(), style = memoire.lireStyle(), styleHote = styleHote.value, coteFabricant = coteDuFabricant(contexte)),
    )
    val etat: StateFlow<EtatVolume> = _etat.asStateFlow()

    init {
        portee.launch { styleHote.collect { hote -> _etat.update { it.copy(styleHote = hote) } } }
        portee.launch { opendesk.etat.collect(::surEtatPc) }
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
        relireNiveaux()
        rafraichir()
    }

    /** Pareil pour l'écran de réglages, que le panneau peut recouvrir puis quitter. */
    @Volatile var reglagesOuverts = false
        set(v) {
            field = v
            surVisibilite(v)
        }

    private val listeVisible get() = panneauOuvert || reglagesOuverts

    /** Vrai tant que le panneau est affiché : la liste n'est tenue à jour que quand on la voit. */
    @Volatile var panneauOuvert = false
        set(v) {
            field = v
            surVisibilite(v)
        }

    /** La liste et la liaison OpenDesk ne sont tenues à jour que quand le panneau ou les réglages sont visibles. */
    private fun surVisibilite(devientVisible: Boolean) {
        if (devientVisible) {
            rafraichir()
            opendesk.lier()
        } else if (!listeVisible) {
            opendesk.delier()
        }
    }

    fun rafraichir() = travail {
        val shizuku = connexion.etat()
        _etat.update { it.copy(shizuku = shizuku) }
        if (shizuku == EtatShizuku.PAS_LANCE) connexion.reclamer()
        if (lien == null && shizuku == EtatShizuku.PRET) connecter() else envoyerSorties()
        relireSon()
        if (listeVisible && lien != null) relireApplis()
    }

    fun autoriser() {
        runCatching { connexion.demanderAutorisation() }.onFailure { e -> _etat.update { it.copy(erreur = e.message) } }
    }

    // --- Volumes et réglages du téléphone

    private fun relireNiveaux() = _etat.update { e -> e.copy(son = e.son.copy(niveaux = Flux.entries.associateWith(::niveau))) }

    private fun niveau(flux: Flux) = Niveau(
        audio.getStreamVolume(flux.type),
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) audio.getStreamMinVolume(flux.type) else 0,
        audio.getStreamMaxVolume(flux.type),
    )

    private fun relireSon() {
        relireNiveaux()
        val r = if (listeVisible && lien != null) executer("reglages_son").takeIf { it.ok }?.json else null
        _etat.update { e ->
            e.copy(
                son = e.son.copy(
                    // Le mode public annonce « silence » pendant Ne pas déranger : celui du service est plus juste.
                    sonnerie = ModeSonnerie.depuis(r?.optInt("sonnerie", audio.ringerMode) ?: audio.ringerMode),
                    nePasDeranger = notifications.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL,
                    sousTitres = if (lien == null) null else if (r == null) e.son.sousTitres else if (r.has("sousTitres")) r.getBoolean("sousTitres") else null,
                ),
            )
        }
    }

    /** Un cran de plus ou de moins. Renvoie faux si Android a refusé : il faut alors le laisser faire. */
    fun cran(sens: Int): Boolean = changerMultimedia(audio.getStreamVolume(FLUX) + sens)

    private fun changerMultimedia(index: Int): Boolean {
        val voulu = index.coerceIn(0, audio.getStreamMaxVolume(FLUX))
        val avant = audio.getStreamVolume(FLUX)
        if (voulu == avant) return true
        val refuse = runCatching { audio.setStreamVolume(FLUX, voulu, 0) }.isFailure || audio.getStreamVolume(FLUX) == avant
        if (refuse && lien != null) {
            // Android 17 peut ignorer une appli en arrière-plan ; le compte shell, lui, passe.
            travail {
                executer("flux", "flux" to FLUX, "index" to voulu)
                relireNiveaux()
            }
            montrerNiveau(Flux.MULTIMEDIA, voulu)
            return true
        }
        relireNiveaux()
        return !refuse
    }

    private fun montrerNiveau(flux: Flux, index: Int) = _etat.update { e ->
        e.copy(son = e.son.copy(niveaux = e.son.niveaux + (flux to e.son.niveau(flux).copy(index = index))))
    }

    fun changerNiveau(flux: Flux, index: Int) {
        if (index == _etat.value.son.niveau(flux).index) return
        if (flux == Flux.MULTIMEDIA) {
            changerMultimedia(index)
            return
        }
        montrerNiveau(flux, index)
        demandes[flux] = index
        travail {
            val voulu = demandes.remove(flux) ?: return@travail
            runCatching { audio.setStreamVolume(flux.type, voulu, 0) }
            if (audio.getStreamVolume(flux.type) != voulu) {
                reglerSon("Android a refusé de changer le volume « ${flux.nom} ».") { executer("flux", "flux" to flux.type, "index" to voulu).ok }
            }
            // La sonnerie à zéro passe en vibreur : le mode change avec elle.
            if (demandes.isEmpty()) relireSon()
        }
    }

    fun changerSonnerie(mode: ModeSonnerie) = travail {
        reglerSon("Pour « ${mode.nom} », démarre Shizuku.") {
            if (lien != null) executer("sonnerie", "mode" to mode.mode).ok
            else runCatching { audio.ringerMode = mode.mode }.isSuccess && audio.ringerMode == mode.mode
        }
        relireSon()
    }

    fun changerNePasDeranger(actif: Boolean) = travail {
        reglerSon("Pour « Ne pas déranger », démarre Shizuku.") { lien != null && executer("ne_pas_deranger", "actif" to actif).ok }
        relireSon()
    }

    fun changerSousTitres(actif: Boolean) = travail {
        reglerSon("Android a refusé de changer les sous-titres.") { executer("sous_titres", "actif" to actif).ok }
        relireSon()
    }

    fun changerSortieGenerale(sortie: SortieDispo) = travail {
        reglerSon("Pour changer la sortie d'ici, démarre Shizuku.") { lien != null && imposerSortie(sortie) }
        envoyerSorties()
        relireNiveaux()
    }

    private fun imposerSortie(sortie: SortieDispo): Boolean {
        // D'abord le choix d'Android : s'il convient, rien à imposer, et il continuera de suivre les branchements.
        rendreSortie()
        if (sortieHabituelle(sortiesBranchees()) == sortie.genre) return true
        sortieImposee = executer("sortie_generale", "sortie" to sortie.id).ok
        return sortieImposee
    }

    private fun rendreSortie() {
        if (sortieImposee) executer("sortie_generale", "sortie" to 0)
        sortieImposee = false
    }

    private fun reglerSon(avis: String, action: () -> Boolean) {
        val reussi = action()
        _etat.update { it.copy(avisSon = if (reussi) null else avis) }
    }

    // --- Réglages par appli

    fun regler(paquet: String, changement: (ReglageAppli) -> ReglageAppli) {
        val avant = _etat.value.reglages.pour(paquet)
        val apres = changement(avant)
        enregistrer { it.avec(paquet, apres) }
        travail {
            if (apres.volumeEffectif != avant.volumeEffectif) envoyerVolumes()
            if (apres.exclusive != avant.exclusive) envoyerFocus()
            if (apres.versPc != avant.versPc) poussePc()
            if (apres.sortie != avant.sortie || apres.versPc != avant.versPc) envoyerSorties()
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
            sortieImposee = false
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
        // Le service rend tout en s'arrêtant.
        sortieImposee = false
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
        // Un casque qu'on branche doit prendre le son, comme d'habitude : l'ancien choix ne tient plus.
        rendreSortie()
        relireNiveaux()
        envoyerSorties()
    }

    private fun sortiesBranchees(): List<SortieDispo> = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .mapNotNull { d -> genre(d.type)?.let { SortieDispo(d.id, it, if (it == GenreSortie.TELEPHONE) "Haut-parleur" else d.productName.toString()) } }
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
        // Une appli envoyée au PC est routée par OpenDesk (règle LOOP_BACK) : PHASMA ne pose aucune règle pour elle.
        val voulues = _etat.value.reglages.applis.mapNotNull { (paquet, r) -> if (r.versPc) null else r.sortie?.let { s -> uid(paquet)?.to(s) } }.toMap()
        val habituelle = sortieHabituelle(branchees)
        val plan = planifierSorties(voulues, branchees, habituelle)
        val r = lien?.let {
            executer("sorties", "uids" to JSONArray(plan.uids), "sortie" to (plan.sortie?.id ?: 0))
        }
        val genant = r?.json?.optString("genant")?.ifEmpty { null }?.let { presenter(it).first }
        val avis = when {
            r == null || plan.sortie == null -> null
            !r.ok -> "Android a refusé la sortie choisie : ${r.erreur}"
            genant != null -> "$genant capture le son du téléphone et bloque le choix de sortie."
            r.json.optInt("concurrentes") > 0 ->
                "Une autre appli capture le son du téléphone et peut bloquer le choix de sortie. Si c'est le cas, ferme-la ou redémarre le téléphone."
            plan.refuses.isNotEmpty() -> "Une seule sortie en plus de l'habituelle à la fois : ${plan.sortie.nom} est utilisée."
            else -> null
        }
        _etat.update { it.copy(sorties = branchees, sortieGenerale = branchees.firstOrNull { s -> s.genre == habituelle }, avisSorties = avis, capturePar = genant) }
    }

    /** Arrête la capture d'une autre appli qui passe devant nos règles. Seulement à la demande. */
    fun libererSon() = travail {
        val r = executer("liberer")
        if (r.ok) Thread.sleep(APRES_LIBERATION_MS)
        envoyerSorties()
    }

    /** Envoie à OpenDesk l'ensemble des applis assignées au « PC ». */
    private fun poussePc() = opendesk.definirApplis(_etat.value.reglages.applis.filterValues { it.versPc }.keys)

    /**
     * État du PC reçu d'OpenDesk. À la (re)connexion, on adopte les applis qu'il signale déjà sur le PC
     * (pour refléter la réalité et ne pas les arrêter), puis on lui renvoie notre ensemble.
     */
    private fun surEtatPc(pc: LiaisonOpenDesk.EtatPc) {
        val etaitDisponible = _etat.value.pcDisponible
        _etat.update { it.copy(pcDisponible = pc.disponible) }
        if (!pc.disponible) return
        val inconnues = pc.applis - _etat.value.reglages.applis.filterValues { it.versPc }.keys
        if (!etaitDisponible && inconnues.isNotEmpty()) {
            enregistrer { r -> inconnues.fold(r) { acc, p -> acc.avec(p, acc.pour(p).copy(versPc = true, sortie = null)) } }
            travail { poussePc() }
        }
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

        /** Le temps qu'Android retire les captures du processus arrêté. */
        private const val APRES_LIBERATION_MS = 500L

        /** Priorité d'Android entre les sorties, avant Android 13 où il ne la dit pas. */
        private val ORDRE_ANDROID = listOf(GenreSortie.BLUETOOTH, GenreSortie.USB, GenreSortie.FILAIRE)

        private fun genre(type: Int): GenreSortie? = when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> GenreSortie.TELEPHONE
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26 /* BLE_HEADSET */, 27 /* BLE_SPEAKER */ -> GenreSortie.BLUETOOTH
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> GenreSortie.FILAIRE
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> GenreSortie.USB
            else -> null
        }

        private val styleHote = MutableStateFlow<Apparence?>(null)

        /** PHASMA y donne son style, à chaque changement ; sans démarrer le moteur. */
        fun suivreStyle(apparence: Apparence) {
            styleHote.value = apparence
        }

        @Volatile private var instance: MoteurVolume? = null

        /** Un seul moteur par processus : le service d'accessibilité et les écrans le partagent. */
        fun obtenir(contexte: Context): MoteurVolume = instance ?: synchronized(this) {
            instance ?: MoteurVolume(contexte.applicationContext).also { instance = it }
        }
    }
}
