package com.phasma.launcher.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Dynamically registered receiver for SCREEN_ON, SCREEN_OFF, USER_PRESENT.
 * Coordinates with LockScreenManager to show/hide the lock screen overlay.
 *
 * Note: Since Android 8.0 (API 26), these receivers cannot be declared
 * statically in the manifest — they must be registered via registerReceiver().
 */
class ScreenEventReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "ScreenEventReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_SCREEN_OFF -> {
                Log.d(TAG, "Screen OFF — preparing lock screen")
                // TODO: Suspend SensorManager (parallax)
                // TODO: Trigger lock screen display via LockScreenManager
            }
            Intent.ACTION_SCREEN_ON -> {
                Log.d(TAG, "Screen ON — showing lock screen")
                // TODO: Show lock screen overlay or start LockScreenActivity
            }
            Intent.ACTION_USER_PRESENT -> {
                Log.d(TAG, "User present — removing lock screen")
                // TODO: Remove overlay / finish LockScreenActivity
            }
        }
    }
}
