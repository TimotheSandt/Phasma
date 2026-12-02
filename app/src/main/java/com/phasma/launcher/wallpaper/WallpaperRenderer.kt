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
 * Widgets placed behind layer k (`depthLayerIndex`, T-30) are drawn on top of this renderer by
 * the widget grid, which then draws layers k-1 … 0 again over them ([wallpaperDepth]).
 */
@Composable
fun WallpaperRenderer(
    images: List<ImageBitmap>,
    offset: State<ParallaxOffset>,
    modifier: Modifier = Modifier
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
                        translationX = (current.x * factor).dp.toPx()
                        translationY = (current.y * factor).dp.toPx()
                        // Overscan so a fully shifted layer never uncovers the screen edge.
                        val zoom = WallpaperLayerGeometry.overscanZoom(size.width, size.height, overscanMarginPx())
                        scaleX = zoom
                        scaleY = zoom
                    }
            )
        }
    }
}
