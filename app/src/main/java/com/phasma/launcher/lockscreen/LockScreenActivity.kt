package com.phasma.launcher.lockscreen

import com.phasma.launcher.core.theme.LockLookSettings
import com.phasma.launcher.core.theme.LockLayout
import com.phasma.launcher.core.theme.LockLook
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.theme.PhasmaLauncherTheme
import com.phasma.launcher.core.theme.PhasmaThemeSettings
import com.phasma.launcher.core.theme.ThemeSettingsRepository
import com.phasma.launcher.wallpaper.WallpaperRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * PHASMA lock screen in activity mode (T-62, default [LockScreenMode.ACTIVITY]), started at screen
 * off by [LockScreenManager.onScreenOff].
 *
 * Shown over the system keyguard (`setShowWhenLocked`; window flag on API 26), never instead of it.
 * Never `turnScreenOn`: started while the screen goes off, it is ready for the next screen on and
 * must not wake the screen (review #61). The swipe up asks the system to dismiss the keyguard
 * (`KeyguardManager.requestDismissKeyguard`, which shows its code / fingerprint prompt) and the
 * activity closes only once the keyguard is gone ([LockScreenPolicy.onUnlock]). FLAG_DISMISS_KEYGUARD
 * is never used. Needs no Device Admin.
 */
@AndroidEntryPoint
class LockScreenActivity : ComponentActivity() {

    private companion object {
        const val TAG = "LockScreenActivity"
    }

    @Inject
    lateinit var themeSettings: ThemeSettingsRepository

    @Inject
    lateinit var wallpaperRepository: WallpaperRepository

    @Inject
    lateinit var lockScreenManager: LockScreenManager

    @Inject
    lateinit var lockLook: LockLookSettings

    private val keyguardManager by lazy { getSystemService(KeyguardManager::class.java) }

    /** Secure keyguard locked when last shown: read again at every start (lock delay, review #61). */
    private val keyguardWatch = KeyguardWatch()

    private val userPresentReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (keyguardWatch.closeOnUserPresent()) finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverKeyguard()
        rememberKeyguard()
        registerReceiver(userPresentReceiver, IntentFilter(Intent.ACTION_USER_PRESENT))

        setContent {
            val activeWallpaper by wallpaperRepository.lockWallpaper.collectAsStateWithLifecycle(initialValue = null) // T-128: its own, or the home's
            val screenState by lockScreenManager.screenState.collectAsStateWithLifecycle()
            val theme by themeSettings.settings.collectAsStateWithLifecycle(initialValue = PhasmaThemeSettings.DEFAULT)
            val layout by lockLook.lockLayout.collectAsStateWithLifecycle(initialValue = LockLayout.DEFAULT)
            val look by lockLook.lockLook.collectAsStateWithLifecycle(initialValue = LockLook.DEFAULT)
            val subject = rememberSubjectLayer(activeWallpaper, layout, wallpaperRepository)
            PhasmaLauncherTheme(theme, darkTheme = true) {
                LockScreenUI(
                    onUnlock = ::unlock,
                    wallpaperPath = activeWallpaper?.originalImagePath,
                    screenState = screenState,
                    layout = layout,
                    subject = subject,
                    look = look,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Started again at a new screen off (singleInstance): the keyguard may have changed.
        rememberKeyguard()
    }

    override fun onStart() {
        super.onStart()
        // Screen on: with a lock delay the keyguard was not locked yet at screen off, it may be now.
        rememberKeyguard()
    }

    override fun onDestroy() {
        unregisterReceiver(userPresentReceiver)
        super.onDestroy()
    }

    private fun rememberKeyguard() {
        keyguardWatch.onShown(keyguardManager.isKeyguardLocked, keyguardManager.isKeyguardSecure)
    }

    private fun showOverKeyguard() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
    }

    private fun unlock() {
        when (LockScreenPolicy.onUnlock(keyguardManager.isKeyguardLocked)) {
            UnlockAction.FINISH -> finish()
            UnlockAction.REQUEST_DISMISS_KEYGUARD -> keyguardManager.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() = finish()

                    // Cancelled (back on the prompt) or impossible: stay, over the keyguard.
                    override fun onDismissCancelled() {
                        Log.d(TAG, "Keyguard dismiss cancelled")
                    }

                    override fun onDismissError() {
                        Log.w(TAG, "Keyguard dismiss failed")
                    }
                },
            )
        }
    }
}
