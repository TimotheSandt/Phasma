package com.phasma.launcher.lockscreen

import android.app.admin.DeviceAdminReceiver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

// ─── Entry point for non-Hilt components ─────────────────────────────────────

@EntryPoint
@InstallIn(SingletonComponent::class)
interface LockScreenManagerEntryPoint {
    fun lockScreenManager(): LockScreenManager
}

// ─── Device Admin receiver ────────────────────────────────────────────────────

/**
 * Device Admin receiver for full lock screen replacement mode.
 * Allows PHASMA to use DevicePolicyManager.lockNow() (v0.7).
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
        // TODO (v0.7): Notify LockScreenManager to switch to overlay mode
    }
}

// ─── Boot receiver ────────────────────────────────────────────────────────────

/**
 * Restarts the lock screen service after a device reboot.
 * Reads isLockScreenEnabled from DataStore via Hilt EntryPointAccessors.
 */
class BootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "PhasmaBootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        Log.d(TAG, "Boot completed — checking lock screen state")
        val pendingResult = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val entryPoint = EntryPointAccessors.fromApplication(
                    context.applicationContext,
                    LockScreenManagerEntryPoint::class.java
                )
                val isEnabled = entryPoint.lockScreenManager().isLockScreenEnabled.first()
                if (isEnabled) {
                    Log.d(TAG, "Lock screen was enabled — restarting overlay service")
                    ContextCompat.startForegroundService(
                        context,
                        Intent(context, LockScreenOverlayService::class.java)
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
