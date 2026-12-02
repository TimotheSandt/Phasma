package com.phasma.launcher.screenstates.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.phasma.launcher.screenstates.StateTransitionStyle

/** Length of the Screen State transition on the home page (T-46). */
const val STATE_TRANSITION_MILLIS = 350

/**
 * Screen State transition of the home page (T-46, [StateTransitionStyle.FADE_SLIDE]): each time
 * [stateId] changes (a state activated, replaced, or left: null), the page fades in with a short
 * upward slide. Not on the first composition. Drawn in `graphicsLayer` (render thread only).
 * Call it at the level of the pager page, outside the branch that changes with the state, so the
 * animation survives the switch between the state's page and the home page.
 */
@Composable
fun rememberScreenStateTransition(stateId: String?): Modifier {
    val progress = remember { Animatable(1f) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(stateId) {
        if (first[0]) {
            first[0] = false
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        progress.animateTo(1f, tween(STATE_TRANSITION_MILLIS))
    }
    return remember(progress) {
        Modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * 48.dp.toPx()
        }
    }
}
