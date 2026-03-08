package com.phasma.launcher.widgets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Composable canvas for placing and arranging widgets.
 * Supports drag & drop with magnetic grid snapping.
 *
 * Widgets are rendered with Z-order based on depthLayerIndex:
 *  - Index 0: foreground (in front of all wallpaper layers)
 *  - Index N: behind wallpaper layer N
 */
@Composable
fun WidgetCanvas(
    widgets: List<WidgetPlacement>,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        widgets
            .sortedBy { it.depthLayerIndex }
            .forEach { widget ->
                // TODO: Render each widget at its position
                //  - System widgets: AndroidView wrapping AppWidgetHostView
                //  - JSON widgets: Custom Compose UI from parsed fields
                //  - SDK widgets: Bridge to external APK rendering
            }
    }
}

/**
 * Widget placement on the canvas.
 */
data class WidgetPlacement(
    val widgetId: String,
    val depthLayerIndex: Int,  // 0 = foreground, N = behind layer N
    val x: Float,
    val y: Float,
    val width: Int,   // Grid units
    val height: Int,  // Grid units
)
