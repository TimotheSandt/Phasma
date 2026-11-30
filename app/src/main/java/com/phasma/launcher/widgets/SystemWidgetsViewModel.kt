package com.phasma.launcher.widgets

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.core.data.entity.WidgetEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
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

    private val _errors = Channel<String>(Channel.BUFFERED)

    /** User-facing error messages (each delivered once), shown as a Toast by the home screen. */
    val errors: Flow<String> = _errors.receiveAsFlow()

    /** System and JSON widgets of a page, in stack order. */
    fun stackForPage(pageIndex: Int): Flow<List<WidgetEntity>> = repository.observeStack(pageIndex)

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
        viewModelScope.launch {
            try {
                repository.add(appWidgetId, pageIndex, minWidthDp, minHeightDp)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Saving widget $appWidgetId failed", e)
                hostManager.deleteWidget(appWidgetId) // not persisted: the id would leak
                _errors.trySend("Impossible d'ajouter le widget")
            }
        }
    }

    /** Removes the row first, then releases the id: a failed delete leaves the widget working. */
    fun remove(widget: WidgetEntity) {
        viewModelScope.launch {
            try {
                repository.remove(widget)
                hostManager.deleteWidget(widget.appWidgetId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Removing widget ${widget.widgetId} failed", e)
                _errors.trySend("Impossible de retirer le widget")
            }
        }
    }

    private companion object {
        const val TAG = "SystemWidgetsViewModel"
    }
}
