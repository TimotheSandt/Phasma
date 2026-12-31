package com.phasma.volume.panneau

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp

/** Curseur en barre pleine : toucher ou glisser n'importe où règle la valeur, de 0 à 1. */
@Composable
internal fun BarreVolume(valeur: Float, verticale: Boolean, description: String, modifier: Modifier = Modifier, changer: (Float) -> Unit) {
    val changement by rememberUpdatedState(changer)
    val forme = RoundedCornerShape(14.dp)
    Box(
        modifier
            .then(if (verticale) Modifier.width(48.dp).height(160.dp) else Modifier.fillMaxWidth().height(40.dp))
            .clip(forme)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .progressSemantics(valeur)
            .semantics {
                contentDescription = description
                setProgress { v -> changement(v.coerceIn(0f, 1f)); true }
            }
            .pointerInput(verticale) {
                fun lire(x: Float, y: Float) = if (verticale) 1f - y / size.height else x / size.width
                awaitEachGesture {
                    val appui = awaitFirstDown()
                    appui.consume()
                    changement(lire(appui.position.x, appui.position.y).coerceIn(0f, 1f))
                    // Le geste est gardé jusqu'au lever du doigt : la liste ne défile pas dessous.
                    while (true) {
                        val point = awaitPointerEvent(PointerEventPass.Main).changes.firstOrNull { it.id == appui.id } ?: break
                        if (!point.pressed) break
                        point.consume()
                        changement(lire(point.position.x, point.position.y).coerceIn(0f, 1f))
                    }
                }
            },
    ) { Remplissage(valeur, verticale) }
}

@Composable
private fun BoxScope.Remplissage(valeur: Float, verticale: Boolean) = Box(
    Modifier
        .align(if (verticale) Alignment.BottomStart else Alignment.CenterStart)
        .then(if (verticale) Modifier.fillMaxWidth().fillMaxHeight(valeur) else Modifier.fillMaxHeight().fillMaxWidth(valeur))
        .background(MaterialTheme.colorScheme.primary),
)
