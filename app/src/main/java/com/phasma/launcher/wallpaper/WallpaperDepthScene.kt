package com.phasma.launcher.wallpaper

import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Twice the largest parallax shift, in px: the overscan of every layer ([WallpaperLayerGeometry.overscanZoom]). */
internal fun Density.overscanMarginPx(): Float = 2 * ParallaxController.MAX_OFFSET_DP.dp.toPx()

/**
 * What a widget needs to sit between the wallpaper's depth layers (T-30): the layers (front to
 * back), the parallax offset and where [WallpaperRenderer] draws them.
 *
 * [offset] and [boundsInRoot] are read only while drawing: a sensor update or a move redraws
 * the widgets placed behind a layer, it never recomposes them.
 *
 * @param dimAlpha alpha of the black veil the home screen lays over the wallpaper, applied to
 *   the layers drawn again over a widget so they match the rest of the wallpaper.
 */
@Stable
class WallpaperDepthScene(
    val layers: List<ImageBitmap>,
    private val offset: State<ParallaxOffset>,
    private val boundsInRoot: State<Rect>,
    dimAlpha: Float,
) {
    val layerCount: Int get() = layers.size

    private val dim: ColorFilter? =
        if (dimAlpha > 0f) ColorFilter.tint(Color.Black.copy(alpha = dimAlpha), BlendMode.SrcAtop) else null

    /** Parallax shift, in px, of something moving with [factor] of the tilt. */
    fun parallaxPx(factor: Float, density: Density): Offset {
        if (factor == 0f) return Offset.Zero
        val current = offset.value
        return with(density) { Offset((current.x * factor).dp.toPx(), (current.y * factor).dp.toPx()) }
    }

    /**
     * Draws [indices] (back to front) exactly where [WallpaperRenderer] shows them, for a draw
     * scope whose top-left corner is at [topLeftInRoot].
     */
    internal fun drawLayers(scope: DrawScope, indices: List<Int>, topLeftInRoot: Offset) = with(scope) {
        val bounds = boundsInRoot.value
        if (bounds.width <= 0f || bounds.height <= 0f) return@with
        val zoom = WallpaperLayerGeometry.overscanZoom(bounds.width, bounds.height, overscanMarginPx())
        val origin = bounds.topLeft - topLeftInRoot
        indices.forEach { index ->
            val image = layers.getOrNull(index) ?: return@forEach
            val shift = parallaxPx(ParallaxController.layerFactor(index, layers.size), this)
            val rect = WallpaperLayerGeometry
                .layerRect(image.width, image.height, bounds.width, bounds.height, zoom, shift.x, shift.y)
                .translate(origin)
            drawImage(
                image = image,
                dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
                dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
                colorFilter = dim,
            )
        }
    }
}

/** Position of a widget on screen, kept by the widget (`remember { DepthAnchor() }`) for [wallpaperDepth]. */
@Stable
class DepthAnchor {
    internal var topLeftInRoot by mutableStateOf(Offset.Zero)
}

/**
 * Puts the content at depth [depthLayerIndex] among the [scene]'s layers (T-30) and moves it
 * by [translation] (e.g. a drag, in px), both through a `graphicsLayer {}` — no recomposition.
 *
 * - Depth 0, or no depth layers ([scene] null or a single layer): only the translation; the
 *   content stays in front of everything and does not follow the tilt.
 * - Depth k > 0: the content moves with layer k ([WidgetDepth.parallaxFactor]), then layers
 *   k-1 … 0 are drawn again over it, clipped to its moved bounds. They are only drawn: touches
 *   still reach the content and the gestures placed before this modifier.
 *
 * Place it after the gesture modifiers (their deltas stay plain finger movements) and before
 * the content's own padding and border.
 */
fun Modifier.wallpaperDepth(
    scene: WallpaperDepthScene?,
    depthLayerIndex: Int,
    anchor: DepthAnchor,
    translation: () -> Offset,
): Modifier {
    val layerCount = scene?.layerCount ?: 0
    val inFront = WidgetDepth.layersInFront(depthLayerIndex, layerCount)
    val factor = WidgetDepth.parallaxFactor(depthLayerIndex, layerCount)
    // The total shift, read in the draw / layer phases only.
    fun shiftOf(density: Density): Offset =
        translation() + (scene?.parallaxPx(factor, density) ?: Offset.Zero)

    val moved = Modifier.graphicsLayer {
        val shift = shiftOf(this)
        translationX = shift.x
        translationY = shift.y
    }
    if (scene == null || inFront.isEmpty()) return then(moved)
    return this
        .onGloballyPositioned { anchor.topLeftInRoot = it.positionInRoot() }
        .drawWithContent {
            drawContent()
            val shift = shiftOf(this)
            clipRect(shift.x, shift.y, shift.x + size.width, shift.y + size.height) {
                scene.drawLayers(this, inFront, anchor.topLeftInRoot)
            }
        }
        .then(moved)
}
