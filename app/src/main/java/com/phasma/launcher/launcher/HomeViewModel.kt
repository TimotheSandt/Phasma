package com.phasma.launcher.launcher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.lockscreen.LockScreenManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for the home screen.
 * Coordinates with LockScreenManager (auto-enable on first launch),
 * NavigationEngine (v0.5+), and exposes app lists to the UI.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val appRepository: AppRepository,
    private val lockScreenManager: LockScreenManager,
) : ViewModel() {

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps: StateFlow<List<AppInfo>> = _apps.asStateFlow()

    /** First 5 apps shown in the dock. Will be replaced by persisted dock config in v0.2. */
    val dockApps: StateFlow<List<AppInfo>> = _apps
        .map { it.take(5) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            appRepository.getInstalledApps().collect { appList ->
                _apps.value = appList
            }
        }

        // Auto-enable lock screen overlay on first launch
        viewModelScope.launch {
            val isEnabled = lockScreenManager.isLockScreenEnabled.first()
            if (!isEnabled) {
                lockScreenManager.enable(useDeviceAdmin = false)
            }
        }
    }
}
