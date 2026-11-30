package com.phasma.launcher.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.phasma.launcher.lockscreen.LockScreenOverlayService

/**
 * Dynamically registered receiver for SCREEN_ON, SCREEN_OFF, USER_PRESENT.
 * Registered/unregistered by LauncherActivity.
 *
 * Routes events to LockScreenOverlayService via intent actions.
 * The service itself checks isLockScreenEnabled before showing the overlay.
 *
 * Note: Since Android 8.0 (API 26), these broadcasts cannot be received
 * by statically declared receivers — dynamic registration is required.
 */
class ScreenEventReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "ScreenEventReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_SCREEN_ON -> {
                Log.d(TAG, "Screen ON — requesting overlay show")
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, LockScreenOverlayService::class.java)
                        .setAction(LockScreenOverlayService.ACTION_SHOW_OVERLAY)
                )
            }

            Intent.ACTION_SCREEN_OFF -> {
                Log.d(TAG, "Screen OFF — hiding overlay")
                // Suspend SensorManager (parallax) — v0.3
                context.startService(
                    Intent(context, LockScreenOverlayService::class.java)
                        .setAction(LockScreenOverlayService.ACTION_HIDE_OVERLAY)
                )
            }

            Intent.ACTION_USER_PRESENT -> {
                Log.d(TAG, "User present — removing lock screen overlay")
                context.startService(
                    Intent(context, LockScreenOverlayService::class.java)
                        .setAction(LockScreenOverlayService.ACTION_HIDE_OVERLAY)
                )
            }
        }
    }
}
