package com.phasma.launcher.widgets

import android.appwidget.AppWidgetProviderInfo
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** State of the built-in widget picker ([WidgetPickerDialog]). */
@HiltViewModel
class WidgetPickerViewModel @Inject constructor(
    private val repository: WidgetPickerRepository,
) : ViewModel() {

    /** Null until the first read of the providers. */
    val catalog: StateFlow<WidgetPickerCatalogData?> = repository.catalog

    /** Called when the picker opens: the cached list is shown, then replaced by a fresh one. */
    fun refresh() {
        viewModelScope.launch { repository.refresh() }
    }

    suspend fun previewImage(info: AppWidgetProviderInfo): ImageBitmap? = repository.previewImage(info)
}
