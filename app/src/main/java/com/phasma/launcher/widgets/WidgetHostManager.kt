package com.phasma.launcher.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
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

    /** True when the provider of [appWidgetId] has a settings screen ("Configurer", T-84). */
    fun canReconfigure(appWidgetId: Int): Boolean = getWidgetInfo(appWidgetId)?.configure != null

    /**
     * Opens the settings screen of widget [appWidgetId] again (T-84), through the host: it also
     * starts a configuration activity that is not exported. False when it could not be started.
     */
    fun startReconfigure(activity: android.app.Activity, appWidgetId: Int, requestCode: Int): Boolean = try {
        appWidgetHost.startAppWidgetConfigureActivityForResult(activity, appWidgetId, 0, requestCode, null)
        true
    } catch (e: android.content.ActivityNotFoundException) {
        Log.w(TAG, "No settings screen for widget $appWidgetId", e)
        false
    } catch (e: SecurityException) {
        Log.w(TAG, "Settings screen of widget $appWidgetId refused", e)
        false
    }

    /**
     * True if PHASMA's host holds at least one bound widget, i.e. the user allowed PHASMA to bind
     * one at least once (onboarding, T-63). Binder calls: not on the main thread.
     */
    fun hasBoundWidget(): Boolean =
        runCatching { appWidgetHost.appWidgetIds.any(::isBound) }
            .onFailure { Log.w(TAG, "Widget ids not readable", it) }
            .getOrDefault(false)

    /** Binds silently if the user already allowed PHASMA to bind widgets; false otherwise. */
    fun bindIfAllowed(appWidgetId: Int, provider: ComponentName): Boolean =
        runCatching { appWidgetManager.bindAppWidgetIdIfAllowed(appWidgetId, provider) }
            .onFailure { Log.w(TAG, "bindAppWidgetIdIfAllowed failed", it) }
            .getOrDefault(false)

    /** Create a host view for a bound widget. */
    fun createHostView(viewContext: Context, appWidgetId: Int): AppWidgetHostView =
        appWidgetHost.createView(viewContext, appWidgetId, getWidgetInfo(appWidgetId))

    /**
     * Sizes the provider of [appWidgetId] accepts, in dp ([WidgetSizing]), with the padding of
     * its host view; null when it is not
     * bound. `maxResizeWidth` / `maxResizeHeight` exist from Android 12 only (0 before: no maximum).
     */
    fun sizeSpec(appWidgetId: Int): WidgetSizeSpec? {
        val info = getWidgetInfo(appWidgetId) ?: return null
        val density = context.resources.displayMetrics.density
        val hasMax = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        // The padding AppWidgetHostView puts around the provider's content: counted in the cells
        // and in the measured size, and taken off again by updateAppWidgetSize (reportSize).
        val padding = AppWidgetHostView.getDefaultPaddingForWidget(context, info.provider, null)
        return WidgetSizeSpec(
            minWidthDp = info.minWidth / density,
            minHeightDp = info.minHeight / density,
            minResizeWidthDp = info.minResizeWidth / density,
            minResizeHeightDp = info.minResizeHeight / density,
            maxResizeWidthDp = if (hasMax) info.maxResizeWidth / density else 0f,
            maxResizeHeightDp = if (hasMax) info.maxResizeHeight / density else 0f,
            resizeHorizontal = info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0,
            resizeVertical = info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0,
            paddingWidthDp = (padding.left + padding.right) / density,
            paddingHeightDp = (padding.top + padding.bottom) / density,
        )
    }

    /**
     * Tells the provider the size its widget is laid out at, in dp (options `appWidgetSizes` from
     * Android 12, min / max width and height before). Failures are logged: the widget keeps working.
     */
    fun reportSize(hostView: AppWidgetHostView, widthDp: Float, heightDp: Float) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                hostView.updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp, heightDp)))
            } else {
                val w = widthDp.toInt()
                val h = heightDp.toInt()
                @Suppress("DEPRECATION")
                hostView.updateAppWidgetSize(Bundle(), w, h, w, h)
            }
        }.onFailure { Log.w(TAG, "updateAppWidgetSize failed", it) }
    }

    /** Get metadata for all available widget providers on the device. */
    fun getAvailableWidgets(): List<AppWidgetProviderInfo> = appWidgetManager.installedProviders
}
