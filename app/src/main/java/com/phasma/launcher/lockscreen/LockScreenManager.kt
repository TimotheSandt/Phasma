package com.phasma.launcher.lockscreen

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Singleton managing the lock screen lifecycle and mode (T-62).
 *
 * Two modes ([LockScreenMode], persisted in DataStore, rules in [LockScreenPolicy]):
 *  - Activity (default): [LockScreenActivity] started at screen off, shown over the system keyguard,
 *    unlock through the keyguard. Needs neither the overlay permission nor Device Admin to draw
 *    (the overlay permission and being the home app let Android start it from the background).
 *  - Overlay (TYPE_APPLICATION_OVERLAY): LockScreenOverlayService + WindowManager.
 *
 * Screen State visuals reach the lock screen through [applyScreenState], called by
 * `StateTransitionEngine` (v0.5, T-49); the overlay and the activity read [screenState].
 */
@Singleton
class LockScreenManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
) {

    companion object {
        private const val TAG = "LockScreen"
        private val KEY_ENABLED = booleanPreferencesKey("lock_screen_enabled")
        private val KEY_MODE = stringPreferencesKey("lock_screen_mode")
    }

    val isLockScreenEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_ENABLED] ?: false
    }

    /** Drawing mode; [LockScreenMode.ACTIVITY] until changed. */
    val mode: Flow<LockScreenMode> = dataStore.data.map { prefs -> LockScreenMode.of(prefs[KEY_MODE]) }

    suspend fun setMode(mode: LockScreenMode) {
        dataStore.edit { it[KEY_MODE] = mode.name }
        if (isLockScreenEnabled.first()) startOrStopOverlayService(mode)
    }

    /** Enable the lock screen; the overlay service runs only in overlay mode. */
    suspend fun enable() {
        dataStore.edit { prefs -> prefs[KEY_ENABLED] = true }
        startOrStopOverlayService(mode.first())
    }

    /** Disable the lock screen and stop the overlay service. */
    suspend fun disable() {
        dataStore.edit { prefs ->
            prefs[KEY_ENABLED] = false
        }
        context.stopService(Intent(context, LockScreenOverlayService::class.java))
    }

    /** SCREEN_OFF (ScreenEventReceiver): start the activity, or hide the overlay. */
    suspend fun onScreenOff() {
        when (LockScreenPolicy.onScreenOff(isLockScreenEnabled.first(), mode.first(), isInCall())) {
            ScreenEventAction.SHOW_ACTIVITY -> showActivity()
            ScreenEventAction.HIDE_OVERLAY -> sendToOverlay(LockScreenOverlayService.ACTION_HIDE_OVERLAY)
            else -> Unit
        }
    }

    /** SCREEN_ON (ScreenEventReceiver): show the overlay in overlay mode. */
    suspend fun onScreenOn() {
        if (LockScreenPolicy.onScreenOn(isLockScreenEnabled.first(), mode.first()) == ScreenEventAction.SHOW_OVERLAY) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, LockScreenOverlayService::class.java).setAction(LockScreenOverlayService.ACTION_SHOW_OVERLAY),
            )
        }
    }

    /** USER_PRESENT: the overlay leaves (the activity listens for it itself). */
    suspend fun onUserPresent() {
        if (mode.first() == LockScreenMode.OVERLAY) sendToOverlay(LockScreenOverlayService.ACTION_HIDE_OVERLAY)
    }

    private fun showActivity() {
        val intent = Intent(context, LockScreenActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        // From the background, Android allows it for the home app and for apps with the overlay
        // permission (onboarding T-63); otherwise it is blocked and only logged by the system.
        runCatching { context.startActivity(intent) }.onFailure { Log.w(TAG, "Lock screen activity not started", it) }
    }

    private fun sendToOverlay(action: String) {
        runCatching {
            context.startService(Intent(context, LockScreenOverlayService::class.java).setAction(action))
        }.onFailure { Log.w(TAG, "Overlay service not reached", it) }
    }

    private fun startOrStopOverlayService(mode: LockScreenMode) {
        val intent = Intent(context, LockScreenOverlayService::class.java)
        if (mode == LockScreenMode.OVERLAY) ContextCompat.startForegroundService(context, intent)
        else context.stopService(intent)
    }

    /** A call is ringing or going on (no permission needed, unlike the telephony call state). */
    private fun isInCall(): Boolean {
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        return audio.mode == AudioManager.MODE_IN_CALL ||
            audio.mode == AudioManager.MODE_IN_COMMUNICATION ||
            audio.mode == AudioManager.MODE_RINGTONE
    }

    private val _screenState = MutableStateFlow<LockScreenStateDisplay?>(null)

    /** Screen State shown on the lock screen (name, compact widgets); null = Default State. */
    val screenState: StateFlow<LockScreenStateDisplay?> = _screenState.asStateFlow()

    /**
     * Apply a Screen State's visuals to the lock screen: its name and compact widgets, shown live
     * by [LockScreenUI] (the overlay is recomposed, not rebuilt). Called by StateTransitionEngine.
     * Pass null to revert to the active Default State visuals. The state's wallpaper is not applied
     * yet (docs/GAPS.md).
     */
    fun applyScreenState(display: LockScreenStateDisplay?) {
        _screenState.value = display
    }

    /**
     * Lock the device now (screen off + keyguard), if PHASMA is an active Device Admin; false
     * otherwise. Not called anywhere yet and Device Admin is not asked (Q-32).
     */
    fun lockNow(): Boolean {
        val policy = context.getSystemService(DevicePolicyManager::class.java) ?: return false
        val admin = ComponentName(context, CustomDeviceAdminReceiver::class.java)
        if (!policy.isAdminActive(admin)) return false
        policy.lockNow()
        return true
    }
}
