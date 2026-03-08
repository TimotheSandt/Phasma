package com.phasma.launcher.aod

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Root composable for the AOD screen.
 * Delegates to either shared lock screen UI or minimal AOD screen
 * based on user preference.
 */
@Composable
fun AodContent(
    modifier: Modifier = Modifier
) {
    // TODO: Read mode preference from AodViewModel
    //  - Mode.SHARED → render LockScreenUI
    //  - Mode.MINIMAL → render AodMinimalScreen

    AodMinimalScreen(modifier = modifier)
}
