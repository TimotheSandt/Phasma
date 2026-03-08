package com.phasma.launcher.lockscreen

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import com.phasma.launcher.R

/**
 * Foreground service that displays the lock screen as a TYPE_APPLICATION_OVERLAY.
 *
 * Flags used:
 *  - FLAG_SHOW_WHEN_LOCKED: display over keyguard
 *  - FLAG_DISMISS_KEYGUARD: bypass system swipe
 *  - FLAG_KEEP_SCREEN_ON: keep screen on while overlay visible
 *  - FLAG_LAYOUT_IN_SCREEN: extend into status/nav bar areas
 *  - FLAG_LAYOUT_NO_LIMITS: ignore insets for full-screen coverage
 */
class LockScreenOverlayService : Service() {

    companion object {
        private const val CHANNEL_ID = "phasma_lock_screen"
        private const val NOTIFICATION_ID = 1001
    }

    private var overlayView: ComposeView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, createNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // TODO: Show overlay with LockScreenUI composable
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        removeOverlay()
    }

    private fun showOverlay() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )

        overlayView = ComposeView(this).apply {
            // TODO: Set content to LockScreenUI composable
            // setViewTreeLifecycleOwner(...)
        }

        wm.addView(overlayView, params)
    }

    private fun removeOverlay() {
        overlayView?.let { view ->
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            wm.removeView(view)
        }
        overlayView = null
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Lock Screen",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "PHASMA lock screen service"
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)
    }

    private fun createNotification(): Notification {
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.lock_screen_notification_title))
            .setContentText(getString(R.string.lock_screen_notification_text))
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .build()
    }
}
