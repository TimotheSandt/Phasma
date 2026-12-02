package com.phasma.launcher.launcher.onboarding

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.wallpaper.DownloadState
import com.phasma.launcher.wallpaper.ModelDownloadManager
import com.phasma.launcher.widgets.SystemWidgetRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Onboarding (T-63): persisted progress ([OnboardingSettings]) + steps granted now
 * ([OnboardingPermissions], read again by [refresh] when the screen comes back) → [screen], by the
 * pure rules of [OnboardingFlow]. Same activity scope as the home: the depth model download started
 * here goes on while the launcher lives, as the one started from the edit bar.
 */
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settings: OnboardingSettings,
    private val permissions: OnboardingPermissions,
    private val modelDownloadManager: ModelDownloadManager,
    systemWidgets: SystemWidgetRepository,
) : ViewModel() {

    /** Null until first read: nothing is shown meanwhile (no flash over the home). */
    private val granted = MutableStateFlow<Set<OnboardingStep>?>(null)
    private val attempted = MutableStateFlow<OnboardingStep?>(null)

    val screen: StateFlow<OnboardingScreen?> =
        combine(settings.progress, granted, attempted) { progress, granted, attempted ->
            granted?.let { OnboardingFlow.screen(progress, it, attempted) }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val depthModelState: StateFlow<DownloadState> = modelDownloadManager.downloadState

    private val _network = MutableStateFlow(NetworkKind.UNMETERED)
    val network: StateFlow<NetworkKind> = _network.asStateFlow()

    init {
        refresh()
        // A finished download, or a widget added on the first page (the add flow may end without
        // leaving the app: silent bind), is seen at once.
        viewModelScope.launch {
            modelDownloadManager.downloadState.map { it is DownloadState.Completed }.distinctUntilChanged()
                .collect { refresh() }
        }
        viewModelScope.launch { systemWidgets.observePage(0).collect { refresh() } }
    }

    /** Reads the permissions again (screen resumed, back from a system screen). */
    fun refresh() {
        viewModelScope.launch {
            val (now, net) = withContext(Dispatchers.IO) { permissions.granted() to permissions.network() }
            granted.value = now
            _network.value = net
        }
    }

    /** The user started [step]'s action (system screen, widget picker): checked again on return. */
    fun onAttempt(step: OnboardingStep) {
        attempted.value = step
    }

    /** Explicit consent of the depth model step: download now (66 Mo). */
    fun downloadDepthModel() {
        attempted.value = OnboardingStep.DEPTH_MODEL
        viewModelScope.launch { modelDownloadManager.ensureModelDownloaded() }
    }

    fun postpone(step: OnboardingStep) = updateProgress { OnboardingFlow.postpone(it, step) }

    fun reviewPostponed() = updateProgress(OnboardingFlow::reviewPostponed)

    fun finish() = updateProgress(OnboardingFlow::finish)

    /** "Relancer l'accueil de PHASMA", from the settings (`LauncherOnboardingRestarter`); no longer in the edit bar (T-80). */
    fun restart() {
        updateProgress { OnboardingFlow.restart() }
        refresh()
    }

    /** RoleManager dialog (API 29+), otherwise the home app settings. */
    fun defaultLauncherIntent(): Intent = permissions.defaultLauncherRequest() ?: permissions.homeSettingsIntent()

    fun homeSettingsIntent(): Intent = permissions.homeSettingsIntent()

    fun overlayIntent(): Intent = permissions.overlayIntent()

    private fun updateProgress(transform: (OnboardingProgress) -> OnboardingProgress) {
        attempted.value = null
        viewModelScope.launch { settings.update(transform) }
    }
}
