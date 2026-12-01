package com.phasma.launcher.launcher

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.core.data.entity.WallpaperEntity
import com.phasma.launcher.lockscreen.LockScreenManager
import com.phasma.launcher.screenstates.NavigationEngine
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.ScreenStateManager
import com.phasma.launcher.screenstates.ScrollRequest
import com.phasma.launcher.screenstates.TransitionResult
import com.phasma.launcher.screenstates.ui.ScreenStateMenu
import com.phasma.launcher.screenstates.ui.ScreenStateMenuAction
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
 * WallpaperRepository (active wallpaper, picker), and NavigationEngine (T-43: axis, menu T-47).
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val appRepository: AppRepository,
    private val lockScreenManager: LockScreenManager,
    private val wallpaperRepository: WallpaperRepository,
    private val modelDownloadManager: ModelDownloadManager,
    private val homeAppsRepository: HomeAppsRepository,
    private val pageTransitionSettings: PageTransitionSettings,
    private val screenStateManager: ScreenStateManager,
    private val navigationEngine: NavigationEngine,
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
     * Number of home pages (T-69, DataStore, 1 to 9, default 3). The pager shows one more page
     * after them: "Toutes les apps".
     */
    val pageCount: StateFlow<Int> = homeAppsRepository.pageCount
        .stateIn(viewModelScope, SharingStarted.Eagerly, HomeAppGrid.DEFAULT_PAGES)

    /** Apps pinned on the home pages (T-69), every page. */
    val pinnedApps: StateFlow<List<HomeAppEntity>> = homeAppsRepository.pinnedApps
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Transition between home pages (T-16, DataStore). */
    val pageTransition: StateFlow<PageTransition> = pageTransitionSettings.transition
        .stateIn(viewModelScope, SharingStarted.Eagerly, PageTransition.DEFAULT)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** Short messages for the user (Toast): app added, no room, page count refused… */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Currently active wallpaper. Null = no wallpaper selected (solid background). */
    val activeWallpaper: StateFlow<WallpaperEntity?> = wallpaperRepository.activeWallpaper
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // ── Screen States on the navigation axis (T-43 / T-47 / T-48) ─────────────

    /** Active Screen State, null = the Default State is shown. */
    val activeScreenState: StateFlow<ScreenState?> = screenStateManager.activeState

    /** Suspended states, oldest first: the left pages of the axis ([com.phasma.launcher.screenstates.NavigationAxis]). */
    val suspendedStateIds: StateFlow<List<String>> = navigationEngine.suspendedPages
        .map { stack -> stack.map { it.stateId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, navigationEngine.suspendedPages.value.map { it.stateId })

    /** Axis index to scroll to after a transition (home after "Suspendre", "Réactiver"…). */
    val scrollRequests: SharedFlow<ScrollRequest> = navigationEngine.scrollRequests

    /** A badge just appeared on a left page: vibrate once (T-48). */
    val badgeRaised: SharedFlow<String> = navigationEngine.badgeRaised

    /** Id of the state the menu was opened for by a gesture, null = closed. */
    private val screenStateMenuOpenFor = MutableStateFlow<String?>(null)

    /** Entries of the bottom-zone menu (T-47); empty = closed. Closes itself when the state ends. */
    val screenStateMenu: StateFlow<List<ScreenStateMenuAction>> =
        combine(screenStateMenuOpenFor, screenStateManager.activeState, ScreenStateMenu::visibleActions).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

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

        // T-47: the menu closes for good when its state ends (a new gesture is needed to reopen it).
        viewModelScope.launch {
            screenStateManager.activeState.collect { active ->
                if (screenStateMenuOpenFor.value != active?.id) screenStateMenuOpenFor.value = null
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

    fun setPageTransition(transition: PageTransition) {
        viewModelScope.launch {
            if (!pageTransitionSettings.setTransition(transition)) {
                _messages.tryEmit("Transition non enregistrée (erreur de stockage) : réessayez")
            }
        }
    }

    /**
     * Swipe up started in the bottom 20 % of the home page (T-15, [GestureZoneHandler]).
     * Opens the Screen State menu (T-47) while a state is active; does nothing otherwise.
     */
    fun onBottomZoneSwipeUp() {
        val active = screenStateManager.activeState.value
        if (ScreenStateMenu.actionsFor(active).isEmpty()) return
        screenStateMenuOpenFor.value = active?.id
    }

    fun dismissScreenStateMenu() {
        screenStateMenuOpenFor.value = null
    }

    fun onScreenStateMenuAction(action: ScreenStateMenuAction) {
        screenStateMenuOpenFor.value = null
        viewModelScope.launch {
            val result = when (action) {
                ScreenStateMenuAction.SUSPEND -> navigationEngine.suspendActive()
                ScreenStateMenuAction.QUIT -> navigationEngine.quitActive()
                ScreenStateMenuAction.GO_HOME -> { navigationEngine.goHome(); null }
            }
            if (result is TransitionResult.Rejected) {
                _messages.tryEmit("« ${action.label} » refusé (${result.reason})")
            }
        }
    }

    /** The pager settled on axis index [axisIndex]; [suspendedStateId] if it is a left page (badge seen, T-48). */
    fun onPageShown(axisIndex: Int, suspendedStateId: String?) {
        navigationEngine.onPageShown(axisIndex, suspendedStateId)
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
}
