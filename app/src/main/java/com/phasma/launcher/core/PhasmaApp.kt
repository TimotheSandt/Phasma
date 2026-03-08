package com.phasma.launcher.core

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * PHASMA Application class.
 * Entry point for Hilt dependency injection.
 */
@HiltAndroidApp
class PhasmaApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // Singleton initializations are handled by Hilt modules
    }
}
