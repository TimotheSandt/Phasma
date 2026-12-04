package com.phasma.launcher.aod

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.phasma.launcher.wallpaper.WallpaperRepository
import com.phasma.launcher.core.theme.LockLookSettings
import com.phasma.launcher.core.theme.AodLayout
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import com.phasma.launcher.core.theme.ThemeSettingsRepository
import com.phasma.launcher.core.theme.PhasmaThemeSettings
import com.phasma.launcher.core.theme.PhasmaLauncherTheme
import android.service.dreams.DreamService
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.viewmodel.compose.viewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * PHASMA screen saver (« Économiseur d'écran », T-59): full screen, not interactive (a touch ends
 * it), dim. Hosts a ComposeView with its own [DreamHostOwner] (lifecycle, ViewModel store, saved
 * state). Only the minimal mode is drawn ([AodMinimalScreen]); burn-in protection is in it (T-61).
 *
 * Declared in the manifest with `BIND_DREAM_SERVICE` and `res/xml/dream_config.xml`.
 */
@AndroidEntryPoint
class CustomDreamService : DreamService() {

    @Inject
    lateinit var widgetSource: AodWidgetSource

    @Inject
    lateinit var themeSettings: ThemeSettingsRepository

    @Inject
    lateinit var lockLook: LockLookSettings

    @Inject
    lateinit var wallpaperRepository: WallpaperRepository

    private var host: DreamHostOwner? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isFullscreen = true
        isInteractive = false
        isScreenBright = false

        val owner = DreamHostOwner().also { host = it }
        owner.create()
        val composeView = ComposeView(this).apply {
            owner.attachTo(this)
            setContent {
                val viewModel: AodViewModel = viewModel(factory = AodViewModel.factory(widgetSource))
                // The launcher's theme (T-106): the clock follows its dot font.
                val theme by themeSettings.settings.collectAsState(initial = PhasmaThemeSettings.DEFAULT)
                // VE2 (T-115): the level lines of the active wallpaper, drawn once off the main thread.
                val layout by lockLook.aodLayout.collectAsState(initial = AodLayout.DEFAULT)
                val wallpaper by wallpaperRepository.activeWallpaper.collectAsState(initial = null)
                var contours by remember { mutableStateOf<ImageBitmap?>(null) }
                LaunchedEffect(layout, wallpaper?.id, wallpaper?.layerPathsJson) {
                    contours = if (layout != AodLayout.CONTOURS) null else withContext(Dispatchers.Default) {
                        val layers = wallpaperRepository.loadLayerBitmaps(wallpaper, maxDimension = CONTOUR_DECODE)
                        AodContours.render(layers)?.asImageBitmap().also { layers.forEach(Bitmap::recycle) }
                    }
                }
                PhasmaLauncherTheme(theme, darkTheme = true) {
                    AodContent(viewModel, contours = contours)
                }
            }
        }
        setContentView(composeView)
    }

    private companion object {
        /** Longest side of the layers read for the level lines: enough for fine lines, little memory. */
        const val CONTOUR_DECODE = 1024
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        host?.start()
    }

    override fun onDreamingStopped() {
        host?.stop()
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        host?.destroy()
        host = null
        super.onDetachedFromWindow()
    }
}
