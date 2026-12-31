package com.phasma.launcher.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.theme.PhasmaLauncherTheme
import com.phasma.launcher.core.theme.ThemeSettingsRepository
import com.phasma.volume.panneau.ServicePanneau
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Settings of PHASMA (T-64), see [SettingsScreen]. Opened from the home edit bar ("Réglages") and
 * from Android's app info ("Paramètres de l'application", `APPLICATION_PREFERENCES`, Q-31).
 */
@AndroidEntryPoint
class SettingsActivity : ComponentActivity() {

    @Inject lateinit var themeSettings: ThemeSettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            // Nothing is drawn until the stored theme is read: no flash of the default one (review #62).
            val theme by themeSettings.settings.collectAsStateWithLifecycle(initialValue = null)
            theme?.let { settings ->
                PhasmaLauncherTheme(settings) {
                    SettingsScreen(
                        onBack = { finish() },
                        modifier = Modifier.fillMaxSize(),
                        initialGroup = SettingsGroup.SOUND.takeIf { intent.action == ServicePanneau.ACTION_REGLAGES },
                    )
                }
            }
        }
    }
}
