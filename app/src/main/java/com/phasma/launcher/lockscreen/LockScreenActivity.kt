package com.phasma.launcher.lockscreen

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.theme.PhasmaTheme
import com.phasma.launcher.wallpaper.WallpaperRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Lock screen Activity for Device Admin mode.
 * Uses showWhenLocked="true" (declared in manifest) to display
 * over the system lock screen.
 *
 * In Device Admin mode, LockScreenActivity is the single entry point;
 * LockScreenOverlayService is NOT running at the same time.
 */
@AndroidEntryPoint
class LockScreenActivity : ComponentActivity() {

    @Inject
    lateinit var wallpaperRepository: WallpaperRepository

    @Inject
    lateinit var lockScreenManager: LockScreenManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val activeWallpaper by wallpaperRepository.activeWallpaper.collectAsState(initial = null)
            val screenState by lockScreenManager.screenState.collectAsStateWithLifecycle()
            PhasmaTheme {
                LockScreenUI(
                    onUnlock = { finish() },
                    wallpaperPath = activeWallpaper?.originalImagePath,
                    screenState = screenState,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
