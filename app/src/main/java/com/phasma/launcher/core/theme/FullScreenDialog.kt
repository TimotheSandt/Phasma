package com.phasma.launcher.core.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * A dialog over the whole screen whose content stays clear of the status bar, the navigation bar,
 * the cut-out and the keyboard (T-123, Timothe's test of 2026-12-05: « certains boutons sont
 * cachés », among them the one that saves a Screen State).
 *
 * The dialog window draws edge to edge; on some phones it gets no insets of its own, and a bar
 * pinned at its bottom ends up under the navigation bar. So the margins are the larger, side by
 * side, of the dialog's own insets (the keyboard among them) and those of the screen behind it.
 */
@Composable
fun FullScreenDialog(
    onDismissRequest: () -> Unit,
    color: Color = MaterialTheme.colorScheme.background,
    content: @Composable BoxScope.() -> Unit,
) {
    // Read in the activity, before the dialog window exists: its insets are known there.
    val outer = WindowInsets.safeDrawing.asPaddingValues()
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val inner = WindowInsets.safeDrawing.asPaddingValues()
        val direction = LocalLayoutDirection.current
        Surface(modifier = Modifier.fillMaxSize(), color = color) {
            Box(modifier = Modifier.fillMaxSize().padding(SafeMargins.larger(outer, inner, direction)), content = content)
        }
    }
}

/** Side-by-side larger of two sets of margins (T-123). Pure, unit-tested. */
internal object SafeMargins {
    fun larger(a: PaddingValues, b: PaddingValues, direction: LayoutDirection): PaddingValues = PaddingValues(
        start = max(a.calculateStartPadding(direction), b.calculateStartPadding(direction)),
        top = max(a.calculateTopPadding(), b.calculateTopPadding()),
        end = max(a.calculateEndPadding(direction), b.calculateEndPadding(direction)),
        bottom = max(a.calculateBottomPadding(), b.calculateBottomPadding()),
    )

    private fun max(a: Dp, b: Dp): Dp = if (a >= b) a else b
}
