package com.phasma.launcher.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.phasma.launcher.core.theme.PhasmaTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Settings screen for PHASMA.
 * Sections include:
 *  - Lock screen mode (overlay vs Device Admin)
 *  - Wallpaper & depth settings
 *  - Widget management
 *  - Screen States configuration
 *  - Default States management
 *  - AOD configuration
 *  - Grid & dock customization
 *  - About & permissions
 */
@AndroidEntryPoint
class SettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PhasmaTheme {
                SettingsScreen(
                    onBack = { finish() },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
