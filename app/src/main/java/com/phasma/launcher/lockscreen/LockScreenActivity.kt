package com.phasma.launcher.lockscreen

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.phasma.launcher.core.theme.PhasmaTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Lock screen Activity for Device Admin mode.
 * Uses FLAG_SHOW_WHEN_LOCKED (declared in manifest via showWhenLocked="true")
 * to display over the system lock screen.
 *
 * Fallback: On Android 14+ where FLAG_DISMISS_KEYGUARD may be blocked by OEMs,
 * this falls back to overlay mode automatically.
 */
@AndroidEntryPoint
class LockScreenActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            PhasmaTheme {
                LockScreenUI(
                    onUnlock = { finish() },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
