package com.phasma.launcher.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.phasma.launcher.lockscreen.LockScreenManager
import com.phasma.launcher.lockscreen.LockScreenManagerEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Dynamically registered receiver for SCREEN_ON, SCREEN_OFF, USER_PRESENT.
 * Registered/unregistered by LauncherActivity.
 *
 * Routes events to [LockScreenManager], which reads the enabled flag and the mode (DataStore) and
 * applies `LockScreenPolicy` (T-62): lock screen activity started at screen off, or the overlay.
 *
 * Note: Since Android 8.0 (API 26), these broadcasts cannot be received
 * by statically declared receivers — dynamic registration is required.
 */
class ScreenEventReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "ScreenEventReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_SCREEN_ON && action != Intent.ACTION_SCREEN_OFF && action != Intent.ACTION_USER_PRESENT) return
        Log.d(TAG, "Screen event $action")
        val manager = EntryPointAccessors
            .fromApplication(context.applicationContext, LockScreenManagerEntryPoint::class.java)
            .lockScreenManager()
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    Intent.ACTION_SCREEN_OFF -> manager.onScreenOff()
                    Intent.ACTION_SCREEN_ON -> manager.onScreenOn()
                    Intent.ACTION_USER_PRESENT -> manager.onUserPresent()
                }
            } finally {
                pending.finish()
            }
        }
    }
}
