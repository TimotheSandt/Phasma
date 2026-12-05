package com.phasma.launcher.launcher

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phasma.launcher.core.data.entity.HomeAppEntity
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import com.phasma.launcher.core.theme.supportsRealBlur
import com.phasma.launcher.core.theme.ThemeSettingsRepository
import com.phasma.launcher.core.theme.WidgetCardStyle
import com.phasma.launcher.core.data.entity.WallpaperEntity
import com.phasma.launcher.lockscreen.LockScreenManager
import com.phasma.launcher.screenstates.NavigationEngine
import com.phasma.launcher.settings.BottomZoneIndicator
import com.phasma.launcher.settings.BottomZoneIndicatorSettings
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.ScreenStateManager
import com.phasma.launcher.screenstates.StateTrial
import com.phasma.launcher.screenstates.ScrollRequest
import com.phasma.launcher.screenstates.StatePageStore
import com.phasma.launcher.screenstates.StatePages
import com.phasma.launcher.screenstates.ui.ScreenStateActions
import com.phasma.launcher.screenstates.ui.ScreenStateMenu
import com.phasma.launcher.screenstates.ui.ScreenStateMenuAction
import com.phasma.launcher.wallpaper.DownloadState
import com.phasma.launcher.wallpaper.ModelDownloadManager
import com.phasma.launcher.wallpaper.ParallaxController
import com.phasma.launcher.wallpaper.ParallaxPreferences
import com.phasma.launcher.wallpaper.ParallaxSettings
import com.phasma.launcher.wallpaper.WallpaperRepository
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridSize
import com.phasma.launcher.widgets.WidgetGrid
import com.phasma.launcher.widgets.favorites.FavoritePageFiller
import com.phasma.launcher.widgets.favorites.FavoritePageMessages
import kotlinx.coroutines.CancellationException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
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
    private val stateTrial: StateTrial,
    private val navigationEngine: NavigationEngine,
    private val dockSettings: DockSettings,
    private val favoritePages: FavoritePageFiller,
    private val statePages: StatePageStore,
    val parallaxController: ParallaxController,
    parallaxSettings: ParallaxSettings,
    bottomZoneIndicatorSettings: BottomZoneIndicatorSettings,
    themeSettings: ThemeSettingsRepository,
) : ViewModel() {

    /** Parallax on/off and amplitude (settings, T-64), applied by `HomeScreen`. */
    val parallax: StateFlow<ParallaxPreferences> = parallaxSettings.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, ParallaxPreferences())

    /**
     * Small copy of the wallpaper, blurred behind the glass surfaces (T-71). Decoded only when a
     * real blur is drawn: glass style on Android 12+ (review #62); null otherwise.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val backdrop: StateFlow<Bitmap?> = themeSettings.settings
        .combine(screenStateManager.activeState) { settings, state -> settings.forState(state?.launcherStyle) } // T-110
        .map { (it.style.blurs || it.effectiveWidgetStyle == WidgetCardStyle.GLASS) && supportsRealBlur } // T-112: glass widgets
        .distinctUntilChanged()
        .flatMapLatest { blurred -> if (blurred) wallpaperRepository.activeBackdrop else flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Indicator of the bottom zone while a Screen State is active (T-68). */
    val bottomZoneIndicator: StateFlow<BottomZoneIndicator> = bottomZoneIndicatorSettings.mode
        .stateIn(viewModelScope, SharingStarted.Eagerly, BottomZoneIndicator.DEFAULT)

    /** Depth model download (T-22, T-118): drives the "3D depth" menu entry and progress bar. */
    val depthModelState: StateFlow<DownloadState> = modelDownloadManager.downloadState

    /** Megabytes of the depth model this phone downloads (Depth Anything or MiDaS, T-118). */
    val depthMegabytes: Int by lazy { modelDownloadManager.downloadMegabytes() }

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps: StateFlow<List<AppInfo>> = _apps.asStateFlow()

    /**
     * Apps of the dock (T-05, Q-23), in order, the same on every page. Until a dock is saved
     * (first launch after the v0.4 update) it is [DockApps.initial]: what the dock showed before.
     * Saved apps that are not launchable right now (disabled) are hidden, not removed.
     */
    val dockApps: StateFlow<List<AppInfo>> = combine(_apps, dockSettings.dock) { apps, dock ->
        val byKey = apps.associateBy { it.key }
        (dock ?: DockApps.initial(apps.map { it.key })).mapNotNull { byKey[it] }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * Number of home pages (T-69, DataStore, 1 to 9, default 3). Since the v0.4 fixes the pager
     * shows only them (plus the "+" page in edit mode, [HomePages]); all apps are in the drawer.
     */
    val pageCount: StateFlow<Int> = homeAppsRepository.pageCount
        .stateIn(viewModelScope, SharingStarted.Eagerly, HomeAppGrid.DEFAULT_PAGES)

    /** Apps pinned on the home pages (T-69), every page. */
    val pinnedApps: StateFlow<List<HomeAppEntity>> = homeAppsRepository.pinnedApps
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Transition between home pages (T-16, DataStore). */
    val pageTransition: StateFlow<PageTransition> = pageTransitionSettings.transition
        .stateIn(viewModelScope, SharingStarted.Eagerly, PageTransition.DEFAULT)

    /** "Masquer le nom des apps" (R-26): home pages and dock, not the drawer. */
    val hideAppLabels: StateFlow<Boolean> = homeAppsRepository.hideAppLabels
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Layout of the app drawer (T-113, TI1 to TI3). */
    val drawerLayout: StateFlow<DrawerLayout> = homeAppsRepository.drawerLayout
        .stateIn(viewModelScope, SharingStarted.Eagerly, DrawerLayout.DEFAULT)

    /** Layout of the home pages and of an open folder (T-113, AC1 / AC3, DO1 / DO2). */
    val homeLayout: StateFlow<HomeLayout> = homeAppsRepository.homeLayout
        .stateIn(viewModelScope, SharingStarted.Eagerly, HomeLayout.DEFAULT)
    val folderLayout: StateFlow<FolderLayout> = homeAppsRepository.folderLayout
        .stateIn(viewModelScope, SharingStarted.Eagerly, FolderLayout.DEFAULT)

    private val _pageDeletePrompt = MutableStateFlow<PageDeletePrompt?>(null)

    /** Confirmation shown before deleting a page that holds apps (R-26); null when none. */
    val pageDeletePrompt: StateFlow<PageDeletePrompt?> = _pageDeletePrompt.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** Short messages for the user (Toast): app added, no room, page count refused… */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Currently active wallpaper. Null = no wallpaper selected (solid background). */
    val activeWallpaper: StateFlow<WallpaperEntity?> = wallpaperRepository.activeWallpaper
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // ── Screen States on the navigation axis (T-43 / T-47 / T-48) ─────────────

    /** Grid of each state's name page (T-104), for the states that have their first page. */
    val stateNamePages: StateFlow<Map<String, Int>> = screenStateManager.allStates
        .map { states -> states.mapNotNull { s -> StatePages.decode(s.pagesJson).namePage?.let { s.id to it } }.toMap() }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Id of the Screen State on a 30 s trial (T-114, EE1), null when none. */
    val trialStateId: StateFlow<String?> = stateTrial.trying

    /** Ends the trial now: what was shown before comes back. */
    fun stopTrial() {
        viewModelScope.launch { stateTrial.stop() }
    }

    /** Active Screen State, null = the Default State is shown. */
    val activeScreenState: StateFlow<ScreenState?> = screenStateManager.activeState

    /**
     * Pages of the active Screen State (T-81, T-86): each one its own grid, shown instead of the
     * home pages while it is active; the first one is given the first time the state is shown.
     * Null without an active state (or while its first page is given).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val activeStatePages: StateFlow<List<Int>?> = screenStateManager.activeState
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { id ->
            if (id == null) {
                flowOf<List<Int>?>(null)
            } else {
                flow<List<Int>?> {
                    pageOfState(id)
                    emitAll(
                        screenStateManager.allStates.map { states ->
                            states.firstOrNull { it.id == id }?.let { StatePages.decode(it.pagesJson).pages }?.takeIf { it.isNotEmpty() }
                        },
                    )
                }
            }
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private suspend fun pageOfState(stateId: String): Int? = try {
        statePages.ensurePage(stateId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Screen State page not given", e)
        _messages.tryEmit("Page du Screen State indisponible (erreur de stockage)")
        null
    }

    /** Suspended states, oldest first: the left pages of the axis ([com.phasma.launcher.screenstates.NavigationAxis]). */
    val suspendedStateIds: StateFlow<List<String>> = navigationEngine.suspendedPages
        .map { stack -> stack.map { it.stateId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, navigationEngine.suspendedPages.value.map { it.stateId })

    /** Axis index to scroll to after a transition (home after "Suspendre", "Réactiver"…). */
    val scrollRequests: SharedFlow<ScrollRequest> = navigationEngine.scrollRequests

    /** A badge just appeared on a left page: vibrate once (T-48). */
    val badgeRaised: SharedFlow<String> = navigationEngine.badgeRaised

    /** Id of the state the menu was opened for (button on its page, Q-21), null = closed. */
    private val screenStateMenuOpenFor = MutableStateFlow<String?>(null)

    /** Entries of the menu of the active state (T-47); empty = closed. Closes itself when the state ends. */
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
                val launchable = appList.mapTo(HashSet()) { it.key }
                homeAppsRepository.removeUninstalled(launchable, appRepository::componentExists)
                if (appList.isNotEmpty()) updateDockForApps(appList, launchable)
            }
        }

        // T-47: the menu closes for good when its state ends (a new gesture is needed to reopen it).
        viewModelScope.launch {
            screenStateManager.activeState.collect { active ->
                if (screenStateMenuOpenFor.value != active?.id) screenStateMenuOpenFor.value = null
            }
        }

        // Auto-enable the lock screen on first launch (activity mode by default, T-62)
        viewModelScope.launch {
            val isEnabled = lockScreenManager.isLockScreenEnabled.first()
            if (!isEnabled) {
                lockScreenManager.enable()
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

        // T-128: the lock screen's own wallpaper is cut into layers here too, outside the settings
        // (leaving them does not stop it, review #148). Not while it is the home's: done above.
        viewModelScope.launch {
            val modelReady = modelDownloadManager.downloadState
                .map { it is DownloadState.Completed }
                .distinctUntilChanged()
            combine(wallpaperRepository.lockWallpaper, wallpaperRepository.activeWallpaper, modelReady) { lock, active, ready ->
                // `ready` is only there to run again when the depth model arrives (review #148).
                lock?.id?.takeIf { it != active?.id } to ready
            }
                .distinctUntilChanged()
                .collectLatest { (id, _) -> id?.let { wallpaperRepository.ensureDepthLayers(it) } }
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
     * Download the depth model (~106 MB, ~66 MB for MiDaS) — only on an explicit user action, never automatically.
     * Progress and errors are reported through [depthModelState]; calling it again retries.
     */
    fun onDownloadDepthModel() {
        viewModelScope.launch { modelDownloadManager.ensureModelDownloaded() }
    }

    /**
     * "Menu de l'état" button on the page of the active Screen State (T-47, Q-21): opens its menu
     * while a state is active; does nothing otherwise. A swipe up always opens the drawer.
     */
    fun openScreenStateMenu() {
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
            val message = ScreenStateActions.run(action.label) {
                when (action) {
                    ScreenStateMenuAction.SUSPEND -> navigationEngine.suspendActive()
                    ScreenStateMenuAction.QUIT -> navigationEngine.quitActive()
                    ScreenStateMenuAction.GO_HOME -> { navigationEngine.goHome(); null }
                }
            }
            message?.let { _messages.tryEmit(it) }
        }
    }

    /** The pager settled on axis index [axisIndex]; [suspendedStateId] if it is a left page (badge seen, T-48). */
    fun onPageShown(axisIndex: Int, suspendedStateId: String?) {
        navigationEngine.onPageShown(axisIndex, suspendedStateId)
    }

    // ── Dock (T-05, Q-23) ───────────────────────────────────────────────────

    /** Keeps the v0.4 dock on the first launch after the update, then drops uninstalled apps. */
    private suspend fun updateDockForApps(appList: List<AppInfo>, launchable: Set<ComponentKey>) {
        try {
            dockSettings.seedIfAbsent(DockApps.initial(appList.map { it.key }))
            val saved = dockSettings.dock.first() ?: return
            // PackageManager queries (only for apps missing from the launcher list) run on IO.
            val kept = withContext(Dispatchers.IO) { DockApps.prune(saved, launchable, appRepository::componentExists) }
            val gone = saved.toSet() - kept.toSet()
            if (gone.isNotEmpty()) dockSettings.update(::defaultDock) { (it - gone) to Unit }
        } catch (e: IOException) {
            Log.w(TAG, "Dock not saved", e) // shown from memory meanwhile; retried on the next package change
        }
    }

    /** Dock shown before one is saved ([DockApps.initial] of the current apps). */
    private fun defaultDock(): List<ComponentKey> = DockApps.initial(_apps.value.map { it.key })

    /** "Ajouter au dock" from the drawer. */
    fun addToDock(app: AppInfo) {
        viewModelScope.launch {
            val result = try {
                dockSettings.update(::defaultDock) { dock ->
                    val added = DockApps.add(dock, app.key)
                    ((added as? DockAdd.Added)?.dock ?: dock) to added
                }
            } catch (e: IOException) {
                Log.w(TAG, "Dock not saved", e)
                null
            }
            _messages.tryEmit(
                when (result) {
                    is DockAdd.Added -> "« ${app.label} » ajoutée au dock"
                    DockAdd.AlreadyIn -> "« ${app.label} » est déjà dans le dock"
                    DockAdd.Full -> "Le dock est plein (${DockApps.MAX} apps) : retirez-en une d'abord"
                    null -> "Dock non enregistré (erreur de stockage) : réessayez"
                }
            )
        }
    }

    /**
     * [app] dropped into the dock at shown index [toIndex] (T-78); [then] runs once it is saved
     * (e.g. to remove it from home). Says why when refused (full, already in it).
     */
    fun dropIntoDock(app: AppInfo, toIndex: Int, then: () -> Unit = {}) {
        if (HomeFolders.isFolder(app.key)) {
            _messages.tryEmit("Un dossier ne va pas dans le dock : seules les apps y vont")
            return
        }
        viewModelScope.launch {
            val visible = dockApps.value.map { it.key }
            val result = try {
                dockSettings.update(::defaultDock) { dock ->
                    val added = DockApps.insertVisible(dock, visible, app.key, toIndex)
                    ((added as? DockAdd.Added)?.dock ?: dock) to added
                }
            } catch (e: IOException) {
                Log.w(TAG, "Dock not saved", e)
                null
            }
            when (result) {
                is DockAdd.Added -> then()
                DockAdd.AlreadyIn -> _messages.tryEmit("« ${app.label} » est déjà dans le dock")
                DockAdd.Full -> _messages.tryEmit("Le dock est plein (${DockApps.MAX} apps) : sortez-en une d'abord")
                null -> _messages.tryEmit("Dock non enregistré (erreur de stockage) : réessayez")
            }
        }
    }

    fun removeFromDock(app: AppInfo) = editDock { DockApps.remove(it, app.key) }

    /** [toIndex] is an index of the dock as shown ([dockApps]), which hides disabled apps. */
    fun moveInDock(app: AppInfo, toIndex: Int) {
        val visible = dockApps.value.map { it.key }
        editDock { DockApps.moveVisible(it, visible, app.key, toIndex) }
    }

    private fun editDock(change: (List<ComponentKey>) -> List<ComponentKey>) {
        viewModelScope.launch {
            try {
                dockSettings.update(::defaultDock) { change(it) to Unit }
            } catch (e: IOException) {
                Log.w(TAG, "Dock not saved", e)
                _messages.tryEmit("Dock non enregistré (erreur de stockage) : réessayez")
            }
        }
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

    /**
     * [app] dropped on cell ([column], [row]) of home page [page] (T-78), from the drawer, the
     * dock or a folder: pinned there, or in the first free cell of that page. [then] runs once it
     * is pinned (e.g. to take it out of the dock).
     */
    fun dropOnHome(app: AppInfo, page: Int, column: Int, row: Int, then: () -> Unit = {}) {
        viewModelScope.launch {
            val placed = homeAppsRepository.addAt(app.key, page, GridRect(column, row, 1, 1))
            if (placed == null) _messages.tryEmit("Plus de place sur la page ${page + 1}") else then()
        }
    }

    /**
     * Pinned [app] dropped on cell ([column], [row]) of page [page] (T-78): moved there keeping
     * its size, else (another page) to the first free area of that page; a message when the page
     * is full, or when the place is taken on its own page (it stays where it was).
     */
    fun dropPinned(app: HomeAppEntity, page: Int, column: Int, row: Int) {
        viewModelScope.launch {
            val target = GridRect(column, row, app.spanX, app.spanY)
            if (app.page == page && app.cellX == column && app.cellY == row) return@launch
            if (homeAppsRepository.move(app.id, page, target)) return@launch
            when {
                // Same page: the items in the way make room (T-84), else the app stays where it was.
                app.page == page -> if (!homeAppsRepository.arrange(page, WidgetGrid.appKey(app.id), target)) {
                    _messages.tryEmit("Cette place est prise : l'app reste où elle était")
                }
                !homeAppsRepository.moveToPage(app.id, page) -> _messages.tryEmit("Plus de place sur la page ${page + 1}")
            }
        }
    }

    // ── Folders (T-79) ──────────────────────────────────────────────────────

    /**
     * [app] dropped on pinned item [targetId]: a folder of the two, or into that folder.
     * [removeId]: the pinned row it came from (removed with the change). [then] runs once saved
     * (e.g. to take it out of the dock or of its former folder).
     */
    fun dropOnItem(app: AppInfo, targetId: Long, removeId: Long? = null, then: () -> Unit = {}) {
        viewModelScope.launch {
            if (homeAppsRepository.dropOnItem(targetId, app.key, removeId) != null) then()
        }
    }

    fun renameFolder(folderId: Long, name: String) {
        viewModelScope.launch {
            if (!homeAppsRepository.renameFolder(folderId, name)) _messages.tryEmit("Dossier non renommé : réessayez")
        }
    }

    /** Takes [app] out of folder [folderId] (it stays in the drawer). */
    fun removeFromFolder(folderId: Long, app: AppInfo) {
        viewModelScope.launch { homeAppsRepository.removeFromFolder(folderId, app.key) }
    }

    /** Saves [app] at [cell] of [page]; [onFailed] runs on the main thread if it was refused. */
    fun movePinned(app: HomeAppEntity, page: Int, cell: GridRect, onFailed: () -> Unit = {}) {
        viewModelScope.launch {
            if (!homeAppsRepository.move(app.id, page, cell)) onFailed()
        }
    }

    /**
     * Item [key] of page [page] (app or widget) moved or resized to [target] over other items,
     * which make room (T-84); [onFailed] runs on the main thread if it was refused.
     */
    fun arrange(page: Int, key: String, target: GridRect, onFailed: () -> Unit = {}) {
        viewModelScope.launch {
            if (!homeAppsRepository.arrange(page, key, target)) {
                onFailed()
                _messages.tryEmit("Pas assez de place pour décaler les autres éléments")
            }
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

    /**
     * Page "+": one more empty page at the end; [onAdded] gets its position (T-78: a drag goes to
     * it). While a Screen State is active, the page is the state's (T-86).
     */
    fun addPage(onAdded: (Int) -> Unit = {}) {
        val state = activeScreenState.value
        if (state != null) {
            viewModelScope.launch {
                val added = try {
                    statePages.addPage(state.id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Screen State page not added", e)
                    null
                }
                if (added != null) onAdded(added) else _messages.tryEmit("Page non ajoutée (maximum ${StatePages.MAX_PAGES} pages par Screen State)")
            }
            return
        }
        viewModelScope.launch {
            when (val result = homeAppsRepository.addPage()) {
                is AddPageResult.Added -> onAdded(result.index)
                AddPageResult.LimitReached -> _messages.tryEmit("Nombre maximal de pages atteint (${HomeAppGrid.MAX_PAGES})")
                AddPageResult.SaveFailed -> _messages.tryEmit("Page non ajoutée (erreur de stockage) : réessayez")
            }
        }
    }

    /**
     * "Créer une page avec ce groupe" (T-73): one more home page at the end, holding a new copy of
     * every widget of favorite group [groupId], placed automatically ([FavoritePageFiller]); then
     * the pager goes to it. Says how many were placed, and which were left out and why.
     */
    fun createPageWithFavorites(groupId: Long, grid: GridSize) {
        viewModelScope.launch {
            try {
                // The index comes from addPage itself, under the placement lock (revue #66).
                val page = when (val added = homeAppsRepository.addPage()) {
                    is AddPageResult.Added -> added.index
                    AddPageResult.LimitReached -> {
                        _messages.tryEmit("Nombre maximal de pages atteint (${HomeAppGrid.MAX_PAGES}) : page non créée")
                        return@launch
                    }
                    AddPageResult.SaveFailed -> {
                        _messages.tryEmit("Page non ajoutée (erreur de stockage) : réessayez")
                        return@launch
                    }
                }
                val fill = favoritePages.fill(groupId, page, grid)
                navigationEngine.scrollTo(page)
                _messages.tryEmit(FavoritePageMessages.summary(page, fill))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Favorite page not filled", e)
                _messages.tryEmit("Page créée, widgets non placés : ${e.message ?: e.javaClass.simpleName}")
            }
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

    /**
     * "Supprimer la page" on page [position] of the active Screen State (T-86): only an empty
     * page, never its only one; the pages after it move back by one.
     */
    fun deleteStatePage(position: Int) {
        val state = activeScreenState.value ?: return
        val pages = activeStatePages.value ?: return
        if (pages.size <= 1) return
        viewModelScope.launch {
            // Two writes (Room, then the state's layout): if the second fails, the pages are already
            // moved back and the last one is left empty, which shows as an empty page (review of #93).
            if (!homeAppsRepository.deleteEmptyStatePage(pages, position)) {
                _messages.tryEmit("Page non supprimée : retirez d'abord ses apps et ses widgets")
            } else if (!statePages.setPageCount(state.id, pages.size - 1)) {
                _messages.tryEmit("Page vidée mais pas retirée (Screen State introuvable) : réessayez sur la dernière page")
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

    private companion object {
        const val TAG = "HomeViewModel"
    }
}

/** Confirmation before deleting home page [page], which holds [apps] apps; "move" offered only when [canMove]. */
data class PageDeletePrompt(val page: Int, val apps: Int, val canMove: Boolean, val snapshot: PageSnapshot)
