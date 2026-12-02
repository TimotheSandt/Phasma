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
 * Device Admin receiver: only lets PHASMA call DevicePolicyManager.lockNow()
 * ([LockScreenManager.lockNow]). The lock screen does not need it (T-62); not asked by the
 * onboarding (docs/QUESTIONS.md Q-32).
 */
class CustomDeviceAdminReceiver : DeviceAdminReceiver() {

    companion object {
        private const val TAG = "PhasmaDeviceAdmin"
    }

    override fun onEnabled(context: Context, intent: Intent) {
        Log.d(TAG, "Device admin enabled — lockNow() available")
    }

    override fun onDisabled(context: Context, intent: Intent) {
        // The lock screen mode does not depend on Device Admin: nothing to switch.
        Log.d(TAG, "Device admin disabled — lockNow() unavailable")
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
                val manager = entryPoint.lockScreenManager()
                // Activity mode needs no service: LauncherActivity (HOME) registers the screen receiver.
                if (manager.isLockScreenEnabled.first() && manager.mode.first() == LockScreenMode.OVERLAY) {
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
