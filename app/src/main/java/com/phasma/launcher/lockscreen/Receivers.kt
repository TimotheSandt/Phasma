package com.phasma.launcher.lockscreen

import android.app.admin.DeviceAdminReceiver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Device Admin receiver for full lock screen replacement.
 * Allows PHASMA to use DevicePolicyManager.lockNow().
 */
class CustomDeviceAdminReceiver : DeviceAdminReceiver() {

    companion object {
        private const val TAG = "PhasmaDeviceAdmin"
    }

    override fun onEnabled(context: Context, intent: Intent) {
        Log.d(TAG, "Device admin enabled — full lock screen replacement active")
    }

    override fun onDisabled(context: Context, intent: Intent) {
        Log.d(TAG, "Device admin disabled — falling back to overlay mode")
        // TODO: Notify LockScreenManager to switch to overlay mode
    }
}

/**
 * Boot receiver that restarts the lock screen service after device reboot.
 */
class BootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "PhasmaBootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Log.d(TAG, "Boot completed — checking lock screen state")
            // TODO: Read lock_screen_enabled from DataStore
            // TODO: If enabled, start LockScreenOverlayService or restore state
        }
    }
}
