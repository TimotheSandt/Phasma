package com.phasma.launcher.aod

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * Pixel-shift offset for OLED burn-in protection.
 * Shifts content by ±8dp every 60 seconds with a 5-second smooth transition.
 *
 * Usage: Apply the returned offset via Modifier.graphicsLayer { translationX = ...; translationY = ... }
 */
@Composable
fun rememberBurnInOffset(): Offset {
    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            val targetX = Random.nextFloat() * 16f - 8f
            val targetY = Random.nextFloat() * 16f - 8f
            offsetX.animateTo(targetX, animationSpec = tween(5000, easing = LinearEasing))
            offsetY.animateTo(targetY, animationSpec = tween(5000, easing = LinearEasing))
        }
    }

    return Offset(offsetX.value, offsetY.value)
}
