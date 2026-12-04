package com.phasma.launcher.wallpaper

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/**
 * Composable that renders the wallpaper with depth-based parallax.
 * Layers are superimposed with individual offsets driven by ParallaxController.
 *
 * Performance: Uses Modifier.graphicsLayer{} instead of Modifier.offset{}
 * to stay on the render thread (no recomposition on every sensor update).
 *
 * Touches pass through: the layers have no pointer input.
 *
 * T-117: while the pages scroll, the layers also glide sideways ([PageParallax]), each at its
 * own speed.
 *
 * Widgets placed behind layer k (`depthLayerIndex`, T-30) are drawn on top of this renderer by
 * the widget grid, which then draws layers k-1 … 0 again over them ([wallpaperDepth]).
 */
@Composable
fun WallpaperRenderer(
    images: List<ImageBitmap>,
    offset: State<ParallaxOffset>,
    modifier: Modifier = Modifier,
    /** [PageParallax.progress] of the pager, read while drawing (T-117); 0: the layers do not glide. */
    pageProgress: () -> Float = { 0f },
    rtl: Boolean = false,
) {
    // [offset] is read only inside graphicsLayer{}: sensor updates redraw the layers without
    // recomposing them. The home screen passes the state its depth scene reads too (T-30), so a
    // layer drawn again over a widget moves in the same frame as the wallpaper.
    Box(modifier = modifier.fillMaxSize()) {
        // Layers are ordered front (index 0) to back: draw the deepest first so the front stays on top.
        WidgetDepth.layersBackToFront(images.size).forEach { index ->
            val factor = ParallaxController.layerFactor(index, images.size)

            Image(
                bitmap = images[index],
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // ParallaxOffset is expressed in dp.
                        val current = offset.value
                        val glide = PageParallax.shiftDp(pageProgress(), index, images.size, rtl)
                        translationX = (current.x * factor + glide).dp.toPx()
                        translationY = (current.y * factor).dp.toPx()
                        // Overscan so a fully shifted layer never uncovers the screen edge (tilt
                        // and page glide, T-117): the wallpaper is a little zoomed in.
                        val zoom = layerZoom(size.width, size.height)
                        scaleX = zoom
                        scaleY = zoom
                    }
            )
        }
    }
}
