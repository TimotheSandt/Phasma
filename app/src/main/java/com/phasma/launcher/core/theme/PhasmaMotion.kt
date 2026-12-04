package com.phasma.launcher.core.theme

import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.hypot

/**
 * When the items of a screen were shown (`SystemClock.uptimeMillis`), for their entrance (T-116):
 * the home each time it comes back, the drawer and a folder each time they open. Null: no entrance.
 * Items composed later than [MotionSpec.ENTER_WINDOW_MILLIS] after it (a scrolled list) just appear.
 */
val LocalEnterMotion = compositionLocalOf<Long?> { null }

/** Now, for [LocalEnterMotion]. */
fun enterMotionNow(): Long = SystemClock.uptimeMillis()

/**
 * Timings and shapes of the motions (T-116, MO1, MO3 to MO5, TR1 to TR4 of Q-52). Pure, tested on
 * the JVM; drawn by [motionEnter], [motionPress] and the Screen State transition.
 */
object MotionSpec {
    const val ENTER_WINDOW_MILLIS = 700L

    /** Delay of the [index]-th item of a screen: a wave, never longer than the window. */
    fun enterDelayMillis(motion: MotionStyle, index: Int): Long = when (motion) {
        MotionStyle.MATRIX -> (index * 18L).coerceAtMost(220)
        MotionStyle.APPEAR -> (index * 14L).coerceAtMost(180)
        MotionStyle.SPRING -> (index * 10L).coerceAtMost(120)
        MotionStyle.SOBER -> 0L
    }

    /** Length of an entrance (MO5: 150 ms; MO3: 300 ms, short so it does not tire). */
    fun enterMillis(motion: MotionStyle): Int = when (motion) {
        MotionStyle.MATRIX -> 300
        MotionStyle.APPEAR -> 280
        MotionStyle.SPRING -> 320
        MotionStyle.SOBER -> 150
    }

    /** Scale of a pressed item: only the spring (MO1) sinks it. */
    fun pressedScale(motion: MotionStyle): Float = if (motion == MotionStyle.SPRING) 0.9f else 1f

    /** Length of a Screen State transition (TR4: 300 ms). */
    fun transitionMillis(style: StateChangeStyle): Int = when (style) {
        StateChangeStyle.DOTS -> 650
        StateChangeStyle.DEPTH -> 520
        StateChangeStyle.INK -> 600
        StateChangeStyle.CROSSFADE -> 300
    }

    /**
     * Size (0 hidden, 1 full) of the dot at [position] (0 to 1 along the wave) when the wave has
     * gone [progress] (0 to 1) of its way; the wave front is [band] wide. 1 everywhere at the end.
     */
    fun waveDot(progress: Float, position: Float, band: Float): Float =
        if (progress >= 1f) 1f else ((progress * (1f + band) - position) / band).coerceIn(0f, 1f)

    /** Radius of the ink circle (TR3) from [origin] to the farthest corner of a [width] × [height] screen. */
    fun inkRadius(progress: Float, width: Float, height: Float, originX: Float, originY: Float): Float {
        val dx = maxOf(originX, width - originX)
        val dy = maxOf(originY, height - originY)
        return progress.coerceIn(0f, 1f) * hypot(dx, dy)
    }
}

/**
 * Android's "Supprimer les animations" as the screen read it last (review #121): the home reads it
 * again each time it comes to the front and provides it here, so items neither ask Android one by
 * one nor miss a change. Null: not provided, [rememberSystemAnimationsOn] reads it itself.
 */
val LocalSystemAnimationsOn = compositionLocalOf<Boolean?> { null }

/** Android's "Supprimer les animations" is off (animator duration scale above 0). */
@Composable
fun rememberSystemAnimationsOn(): Boolean {
    LocalSystemAnimationsOn.current?.let { return it }
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
}

/**
 * Entrance of an item of a screen (T-116) in the theme's [MotionStyle], [index] giving its place
 * in the wave: dots (MO3), blur to sharp (MO4), spring (MO1) or a short fade (MO5). Only within
 * [MotionSpec.ENTER_WINDOW_MILLIS] of [LocalEnterMotion], and never with the system animations off.
 */
fun Modifier.motionEnter(index: Int = 0): Modifier = composed {
    val start = LocalEnterMotion.current
    val motion = LocalLauncherTheme.current.motion
    val animationsOn = rememberSystemAnimationsOn()
    val fresh = start != null && animationsOn && SystemClock.uptimeMillis() - start < MotionSpec.ENTER_WINDOW_MILLIS
    val progress = remember(start) { Animatable(if (fresh) 0f else 1f) }
    LaunchedEffect(start) {
        if (progress.value >= 1f) return@LaunchedEffect
        delay(MotionSpec.enterDelayMillis(motion, index))
        val spec = if (motion == MotionStyle.SPRING) {
            spring<Float>(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)
        } else {
            tween(MotionSpec.enterMillis(motion), easing = Motion.enter)
        }
        progress.animateTo(1f, spec)
    }
    when (motion) {
        MotionStyle.SOBER -> graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
        MotionStyle.SPRING -> graphicsLayer {
            val p = progress.value
            alpha = (p * 2f).coerceIn(0f, 1f)
            val scale = 0.82f + 0.18f * p
            scaleX = scale
            scaleY = scale
        }
        MotionStyle.APPEAR -> graphicsLayer {
            val p = progress.value.coerceIn(0f, 1f)
            alpha = p
            translationY = (1f - p) * 10.dp.toPx()
            val radius = (1f - p) * 8.dp.toPx()
            // A real blur from Android 12; before, the fade and the rise only.
            renderEffect = if (radius > 0.5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BlurEffect(radius, radius) else null
        }
        MotionStyle.MATRIX -> graphicsLayer { compositingStrategy = if (progress.value < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
            .drawWithContent {
                drawContent()
                val p = progress.value
                if (p < 1f) drawDotMask(p, step = 4.dp.toPx(), diagonal = true)
            }
    }
}

/**
 * Keeps only a grid of dots of the content drawn so far (MO3, TR1), their size following
 * [MotionSpec.waveDot] along the diagonal ([diagonal]) or from left to right. The dots are drawn
 * in a layer laid over the content with [BlendMode.DstIn]; the part the wave has passed is a plain
 * rectangle, so only the front costs circles.
 */
internal fun DrawScope.drawDotMask(progress: Float, step: Float, diagonal: Boolean, band: Float = 0.5f) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val full = step * 0.72f // a dot this big covers its cell: no gap left
    drawContext.canvas.saveLayer(Rect(0f, 0f, w, h), Paint().apply { blendMode = BlendMode.DstIn })
    if (!diagonal) {
        // Left of the front, everything is shown.
        val done = ((progress * (1f + band) - band) * w).coerceIn(0f, w)
        if (done > 0f) drawRect(Color.Black, size = androidx.compose.ui.geometry.Size(done, h))
    }
    var y = step / 2f
    while (y < h + step / 2f) {
        var x = step / 2f
        while (x < w + step / 2f) {
            val position = if (diagonal) (x + y) / (w + h) else x / w
            val dot = MotionSpec.waveDot(progress, position, band)
            if (dot > 0f && (diagonal || dot < 1f)) drawCircle(Color.Black, radius = full * dot, center = Offset(x, y))
            x += step
        }
        y += step
    }
    drawContext.canvas.restore()
}

/**
 * Press of an item in the spring motion (T-116, MO1): it sinks while held and bounces back. Watches
 * the touch without taking it, so taps and long presses still reach the item.
 */
fun Modifier.motionPress(): Modifier = composed {
    val motion = LocalLauncherTheme.current.motion
    val animationsOn = rememberSystemAnimationsOn()
    if (motion != MotionStyle.SPRING || !animationsOn) return@composed this
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) MotionSpec.pressedScale(motion) else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 600f),
        label = "press",
    )
    pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            pressed = true
            waitForUpOrCancellation(PointerEventPass.Initial)
            pressed = false
        }
    }.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
