package com.phasma.launcher.aod

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Root composable for the AOD screen. Only the minimal mode exists: the shared mode (lock screen UI)
 * is listed in docs/GAPS.md.
 */
@Composable
fun AodContent(
    viewModel: AodViewModel,
    modifier: Modifier = Modifier,
    /** VE2 (T-115): the level lines of the wallpaper behind the clock, null without. */
    contours: ImageBitmap? = null,
) {
    val widgets by viewModel.widgets.collectAsStateWithLifecycle()
    AodMinimalScreen(widgets = widgets, contours = contours, modifier = modifier)
}
