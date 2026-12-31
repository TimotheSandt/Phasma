package com.phasma.volume.panneau

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.platform.ComposeView
import com.phasma.volume.moteur.MoteurVolume

/**
 * Remplace le panneau de volume d'Android. Seules les touches de volume sont utilisées, et
 * seulement écran allumé, hors appel et hors alarme (voir [prendreTouche]).
 */
class ServicePanneau : AccessibilityService() {
    private lateinit var moteur: MoteurVolume
    private lateinit var audio: AudioManager
    private lateinit var fenetres: WindowManager
    private val fil = Handler(Looper.getMainLooper())

    private var vue: ComposeView? = null
    private var proprietaire: ProprietaireVue? = null

    /** Touche prise à l'appui : son relâchement doit l'être aussi, quoi qu'il se passe entre-temps. */
    private var tenue: Int? = null

    override fun onServiceConnected() {
        moteur = MoteurVolume.obtenir(this)
        audio = getSystemService(AudioManager::class.java)
        fenetres = getSystemService(WindowManager::class.java)
    }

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
        fil.postDelayed(fermeture, DUREE_MS)
    }

    /** Renvoie faux si la fenêtre n'a pas pu s'ouvrir. */
    @SuppressLint("ClickableViewAccessibility")
    private fun montrer(): Boolean {
        prolonger()
        if (vue != null) return true
        // Écran verrouillé : pas de nom d'appli visible par n'importe qui.
        val verrouille = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val porteur = ProprietaireVue()
        val v = ComposeView(this)
        porteur.attacher(v)
        v.setContent {
            PanneauVolume(
                moteur = moteur,
                generalSeul = verrouille,
                surGeste = ::prolonger,
                ouvrirSysteme = ::ouvrirPanneauAndroid,
                ouvrirAppli = ::ouvrirAppli,
            )
        }
        v.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) fermer() else prolonger()
            false
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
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
        moteur.panneauOuvert = true
        return true
    }

    private fun fermer() {
        fil.removeCallbacks(fermeture)
        val v = vue ?: return
        vue = null
        moteur.panneauOuvert = false
        fenetres.removeView(v)
        proprietaire?.detruire()
        proprietaire = null
    }

    /** Sonnerie, alarme, choix de la sortie : le panneau d'Android reste à portée. */
    private fun ouvrirPanneauAndroid() {
        fermer()
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
    }

    private fun ouvrirAppli() {
        fermer()
        val reglages = Intent(ACTION_REGLAGES).setPackage(packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(reglages) }
    }

    override fun onAccessibilityEvent(evenement: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        tenue = null
        fermer()
        super.onDestroy()
    }

    companion object {
        /** Déclarée par l'écran de réglages de chaque hôte (PHASMA, appli seule). */
        const val ACTION_REGLAGES = "com.phasma.volume.REGLAGES"
        private const val DUREE_MS = 3_000L
        private const val AVANT_REPETITION_MS = 450L
        private const val REPETITION_MS = 110L
    }
}
