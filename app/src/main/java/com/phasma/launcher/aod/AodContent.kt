package com.phasma.launcher.aod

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
) {
    val widgets by viewModel.widgets.collectAsStateWithLifecycle()
    AodMinimalScreen(widgets = widgets, modifier = modifier)
}
