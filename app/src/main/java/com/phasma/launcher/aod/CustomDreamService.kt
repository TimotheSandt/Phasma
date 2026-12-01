package com.phasma.launcher.aod

import android.service.dreams.DreamService
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.phasma.launcher.core.theme.PhasmaTheme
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
                PhasmaTheme(darkTheme = true, dynamicColor = false) {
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
