package com.phasma.volume.panneau

import android.annotation.SuppressLint
import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.FrameLayout

/** Racine de la fenêtre du panneau. */
@SuppressLint("ViewConstructor")
internal class CadrePanneau(contexte: Context, private val retour: () -> Unit, private val surToucher: (dehors: Boolean) -> Unit) : FrameLayout(contexte) {

    /**
     * Android propose d'abord 320 dp aux fenêtres qui s'adaptent à leur contenu, et n'essaie plus
     * large que si la vue se dit à l'étroit. Compose ne le dit pas : un panneau agrandi serait écrasé.
     */
    override fun onMeasure(largeur: Int, hauteur: Int) {
        super.onMeasure(largeur, hauteur)
        if (MeasureSpec.getMode(largeur) == MeasureSpec.AT_MOST && measuredWidth >= MeasureSpec.getSize(largeur)) {
            setMeasuredDimension(measuredWidth or MEASURED_STATE_TOO_SMALL, measuredHeight)
        }
    }

    override fun dispatchKeyEvent(evenement: KeyEvent): Boolean {
        if (evenement.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(evenement)
        if (evenement.action == KeyEvent.ACTION_UP) retour()
        return true
    }

    override fun dispatchTouchEvent(evenement: MotionEvent): Boolean {
        // Petit panneau : Android signale le toucher voisin. Feuille, qui reçoit tout : il arrive hors de ses bords.
        val voisin = evenement.actionMasked == MotionEvent.ACTION_DOWN &&
            (evenement.x < 0 || evenement.y < 0 || evenement.x > width || evenement.y > height)
        surToucher(voisin || evenement.actionMasked == MotionEvent.ACTION_OUTSIDE)
        return super.dispatchTouchEvent(evenement)
    }
}
