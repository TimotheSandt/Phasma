package com.phasma.launcher.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages the lifecycle of hosted Android AppWidgets.
 *
 * Classes involved:
 *  - AppWidgetManager: list available widgets, get metadata
 *  - AppWidgetHost: host and manage widget lifecycle
 *  - AppWidgetHostView: Android View displaying RemoteViews
 *  - AndroidView (Compose): wrapper for AppWidgetHostView integration
 */
@Singleton
class WidgetHostManager @Inject constructor(
    @ApplicationContext private val context: Context
) {

    companion object {
        private const val HOST_ID = 1337
    }

    private val appWidgetHost = AppWidgetHost(context, HOST_ID)
    private val appWidgetManager = AppWidgetManager.getInstance(context)

    fun startListening() {
        appWidgetHost.startListening()
    }

    fun stopListening() {
        appWidgetHost.stopListening()
    }

    /**
     * Allocate a new widget ID for binding.
     */
    fun allocateWidgetId(): Int = appWidgetHost.allocateAppWidgetId()

    /**
     * Delete a hosted widget.
     */
    fun deleteWidget(appWidgetId: Int) {
        appWidgetHost.deleteAppWidgetId(appWidgetId)
    }

    /**
     * Create a host view for a bound widget.
     */
    fun createHostView(appWidgetId: Int) = appWidgetHost.createView(
        context,
        appWidgetId,
        appWidgetManager.getAppWidgetInfo(appWidgetId)
    )

    /**
     * Get metadata for all available widget providers on the device.
     */
    fun getAvailableWidgets() = appWidgetManager.installedProviders
}
