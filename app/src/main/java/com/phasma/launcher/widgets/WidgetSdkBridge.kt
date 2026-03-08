package com.phasma.launcher.widgets

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bridge for custom SDK widgets (external APKs).
 * Binds to the external widget service, verifies its signature,
 * and relays depth, Screen State, and theme information.
 */
@Singleton
class WidgetSdkBridge @Inject constructor(
    @ApplicationContext private val context: Context
) {

    /**
     * Bind to an external widget SDK APK.
     * @param packageName Package name of the SDK widget APK
     * @param serviceName Service class name to bind to
     */
    fun bindWidget(packageName: String, serviceName: String) {
        // TODO: Verify APK signature before binding
        val intent = Intent().apply {
            component = ComponentName(packageName, serviceName)
        }
        context.bindService(intent, widgetServiceConnection, Context.BIND_AUTO_CREATE)
    }

    fun unbindWidget() {
        try {
            context.unbindService(widgetServiceConnection)
        } catch (e: IllegalArgumentException) {
            // Service not bound
        }
    }

    private val widgetServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            // TODO: Establish communication with the SDK widget
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            // TODO: Handle disconnection
        }
    }
}
