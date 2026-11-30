package com.phasma.launcher.widgets

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.core.data.entity.WidgetEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Home-screen side of system widgets (T-31 / T-32): add flow steps, per-page lists, removal.
 * Kept apart from HomeViewModel so the widget code stays in `widgets/`.
 */
@HiltViewModel
class SystemWidgetsViewModel @Inject constructor(
    private val hostManager: WidgetHostManager,
    private val repository: SystemWidgetRepository,
) : ViewModel() {

    fun widgetsForPage(pageIndex: Int): Flow<List<WidgetEntity>> = repository.observePage(pageIndex)

    fun allocateWidgetId(): Int = hostManager.allocateWidgetId()

    fun isBound(appWidgetId: Int): Boolean = hostManager.isBound(appWidgetId)

    fun bindIfAllowed(appWidgetId: Int, provider: ComponentName): Boolean =
        hostManager.bindIfAllowed(appWidgetId, provider)

    fun widgetInfo(appWidgetId: Int): AppWidgetProviderInfo? = hostManager.getWidgetInfo(appWidgetId)

    fun createHostView(context: Context, appWidgetId: Int): AppWidgetHostView =
        hostManager.createHostView(context, appWidgetId)

    /** Add flow cancelled at any step: give the id back to the system. */
    fun discard(appWidgetId: Int) {
        hostManager.deleteWidget(appWidgetId)
    }

    /** Add flow succeeded: persist the widget on [pageIndex] (sizes are the provider's minimum, in dp). */
    fun commit(appWidgetId: Int, pageIndex: Int, minWidthDp: Float, minHeightDp: Float) {
        viewModelScope.launch { repository.add(appWidgetId, pageIndex, minWidthDp, minHeightDp) }
    }

    fun remove(widget: WidgetEntity) {
        hostManager.deleteWidget(widget.appWidgetId)
        viewModelScope.launch { repository.remove(widget) }
    }
}
