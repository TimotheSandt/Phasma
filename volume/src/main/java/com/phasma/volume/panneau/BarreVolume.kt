package com.phasma.volume.panneau

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.phasma.volume.style.LocalHabillage

/** Ce que la poignée dépasse de la piste, de chaque côté. */
private val DEPASSEMENT = 5.dp
private val POIGNEE = 5.dp
private val JOUR = 5.dp
private val ICONE = 22.dp

/** Curseur du panneau d'Android : piste épaisse, poignée fine, icône au départ. Verticale si [hauteur] est donnée. */
@Composable
internal fun BarreVolume(
    valeur: Float,
    icone: ImageVector,
    description: String,
    modifier: Modifier = Modifier,
    hauteur: Dp? = null,
    epaisseur: Dp = 44.dp,
    attenuee: Boolean = false,
    changer: (Float) -> Unit,
) {
    val h = LocalHabillage.current
    val changement by rememberUpdatedState(changer)
    val verticale = hauteur != null
    val couleur = if (attenuee) h.discret else h.accent
    val rayon = h.rayonInterieur(14.dp)
    BoxWithConstraints(
        modifier
            .then(
                if (hauteur != null) Modifier.width(epaisseur + DEPASSEMENT * 2).height(hauteur)
                else Modifier.fillMaxWidth().height(epaisseur + DEPASSEMENT * 2),
            )
            .progressSemantics(valeur)
            .semantics {
                contentDescription = description
                setProgress { v -> changement(v.coerceIn(0f, 1f)); true }
            }
            .pointerInput(verticale) {
                fun lire(p: Offset) = (if (verticale) 1f - p.y / size.height else p.x / size.width).coerceIn(0f, 1f)
                awaitEachGesture {
                    val appui = awaitFirstDown()
                    appui.consume()
                    changement(lire(appui.position))
                    // Le geste est gardé jusqu'au lever du doigt : la liste ne défile pas dessous.
                    while (true) {
                        val point = awaitPointerEvent(PointerEventPass.Main).changes.firstOrNull { it.id == appui.id } ?: break
                        if (!point.pressed) break
                        point.consume()
                        changement(lire(point.position))
                    }
                }
            }
            .drawBehind { dessiner(valeur, verticale, couleur, h.piste, rayon.toPx()) },
        contentAlignment = if (verticale) Alignment.BottomCenter else Alignment.CenterStart,
    ) {
        val longueur = if (verticale) maxHeight else maxWidth
        val rempli = (longueur - POIGNEE) * valeur
        // Trop peu de place dans la partie pleine : l'icône passe de l'autre côté de la poignée.
        val dedans = rempli > ICONE + 14.dp
        val decalage = if (dedans) 10.dp else rempli + POIGNEE + JOUR + 6.dp
        Icon(
            icone,
            contentDescription = null,
            Modifier.offset(x = if (verticale) 0.dp else decalage, y = if (verticale) -decalage else 0.dp).size(ICONE),
            tint = if (!dedans) h.encre else if (attenuee) h.fond.copy(alpha = 1f) else h.surAccent,
        )
    }
}

private fun DrawScope.dessiner(valeur: Float, verticale: Boolean, couleur: Color, piste: Color, rayon: Float) {
    val longueur = if (verticale) size.height else size.width
    val largeur = if (verticale) size.width else size.height
    val poignee = POIGNEE.toPx()
    val jour = JOUR.toPx()
    val marge = DEPASSEMENT.toPx()
    val position = (longueur - poignee) * valeur
    val petit = 4.dp.toPx()

    /** Morceau de piste entre deux distances du départ (bas ou gauche), arrondi du côté extérieur. */
    fun morceau(de: Float, a: Float, rayonDepart: Float, rayonFin: Float, c: Color) {
        if (a - de < 1f) return
        val limite = CornerRadius(minOf(rayonDepart, (a - de) / 2, (largeur - 2 * marge) / 2))
        val fin = CornerRadius(minOf(rayonFin, (a - de) / 2, (largeur - 2 * marge) / 2))
        val forme = if (verticale) {
            RoundRect(Rect(marge, longueur - a, largeur - marge, longueur - de), topLeft = fin, topRight = fin, bottomRight = limite, bottomLeft = limite)
        } else {
            RoundRect(Rect(de, marge, a, largeur - marge), topLeft = limite, topRight = fin, bottomRight = fin, bottomLeft = limite)
        }
        drawPath(Path().apply { addRoundRect(forme) }, c)
    }
    morceau(0f, position - jour, rayon, petit, couleur)
    morceau(position + poignee + jour, longueur, petit, rayon, piste)
    drawRoundRect(
        couleur,
        topLeft = if (verticale) Offset(0f, longueur - position - poignee) else Offset(position, 0f),
        size = if (verticale) Size(largeur, poignee) else Size(poignee, largeur),
        cornerRadius = CornerRadius(poignee / 2),
    )
}
