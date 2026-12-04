package com.phasma.launcher.screenstates.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.core.theme.MotionSpec
import com.phasma.launcher.core.theme.StateChangeStyle
import com.phasma.launcher.core.theme.drawDotMask
import com.phasma.launcher.core.theme.rememberSystemAnimationsOn

/**
 * Screen State transition of the home page (T-46, T-116): each time [stateId] changes (a state
 * activated, replaced, or left: null), the page comes in with the theme's [StateChangeStyle]: a
 * wave of dots from the left (TR1), a curtain opening from the middle (TR2), a circle of ink
 * from the bottom (TR3) or a fade (TR4). Not on the first composition, never with the system
 * animations off. Call it at the level of the pager page, outside the branch that changes with
 * the state, so the animation survives the switch between the state's page and the home page.
 */
@Composable
fun rememberScreenStateTransition(stateId: String?): Modifier {
    val progress = remember { Animatable(1f) }
    val first = remember { booleanArrayOf(true) }
    val theme = LocalLauncherTheme.current
    val style = theme.transition
    val accent = theme.accent
    val animationsOn = rememberSystemAnimationsOn()
    LaunchedEffect(stateId) {
        if (first[0]) {
            first[0] = false
            return@LaunchedEffect
        }
        if (!animationsOn) {
            progress.snapTo(1f) // a transition cut short must not leave the page half hidden (review #121)
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        progress.animateTo(1f, tween(MotionSpec.transitionMillis(style), easing = FastOutSlowInEasing))
    }
    return remember(progress, style, accent) {
        when (style) {
            StateChangeStyle.CROSSFADE -> Modifier.graphicsLayer { alpha = progress.value }
            StateChangeStyle.DOTS -> Modifier
                .graphicsLayer { compositingStrategy = if (progress.value < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
                .drawWithContent {
                    drawContent()
                    val p = progress.value
                    if (p < 1f) {
                        drawDotMask(p, step = 12.dp.toPx(), diagonal = false, band = 0.3f)
                        // The front of the wave in the new state's colour.
                        val step = 12.dp.toPx()
                        var y = step / 2f
                        while (y < size.height) {
                            var x = step / 2f
                            while (x < size.width) {
                                val dot = MotionSpec.waveDot(p, x / size.width, 0.3f)
                                if (dot > 0f && dot < 1f) drawCircle(accent.copy(alpha = 1f - dot), radius = step * 0.3f, center = Offset(x, y))
                                x += step
                            }
                            y += step
                        }
                    }
                }
            StateChangeStyle.DEPTH -> Modifier
                .graphicsLayer {
                    val p = progress.value
                    val scale = 1.05f - 0.05f * p
                    scaleX = scale
                    scaleY = scale
                }
                .drawWithContent {
                    val p = progress.value
                    if (p >= 1f) {
                        drawContent()
                    } else {
                        val half = size.height / 2f * p
                        clipRect(top = size.height / 2f - half, bottom = size.height / 2f + half) { this@drawWithContent.drawContent() }
                    }
                }
            StateChangeStyle.INK -> Modifier.drawWithContent {
                val p = progress.value
                if (p >= 1f) {
                    drawContent()
                } else {
                    val origin = Offset(size.width / 2f, size.height)
                    val radius = MotionSpec.inkRadius(p, size.width, size.height, origin.x, origin.y)
                    val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(origin, radius)) }
                    clipPath(circle, ClipOp.Intersect) {
                        this@drawWithContent.drawContent()
                        drawCircle(accent.copy(alpha = 0.35f * (1f - p)), radius = radius, center = origin)
                    }
                }
            }
        }
    }
}
