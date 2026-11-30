package com.phasma.launcher.launcher

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.core.data.entity.WallpaperEntity
import com.phasma.launcher.lockscreen.LockScreenManager
import com.phasma.launcher.wallpaper.DownloadState
import com.phasma.launcher.wallpaper.ModelDownloadManager
import com.phasma.launcher.wallpaper.ParallaxController
import com.phasma.launcher.wallpaper.WallpaperRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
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
 * WallpaperRepository (active wallpaper, picker), and NavigationEngine (v0.5+).
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val appRepository: AppRepository,
    private val lockScreenManager: LockScreenManager,
    private val wallpaperRepository: WallpaperRepository,
    private val modelDownloadManager: ModelDownloadManager,
    val parallaxController: ParallaxController,
) : ViewModel() {

    /** MiDaS model download (T-22): drives the "3D depth" menu entry and progress bar. */
    val depthModelState: StateFlow<DownloadState> = modelDownloadManager.downloadState

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps: StateFlow<List<AppInfo>> = _apps.asStateFlow()

    /** First 5 apps shown in the dock. Replaced by persisted dock config in v0.5. */
    val dockApps: StateFlow<List<AppInfo>> = _apps
        .map { it.take(5) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Number of home screen pages (Default State pages, positive indices). Default = 3. */
    val pageCount: StateFlow<Int> = MutableStateFlow(3).asStateFlow()

    /** Currently active wallpaper. Null = no wallpaper selected (solid background). */
    val activeWallpaper: StateFlow<WallpaperEntity?> = wallpaperRepository.activeWallpaper
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _activeWallpaperLayers = MutableStateFlow<List<Bitmap>>(emptyList())
    val activeWallpaperLayers: StateFlow<List<Bitmap>> = _activeWallpaperLayers.asStateFlow()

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

        // Single place where depth layers are generated and published. collectLatest cancels the
        // processing of a wallpaper as soon as another one becomes active, so a stale result
        // can never overwrite the current one.
        viewModelScope.launch {
            var shownId: Int? = null
            // Re-run when the model becomes available, so the current wallpaper gets its layers.
            val modelReady = modelDownloadManager.downloadState
                .map { it is DownloadState.Completed }
                .distinctUntilChanged()
            combine(wallpaperRepository.activeWallpaper, modelReady) { wallpaper, _ -> wallpaper }
                .collectLatest { wallpaper ->
                    if (wallpaper?.id != shownId) {
                        _activeWallpaperLayers.value = emptyList() // show the new static image meanwhile
                        shownId = wallpaper?.id
                    }
                    val resolved = wallpaper?.let { wallpaperRepository.ensureDepthLayers(it.id) ?: it }
                    _activeWallpaperLayers.value = wallpaperRepository.loadLayerBitmaps(resolved)
                }
        }
    }

    /**
     * Import a wallpaper from the gallery URI and set it as active.
     * Called by the ActivityResultLauncher in HomeScreen.
     */
    private var wallpaperImport: Job? = null

    fun onWallpaperPicked(uri: Uri) {
        // Latest choice wins: an older, slower import must not activate its image afterwards.
        wallpaperImport?.cancel()
        wallpaperImport = viewModelScope.launch {
            val entity = wallpaperRepository.importFromUri(uri) ?: return@launch
            wallpaperRepository.setActive(entity.id) // layers follow through activeWallpaper
        }
    }

    /**
     * Download the MiDaS model (~66 MB) — only on an explicit user action, never automatically.
     * Progress and errors are reported through [depthModelState]; calling it again retries.
     */
    fun onDownloadDepthModel() {
        viewModelScope.launch { modelDownloadManager.ensureModelDownloaded() }
    }
}
