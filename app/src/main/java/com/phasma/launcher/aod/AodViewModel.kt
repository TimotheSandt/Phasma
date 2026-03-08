package com.phasma.launcher.aod

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

enum class AodMode {
    SHARED,   // Reuses lock screen UI
    MINIMAL,  // Large clock, date, 2 widgets max, black OLED
}

/**
 * ViewModel for AOD configuration.
 */
@HiltViewModel
class AodViewModel @Inject constructor() : ViewModel() {

    // TODO: Read AOD mode from DataStore
    val mode: AodMode = AodMode.MINIMAL
}
