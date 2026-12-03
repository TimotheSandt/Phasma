package com.phasma.launcher.widgets

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    /** System and JSON widgets drawn on a page's grid. */
    fun widgetsForPage(pageIndex: Int): Flow<List<WidgetEntity>> = repository.observePage(pageIndex)

    fun allocateWidgetId(): Int = hostManager.allocateWidgetId()

    fun isBound(appWidgetId: Int): Boolean = hostManager.isBound(appWidgetId)

    fun bindIfAllowed(appWidgetId: Int, provider: ComponentName): Boolean =
        hostManager.bindIfAllowed(appWidgetId, provider)

    fun widgetInfo(appWidgetId: Int): AppWidgetProviderInfo? = hostManager.getWidgetInfo(appWidgetId)

    /** "Configurer" (T-84): offered when the provider has a settings screen. */
    fun canReconfigure(appWidgetId: Int): Boolean = hostManager.canReconfigure(appWidgetId)

    /** Opens the settings screen of [appWidgetId] again; a message when it cannot be opened. */
    fun reconfigure(activity: android.app.Activity, appWidgetId: Int) {
        if (!hostManager.startReconfigure(activity, appWidgetId, RECONFIGURE_REQUEST)) {
            _errors.trySend("Impossible d'ouvrir les réglages de ce widget")
        }
    }

    fun createHostView(context: Context, appWidgetId: Int): AppWidgetHostView =
        hostManager.createHostView(context, appWidgetId)

    /** Sizes the provider accepts (dp), null when the widget is not bound. */
    fun sizeSpec(appWidgetId: Int): WidgetSizeSpec? = hostManager.sizeSpec(appWidgetId)

    /** Tells the provider the size its widget is laid out at (dp), on every size change. */
    fun reportSize(hostView: AppWidgetHostView, widthDp: Float, heightDp: Float) =
        hostManager.reportSize(hostView, widthDp, heightDp)

    /** Add flow cancelled at any step: give the id back to the system. */
    fun discard(appWidgetId: Int) {
        hostManager.deleteWidget(appWidgetId)
    }

    /** Add flow succeeded: persist the widget on [pageIndex] (sizes are the provider's minimum, in dp). */
    fun commit(appWidgetId: Int, pageIndex: Int, minWidthDp: Float, minHeightDp: Float, grid: GridSize) {
        viewModelScope.launch {
            try {
                repository.add(appWidgetId, pageIndex, minWidthDp, minHeightDp, grid)
            } catch (e: CancellationException) {
                // Cancelled (screen closed) before or during the insert: the id is released only if
                // no row holds it, otherwise the stored widget would lose its host id.
                withContext(NonCancellable) {
                    val stored = try {
                        repository.isStored(appWidgetId)
                    } catch (check: Exception) {
                        Log.w(TAG, "Widget $appWidgetId: storage check failed, id kept", check)
                        true
                    }
                    if (!stored) hostManager.deleteWidget(appWidgetId)
                }
                throw e
            } catch (e: NoRoomForWidgetException) {
                hostManager.deleteWidget(appWidgetId)
                _errors.trySend(e.message.orEmpty())
            } catch (e: Exception) {
                Log.e(TAG, "Saving widget $appWidgetId failed", e)
                hostManager.deleteWidget(appWidgetId) // not persisted: the id would leak
                _errors.trySend("Impossible d'ajouter le widget")
            }
        }
    }

    /**
     * Adds an official PHASMA widget (T-74) on [pageIndex], off the main thread; a Toast if it does
     * not fit. [preferred]: a favorite's stored size, tried first (T-73).
     */
    fun addOfficial(kind: OfficialWidgetKind, pageIndex: Int, grid: GridSize, preferred: Pair<Int, Int>? = null) {
        viewModelScope.launch {
            try {
                repository.addOfficial(kind, pageIndex, grid, preferred)
            } catch (e: CancellationException) {
                throw e
            } catch (e: NoRoomForWidgetException) {
                _errors.trySend(e.message.orEmpty())
            } catch (e: Exception) {
                Log.e(TAG, "Adding official widget ${kind.id} failed", e)
                _errors.trySend("Impossible d'ajouter le widget")
            }
        }
    }

    /**
     * Moves or resizes [widget] to [rect] (T-33), off the main thread. [onFailed] runs on the
     * main thread if nothing was stored, so the UI can go back to the last valid position.
     */
    fun updatePlacement(widget: WidgetEntity, rect: GridRect, grid: GridSize, onFailed: () -> Unit) {
        viewModelScope.launch {
            val stored = try {
                repository.updatePlacement(widget, rect, grid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Moving widget ${widget.widgetId} failed", e)
                false
            }
            if (!stored) {
                onFailed()
                _errors.trySend("Impossible de placer le widget ici")
            }
        }
    }

    /** Puts [widget] at depth [depthLayerIndex] (T-30), off the main thread; a Toast if nothing was stored. */
    fun updateDepth(widget: WidgetEntity, depthLayerIndex: Int) {
        viewModelScope.launch {
            val stored = try {
                repository.updateDepth(widget.widgetId, depthLayerIndex)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Changing the depth of widget ${widget.widgetId} failed", e)
                false
            }
            if (!stored) _errors.trySend("Impossible de changer la profondeur du widget")
        }
    }

    /** Removes the row first, then releases the id: a failed delete leaves the widget working. */
    fun remove(widget: WidgetEntity) {
        viewModelScope.launch {
            try {
                repository.remove(widget)
                // Only Android widgets hold an appWidgetId (official ones keep -1, T-74).
                if (widget.type == WidgetType.SYSTEM) hostManager.deleteWidget(widget.appWidgetId)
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

        /** The result is not read: the widget updates itself once its settings are saved. */
        const val RECONFIGURE_REQUEST = 0x5743
    }
}
