package com.phasma.launcher.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns PHASMA's [AppWidgetHost] (T-31): listening lifecycle, appWidgetId allocation / release,
 * binding and host views. Must be used from the main thread.
 *
 * The host listens only while the launcher is started: [lifecycleObserver] is attached to
 * `LauncherActivity`, so providers stop pushing RemoteViews updates once the home is hidden.
 */
@Singleton
class WidgetHostManager @Inject constructor(
    @ApplicationContext private val context: Context
) {

    companion object {
        private const val HOST_ID = 1337
        private const val TAG = "WidgetHostManager"
    }

    private val appWidgetHost = AppWidgetHost(context, HOST_ID)
    private val appWidgetManager = AppWidgetManager.getInstance(context)

    /** Starts listening on ON_START and stops on ON_STOP of the observed lifecycle. */
    val lifecycleObserver: DefaultLifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) = startListening()
        override fun onStop(owner: LifecycleOwner) = stopListening()
    }

    fun startListening() {
        // Can fail when the AppWidgetService is unavailable (e.g. during a system update):
        // widgets then show their last state, the launcher itself must keep working.
        runCatching { appWidgetHost.startListening() }
            .onFailure { Log.w(TAG, "startListening failed", it) }
    }

    fun stopListening() {
        runCatching { appWidgetHost.stopListening() }
            .onFailure { Log.w(TAG, "stopListening failed", it) }
    }

    /** Allocate a new widget ID for binding. */
    fun allocateWidgetId(): Int = appWidgetHost.allocateAppWidgetId()

    /** Release a widget ID (cancelled add flow or removed widget). */
    fun deleteWidget(appWidgetId: Int) {
        appWidgetHost.deleteAppWidgetId(appWidgetId)
    }

    /** Provider metadata, or null when the id is not bound (or its app was uninstalled). */
    fun getWidgetInfo(appWidgetId: Int): AppWidgetProviderInfo? =
        appWidgetManager.getAppWidgetInfo(appWidgetId)

    fun isBound(appWidgetId: Int): Boolean = getWidgetInfo(appWidgetId) != null

    /** Binds silently if the user already allowed PHASMA to bind widgets; false otherwise. */
    fun bindIfAllowed(appWidgetId: Int, provider: ComponentName): Boolean =
        runCatching { appWidgetManager.bindAppWidgetIdIfAllowed(appWidgetId, provider) }
            .onFailure { Log.w(TAG, "bindAppWidgetIdIfAllowed failed", it) }
            .getOrDefault(false)

    /** Create a host view for a bound widget. */
    fun createHostView(viewContext: Context, appWidgetId: Int): AppWidgetHostView =
        appWidgetHost.createView(viewContext, appWidgetId, getWidgetInfo(appWidgetId))

    /** Get metadata for all available widget providers on the device. */
    fun getAvailableWidgets(): List<AppWidgetProviderInfo> = appWidgetManager.installedProviders
}
