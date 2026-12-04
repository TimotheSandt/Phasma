package com.phasma.launcher.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.theme.PhasmaLauncherTheme
import com.phasma.launcher.core.theme.ThemeSettingsRepository
import com.phasma.launcher.screenstates.ScreenStateManager
import com.phasma.launcher.widgets.WidgetHostManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/**
 * Main HOME activity — declared with HOME intent-filter in the manifest.
 * Hosts the Compose UI for the home screen, manages screen event receivers,
 * and coordinates with LockScreenManager.
 */
@AndroidEntryPoint
class LauncherActivity : ComponentActivity() {

    @Inject lateinit var widgetHostManager: WidgetHostManager
    @Inject lateinit var themeSettings: ThemeSettingsRepository
    @Inject lateinit var screenStateManager: ScreenStateManager

    private var screenEventReceiver: BroadcastReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        registerScreenEventReceiver()
        // AppWidgetHost listens only while the home is visible (T-31).
        lifecycle.addObserver(widgetHostManager.lifecycleObserver)
        consumeBackPress()

        setContent {
            // T-71: launcher theme (style, rounding, accent), changed in the settings.
            // Nothing is drawn until the stored theme is read: no flash of the default one (review #62).
            // T-110: the active Screen State may impose its own style.
            val theme by remember {
                combine(themeSettings.settings, screenStateManager.activeState) { settings, state -> settings.forState(state?.launcherStyle) }
            }.collectAsStateWithLifecycle(initialValue = null)
            theme?.let { settings ->
                PhasmaLauncherTheme(settings, darkTheme = true) {
                    HomeScreen(modifier = Modifier.fillMaxSize())
                }
            }
        }
    }

    /**
     * Register SCREEN_ON/OFF receivers dynamically (required since Android 8.0+).
     */
    private fun registerScreenEventReceiver() {
        screenEventReceiver = ScreenEventReceiver()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenEventReceiver, filter)
    }

    override fun onDestroy() {
        super.onDestroy()
        screenEventReceiver?.let { unregisterReceiver(it) }
    }

    /**
     * Prevent back press from closing the launcher (standard launcher behavior).
     * Registered first, so Compose `BackHandler`s added later still take priority.
     */
    private fun consumeBackPress() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // No-op: launcher should not close on back press
            }
        })
    }
}
