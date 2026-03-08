package com.phasma.launcher.wallpaper

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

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
    layers: List<Any>, // TODO: Replace with actual layer Bitmap/ImageBitmap type
    modifier: Modifier = Modifier
) {
    val offset by parallaxController.offset.collectAsState()

    Box(modifier = modifier.fillMaxSize()) {
        layers.forEachIndexed { index, layer ->
            val layerOffset = parallaxController.getOffsetForLayer(index, layers.size)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = layerOffset.x
                        translationY = layerOffset.y
                    }
            ) {
                // TODO: Draw the layer bitmap
                //  - Use Image composable with the layer's ImageBitmap
                //  - Insert widgets between layers based on depthLayerIndex
            }
        }
    }
}
