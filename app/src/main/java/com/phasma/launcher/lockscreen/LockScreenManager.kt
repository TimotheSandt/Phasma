package com.phasma.launcher.lockscreen

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Singleton managing the lock screen lifecycle and mode.
 *
 * Two modes (persisted in DataStore):
 *  - Overlay (TYPE_APPLICATION_OVERLAY): LockScreenOverlayService + WindowManager.
 *  - Device Admin (DevicePolicyManager): LockScreenActivity + lockNow() — v0.7.
 *
 * Observes ScreenStateManager.activeState to push Screen State visuals
 * to the lock screen (wired in v0.5 via StateTransitionEngine).
 */
@Singleton
class LockScreenManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
) {

    companion object {
        private val KEY_ENABLED = booleanPreferencesKey("lock_screen_enabled")
        private val KEY_DEVICE_ADMIN = booleanPreferencesKey("lock_screen_device_admin")
    }

    val isLockScreenEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_ENABLED] ?: false
    }

    val useDeviceAdminMode: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_DEVICE_ADMIN] ?: false
    }

    /** Enable the lock screen and start the appropriate service. */
    suspend fun enable(useDeviceAdmin: Boolean = false) {
        dataStore.edit { prefs ->
            prefs[KEY_ENABLED] = true
            prefs[KEY_DEVICE_ADMIN] = useDeviceAdmin
        }
        if (!useDeviceAdmin) {
            val intent = Intent(context, LockScreenOverlayService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
        // Device Admin mode: service start deferred until Device Admin is activated (v0.7)
    }

    /** Disable the lock screen and stop the overlay service. */
    suspend fun disable() {
        dataStore.edit { prefs ->
            prefs[KEY_ENABLED] = false
        }
        context.stopService(Intent(context, LockScreenOverlayService::class.java))
    }

    /**
     * Apply a Screen State's visuals to the lock screen.
     * Called by StateTransitionEngine (v0.5).
     * Pass null to revert to the active Default State visuals.
     */
    fun applyScreenState(stateId: String?) {
        // TODO (v0.5): Update lock screen wallpaper and widgets via overlay service
    }

    /**
     * Lock the device immediately. Device Admin mode only.
     */
    fun lockNow() {
        // TODO (v0.7): DevicePolicyManager.lockNow()
    }
}
