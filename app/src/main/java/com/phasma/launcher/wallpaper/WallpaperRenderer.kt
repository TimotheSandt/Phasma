package com.phasma.launcher.wallpaper

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.graphics.Bitmap

/**
 * Composable that renders the wallpaper with depth-based parallax.
 * Layers are superimposed with individual offsets driven by ParallaxController.
 *
 * Performance: Uses Modifier.graphicsLayer{} instead of Modifier.offset{}
 * to stay on the render thread (no recomposition on every sensor update).
 *
 * Widgets are inserted between layers based on their depthLayerIndex.
 */
@Composable
fun WallpaperRenderer(
    parallaxController: ParallaxController,
    layers: List<Bitmap>,
    modifier: Modifier = Modifier
) {
    // Read only inside graphicsLayer{}: sensor updates redraw the layers without recomposing them.
    val offset by parallaxController.offset.collectAsStateWithLifecycle()

    Box(modifier = modifier.fillMaxSize()) {
        // Layers are ordered front (index 0) to back: draw the deepest first so the front stays on top.
        layers.indices.reversed().forEach { index ->
            val layer = layers[index]
            val factor = ParallaxController.layerFactor(index, layers.size)

            Image(
                bitmap = layer.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // ParallaxOffset is expressed in dp.
                        translationX = (offset.x * factor).dp.toPx()
                        translationY = (offset.y * factor).dp.toPx()
                        // Overscan so a fully shifted layer never uncovers the screen edge.
                        val margin = 2 * ParallaxController.MAX_OFFSET_DP.dp.toPx()
                        if (size.width > 0f && size.height > 0f) {
                            // Same zoom on both axes to keep ContentScale.Crop's proportions.
                            val zoom = 1f + margin / minOf(size.width, size.height)
                            scaleX = zoom
                            scaleY = zoom
                        }
                    }
            )
        }
    }
}
