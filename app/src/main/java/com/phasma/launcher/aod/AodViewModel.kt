package com.phasma.launcher.aod

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

enum class AodMode {
    SHARED,   // Reuses lock screen UI
    MINIMAL,  // Large clock, date, 2 widgets max, black OLED
}

/**
 * ViewModel of the AOD, created by [CustomDreamService] (a DreamService is not a ComponentActivity:
 * no `hiltViewModel()`, the service injects [AodWidgetSource] and gives [factory] to `viewModel()`).
 */
class AodViewModel(source: AodWidgetSource) : ViewModel() {

    /** Only the minimal mode exists (shared mode: docs/GAPS.md). */
    val mode: AodMode = AodMode.MINIMAL

    /** Widgets under the clock; followed only while the AOD is shown. A read error shows none. */
    val widgets: StateFlow<AodWidgets> = source.observe()
        .catch { e ->
            if (e is CancellationException) throw e
            Log.w(TAG, "AOD widgets not shown", e)
            emit(AodWidgets.EMPTY)
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AodWidgets.EMPTY)

    companion object {
        private const val TAG = "Aod"

        fun factory(source: AodWidgetSource): ViewModelProvider.Factory = viewModelFactory {
            initializer { AodViewModel(source) }
        }
    }
}
