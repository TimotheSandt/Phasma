package com.phasma.launcher.lockscreen

import android.content.Context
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
 * Singleton managing the lock screen state.
 * Supports two modes:
 *  - Overlay (TYPE_APPLICATION_OVERLAY): compatible with all devices, no special permissions
 *  - Device Admin (DevicePolicyManager): full replacement, single swipe/code
 *
 * Observes ScreenStateManager's activeState to dynamically apply
 * the current Screen State's visuals to the lock screen.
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

    suspend fun enable(useDeviceAdmin: Boolean = false) {
        dataStore.edit { prefs ->
            prefs[KEY_ENABLED] = true
            prefs[KEY_DEVICE_ADMIN] = useDeviceAdmin
        }
        if (useDeviceAdmin) {
            // TODO: Verify Device Admin is activated
        } else {
            // TODO: Start LockScreenOverlayService
        }
    }

    suspend fun disable() {
        dataStore.edit { prefs ->
            prefs[KEY_ENABLED] = false
        }
        // TODO: Stop LockScreenOverlayService
    }

    /**
     * Apply a Screen State's visuals to the lock screen.
     * Pass null to revert to the current Default State visuals.
     */
    fun applyScreenState(stateId: String?) {
        // TODO: Update lock screen wallpaper and widgets
        //  - If stateId != null: load Screen State's wallpaper & widgets
        //  - If stateId == null: load active Default State's wallpaper & widgets
    }

    /**
     * Lock the device immediately (Device Admin mode only).
     */
    fun lockNow() {
        // TODO: Use DevicePolicyManager.lockNow()
    }
}
