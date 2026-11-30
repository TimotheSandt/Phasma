package com.phasma.launcher.wallpaper

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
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
    Box(modifier = modifier.fillMaxSize()) {
        layers.forEachIndexed { index, layer ->
            val layerOffset = parallaxController.getOffsetForLayer(index, layers.size)

            Image(
                bitmap = layer.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = layerOffset.x
                        translationY = layerOffset.y
                    }
            )
        }
    }
}
