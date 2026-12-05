package com.phasma.launcher.launcher

import android.net.Uri
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.phasma.launcher.launcher.categories.AppCategoriesViewModel
import com.phasma.launcher.launcher.categories.DrawerCategories
import com.phasma.launcher.wallpaper.PageParallax
import com.phasma.launcher.wallpaper.DownloadState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.phasma.launcher.wallpaper.WallpaperDepthScene
import com.phasma.launcher.wallpaper.WallpaperRenderer
import com.phasma.launcher.widgets.official.LocalStackFocus
import com.phasma.launcher.widgets.rememberJsonWidgetImport
import com.phasma.launcher.widgets.editor.rememberWidgetEditor
import com.phasma.launcher.widgets.homeGridSize
import com.phasma.launcher.widgets.rememberAddSystemWidgetLauncher
import com.phasma.launcher.launcher.onboarding.OnboardingHost
import com.phasma.launcher.launcher.onboarding.OnboardingViewModel
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import com.phasma.launcher.screenstates.AxisPage
import com.phasma.launcher.screenstates.NavigationAxis
import com.phasma.launcher.screenstates.editor.ScreenStatesEditorDialog
import com.phasma.launcher.screenstates.ui.BadgeHaptics
import com.phasma.launcher.screenstates.ui.DefaultStatePicker
import com.phasma.launcher.screenstates.ui.HomeEdgeBadge
import com.phasma.launcher.screenstates.ui.ScreenStateMenuSheet
import com.phasma.launcher.screenstates.ui.StateNamePage
import com.phasma.launcher.screenstates.ui.rememberScreenStateTransition
import java.io.File
import android.content.Intent
import android.provider.Settings
import com.phasma.launcher.core.theme.LocalEnterMotion
import com.phasma.launcher.core.theme.LocalSystemAnimationsOn
import com.phasma.launcher.core.theme.enterMotionNow
import com.phasma.launcher.core.theme.GlassBackdrop
import com.phasma.launcher.core.theme.LocalGlassBackdrop
import com.phasma.launcher.core.theme.Scrim
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.settings.BottomZoneIndicator
import com.phasma.launcher.settings.SettingsActivity

/**
 * Main home screen Composable.
 *  - Wallpaper (depth layers with parallax, or the static image)
 *  - One HorizontalPager on the navigation axis (T-43, [NavigationAxis]): suspended Screen States
 *    on the left, home, the other home pages, and the "+" page in edit mode. Every app is in the
 *    drawer, opened by a swipe up from anywhere, the dock included (Q-21). The menu of the active
 *    Screen State (T-47) opens from "Menu de l'état" on its page. [onBottomZoneSwipeUp] would take
 *    the swipes that start in the bottom 20 %; nothing sets it.
 *  - Long press on an empty area: edit mode (R-26), with its action bar (T-80: "Réglages",
 *    "Screen States", "Widget", "Fond d'écran"), "Supprimer la page" on every page and the "+"
 *    page after the last one. A tap on an empty area ends it (T-80).
 *  - Long press on the page indicator: Default State picker (T-50).
 */
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
    onBottomZoneSwipeUp: (() -> Unit)? = null,
    onboardingViewModel: OnboardingViewModel = hiltViewModel(),
) {
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val dockApps by viewModel.dockApps.collectAsStateWithLifecycle()
    val pageCount by viewModel.pageCount.collectAsStateWithLifecycle()
    val pinnedApps by viewModel.pinnedApps.collectAsStateWithLifecycle()
    val activeWallpaper by viewModel.activeWallpaper.collectAsStateWithLifecycle()
    val activeWallpaperLayers by viewModel.activeWallpaperLayers.collectAsStateWithLifecycle()
    val depthModelState by viewModel.depthModelState.collectAsStateWithLifecycle()
    val hideAppLabels by viewModel.hideAppLabels.collectAsStateWithLifecycle()
    val drawerLayout by viewModel.drawerLayout.collectAsStateWithLifecycle()
    val homeLayout by viewModel.homeLayout.collectAsStateWithLifecycle()
    val folderLayout by viewModel.folderLayout.collectAsStateWithLifecycle()
    // T-113 (AC3): the drawer opened by the search of an index page puts the keyboard up.
    var drawerSearch by remember { mutableStateOf(false) }
    val pageDeletePrompt by viewModel.pageDeletePrompt.collectAsStateWithLifecycle()
    val pageTransition by viewModel.pageTransition.collectAsStateWithLifecycle()
    val activeScreenState by viewModel.activeScreenState.collectAsStateWithLifecycle()
    val suspendedStateIds by viewModel.suspendedStateIds.collectAsStateWithLifecycle()
    val screenStateMenu by viewModel.screenStateMenu.collectAsStateWithLifecycle()
    val parallax by viewModel.parallax.collectAsStateWithLifecycle()
    val bottomZoneIndicator by viewModel.bottomZoneIndicator.collectAsStateWithLifecycle()
    val backdropBitmap by viewModel.backdrop.collectAsStateWithLifecycle()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // T-30: widgets behind a depth layer read these while drawing only (no recomposition).
    val parallaxOffset = viewModel.parallaxController.offset.collectAsStateWithLifecycle()
    val wallpaperBounds = remember { mutableStateOf(Rect.Zero) }
    // The renderer's images, shared with the depth scene: one copy, drawn the same way.
    val wallpaperImages = remember(activeWallpaperLayers) { activeWallpaperLayers.map { it.asImageBitmap() } }

    var showDrawer by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(showDrawer) { if (!showDrawer) drawerSearch = false }
    var editing by rememberSaveable { mutableStateOf(false) }
    // T-78: one drag of an app across the drawer, the pages and the dock; the drawer's view is
    // hoisted so that an edge can take the drag out of a category.
    val dragController = remember { AppDragController() }
    val drawerNavigation = rememberDrawerNavigation()
    var showScreenStates by remember { mutableStateOf(false) } // v0.5 editor
    var openFolderId by rememberSaveable { mutableStateOf<Long?>(null) } // T-79
    var showDefaultStates by remember { mutableStateOf(false) } // T-50

    // T-43: suspended states (left, negative axis), home pages, then in edit mode the "+" page (R-26).
    // T-81 / T-86: an active Screen State adds its name page left of home, and every home page is
    // replaced by the state's own pages (its own grids, its own number of pages).
    val activeStatePages by viewModel.activeStatePages.collectAsStateWithLifecycle()
    val activeStateId = activeScreenState?.id
    // Grid page of each home position: the home pages, or the state's pages (null while they are given).
    val gridPages: List<Int>? = if (activeStateId != null) activeStatePages else remember(pageCount) { (0 until pageCount).toList() }
    val shownPageCount = gridPages?.size ?: 1
    val axis = remember(suspendedStateIds, shownPageCount, editing, activeStateId) {
        NavigationAxis(suspendedStateIds, shownPageCount, showAddPage = HomePages.canAddPage(shownPageCount, editing), activeStateId = activeStateId)
    }
    val currentAxis by rememberUpdatedState(axis)
    val pagerState = rememberPagerState(
        initialPage = axis.homePagerIndex,
        pageCount = { currentAxis.pagerPageCount }
    )
    // T-117: the layers glide with the pages, each at its speed, unless the parallax, this glide
    // or the system animations ("Supprimer les animations") are off.
    // Read again each time the launcher comes back to the front: the setting changes outside the app.
    val resolver = LocalContext.current.contentResolver
    var animationsOn by remember { mutableStateOf(true) }
    // T-116: the home's items make their entrance each time it comes back to the front.
    var homeShownAt by remember { mutableStateOf<Long?>(null) }
    LifecycleStartEffect(resolver) {
        animationsOn = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        homeShownAt = enterMotionNow()
        onStopOrDispose { }
    }
    val pageGlide by rememberUpdatedState(parallax.enabled && parallax.pageGlide && animationsOn)
    val pageProgress: () -> Float = remember(pagerState) {
        {
            if (!pageGlide) 0f
            else PageParallax.progress(pagerState.currentPage + pagerState.currentPageOffsetFraction, currentAxis.homePagerIndex)
        }
    }
    // T-30: widgets behind a layer redraw that layer while the pages move (the pager's position is
    // read while drawing), with the very offset state the wallpaper uses: no frame of lag between them.
    val depthScene = remember(wallpaperImages, parallaxOffset, pagerState, isRtl) {
        wallpaperImages.takeIf { it.size > 1 }?.let { images ->
            WallpaperDepthScene(images, parallaxOffset, wallpaperBounds, WALLPAPER_DIM_ALPHA, pageProgress, isRtl)
        }
    }
    // Leaving edit mode on the "+" page, or deleting the last page: back to the last page that exists.
    LaunchedEffect(axis) {
        val last = axis.pagerPageCount - 1
        if (pagerState.currentPage > last) pagerState.scrollToPage(last)
    }
    // Home page targeted by the actions: never a left page; the "+" page targets the last one.
    val targetPage = { currentAxis.homeActionPage(pagerState.currentPage) }
    // Grid shown at a pager index: a home page, or a page of the active Screen State (T-81, T-86).
    val currentGridPages by rememberUpdatedState(gridPages)
    // T-104: the name page of a state (left of home) is a grid too.
    val stateNamePages by viewModel.stateNamePages.collectAsStateWithLifecycle()
    val currentNamePages by rememberUpdatedState(stateNamePages)
    val gridPageAt: (Int) -> Int? = { pagerIndex ->
        when (val p = currentAxis.pageAt(pagerIndex)) {
            is AxisPage.Home -> currentGridPages?.getOrNull(p.index)
            is AxisPage.ActiveName -> currentNamePages[p.stateId]
            is AxisPage.Suspended -> currentNamePages[p.stateId]
            else -> null
        }
    }
    // A widget goes on the grid shown, the state's page included.
    val widgetTargetPage = { gridPageAt(pagerState.currentPage) ?: targetPage() }
    val bottomZoneHandler by rememberUpdatedState(onBottomZoneSwipeUp)
    val onSwipeUp: (SwipeUpTarget) -> Unit = { target ->
        when (target) {
            SwipeUpTarget.AppDrawer -> showDrawer = true
            SwipeUpTarget.BottomZoneHandler -> bottomZoneHandler?.invoke() ?: run { showDrawer = true }
            SwipeUpTarget.None -> Unit
        }
    }
    val currentOnSwipeUp by rememberUpdatedState(onSwipeUp)

    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
    BackHandler(enabled = editing && !showDrawer) { editing = false }
    // T-43: scroll after a transition; T-48: a shown left page clears its badge, a new badge vibrates.
    LaunchedEffect(viewModel, pagerState) {
        collectScrollRequests(viewModel.scrollRequests, snapshotFlow { currentAxis }) { pagerState.animateScrollToPage(it) }
    }
    LaunchedEffect(viewModel, pagerState) {
        snapshotFlow { currentAxis to pagerState.settledPage }.collect { (shownAxis, page) ->
            viewModel.onPageShown(shownAxis.axisIndexOf(page), (shownAxis.pageAt(page) as? AxisPage.Suspended)?.stateId)
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.badgeRaised.collect { BadgeHaptics.vibrateClick(context) }
    }
    val appsByKey = remember(apps) { apps.associateBy { it.key } }

    // ── Drag of an app (T-78) ───────────────────────────────────────────────
    LaunchedEffect(showDrawer) { if (showDrawer) drawerNavigation.openCategoryId = null }
    SideEffect {
        dragController.verticalEdges = showDrawer
        dragController.onDrop = { drag, at ->
            if (!showDrawer && DragGeometry.isRemoveDrop(drag.source, at, dragController.removeZone)) {
                // T-84: on the "Retirer" zone the app leaves home (it stays in the drawer).
                when (val source = drag.source) {
                    is DragSource.Home -> viewModel.removePinned(source.entity)
                    DragSource.Dock -> viewModel.removeFromDock(drag.app)
                    is DragSource.Folder -> viewModel.removeFromFolder(source.folderId, drag.app)
                    DragSource.Drawer -> Unit
                }
            } else if (showDrawer) {
                // In the drawer: onto a category tile, which becomes the app's category.
                dragController.categoryTiles.entries.firstOrNull { it.value.contains(at) }?.key?.let { category ->
                    dragController.onCategoryDrop?.invoke(drag.app, category)
                }
            } else {
                dropOnHome(drag, at, dragController, gridPageAt(pagerState.currentPage), dockApps, isRtl, viewModel)
            }
        }
    }
    // Held against an edge: up one level in the drawer at a time, then out of it; on home, the previous or
    // next page, and a new page after the last one.
    val rtlNow by rememberUpdatedState(isRtl)
    LaunchedEffect(dragController, pagerState) {
        snapshotFlow { dragController.edge }.collectLatest { edge ->
            if (edge == null) return@collectLatest
            delay(EDGE_DWELL_MS)
            while (true) {
                val again = when {
                    // Still held: from a category to the tiles, then out of the drawer, then as on home.
                    showDrawer -> {
                        if (!drawerNavigation.up()) showDrawer = false
                        true
                    }
                    edge == DragEdge.TOP || edge == DragEdge.BOTTOM -> false
                    else -> turnPageWhileDragging(
                        forward = (edge == DragEdge.RIGHT) != rtlNow,
                        axis = { currentAxis },
                        pagerState = pagerState,
                        addPage = { onAdded -> viewModel.addPage(onAdded) },
                    )
                }
                if (!again) break
                delay(EDGE_REPEAT_MS)
            }
        }
    }
    DisposableEffect(dragController) { onDispose { dragController.cancel() } }
    // T-75: widget editor (edit bar, widget picker, « Modifier » on a selected JSON widget).
    val widgetEditor = rememberWidgetEditor(onScreenStateTrigger = { showScreenStates = true })

    val homeAppActions = remember(viewModel, widgetEditor) {
        HomeAppActions(
            onMove = viewModel::movePinned,
            onMoveToPage = viewModel::movePinnedToPage,
            onRemove = viewModel::removePinned,
            onPageLongPress = { editing = true },
            onPageTap = { editing = false }, // T-80: a tap on an empty area ends edit mode
            onEditWidget = widgetEditor::edit,
            onOpenFolder = { openFolderId = it.id }, // T-79
            onArrange = viewModel::arrange, // T-84
            onSearch = {
                drawerSearch = true
                showDrawer = true
            },
        )
    }
    // T-79: an app dragged out of the open folder closes it, so the pages and the dock show.
    LaunchedEffect(dragController) {
        snapshotFlow { dragController.moved && dragController.drag?.source is DragSource.Folder }
            .collect { out -> if (out) openFolderId = null }
    }

    val dockActions = remember(viewModel) {
        DockActions(onRemove = viewModel::removeFromDock, onMove = viewModel::moveInDock)
    }

    val wallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { viewModel.onWallpaperPicked(it) }
    }
    // T-37: picker + token dialog; a file with a screenStateTrigger opens the editor, which proposes the state.
    val importJsonWidget = rememberJsonWidgetImport(onScreenStateTrigger = { showScreenStates = true })

    val addSystemWidget = rememberAddSystemWidgetLauncher(
        currentPage = widgetTargetPage,
        onCreateWidget = widgetEditor::create,
        onImportJson = { page -> importJsonWidget(page) },
        // T-73: a new home page holding a favorite group's widgets.
        onCreatePageFromGroup = { groupId -> viewModel.createPageWithFavorites(groupId, homeGridSize(context)) },
    )

    // Sensor only while the launcher is visible (ON_START..ON_STOP), not just while composed,
    // and only when the parallax is on (settings, T-64).
    LifecycleStartEffect(viewModel.parallaxController, parallax.enabled) {
        val controller = viewModel.parallaxController
        if (parallax.enabled) controller.start() else controller.stopAndReset()
        onStopOrDispose { controller.stop() }
    }
    LaunchedEffect(parallax.amplitudeDp) { viewModel.parallaxController.maxOffsetDp = parallax.amplitudeDp.toFloat() }

    // T-71: glass surfaces blur a small copy of the wallpaper, laid out like the wallpaper (crop).
    val backdropImage = remember(backdropBitmap) { backdropBitmap?.asImageBitmap() }
    val glassBackdrop = remember(backdropImage) { backdropImage?.let { GlassBackdrop(it, wallpaperBounds) } }

    CompositionLocalProvider(
        LocalHideAppLabels provides hideAppLabels,
        LocalHomeLayout provides if (editing) HomeLayout.GRID else homeLayout,
        LocalGlassBackdrop provides glassBackdrop,
        LocalAppDrag provides dragController,
        LocalStackFocus provides remember(activeScreenState) { StackFocus.of(activeScreenState) },
        LocalEnterMotion provides homeShownAt,
        LocalSystemAnimationsOn provides animationsOn, // read at each ON_START (review #121)
    ) {
    Box(modifier = modifier.onGloballyPositioned { wallpaperBounds.value = it.boundsInRoot() }.appDragTracker(dragController)) {

        // ── Layer 0: Wallpaper ──────────────────────────────────────────────
        if (activeWallpaperLayers.isNotEmpty()) {
            WallpaperRenderer(
                images = wallpaperImages,
                offset = parallaxOffset,
                modifier = Modifier.fillMaxSize(),
                pageProgress = pageProgress,
                rtl = isRtl,
            )
        } else if (activeWallpaper != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(File(activeWallpaper!!.originalImagePath))
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0A0A1A)))
        }

        // Dim overlay for icon readability
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = WALLPAPER_DIM_ALPHA))
        )

        // ── Layer 1: Home pages ─────────────────────────────────────────────
        // Gesture: upward swipe from anywhere on the page → AppDrawer (Q-21, no 80 % limit).
        // detectVerticalDragGestures is safe with HorizontalPager because the
        // pager only consumes horizontal drags and leaves vertical ones untouched.
        // The dock is a sibling drawn above the pager: a drag on it never reaches here (Q-18).
        HorizontalPager(
            state = pagerState,
            key = { currentAxis.keyAt(it) }, // T-43: a change of the left stack keeps the page on screen
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    // Local vars inside the coroutine — no State, no recomposition
                    var dragStartY = 0f
                    var cumulativeUpDrag = 0f
                    var fired = false
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            dragStartY = offset.y
                            cumulativeUpDrag = 0f
                            fired = false
                        },
                        onDragEnd = { cumulativeUpDrag = 0f },
                        onDragCancel = { cumulativeUpDrag = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            if (!showDrawer && !fired) {
                                cumulativeUpDrag += dragAmount
                                val target = GestureZoneHandler.swipeUpTarget(
                                    startY = dragStartY,
                                    height = size.height.toFloat(),
                                    upwardDragPx = cumulativeUpDrag,
                                    bottomZoneHandlerSet = bottomZoneHandler != null,
                                )
                                if (target != SwipeUpTarget.None) {
                                    fired = true
                                    currentOnSwipeUp(target)
                                }
                            }
                        }
                    )
                }
        ) { page ->
            val axisPage = axis.pageAt(page)
            val homeIndex = (axisPage as? AxisPage.Home)?.index
            val transition = Modifier.pageTransition(pagerState, page, pageTransition, isRtl) // T-16
            // OVERLAY_LEFT is not implemented: it shows the same page as FULL_REPLACE (docs/GAPS.md).
            // T-86: every home position shows a page of the active state.
            val shownState = activeScreenState?.takeIf { homeIndex != null }
            // T-46: the home page fades in when the active Screen State changes (on, off, other).
            val stateTransition = if (homeIndex != null) rememberScreenStateTransition(activeScreenState?.id) else Modifier
            // T-104: the name page shows its own grid (apps and widgets) under the name and buttons.
            val namePageState = (axisPage as? AxisPage.Suspended)?.stateId ?: (axisPage as? AxisPage.ActiveName)?.stateId
            val nameGrid = namePageState?.let { stateNamePages[it] }
            when {
                // T-44 / T-81: name page of a suspended Screen State, then of the active one.
                namePageState != null -> Box(modifier = Modifier.fillMaxSize().then(transition)) {
                    if (nameGrid != null) {
                        val namePinned = remember(pinnedApps, appsByKey, nameGrid) { pinnedOf(pinnedApps, appsByKey, nameGrid) }
                        HomeAppsGrid(
                            page = nameGrid,
                            pages = listOf(nameGrid),
                            pinned = namePinned,
                            allPinned = pinnedApps,
                            actions = homeAppActions,
                            modifier = Modifier.fillMaxSize(),
                            depthScene = depthScene,
                            fastWidgetIds = emptySet(),
                            allWidgetsFast = axisPage is AxisPage.ActiveName,
                            overlay = {},
                        )
                    }
                    StateNamePage(namePageState, active = axisPage is AxisPage.ActiveName, modifier = Modifier.fillMaxSize())
                }
                axisPage is AxisPage.AddPage || homeIndex == null ->
                    AddPagePage(onAdd = viewModel::addPage, modifier = transition, onTapEmpty = { editing = false })
                // T-43 / T-81 / T-86: an active Screen State replaces the home pages by its own, normal grids.
                gridPages?.getOrNull(homeIndex) == null ->
                    Box(modifier = Modifier.fillMaxSize().then(transition).then(stateTransition)) // page being given
                else -> {
                    val pages = gridPages
                    val gridPage = pages[homeIndex]
                    val pagePinned = remember(pinnedApps, appsByKey, gridPage) { pinnedOf(pinnedApps, appsByKey, gridPage) }
                    Box(modifier = Modifier.fillMaxSize().then(transition).then(stateTransition)) {
                        // One grid for widgets and apps on the whole page except the dock (Q-10);
                        // widgets can sit behind wallpaper layers (T-30).
                        HomeAppsGrid(
                            page = gridPage,
                            pages = pages,
                            pinned = pagePinned,
                            allPinned = pinnedApps,
                            actions = homeAppActions,
                            modifier = Modifier.fillMaxSize(),
                            depthScene = depthScene,
                            // T-74: widgets of the active Screen State refresh fast (F1 widget).
                            fastWidgetIds = activeScreenState?.widgetIds?.toSet().orEmpty(),
                            // T-81: on the state's page every widget runs at its own pace.
                            allWidgetsFast = shownState != null,
                            // Over the grid (its rows come from the screen height, not from what is left):
                            // "Supprimer la page" only when the page can be deleted, not during a drag (T-84).
                            overlay = { pageHasWidgets ->
                                val deletable = if (shownState == null) {
                                    HomePages.showDeleteButton(pageCount, pageHasWidgets)
                                } else {
                                    HomePages.showStateDeleteButton(pages.size, pagePinned.isNotEmpty(), pageHasWidgets)
                                }
                                if (editing && !dragController.moved && deletable) {
                                    DeletePageButton(
                                        page = homeIndex,
                                        onClick = {
                                            if (shownState == null) viewModel.requestDeletePage(homeIndex) else viewModel.deleteStatePage(homeIndex)
                                        },
                                        modifier = Modifier.align(Alignment.TopCenter),
                                    )
                                }
                            },
                        )
                        if (homeIndex == 0) HomeEdgeBadge(modifier = Modifier.align(Alignment.CenterStart)) // T-48
                    }
                }
            }
        }

        // ── Dock, or the edit bar in edit mode (the dock comes back during a drag, T-78) ──
        if (editing && !dragController.moved) {
            val depthAction = when (depthModelState) {
                is DownloadState.NotStarted, is DownloadState.Error -> viewModel::onDownloadDepthModel
                else -> null // T-22: opt-in only; nothing to do while downloading or once ready
            }
            HomeEditBar(
                actions = homeEditActions(
                    onSettings = { context.startActivity(Intent(context, SettingsActivity::class.java)) }, // T-64
                    onScreenStates = { showScreenStates = true }, // v0.5 editor
                    // Import and "Créer un widget" are in the picker (tab « PHASMA », T-72).
                    onAddWidget = { addSystemWidget.launch() },
                    onWallpaper = { wallpaperPicker.launch("image/*") },
                    depthAction = depthAction?.let { action ->
                        (if (depthModelState is DownloadState.Error) "Réessayer le téléchargement de la profondeur 3D"
                        else "Activer la profondeur 3D (télécharge ~${viewModel.depthMegabytes} Mo)") to action
                    },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding() // edge-to-edge: above the system bar (review #62)
                    .padding(bottom = 16.dp),
                onDone = { editing = false },
            )
        } else {
            Dock(
                apps = dockApps,
                // Hidden in edit mode (the edit bar takes its place): editable outside it (Q-23).
                actions = dockActions,
                onSwipeUp = {
                    // The dock is in the bottom zone (Q-21).
                    currentOnSwipeUp(
                        if (bottomZoneHandler != null) SwipeUpTarget.BottomZoneHandler else SwipeUpTarget.AppDrawer
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding() // edge-to-edge: above the system bar (review #62)
                    .padding(bottom = 16.dp)
            )
        }

        // ── Indicator of the bottom zone (T-68): a tap opens the active state's menu (Q-31) ──
        if (BottomZoneIndicator.isShown(bottomZoneIndicator, activeScreenState != null, editing, showDrawer)) {
            BottomZoneHandle(
                mode = bottomZoneIndicator,
                onClick = viewModel::openScreenStateMenu,
                // In the 16 dp between the system bar and the dock (review #62).
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding(),
            )
        }

        // ── Page indicator ──────────────────────────────────────────────────
        PageIndicator(
            pagerState = pagerState,
            homePageCount = pageCount,
            leftPageCount = axis.leftCount,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 68.dp)
                // T-50: long press → Default State picker; 12 dp around the dots to hit it. Also a
                // TalkBack long-click action, and Enter / D-pad centre once focused (keyboard).
                .pointerInput(Unit) { detectTapGestures(onLongPress = { showDefaultStates = true }) }
                .semantics { onLongClick(label = "Choisir un Default State") { showDefaultStates = true; true } }
                .onKeyEvent { event -> openPickerOnKey(event) { showDefaultStates = true } }
                .focusable()
                .padding(12.dp)
        )

        // ── "Retirer" zone while an app of home is dragged (T-84) ───────────
        val dragging = dragController.drag
        if (!showDrawer && dragController.moved && dragging != null && DragGeometry.canRemove(dragging.source)) {
            RemoveDropZone(
                active = dragController.overRemoveZone,
                onPositioned = { dragController.removeZone = it },
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
            )
        }

        // ── Trial of a Screen State (T-114, EE1): its name and a way to stop it ──
        val trialId by viewModel.trialStateId.collectAsStateWithLifecycle()
        if (trialId != null && activeScreenState?.id == trialId) {
            TrialPill(
                name = activeScreenState?.name.orEmpty(),
                onStop = viewModel::stopTrial,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp),
            )
        }

        // ── Depth model download status (T-22) ──────────────────────────────
        DepthModelStatus(
            state = depthModelState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                // In edit mode, below "Supprimer la page" (top 40 dp, about 44 dp high): the card
                // must neither hide that button nor take its taps.
                .padding(top = if (editing) 96.dp else 48.dp, start = 16.dp, end = 16.dp)
        )

        pageDeletePrompt?.let { prompt ->
            PageDeleteDialog(
                prompt = prompt,
                onMove = { viewModel.confirmDeletePage(prompt, keepApps = true) },
                onRemove = { viewModel.confirmDeletePage(prompt, keepApps = false) },
                onDismiss = viewModel::dismissDeletePage,
            )
        }

        if (showScreenStates) {
            ScreenStatesEditorDialog(onDismiss = { showScreenStates = false })
        }
        DefaultStatePicker(
            visible = showDefaultStates,
            currentPage = targetPage(),
            onDismiss = { showDefaultStates = false },
        )

        // ── AppDrawer overlay ───────────────────────────────────────────────
        // The drawer shows every name: "Masquer le nom des apps" does not apply to it.
        CompositionLocalProvider(LocalHideAppLabels provides false) {
            AnimatedVisibility(
                visible = showDrawer,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                AppDrawerOverlay(
                    apps = apps,
                    onAppClick = { app ->
                        launchSafely(context, app.launchIntent)
                        showDrawer = false
                    },
                    onAddToHome = { app -> viewModel.addToHome(app, widgetTargetPage()) },
                    onAddToDock = viewModel::addToDock,
                    onDismiss = { showDrawer = false },
                    navigation = drawerNavigation,
                    layout = if (drawerSearch) DrawerLayout.SEARCH else drawerLayout,
                )
            }
        }

        // ── Menu of the active Screen State (T-47), opened by "Menu de l'état" on its page ──
        activeScreenState?.let { active ->
            if (screenStateMenu.isNotEmpty()) {
                ScreenStateMenuSheet(
                    stateName = active.name,
                    actions = screenStateMenu,
                    onAction = viewModel::onScreenStateMenuAction,
                    onDismiss = viewModel::dismissScreenStateMenu,
                )
            }
        }

        // ── Open folder (T-79) ──────────────────────────────────────────────
        val openFolder = openFolderId?.let { id -> pinnedApps.firstOrNull { it.id == id } }
            ?.let { entity -> HomeFolders.of(entity)?.let { entity to it } }
        if (openFolder != null) {
            val (entity, folder) = openFolder
            CompositionLocalProvider(LocalEnterMotion provides remember(entity.id) { enterMotionNow() }) {
            FolderOverlay(
                folderId = entity.id,
                name = folder.name,
                apps = folder.apps.mapNotNull { appsByKey[it] },
                onLaunch = { app ->
                    openFolderId = null
                    launchSafely(context, app.launchIntent)
                },
                onRename = { viewModel.renameFolder(entity.id, it) },
                onRemoveApp = { app -> viewModel.removeFromFolder(entity.id, app) },
                onDismiss = { openFolderId = null },
                fullScreen = folderLayout == FolderLayout.FULL_SCREEN,
            )
            }
        }

        // ── Onboarding (T-63), over everything while it is not finished ─────
        OnboardingHost(viewModel = onboardingViewModel, onAddWidget = { addSystemWidget.launch() })

        // ── Edges where a dragged app acts, lit while it is held there (T-85) ──
        if (dragController.moved) {
            val hints = if (showDrawer) {
                val label = DragEdgeHints.drawer(inCategory = drawerNavigation.view == DrawerView.CATEGORIES && drawerNavigation.openCategoryId != null)
                DragEdge.entries.associateWith { label }
            } else {
                val homePage = (axis.pageAt(pagerState.currentPage) as? AxisPage.Home)?.index
                val canAdd = axis.homePageCount < HomeAppGrid.MAX_PAGES
                buildMap {
                    DragEdgeHints.home(forward = isRtl, homePage, axis.homePageCount, canAdd)?.let { put(DragEdge.LEFT, it) }
                    DragEdgeHints.home(forward = !isRtl, homePage, axis.homePageCount, canAdd)?.let { put(DragEdge.RIGHT, it) }
                }
            }
            DragEdgeIndicators(hints = hints, active = dragController.edge)
        }

        // ── The dragged app under the finger (T-78) ─────────────────────────
        AppDragOverlay(dragController, appsByKey)
    }
    }
}

/** Enter, numpad Enter or D-pad centre released: [open] runs (Default State picker, T-50). */
private fun openPickerOnKey(event: KeyEvent, open: () -> Unit): Boolean {
    val key = event.key
    val activates = key == Key.Enter ||
        key == Key.NumPadEnter ||
        key == Key.DirectionCenter
    if (!activates) return false
    if (event.type == KeyEventType.KeyUp) open()
    return true
}

/** Swipe down that closes the drawer (150 px before, about 56 dp on most phones). */
private const val DRAWER_CLOSE_DP = 56

/** Black veil over the wallpaper for icon readability (also applied to layers drawn over widgets, T-30). */
private const val WALLPAPER_DIM_ALPHA = 0.25f

// ────────────────────────────────────────────────────────────────────────────
// Sub-composables
// ────────────────────────────────────────────────────────────────────────────

/**
 * Full-screen AppDrawer overlay.
 * Slide-in from bottom; swipe down or tap the scrim to dismiss.
 */
@Composable
fun AppDrawerOverlay(
    apps: List<AppInfo>,
    onAppClick: (AppInfo) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onAddToHome: ((AppInfo) -> Unit)? = null,
    onAddToDock: ((AppInfo) -> Unit)? = null,
    categoriesViewModel: AppCategoriesViewModel = hiltViewModel(),
    navigation: DrawerNavigation = rememberDrawerNavigation(),
    layout: DrawerLayout = DrawerLayout.DEFAULT,
) {
    // Categories of the drawer (T-70): classified while the drawer is open, off the main thread.
    val context = LocalContext.current
    LaunchedEffect(apps) { categoriesViewModel.setApps(apps) }
    LaunchedEffect(Unit) {
        categoriesViewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    val categoryList by categoriesViewModel.categories.collectAsStateWithLifecycle()
    val assignment by categoriesViewModel.assignment.collectAsStateWithLifecycle()
    val correctedPackages by categoriesViewModel.correctedPackages.collectAsStateWithLifecycle()
    val categories = DrawerCategories(
        categories = categoryList,
        assignment = assignment,
        correctedPackages = correctedPackages,
        onSetCategory = categoriesViewModel::setCategory,
        onAdd = categoriesViewModel::addCategory,
        onRename = categoriesViewModel::renameCategory,
        onDelete = categoriesViewModel::deleteCategory,
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = Scrim.DRAWER))
    ) {
        // Scrim tap dismisses the drawer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onDismiss)
        )

        // Swipe-down gesture on the drawer itself closes it. T-116: its apps make their entrance.
        CompositionLocalProvider(LocalEnterMotion provides remember { enterMotionNow() }) {
        AppDrawer(
            apps = apps,
            onAppClick = onAppClick,
            onAddToHome = onAddToHome,
            onAddToDock = onAddToDock,
            categories = categories,
            navigation = navigation,
            onClose = onDismiss,
            layout = layout,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    var cumulativeDown = 0f
                    // In dp, the same on every screen density (UI audit P2-13).
                    val closePx = DRAWER_CLOSE_DP.dp.toPx()
                    detectVerticalDragGestures(
                        onDragEnd = { cumulativeDown = 0f },
                        onDragCancel = { cumulativeDown = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            cumulativeDown += dragAmount
                            if (cumulativeDown > closePx) {
                                onDismiss()
                                cumulativeDown = 0f
                            }
                        }
                    )
                }
        )
        }
    }
}

/**
 * Drop of a dragged app on home (T-78): into the dock (at the slot under the finger), or onto the
 * cell under the finger of the home page shown. From the dock to a page, the app leaves the
 * dock; from a page to the dock, it leaves the page. Let go on another pinned app it makes a
 * folder of the two, on a folder it goes in it (T-79); out of a folder, it leaves the folder. A
 * page that is not a grid (a Screen State's name page, the "+" page) takes nothing; [gridPage] is
 * the grid shown (a home page, or the active Screen State's page, T-81).
 */
private fun dropOnHome(
    drag: AppDrag,
    at: Offset,
    controller: AppDragController,
    gridPage: Int?,
    dockApps: List<AppInfo>,
    rtl: Boolean,
    viewModel: HomeViewModel,
) {
    val app = drag.app
    val source = drag.source
    val dock = controller.dock
    if (dock != null && dock.bounds.contains(at)) {
        val index = DragGeometry.insertionIndex(at.x, dock.centers, rtl)
        when (source) {
            DragSource.Dock -> {
                val from = dockApps.indexOfFirst { it.key == app.key }
                val to = if (from in 0 until index) index - 1 else index
                if (from >= 0 && to != from) viewModel.moveInDock(app, to)
            }
            is DragSource.Home -> viewModel.dropIntoDock(app, index) { viewModel.removePinned(source.entity) }
            DragSource.Drawer -> viewModel.dropIntoDock(app, index)
            is DragSource.Folder -> viewModel.dropIntoDock(app, index) { viewModel.removeFromFolder(source.folderId, app) }
        }
        return
    }
    val page = gridPage ?: return
    val target = controller.homeGrids[page] ?: return
    val (column, row) = DragGeometry.cellAt(at.x, at.y, target.bounds, target.grid, target.rtl) ?: return
    // T-79: an app let go on another pinned app makes a folder of them, on a folder goes in it.
    val onItem = DragGeometry.pinnedIdAt(column, row, target.items)
    if (onItem != null && !HomeFolders.isFolder(app.key) && onItem != (source as? DragSource.Home)?.entity?.id) {
        when (source) {
            is DragSource.Home -> viewModel.dropOnItem(app, onItem, removeId = source.entity.id)
            DragSource.Dock -> viewModel.dropOnItem(app, onItem) { viewModel.removeFromDock(app) }
            DragSource.Drawer -> viewModel.dropOnItem(app, onItem)
            is DragSource.Folder -> if (onItem != source.folderId) {
                viewModel.dropOnItem(app, onItem) { viewModel.removeFromFolder(source.folderId, app) }
            }
        }
        return
    }
    when (source) {
        is DragSource.Home -> {
            // The finger holds the centre of a large icon: its top-left cell is up and to the start.
            val entity = source.entity
            val x = (column - (entity.spanX - 1) / 2).coerceIn(0, (target.grid.columns - entity.spanX).coerceAtLeast(0))
            val y = (row - (entity.spanY - 1) / 2).coerceIn(0, (target.grid.rows - entity.spanY).coerceAtLeast(0))
            viewModel.dropPinned(entity, page, x, y)
        }
        DragSource.Dock -> viewModel.dropOnHome(app, page, column, row) { viewModel.removeFromDock(app) }
        DragSource.Drawer -> viewModel.dropOnHome(app, page, column, row)
        is DragSource.Folder -> viewModel.dropOnHome(app, page, column, row) { viewModel.removeFromFolder(source.folderId, app) }
    }
}

/**
 * One page turn while an app is held against a side of home (T-78): the next page ([forward])
 * or the previous one; after the last page, a new page is added and shown. False when there is
 * nowhere to go (first page, maximum reached, not on a home page).
 */
private suspend fun turnPageWhileDragging(
    forward: Boolean,
    axis: () -> NavigationAxis,
    pagerState: PagerState,
    addPage: ((Int) -> Unit) -> Unit,
): Boolean {
    val current = axis()
    val home = (current.pageAt(pagerState.currentPage) as? AxisPage.Home)?.index ?: return false
    if (!forward) {
        if (home == 0) return false
        pagerState.animateScrollToPage(current.pagerIndexOf(home - 1))
        return true
    }
    if (home < current.homePageCount - 1) {
        pagerState.animateScrollToPage(current.pagerIndexOf(home + 1))
        return true
    }
    if (current.homePageCount >= HomeAppGrid.MAX_PAGES) return false
    val added = CompletableDeferred<Int>()
    addPage { added.complete(it) }
    val index = withTimeoutOrNull(PAGE_ADD_WAIT_MS) { added.await() } ?: return false
    withTimeoutOrNull(PAGE_ADD_WAIT_MS) { snapshotFlow { axis() }.first { it.homePageCount > index } } ?: return false
    pagerState.animateScrollToPage(axis().pagerIndexOf(index))
    return true
}

/** How long a page added during a drag may take to be saved and shown. */
private const val PAGE_ADD_WAIT_MS = 2_000L

/**
 * Small status card for the MiDaS model download: progress while downloading, the error
 * otherwise. Hidden when idle or done (the launcher then works with or without parallax).
 */
@Composable
private fun DepthModelStatus(state: DownloadState, modifier: Modifier = Modifier) {
    val message = when (state) {
        is DownloadState.Downloading -> "Téléchargement du modèle de profondeur… ${(state.progress * 100).toInt()} %"
        is DownloadState.Error -> "Profondeur 3D indisponible : ${state.message}"
        else -> return
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color.Black.copy(alpha = Scrim.BAR),
        shape = LocalLauncherTheme.current.shape,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(message, color = Color.White, style = MaterialTheme.typography.bodySmall)
            if (state is DownloadState.Downloading) {
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
            }
        }
    }
}

/**
 * Apps of grid page [page]: apps not (or no longer) installed are hidden (HomeViewModel removes
 * them); a folder (T-79) shows its installed apps.
 */
private fun pinnedOf(pinnedApps: List<com.phasma.launcher.core.data.entity.HomeAppEntity>, appsByKey: Map<ComponentKey, AppInfo>, page: Int): List<PinnedApp> =
    pinnedApps.filter { it.page == page }
        .mapNotNull { entity ->
            val folder = HomeFolders.of(entity)
            if (folder != null) {
                PinnedApp(entity, folderAppInfo(entity, folder), folder.apps.mapNotNull { appsByKey[it] })
            } else {
                appsByKey[HomeAppGrid.keyOf(entity)]?.let { PinnedApp(entity, it) }
            }
        }

/** « Essai : <état> · Arrêter » over the home while a state is on trial (T-114, EE1). */
@Composable
private fun TrialPill(name: String, onStop: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color.Black.copy(alpha = 0.72f),
        contentColor = Color.White,
        modifier = modifier,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 14.dp)) {
            Text("Essai : $name (30 s)", maxLines = 1)
            TextButton(onClick = onStop) {
                Text("Arrêter", color = Color.White)
            }
        }
    }
}
