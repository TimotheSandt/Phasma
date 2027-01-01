package com.phasma.volume.panneau

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Spatializer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.volume.lien.PAQUET_SHIZUKU
import com.phasma.volume.moteur.MoteurVolume
import com.phasma.volume.style.AnimationPanneau
import com.phasma.volume.style.Cote
import com.phasma.volume.style.Hauteur

/**
 * Remplace le panneau de volume d'Android. Seules les touches de volume sont utilisées, et
 * seulement écran allumé, hors appel et hors alarme (voir [prendreTouche]).
 */
class ServicePanneau : AccessibilityService() {
    private lateinit var moteur: MoteurVolume
    private lateinit var audio: AudioManager
    private lateinit var fenetres: WindowManager
    private val fil = Handler(Looper.getMainLooper())

    private var vue: CadrePanneau? = null
    private var proprietaire: ProprietaireVue? = null

    /** Touche prise à l'appui : son relâchement doit l'être aussi, quoi qu'il se passe entre-temps. */
    private var tenue: Int? = null

    override fun onServiceConnected() {
        moteur = MoteurVolume.obtenir(this)
        audio = getSystemService(AudioManager::class.java)
        fenetres = getSystemService(WindowManager::class.java)
        moteur.surApercu = { fil.post { retirer(); montrer() } }
    }

    /** Le réglage « Supprimer les animations » d'Android vaut aussi ici. */
    private fun animationsActives() = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

    override fun onKeyEvent(evenement: KeyEvent): Boolean {
        val code = evenement.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (evenement.action == KeyEvent.ACTION_UP) {
            if (tenue != code) return false
            relacher()
            return true
        }
        if (evenement.repeatCount > 0) return tenue == code
        if (!prendreTouche(situation())) return false
        val sens = if (code == KeyEvent.KEYCODE_VOLUME_UP) 1 else -1
        // Panneau impossible à afficher, ou changement refusé par Android : on lui laisse la touche,
        // donc son propre panneau. Une touche ne doit jamais rester sans effet.
        if (!montrer()) return false
        if (!moteur.cran(sens)) {
            fermer()
            return false
        }
        tenue = code
        fil.postDelayed({ repeter(code, sens) }, AVANT_REPETITION_MS)
        return true
    }

    /** Appui long : un cran à intervalle régulier jusqu'au relâchement. */
    private fun repeter(code: Int, sens: Int) {
        if (tenue != code) return
        moteur.cran(sens)
        prolonger()
        fil.postDelayed({ repeter(code, sens) }, REPETITION_MS)
    }

    private fun relacher() {
        tenue = null
        prolonger()
    }

    private fun situation() = Situation(
        ecranAllume = getSystemService(PowerManager::class.java).isInteractive,
        appel = audio.mode != AudioManager.MODE_NORMAL,
        alarme = audio.activePlaybackConfigurations.any { it.audioAttributes.usage == AudioAttributes.USAGE_ALARM },
        panneauActif = moteur.etat.value.reglages.panneauActif,
    )

    // --- Fenêtre

    private val fermeture = Runnable { fermer() }

    private fun prolonger() {
        fil.removeCallbacks(fermeture)
        fil.postDelayed(fermeture, if (page.value == Page.Petit) moteur.etat.value.style.dureeS * 1_000L else DUREE_FEUILLE_MS)
    }

    /** Renvoie faux si la fenêtre n'a pas pu s'ouvrir. */
    private fun montrer(): Boolean {
        prolonger()
        if (vue != null) {
            // Une touche pendant la disparition la rattrape.
            fil.removeCallbacks(retrait)
            visible.value = true
            return true
        }
        // Écran verrouillé : pas de nom d'appli visible par n'importe qui.
        val verrouille = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val porteur = ProprietaireVue()
        val v = CadrePanneau(this, retour = ::fermer) { dehors -> if (dehors) fermer() else prolonger() }
        porteur.attacher(v)
        val contenu = ComposeView(this)
        v.addView(contenu)
        val gestes = gestes()
        page.value = Page.Petit
        visible.value = true
        contenu.setContent {
            val e by moteur.etat.collectAsStateWithLifecycle()
            ApparitionPanneau(e, page.value, visible.value, animations = animationsActives()) { p ->
                if (p == Page.Petit) PanneauVolume(e, generalSeul = verrouille, gestes) else FeuilleVolume(p, e, sonSpatial, barreNavigation(), gestes)
            }
        }
        val params = fenetre(Page.Petit)
        try {
            fenetres.addView(v, params)
        } catch (e: WindowManager.BadTokenException) {
            // Vu juste après une mise à jour : le service est rattaché avant que sa fenêtre soit permise.
            Log.w("ServicePanneau", "fenêtre refusée, touche laissée à Android", e)
            porteur.detruire()
            return false
        }
        vue = v
        proprietaire = porteur
        registerReceiver(surExtinction, IntentFilter(Intent.ACTION_SCREEN_OFF))
        moteur.panneauOuvert = true
        return true
    }

    /** Le petit panneau tient dans un coin ; une feuille prend toute la largeur et reçoit le geste Retour. */
    private fun fenetre(p: Page): WindowManager.LayoutParams {
        val petit = p == Page.Petit
        return WindowManager.LayoutParams(
            if (petit) WindowManager.LayoutParams.WRAP_CONTENT else WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            if (petit) {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
            } else {
                WindowManager.LayoutParams.FLAG_DIM_BEHIND
            },
            PixelFormat.TRANSLUCENT,
        ).apply {
            val e = moteur.etat.value
            gravity = if (petit) gravite(e.cote, e.style.hauteur) else Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            if (!petit) {
                dimAmount = 0.35f
                // Jusqu'au bord de l'écran ; la feuille garde elle-même la place de la barre de navigation.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) fitInsetsTypes = 0
            }
            // Laisse la barre d'état et la barre de navigation visibles.
            if (petit && e.style.hauteur != Hauteur.MILIEU) y = (32 * resources.displayMetrics.density).toInt()
        }
    }

    /** Hauteur de la barre de navigation, en pixels, quand la feuille passe dessous. */
    private fun barreNavigation(): Int =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) 0
        else fenetres.currentWindowMetrics.windowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom

    private fun aller(p: Page) {
        val v = vue ?: return
        page.value = p
        fenetres.updateViewLayout(v, fenetre(p))
        prolonger()
    }

    private fun gestes() = GestesPanneau(
        niveau = moteur::changerNiveau,
        appli = moteur::regler,
        sonnerie = moteur::changerSonnerie,
        nePasDeranger = moteur::changerNePasDeranger,
        sousTitres = moteur::changerSousTitres,
        sonsSimultanes = moteur::activerSonsSimultanes,
        sortieGenerale = moteur::changerSortieGenerale,
        libererSon = moteur::libererSon,
        aller = ::aller,
        fermer = ::fermer,
        ouvrirReglages = { ouvrir(Intent(ACTION_REGLAGES).setPackage(packageName)) },
        ouvrirShizuku = { packageManager.getLaunchIntentForPackage(PAQUET_SHIZUKU)?.let(::ouvrir) },
        ouvrirSonAndroid = { ouvrir(Intent(Settings.ACTION_SOUND_SETTINGS)) },
        ouvrirPanneauAndroid = ::ouvrirPanneauAndroid,
        ouvrirBluetooth = { ouvrir(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
    )

    private val page = mutableStateOf<Page>(Page.Petit)

    /** Le panneau peut montrer des applis : il ne reste pas par-dessus l'écran de verrouillage. */
    private val surExtinction = object : BroadcastReceiver() {
        override fun onReceive(contexte: Context?, intention: Intent?) = retirer()
    }

    /** Son spatial : réglable seulement dans le panneau d'Android, et seulement si le téléphone sait le faire. */
    private val sonSpatial by lazy {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2 && audio.spatializer.immersiveAudioLevel != Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE
    }

    /** Fait disparaître le panneau, puis retire sa fenêtre. */
    private fun fermer() {
        fil.removeCallbacks(fermeture)
        if (vue == null) return
        moteur.panneauOuvert = false
        if (moteur.etat.value.style.animation == AnimationPanneau.AUCUNE || !animationsActives()) return retirer()
        visible.value = false
        fil.removeCallbacks(retrait)
        fil.postDelayed(retrait, DUREE_ANIMATION_MS.toLong())
    }

    private val visible = mutableStateOf(false)
    private val retrait = Runnable { retirer() }

    private fun retirer() {
        fil.removeCallbacks(fermeture)
        fil.removeCallbacks(retrait)
        val v = vue ?: return
        vue = null
        moteur.panneauOuvert = false
        unregisterReceiver(surExtinction)
        fenetres.removeView(v)
        proprietaire?.detruire()
        proprietaire = null
    }

    /** Ce que PHASMA ne sait pas régler reste à portée. */
    private fun ouvrirPanneauAndroid() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && ouvrir(Intent(Settings.Panel.ACTION_VOLUME))) return
        retirer()
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
    }

    private fun ouvrir(intention: Intent): Boolean {
        retirer()
        return runCatching { startActivity(intention.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    override fun onAccessibilityEvent(evenement: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        tenue = null
        if (::moteur.isInitialized) {
            moteur.surApercu = null
            retirer()
        }
        super.onDestroy()
    }

    companion object {
        /** Déclarée par l'écran de réglages de chaque hôte (PHASMA, appli seule). */
        const val ACTION_REGLAGES = "com.phasma.volume.REGLAGES"

        /** Une feuille laisse le temps de lire, sans rester ouverte si on l'oublie. */
        private const val DUREE_FEUILLE_MS = 30_000L
        private const val AVANT_REPETITION_MS = 450L
        private const val REPETITION_MS = 110L
    }
}

@SuppressLint("RtlHardcoded") // Les boutons ne changent pas de côté avec la langue.
private fun gravite(cote: Cote, hauteur: Hauteur): Int {
    val horizontale = when (cote) {
        Cote.CENTRE -> Gravity.CENTER_HORIZONTAL
        Cote.DROITE -> Gravity.RIGHT
        Cote.GAUCHE, Cote.AUTO -> Gravity.LEFT
    }
    val verticale = when (hauteur) {
        Hauteur.HAUT -> Gravity.TOP
        Hauteur.MILIEU -> Gravity.CENTER_VERTICAL
        Hauteur.BAS -> Gravity.BOTTOM
    }
    return horizontale or verticale
}
