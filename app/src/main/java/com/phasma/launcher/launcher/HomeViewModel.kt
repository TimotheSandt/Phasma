package com.phasma.launcher.launcher

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.core.data.entity.WallpaperEntity
import com.phasma.launcher.lockscreen.LockScreenManager
import com.phasma.launcher.wallpaper.DownloadState
import com.phasma.launcher.wallpaper.ModelDownloadManager
import com.phasma.launcher.wallpaper.ParallaxController
import com.phasma.launcher.wallpaper.WallpaperRepository
import com.phasma.launcher.widgets.GridRect
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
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
    private val homeAppsRepository: HomeAppsRepository,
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

    /**
     * Number of home pages (T-69, DataStore, 1 to 9, default 3). Since the v0.4 fixes the pager
     * shows only them (plus the "+" page in edit mode, [HomePages]); all apps are in the drawer.
     */
    val pageCount: StateFlow<Int> = homeAppsRepository.pageCount
        .stateIn(viewModelScope, SharingStarted.Eagerly, HomeAppGrid.DEFAULT_PAGES)

    /** Apps pinned on the home pages (T-69), every page. */
    val pinnedApps: StateFlow<List<HomeAppEntity>> = homeAppsRepository.pinnedApps
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** "Masquer le nom des apps" (R-26): home pages and dock, not the drawer. */
    val hideAppLabels: StateFlow<Boolean> = homeAppsRepository.hideAppLabels
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _pageDeletePrompt = MutableStateFlow<PageDeletePrompt?>(null)

    /** Confirmation shown before deleting a page that holds apps (R-26); null when none. */
    val pageDeletePrompt: StateFlow<PageDeletePrompt?> = _pageDeletePrompt.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** Short messages for the user (Toast): app added, no room, page count refused… */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Currently active wallpaper. Null = no wallpaper selected (solid background). */
    val activeWallpaper: StateFlow<WallpaperEntity?> = wallpaperRepository.activeWallpaper
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _activeWallpaperLayers = MutableStateFlow<List<Bitmap>>(emptyList())
    val activeWallpaperLayers: StateFlow<List<Bitmap>> = _activeWallpaperLayers.asStateFlow()

    init {
        viewModelScope.launch {
            appRepository.getInstalledApps().collect { appList ->
                _apps.value = appList
                // Uninstalled apps leave the home pages (T-69); refreshed on every package change.
                // A disabled activity keeps its place, hidden until it is enabled again.
                homeAppsRepository.removeUninstalled(appList.mapTo(HashSet()) { it.key }, appRepository::componentExists)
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

    // ── Home pages (T-69) ───────────────────────────────────────────────────

    /** "Ajouter à l'accueil": first free cell of [currentPage], else of the next pages, else a message. */
    fun addToHome(app: AppInfo, currentPage: Int) {
        viewModelScope.launch {
            val placed = homeAppsRepository.add(app.key, currentPage)
            _messages.tryEmit(
                if (placed == null) "Plus de place sur les pages d'accueil : retirez une app ou ajoutez une page"
                else "« ${app.label} » ajoutée à la page ${placed.page + 1}"
            )
        }
    }

    /** Saves [app] at [cell] of [page]; [onFailed] runs on the main thread if it was refused. */
    fun movePinned(app: HomeAppEntity, page: Int, cell: GridRect, onFailed: () -> Unit = {}) {
        viewModelScope.launch {
            if (!homeAppsRepository.move(app.id, page, cell)) onFailed()
        }
    }

    fun movePinnedToPage(app: HomeAppEntity, page: Int) {
        viewModelScope.launch {
            if (!homeAppsRepository.moveToPage(app.id, page)) _messages.tryEmit("Plus de place sur la page ${page + 1}")
        }
    }

    fun removePinned(app: HomeAppEntity) {
        viewModelScope.launch { homeAppsRepository.remove(app.id) }
    }

    /** "Nombre de pages": applied, or refused with the reason (never loses an app). */
    fun setPageCount(count: Int) {
        viewModelScope.launch {
            val message = when (val plan = homeAppsRepository.setPageCount(count)) {
                is PageCountPlan.Apply ->
                    if (plan.moved.isEmpty()) null
                    else "${plan.moved.size} app(s) déplacée(s) vers les pages restantes"
                is PageCountPlan.RefusedWidgets ->
                    "Impossible : retirez d'abord les widgets de la page ${plan.pages.joinToString { "${it + 1}" }}"
                is PageCountPlan.RefusedNoRoom ->
                    "Impossible : ${plan.appsToMove} app(s) à déplacer, seulement ${plan.freeCells} place(s) libre(s) sur les pages restantes"
                is PageCountPlan.SaveFailed ->
                    "Nombre de pages non enregistré (erreur de stockage) : " +
                        (if (plan.moved.isEmpty()) "" else "${plan.moved.size} app(s) déjà déplacée(s), ") +
                        "réessayez"
            }
            message?.let { _messages.tryEmit(it) }
        }
    }

    // ── Edit mode (R-26, Q-21) ──────────────────────────────────────────────

    fun setHideAppLabels(hide: Boolean) {
        viewModelScope.launch { homeAppsRepository.setHideAppLabels(hide) }
    }

    /** Page "+": one more empty page at the end. */
    fun addPage() {
        viewModelScope.launch {
            if (!homeAppsRepository.addPage()) _messages.tryEmit("Nombre maximal de pages atteint (${HomeAppGrid.MAX_PAGES})")
        }
    }

    /** "Supprimer la page": an empty page goes at once, a page with apps asks first ([pageDeletePrompt]). */
    fun requestDeletePage(page: Int) {
        viewModelScope.launch {
            when (val check = homeAppsRepository.pageDeleteCheck(page)) {
                is PageDeleteCheck.Empty -> applyDelete(page, keepApps = true, check.snapshot)
                is PageDeleteCheck.HasApps -> _pageDeletePrompt.value = PageDeletePrompt(page, check.apps, check.canMove, check.snapshot)
                PageDeleteCheck.RefusedWidgets ->
                    _messages.tryEmit("Impossible : retirez d'abord les widgets de la page ${page + 1}")
                PageDeleteCheck.RefusedLastPage -> _messages.tryEmit("Impossible de supprimer la seule page d'accueil")
            }
        }
    }

    fun dismissDeletePage() {
        _pageDeletePrompt.value = null
    }

    /** Answer of the [pageDeletePrompt] dialog: applies to the page as it was checked ([PageSnapshot]). */
    fun confirmDeletePage(prompt: PageDeletePrompt, keepApps: Boolean) {
        _pageDeletePrompt.value = null
        viewModelScope.launch { applyDelete(prompt.page, keepApps, prompt.snapshot) }
    }

    private suspend fun applyDelete(page: Int, keepApps: Boolean, expected: PageSnapshot) {
        val message = when (val plan = homeAppsRepository.deletePage(page, keepApps, expected)) {
            is PageDeletePlan.Apply -> when {
                plan.removedIds.isNotEmpty() -> "Page ${page + 1} supprimée, ${plan.removedIds.size} app(s) retirée(s) de l'accueil"
                else -> "Page ${page + 1} supprimée"
            }
            PageDeletePlan.RefusedWidgets -> "Impossible : retirez d'abord les widgets de la page ${page + 1}"
            PageDeletePlan.RefusedLastPage -> "Impossible de supprimer la seule page d'accueil"
            is PageDeletePlan.RefusedNoRoom ->
                "Impossible : ${plan.appsToMove} app(s) à déplacer, seulement ${plan.freeCells} place(s) libre(s) ailleurs"
            PageDeletePlan.Stale -> "Les pages ont changé entre-temps : rien n'est supprimé, recommencez"
            is PageDeletePlan.SaveFailed ->
                "Page supprimée, mais le nombre de pages n'a pas été enregistré (erreur de stockage) : " +
                    "une page vide reste à la fin, supprimez-la pour finir"
        }
        _messages.tryEmit(message)
    }
}

/** Confirmation before deleting home page [page], which holds [apps] apps; "move" offered only when [canMove]. */
data class PageDeletePrompt(val page: Int, val apps: Int, val canMove: Boolean, val snapshot: PageSnapshot)
