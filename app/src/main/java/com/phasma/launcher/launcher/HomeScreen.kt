package com.phasma.launcher.launcher

import android.net.Uri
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import android.widget.Toast
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.phasma.launcher.wallpaper.DownloadState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.phasma.launcher.wallpaper.WallpaperDepthScene
import com.phasma.launcher.wallpaper.WallpaperRenderer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.phasma.launcher.widgets.rememberJsonWidgetImport
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import com.phasma.launcher.screenstates.editor.ScreenStatesEditorDialog
import com.phasma.launcher.screenstates.ui.ActiveScreenStateLayer
import com.phasma.launcher.screenstates.ui.DefaultStatePicker
import com.phasma.launcher.widgets.HomeWidgetGrid
import com.phasma.launcher.widgets.rememberAddSystemWidgetLauncher
import java.io.File

/**
 * Main home screen Composable.
 * v0.2 additions:
 *  - Static wallpaper background (Coil 3 AsyncImage)
 *  - Multi-page HorizontalPager (3 default pages)
 *  - AppDrawer triggered by swipe-up from dock or top 80% zone
 *  - Wallpaper picker via long-press contextual menu
 */
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val dockApps by viewModel.dockApps.collectAsStateWithLifecycle()
    val pageCount by viewModel.pageCount.collectAsStateWithLifecycle()
    val pinnedApps by viewModel.pinnedApps.collectAsStateWithLifecycle()
    val activeWallpaper by viewModel.activeWallpaper.collectAsStateWithLifecycle()
    val activeWallpaperLayers by viewModel.activeWallpaperLayers.collectAsStateWithLifecycle()
    val depthModelState by viewModel.depthModelState.collectAsStateWithLifecycle()
    val pageTransition by viewModel.pageTransition.collectAsStateWithLifecycle()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // T-30: widgets behind a depth layer read these while drawing only (no recomposition).
    val parallaxOffset = viewModel.parallaxController.offset.collectAsStateWithLifecycle()
    val wallpaperBounds = remember { mutableStateOf(Rect.Zero) }
    val depthScene = remember(activeWallpaperLayers, parallaxOffset) {
        activeWallpaperLayers.takeIf { it.size > 1 }?.let { layers ->
            WallpaperDepthScene(layers.map { it.asImageBitmap() }, parallaxOffset, wallpaperBounds, WALLPAPER_DIM_ALPHA)
        }
    }

    var showDrawer by rememberSaveable { mutableStateOf(false) }
    var showWallpaperMenu by remember { mutableStateOf(false) }
    var showPageCountDialog by remember { mutableStateOf(false) }
    var showTransitionDialog by remember { mutableStateOf(false) }
    var showScreenStates by remember { mutableStateOf(false) } // v0.5 editor
    var showDefaultStates by remember { mutableStateOf(false) } // T-50

    // Home pages, then the "all apps" page (T-69).
    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { pageCount + 1 }
    )
    val onAllAppsPage by rememberUpdatedState(pagerState.currentPage >= pageCount)

    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
    val appsByKey = remember(apps) { apps.associateBy { it.key } }
    val homeAppActions = remember(viewModel) {
        HomeAppActions(
            onMove = viewModel::movePinned,
            onMoveToPage = viewModel::movePinnedToPage,
            onRemove = viewModel::removePinned,
            onPageLongPress = { showWallpaperMenu = true },
        )
    }

    val wallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { viewModel.onWallpaperPicked(it) }
    }
    // T-37: picker + token dialog; a file with a screenStateTrigger opens the editor, which proposes the state.
    val importJsonWidget = rememberJsonWidgetImport(onScreenStateTrigger = { showScreenStates = true })

    val addSystemWidget = rememberAddSystemWidgetLauncher(currentPage = { pagerState.currentPage })

    // Sensor only while the launcher is visible (ON_START..ON_STOP), not just while composed.
    LifecycleStartEffect(viewModel.parallaxController) {
        viewModel.parallaxController.start()
        onStopOrDispose { viewModel.parallaxController.stop() }
    }

    Box(modifier = modifier) {

        // ── Layer 0: Wallpaper ──────────────────────────────────────────────
        if (activeWallpaperLayers.isNotEmpty()) {
            WallpaperRenderer(
                parallaxController = viewModel.parallaxController,
                layers = activeWallpaperLayers,
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { wallpaperBounds.value = it.boundsInRoot() },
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

        // ── Layer 1: App grid pages ─────────────────────────────────────────
        // Gesture (T-15, GestureZoneHandler): upward swipe from the top 80% of the page area →
        // AppDrawer; from the bottom 20% → onBottomZoneSwipeUp (Screen State menu, T-47).
        // detectVerticalDragGestures is safe with HorizontalPager because the
        // pager only consumes horizontal drags and leaves vertical ones untouched.
        // The dock is a sibling drawn above the pager: a drag on it never reaches here (Q-18).
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    // Local vars inside the coroutine — no State, no recomposition
                    var dragStartY = 0f
                    var cumulativeUpDrag = 0f
                    var handled = false // one action per drag
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            dragStartY = offset.y
                            cumulativeUpDrag = 0f
                            handled = false
                        },
                        onDragEnd = { cumulativeUpDrag = 0f },
                        onDragCancel = { cumulativeUpDrag = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            // The "all apps" page already lists every app: its own list scrolls.
                            if (!handled && !showDrawer && !onAllAppsPage) {
                                cumulativeUpDrag += dragAmount
                                when (GestureZoneHandler.swipeUpTarget(dragStartY, size.height.toFloat(), cumulativeUpDrag)) {
                                    GestureZoneHandler.SwipeUpTarget.APP_DRAWER -> { handled = true; showDrawer = true }
                                    GestureZoneHandler.SwipeUpTarget.SCREEN_STATE_MENU -> { handled = true; viewModel.onBottomZoneSwipeUp() }
                                    null -> Unit
                                }
                            }
                        }
                    )
                }
        ) { page ->
            if (page >= pageCount) {
                // Last page: every app, sorted, with search (T-69).
                AppDrawer(
                    apps = apps,
                    onAppClick = { app -> launchSafely(context, app.launchIntent) },
                    onAddToHome = { app -> viewModel.addToHome(app, pagerState.currentPage) },
                    modifier = Modifier
                        .fillMaxSize()
                        .pageTransition(pagerState, page, pageTransition, isRtl) // T-16
                        .padding(top = 32.dp, bottom = 96.dp),
                )
            } else {
                Column(modifier = Modifier.fillMaxSize().pageTransition(pagerState, page, pageTransition, isRtl)) { // T-16
                    // Widgets on top, icons below (Q-10); widgets can sit behind wallpaper layers (T-30).
                    HomeWidgetGrid(pageIndex = page, modifier = Modifier.fillMaxWidth(), depthScene = depthScene)
                    val pagePinned = remember(pinnedApps, appsByKey, page) {
                        // Apps not (or no longer) installed are hidden; HomeViewModel removes them.
                        pinnedApps.filter { it.page == page }
                            .mapNotNull { entity -> appsByKey[HomeAppGrid.keyOf(entity)]?.let { PinnedApp(entity, it) } }
                    }
                    HomeAppsGrid(
                        page = page,
                        pageCount = pageCount,
                        pinned = pagePinned,
                        allPinned = pinnedApps,
                        actions = homeAppActions,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                }
            }
        }

        // ── Active Screen State (T-46): replaces the pages, animated ────────
        ActiveScreenStateLayer(modifier = Modifier.fillMaxSize())

        // ── Dock ────────────────────────────────────────────────────────────
        Dock(
            apps = dockApps,
            onSwipeUp = { showDrawer = true },
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
        )

        // ── Page indicator ──────────────────────────────────────────────────
        PageIndicator(
            pagerState = pagerState,
            homePageCount = pageCount,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 68.dp)
                // T-50: long press → Default State picker; 12 dp around the dots to hit it. Also a
                // TalkBack long-click action, and Enter / D-pad centre once focused (keyboard).
                .pointerInput(Unit) { detectTapGestures(onLongPress = { showDefaultStates = true }) }
                .semantics { onLongClick(label = "Choisir un Default State") { showDefaultStates = true; true } }
                .onKeyEvent { event -> openPickerOnKey(event) { showDefaultStates = true } }
                .focusable()
                .padding(12.dp)
        )

        // ── Depth model download status (T-22) ──────────────────────────────
        DepthModelStatus(
            state = depthModelState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp, start = 16.dp, end = 16.dp)
        )

        // ── Wallpaper picker context menu (triggered by long-press) ─────────
        DropdownMenu(
            expanded = showWallpaperMenu,
            onDismissRequest = { showWallpaperMenu = false }
        ) {
            DropdownMenuItem(
                text = { Text("Choisir un fond d'écran") },
                onClick = {
                    wallpaperPicker.launch("image/*")
                    showWallpaperMenu = false
                }
            )
            DropdownMenuItem(
                text = { Text("Nombre de pages ($pageCount)") },
                onClick = {
                    showPageCountDialog = true
                    showWallpaperMenu = false
                }
            )
            DropdownMenuItem(
                text = { Text("Transition des pages (${pageTransition.label})") },
                onClick = {
                    showTransitionDialog = true
                    showWallpaperMenu = false
                }
            )
            DropdownMenuItem(
                text = { Text("Screen States…") },
                onClick = {
                    showScreenStates = true
                    showWallpaperMenu = false
                }
            )
            DropdownMenuItem(
                text = { Text("Ajouter un widget") },
                onClick = {
                    addSystemWidget.launch()
                    showWallpaperMenu = false
                }
            )
            DropdownMenuItem(
                text = { Text("Importer un widget JSON") },
                onClick = {
                    importJsonWidget(pagerState.currentPage)
                    showWallpaperMenu = false
                }
            )
            // T-22: opt-in download of the depth model. Never started without this action.
            when (val state = depthModelState) {
                is DownloadState.NotStarted, is DownloadState.Error -> DropdownMenuItem(
                    text = {
                        Text(
                            if (state is DownloadState.Error) "Réessayer le téléchargement de la profondeur 3D"
                            else "Activer la profondeur 3D (télécharge ~66 Mo)"
                        )
                    },
                    onClick = {
                        viewModel.onDownloadDepthModel()
                        showWallpaperMenu = false
                    }
                )
                else -> Unit
            }
        }

        if (showPageCountDialog) {
            PageCountDialog(
                current = pageCount,
                onChoose = { count ->
                    showPageCountDialog = false
                    viewModel.setPageCount(count)
                },
                onDismiss = { showPageCountDialog = false },
            )
        }

        if (showTransitionDialog) {
            PageTransitionDialog(
                current = pageTransition,
                onChoose = { transition ->
                    showTransitionDialog = false
                    viewModel.setPageTransition(transition)
                },
                onDismiss = { showTransitionDialog = false },
            )
        }

        if (showScreenStates) {
            ScreenStatesEditorDialog(onDismiss = { showScreenStates = false })
        }
        DefaultStatePicker(
            visible = showDefaultStates,
            currentPage = pagerState.currentPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0)),
            onDismiss = { showDefaultStates = false },
        )

        // ── AppDrawer overlay ───────────────────────────────────────────────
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
                onAddToHome = { app -> viewModel.addToHome(app, pagerState.currentPage) },
                onDismiss = { showDrawer = false },
            )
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
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.85f))
    ) {
        // Scrim tap dismisses the drawer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onDismiss)
        )

        // Swipe-down gesture on the drawer itself closes it
        AppDrawer(
            apps = apps,
            onAppClick = onAppClick,
            onAddToHome = onAddToHome,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 24.dp) // leave a small scrim strip at top
                .pointerInput(Unit) {
                    var cumulativeDown = 0f
                    detectVerticalDragGestures(
                        onDragEnd = { cumulativeDown = 0f },
                        onDragCancel = { cumulativeDown = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            cumulativeDown += dragAmount
                            if (cumulativeDown > 150f) {
                                onDismiss()
                                cumulativeDown = 0f
                            }
                        }
                    )
                }
        )
    }
}

/**
 * "Nombre de pages" (T-69): choice from [HomeAppGrid.MIN_PAGES] to [HomeAppGrid.MAX_PAGES].
 * A reduction that would lose an app or a widget is refused by `HomeViewModel.setPageCount`.
 */
@Composable
private fun PageCountDialog(current: Int, onChoose: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nombre de pages d'accueil") },
        text = {
            Column {
                Text(
                    "La page « Toutes les apps » s'ajoute après elles. En réduisant, les apps des pages retirées " +
                        "sont déplacées vers les pages restantes.",
                    style = MaterialTheme.typography.bodySmall,
                )
                (HomeAppGrid.MIN_PAGES..HomeAppGrid.MAX_PAGES).forEach { count ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = count == current, role = Role.RadioButton) { onChoose(count) }
                            .padding(vertical = 4.dp),
                    ) {
                        RadioButton(selected = count == current, onClick = null)
                        Text("$count", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/**
 * Fixed dock at the bottom.
 *
 * @param onSwipeUp Called when the user swipes up on the dock — opens AppDrawer.
 */
@Composable
fun Dock(
    apps: List<AppInfo>,
    onSwipeUp: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Surface(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .pointerInput(Unit) {
                var dockDrag = 0f // plain var — no State, no recomposition
                detectVerticalDragGestures(
                    onDragEnd = { dockDrag = 0f },
                    onDragCancel = { dockDrag = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        dockDrag += dragAmount
                        if (dockDrag < -80f) {
                            onSwipeUp()
                            dockDrag = 0f
                        }
                    }
                )
            },
        color = Color.White.copy(alpha = 0.15f),
        shape = RoundedCornerShape(24.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            apps.forEach { app ->
                val iconBitmap = app.icon
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clickable { launchSafely(context, app.launchIntent) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (iconBitmap != null) {
                        Image(
                            bitmap = iconBitmap,
                            contentDescription = app.label,
                            modifier = Modifier.size(44.dp),
                            contentScale = ContentScale.Fit,
                        )
                    }
                }
            }
        }
    }
}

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
        color = Color.Black.copy(alpha = 0.6f),
        shape = RoundedCornerShape(12.dp),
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
