package com.phasma.launcher.launcher

import android.net.Uri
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.phasma.launcher.wallpaper.WallpaperRenderer
import com.phasma.launcher.widgets.rememberJsonWidgetImport
import com.phasma.launcher.widgets.HomeWidgetGrid
import com.phasma.launcher.widgets.rememberAddSystemWidgetLauncher
import java.io.File

/**
 * Main home screen Composable.
 *  - Wallpaper (depth layers with parallax, or the static image)
 *  - Home pages in a HorizontalPager (T-69); every app is in the drawer, opened by a swipe up
 *    from anywhere, the dock included (Q-21). [onBottomZoneSwipeUp] (T-47, v0.5) takes the
 *    swipes that start in the bottom 20 % only when it is set; by default nothing is set.
 *  - Long press on an empty area: edit mode (R-26), with its action bar, "Supprimer la page" on
 *    every page and the "+" page after the last one.
 */
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
    onBottomZoneSwipeUp: (() -> Unit)? = null,
) {
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val dockApps by viewModel.dockApps.collectAsStateWithLifecycle()
    val pageCount by viewModel.pageCount.collectAsStateWithLifecycle()
    val pinnedApps by viewModel.pinnedApps.collectAsStateWithLifecycle()
    val activeWallpaper by viewModel.activeWallpaper.collectAsStateWithLifecycle()
    val activeWallpaperLayers by viewModel.activeWallpaperLayers.collectAsStateWithLifecycle()
    val depthModelState by viewModel.depthModelState.collectAsStateWithLifecycle()
    val hideAppLabels by viewModel.hideAppLabels.collectAsStateWithLifecycle()
    val pageDeletePrompt by viewModel.pageDeletePrompt.collectAsStateWithLifecycle()

    var showDrawer by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var showHomeSettings by remember { mutableStateOf(false) }

    // Home pages only; in edit mode, the "+" page after them (R-26).
    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { HomePages.pagerPageCount(pageCount, editing) }
    )
    // Leaving edit mode on the "+" page, or deleting the last page: back to the last page that exists.
    LaunchedEffect(pageCount, editing) {
        val last = HomePages.pagerPageCount(pageCount, editing) - 1
        if (pagerState.currentPage > last) pagerState.scrollToPage(last)
    }
    // Home page targeted by the actions (the "+" page targets the last one).
    val targetPage = { HomePages.targetPage(pagerState.currentPage, pageCount) }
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
    val appsByKey = remember(apps) { apps.associateBy { it.key } }
    val homeAppActions = remember(viewModel) {
        HomeAppActions(
            onMove = viewModel::movePinned,
            onMoveToPage = viewModel::movePinnedToPage,
            onRemove = viewModel::removePinned,
            onPageLongPress = { editing = true },
        )
    }

    val wallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { viewModel.onWallpaperPicked(it) }
    }
    val importJsonWidget = rememberJsonWidgetImport() // T-37: picker + token dialog

    val addSystemWidget = rememberAddSystemWidgetLauncher(currentPage = targetPage)

    // Sensor only while the launcher is visible (ON_START..ON_STOP), not just while composed.
    LifecycleStartEffect(viewModel.parallaxController) {
        viewModel.parallaxController.start()
        onStopOrDispose { viewModel.parallaxController.stop() }
    }

    CompositionLocalProvider(LocalHideAppLabels provides hideAppLabels) {
    Box(modifier = modifier) {

        // ── Layer 0: Wallpaper ──────────────────────────────────────────────
        if (activeWallpaperLayers.isNotEmpty()) {
            WallpaperRenderer(
                parallaxController = viewModel.parallaxController,
                layers = activeWallpaperLayers,
                modifier = Modifier.fillMaxSize(),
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
                .background(Color.Black.copy(alpha = 0.25f))
        )

        // ── Layer 1: Home pages ─────────────────────────────────────────────
        // Gesture: upward swipe from anywhere on the page → AppDrawer (Q-21, no 80 % limit).
        // detectVerticalDragGestures is safe with HorizontalPager because the
        // pager only consumes horizontal drags and leaves vertical ones untouched.
        HorizontalPager(
            state = pagerState,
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
            if (HomePages.isAddPage(page, pageCount, editing)) {
                AddPagePage(onAdd = viewModel::addPage)
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (editing) DeletePageButton(page = page, onClick = { viewModel.requestDeletePage(page) })
                    HomeWidgetGrid(pageIndex = page, modifier = Modifier.fillMaxWidth()) // widgets on top, icons below (Q-10)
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

        // ── Dock, or the edit bar in edit mode ──────────────────────────────
        if (editing) {
            val depthAction = when (depthModelState) {
                is DownloadState.NotStarted, is DownloadState.Error -> viewModel::onDownloadDepthModel
                else -> null // T-22: opt-in only; nothing to do while downloading or once ready
            }
            HomeEditBar(
                actions = homeEditActions(
                    onWallpaper = { wallpaperPicker.launch("image/*") },
                    onDepth = depthAction,
                    depthLabel = if (depthModelState is DownloadState.Error) "Réessayer le téléchargement de la profondeur 3D"
                    else "Activer la profondeur 3D (télécharge ~66 Mo)",
                    onAddWidget = { addSystemWidget.launch() },
                    onImportJson = { importJsonWidget(targetPage()) },
                    onScreenStates = null, // no Screen States entry yet (v0.5)
                    onSettings = { showHomeSettings = true },
                    onDone = { editing = false },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp),
            )
        } else {
            Dock(
                apps = dockApps,
                onSwipeUp = {
                    // The dock is in the bottom zone (Q-21).
                    currentOnSwipeUp(
                        if (bottomZoneHandler != null) SwipeUpTarget.BottomZoneHandler else SwipeUpTarget.AppDrawer
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp)
            )
        }

        // ── Page indicator ──────────────────────────────────────────────────
        PageIndicator(
            currentPage = pagerState.currentPage,
            pageCount = pagerState.pageCount,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 80.dp)
        )

        // ── Depth model download status (T-22) ──────────────────────────────
        DepthModelStatus(
            state = depthModelState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp, start = 16.dp, end = 16.dp)
        )

        pageDeletePrompt?.let { prompt ->
            PageDeleteDialog(
                prompt = prompt,
                onMove = { viewModel.confirmDeletePage(prompt, keepApps = true) },
                onRemove = { viewModel.confirmDeletePage(prompt, keepApps = false) },
                onDismiss = viewModel::dismissDeletePage,
            )
        }

        if (showHomeSettings) {
            HomeSettingsDialog(
                hideAppLabels = hideAppLabels,
                onHideAppLabels = viewModel::setHideAppLabels,
                onDismiss = { showHomeSettings = false },
            )
        }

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
                    onAddToHome = { app -> viewModel.addToHome(app, targetPage()) },
                    onDismiss = { showDrawer = false },
                )
            }
        }
    }
    }
}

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
 * Animated dot indicator for horizontal pages.
 */
@Composable
fun PageIndicator(
    currentPage: Int,
    pageCount: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { index ->
            Box(
                modifier = Modifier
                    .size(if (index == currentPage) 8.dp else 6.dp)
                    .background(
                        color = if (index == currentPage) Color.White
                        else Color.White.copy(alpha = 0.4f),
                        shape = CircleShape,
                    )
            )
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
