package com.phasma.launcher.lockscreen

import com.phasma.launcher.core.theme.LockLookSettings
import com.phasma.launcher.core.theme.LockLayout
import com.phasma.launcher.core.theme.LockLook
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.R
import com.phasma.launcher.core.ComposeViewLifecycleOwner
import com.phasma.launcher.core.theme.PhasmaLauncherTheme
import com.phasma.launcher.core.theme.PhasmaThemeSettings
import com.phasma.launcher.core.theme.ThemeSettingsRepository
import com.phasma.launcher.wallpaper.WallpaperRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground service that displays the custom lock screen as a
 * TYPE_APPLICATION_OVERLAY window (requires SYSTEM_ALERT_WINDOW permission).
 *
 * Overlay mode (not the default since T-62, [LockScreenMode]): Android hides app overlay windows
 * while the keyguard is shown, FLAG_SHOW_WHEN_LOCKED only applies to activities. The swipe removes
 * the overlay only; the system keyguard stays behind it.
 *
 * Lifecycle:
 *  - Service starts when lock screen is enabled in overlay mode (LockScreenManager.enable).
 *  - Overlay is added/removed on SCREEN_ON / USER_PRESENT via ScreenEventReceiver.
 *  - Service is START_STICKY; it restarts automatically if killed.
 */
@AndroidEntryPoint
class LockScreenOverlayService : Service() {

    companion object {
        const val ACTION_SHOW_OVERLAY = "com.phasma.launcher.SHOW_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "com.phasma.launcher.HIDE_OVERLAY"

        private const val CHANNEL_ID = "phasma_lock_screen"
        private const val NOTIFICATION_ID = 1001
        private const val TAG = "LockScreenOverlay"
    }

    @Inject
    lateinit var themeSettings: ThemeSettingsRepository

    @Inject
    lateinit var lockScreenManager: LockScreenManager

    @Inject
    lateinit var lockLook: LockLookSettings

    @Inject
    lateinit var wallpaperRepository: WallpaperRepository

    private var overlayView: ComposeView? = null
    private var overlayLifecycleOwner: ComposeViewLifecycleOwner? = null

    private val windowManager by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, createNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW_OVERLAY -> serviceScope.launch {
                val enabled = lockScreenManager.isLockScreenEnabled.first()
                if (enabled) showOverlay()
            }
            ACTION_HIDE_OVERLAY -> removeOverlay()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        removeOverlay()
        serviceScope.cancel()
    }

    // -------------------------------------------------------------------------

    private fun showOverlay() {
        if (overlayView != null) return // Already showing
        if (!Settings.canDrawOverlays(this)) {
            // Without SYSTEM_ALERT_WINDOW granted, addView() throws and kills the app.
            // The permission request belongs to onboarding (T-63); until then, skip quietly.
            Log.w(TAG, "Overlay permission not granted — lock screen overlay not shown")
            return
        }

        val owner = ComposeViewLifecycleOwner()
        overlayLifecycleOwner = owner

        val view = ComposeView(this).apply {
            owner.attachToView(this)
            owner.start()
            setContent {
                // Observe wallpaper inside the Compose tree so it updates live
                val activeWallpaper by wallpaperRepository.lockWallpaper // T-128: its own, or the home's
                    .collectAsStateWithLifecycle(initialValue = null)
                val screenState by lockScreenManager.screenState.collectAsStateWithLifecycle()
                val theme by themeSettings.settings.collectAsStateWithLifecycle(initialValue = PhasmaThemeSettings.DEFAULT)
                val layout by lockLook.lockLayout.collectAsStateWithLifecycle(initialValue = LockLayout.DEFAULT)
                val look by lockLook.lockLook.collectAsStateWithLifecycle(initialValue = LockLook.DEFAULT)
                val subject = rememberSubjectLayer(activeWallpaper, layout, wallpaperRepository)
                PhasmaLauncherTheme(theme, darkTheme = true) {
                    LockScreenUI(
                        onUnlock = ::removeOverlay,
                        wallpaperPath = activeWallpaper?.originalImagePath,
                        screenState = screenState,
                        layout = layout,
                        subject = subject,
                        look = look,
                    )
                }
            }
        }
        overlayView = view

        // No FLAG_DISMISS_KEYGUARD (T-62): PHASMA never dismisses the keyguard itself.
        @Suppress("DEPRECATION")
        val overlayFlags =
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            overlayFlags,
            PixelFormat.TRANSLUCENT
        )

        windowManager.addView(view, params)
    }

    private fun removeOverlay() {
        overlayView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        overlayView = null
        overlayLifecycleOwner?.stop()
        overlayLifecycleOwner = null
    }

    // -------------------------------------------------------------------------

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Lock Screen",
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = "PHASMA lock screen service" }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun createNotification(): Notification {
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.lock_screen_notification_title))
            .setContentText(getString(R.string.lock_screen_notification_text))
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .build()
    }
}
