package com.phasma.launcher.aod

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
                PhasmaLauncherTheme(theme, darkTheme = true) {
                    AodContent(viewModel)
                }
            }
        }
        setContentView(composeView)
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
