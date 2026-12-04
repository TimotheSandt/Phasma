package com.phasma.launcher.wallpaper

import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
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
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/** Twice the largest parallax shift, in px: the overscan of every layer ([WallpaperLayerGeometry.overscanZoom]). */
internal fun Density.overscanMarginPx(): Float = 2 * ParallaxController.MAX_OFFSET_DP.dp.toPx()

/**
 * Zoom of every wallpaper layer in a [width] × [height] box (T-117): room for the tilt on both
 * axes and, sideways, for the glide of the pages ([PageParallax.TRAVEL_DP]). The wallpaper is
 * thus always a little zoomed in.
 */
internal fun Density.layerZoom(width: Float, height: Float): Float = WallpaperLayerGeometry.overscanZoom(
    width,
    height,
    marginXPx = 2 * (ParallaxController.MAX_OFFSET_DP + PageParallax.TRAVEL_DP).dp.toPx(),
    marginYPx = overscanMarginPx(),
)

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
    /**
     * Reads the states that move the pages on screen (the pager's position) and gives the
     * [PageParallax.progress] of the layers (0 when they do not glide): read while drawing, so a
     * widget behind a layer redraws its part of the wallpaper on every frame of a swipe.
     */
    private val pageProgress: () -> Float = { 0f },
    /** Right-to-left layout: the layers glide the other way (T-117). */
    private val rtl: Boolean = false,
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
     * scope laid out at [coordinates]. Its place on screen is read now, while drawing (pager,
     * page transitions included): read from a state written after layout, it lagged one frame
     * behind, and the redrawn part of the wallpaper slid off the rest of it during a swipe
     * (Timothe's feedback of 2026-12-02). Positions and sizes stay in floats, as the renderer's
     * `graphicsLayer` does, so the redrawn part does not shift by a rounded pixel.
     */
    internal fun drawLayers(scope: DrawScope, indices: List<Int>, coordinates: LayoutCoordinates) = with(scope) {
        val progress = pageProgress()
        val bounds = boundsInRoot.value
        if (bounds.width <= 0f || bounds.height <= 0f || !coordinates.isAttached) return@with
        val placement = DepthPlacement.of(coordinates.localToRoot(Offset.Zero), coordinates.localToRoot(Offset(UNIT, UNIT)), UNIT)
        val zoom = layerZoom(bounds.width, bounds.height)
        indices.forEach { index ->
            val image = layers.getOrNull(index) ?: return@forEach
            val glide = PageParallax.shiftDp(progress, index, layers.size, rtl).dp.toPx()
            val shift = parallaxPx(ParallaxController.layerFactor(index, layers.size), this) + Offset(glide, 0f)
            val inRoot = WallpaperLayerGeometry
                .layerRect(image.width, image.height, bounds.width, bounds.height, zoom, shift.x, shift.y)
                .translate(bounds.topLeft)
            val local = placement.toLocal(inRoot)
            translate(local.left, local.top) {
                scale(local.width / image.width, local.height / image.height, pivot = Offset.Zero) {
                    drawImage(image = image, colorFilter = dim)
                }
            }
        }
    }

    private companion object {
        /** Distance used to read the scale of the page (a page transition may shrink it). */
        const val UNIT = 100f
    }
}

/**
 * Where a draw scope is on screen: [origin] is its top-left corner in the root, [scaleX] /
 * [scaleY] how much its ancestors scale it (a page transition). Pure, JVM-tested.
 */
data class DepthPlacement(val origin: Offset, val scaleX: Float, val scaleY: Float) {

    /** [rootRect] (root coordinates) in the scope's own coordinates: drawn there, it lands on [rootRect]. */
    fun toLocal(rootRect: Rect): Rect = Rect(
        left = (rootRect.left - origin.x) / scaleX,
        top = (rootRect.top - origin.y) / scaleY,
        right = (rootRect.right - origin.x) / scaleX,
        bottom = (rootRect.bottom - origin.y) / scaleY,
    )

    companion object {
        /** From the root positions of the scope's (0, 0) and ([unit], [unit]); a degenerate scale counts as 1. */
        fun of(zero: Offset, unitPoint: Offset, unit: Float): DepthPlacement {
            fun scaleOf(delta: Float) = (delta / unit).takeIf { it.isFinite() && kotlin.math.abs(it) > 1e-3f } ?: 1f
            return DepthPlacement(zero, scaleOf(unitPoint.x - zero.x), scaleOf(unitPoint.y - zero.y))
        }
    }
}

/**
 * Where a widget is laid out, kept by the widget (`remember { DepthAnchor() }`) for
 * [wallpaperDepth]. Not a state: its position on screen is read from it while drawing.
 */
@Stable
class DepthAnchor {
    internal var coordinates: LayoutCoordinates? = null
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
        .onPlaced { anchor.coordinates = it }
        .drawWithContent {
            drawContent()
            val coordinates = anchor.coordinates ?: return@drawWithContent
            val shift = shiftOf(this)
            clipRect(shift.x, shift.y, shift.x + size.width, shift.y + size.height) {
                scene.drawLayers(this, inFront, coordinates)
            }
        }
        .then(moved)
}
