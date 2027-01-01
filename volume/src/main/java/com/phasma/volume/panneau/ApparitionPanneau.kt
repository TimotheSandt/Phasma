package com.phasma.volume.panneau

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.phasma.volume.moteur.EtatVolume
import com.phasma.volume.style.AnimationPanneau
import com.phasma.volume.style.Cote
import com.phasma.volume.style.Hauteur

internal const val DUREE_ANIMATION_MS = 180

/**
 * Fait apparaître et disparaître le panneau. Tout se passe au rendu (`graphicsLayer`) : la fenêtre
 * garde sa taille, donc rien n'est coupé ni recalculé pendant l'animation.
 */
@Composable
internal fun ApparitionPanneau(e: EtatVolume, page: Page, visible: Boolean, animations: Boolean, contenu: @Composable (Page) -> Unit) {
    val style = e.style
    val feuille = page != Page.Petit
    val anime = animations && style.animation != AnimationPanneau.AUCUNE
    var entre by remember { mutableStateOf(!anime) }
    LaunchedEffect(Unit) { entre = true }
    val avance by animateFloatAsState(
        if (visible && entre) 1f else 0f,
        tween(if (anime) DUREE_ANIMATION_MS else 0),
        label = "panneau",
    )
    Box(
        Modifier.padding(if (feuille) 0.dp else 12.dp).then(if (feuille) Modifier.fillMaxWidth() else Modifier).graphicsLayer {
            alpha = avance
            when (style.animation) {
                AnimationPanneau.GLISSEMENT -> when {
                    feuille -> translationY = (1 - avance) * size.height / 3
                    e.cote == Cote.DROITE -> translationX = (1 - avance) * size.width / 3
                    e.cote == Cote.GAUCHE -> translationX = -(1 - avance) * size.width / 3
                    style.hauteur == Hauteur.HAUT -> translationY = -(1 - avance) * size.height / 3
                    else -> translationY = (1 - avance) * size.height / 3
                }
                AnimationPanneau.ZOOM -> {
                    scaleX = 0.85f + 0.15f * avance
                    scaleY = 0.85f + 0.15f * avance
                }
                AnimationPanneau.FONDU, AnimationPanneau.AUCUNE -> Unit
            }
        },
        contentAlignment = Alignment.BottomCenter,
    ) { contenu(page) }
}
