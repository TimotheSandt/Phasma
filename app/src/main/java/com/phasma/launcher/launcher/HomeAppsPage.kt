package com.phasma.launcher.launcher

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import com.phasma.launcher.core.theme.motionEnter
import com.phasma.launcher.core.theme.motionPress
import com.phasma.launcher.core.theme.PhasmaIcons
import com.phasma.launcher.launcher.categories.AppIconImage
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.core.theme.ItemActionBar
import com.phasma.launcher.core.theme.ItemActionButton
import com.phasma.launcher.core.theme.ItemActionDivider
import com.phasma.launcher.core.theme.OnWallpaper
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.core.theme.Scrim
import com.phasma.launcher.core.theme.Spacing
import com.phasma.launcher.core.theme.selectionOutline
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import com.phasma.launcher.widgets.WidgetActionBarPlacement
import com.phasma.launcher.widgets.GROW_LABEL
import com.phasma.launcher.widgets.GridIcons
import com.phasma.launcher.widgets.GridPush
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridResize
import com.phasma.launcher.widgets.GridSize
import com.phasma.launcher.wallpaper.WallpaperDepthScene
import com.phasma.launcher.widgets.HomeWidgetLayer
import com.phasma.launcher.widgets.ResizeHandle
import com.phasma.launcher.widgets.SHRINK_LABEL
import com.phasma.launcher.widgets.ScaledContent
import com.phasma.launcher.widgets.SystemWidgetPlacement
import com.phasma.launcher.widgets.SystemWidgetsViewModel
import com.phasma.launcher.widgets.WidgetGrid
import com.phasma.launcher.widgets.WidgetSizing
import com.phasma.launcher.widgets.homeCellGuides
import com.phasma.launcher.widgets.homeGridSize
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A pinned app and the installed app it points to. For a folder (T-79), [app] is
 * [folderAppInfo] and [folderApps] its installed apps, in order (null for an app).
 */
data class PinnedApp(val entity: HomeAppEntity, val app: AppInfo, val folderApps: List<AppInfo>? = null) {
    val isFolder: Boolean get() = folderApps != null
}

/** Actions of the home app grid, implemented by `HomeViewModel` and `HomeScreen`. */
class HomeAppActions(
    val onMove: (HomeAppEntity, Int, GridRect, onFailed: () -> Unit) -> Unit,
    val onMoveToPage: (HomeAppEntity, Int) -> Unit,
    val onRemove: (HomeAppEntity) -> Unit,
    val onPageLongPress: () -> Unit,
    /** Tap on an empty area with nothing selected: ends edit mode (T-80). */
    val onPageTap: () -> Unit = {},
    /** Opens a JSON widget in the widget editor (T-75), from its edit toolbar. */
    val onEditWidget: ((String) -> Unit)? = null,
    /** Tap on a folder (T-79): opens it. */
    val onOpenFolder: (HomeAppEntity) -> Unit = {},
    /**
     * Item `key` of page `page` (app or widget) moved or resized to `target` over others, which
     * make room (T-84); `onFailed` when refused.
     */
    val onArrange: (page: Int, key: String, target: GridRect, onFailed: () -> Unit) -> Unit = { _, _, _, failed -> failed() },
    /** The search of an index page (AC3, T-113): opens the drawer, keyboard up. */
    val onSearch: () -> Unit = {},
)

/** What a selected app shows (Q-22). */
private enum class AppMode {
    /** Row of icon buttons: move, resize, remove, app info, uninstall. */
    Actions,

    /** The app follows the finger at once; arrows send it to another page. */
    Move,

    /** Corner handle. */
    Resize,
}

private data class AppSelection(val id: Long, val mode: AppMode)

/**
 * Grid of home page [page] (T-33, T-69): one grid shared by widgets and pinned apps on the whole
 * page except the dock (Q-10), [WidgetGrid.COLUMNS] columns and [GridSize.rows] rows from the
 * screen height ([homeGridSize]); each cell holds one item ([WidgetGrid.resolveHome]). The
 * widgets are drawn by [HomeWidgetLayer]; only installed pinned apps are drawn, a disabled one
 * keeps its cell. An empty page explains how to add apps.
 *
 * Tap launches. Long press selects the app and shows a row of icon buttons (move, resize,
 * remove, app info, uninstall, each with its TalkBack label); without lifting the finger the
 * same gesture drags it over the whole home screen (T-78, [AppDragController]): onto a cell of
 * this page or, held against a side, of the previous / next page, or into the dock. The grid
 * registers where it is drawn ([HomeGridTarget]). "Redimensionner" shows a corner handle: the icon grows over several cells
 * ([HomeAppGrid.resize]). Every action is also a TalkBack custom action ("Agrandir" / "Réduire"
 * included). An app dropped on another one makes a folder, on a folder goes in it (T-79): a
 * folder is drawn with [FolderIcon] and opens on a tap ([HomeAppActions.onOpenFolder]).
 * Long press on an empty area enters edit mode ([HomeAppActions.onPageLongPress],
 * R-26); a tap there ends the selection. Names are hidden with [LocalHideAppLabels].
 * With [depthScene], widgets can sit behind wallpaper layers (T-30). [fastWidgetIds]: widgets shown
 * by the active Screen State, refreshed at their fast cadence (official widgets, T-74); with
 * [allWidgetsFast] (the page of a Screen State, T-81) every widget of the page is.
 */
@Composable
fun HomeAppsGrid(
    page: Int,
    /** Grid pages of the pager, in order (home pages, or a Screen State's pages, T-86): targets of "Déplacer vers la page". */
    pages: List<Int>,
    pinned: List<PinnedApp>,
    allPinned: List<HomeAppEntity>,
    actions: HomeAppActions,
    modifier: Modifier = Modifier,
    depthScene: WallpaperDepthScene? = null,
    fastWidgetIds: Set<String> = emptySet(),
    allWidgetsFast: Boolean = false,
    /** Drawn over the grid, told whether the page holds widgets (T-84: "Supprimer la page"). */
    overlay: (@Composable BoxScope.(pageHasWidgets: Boolean) -> Unit)? = null,
    widgetsViewModel: SystemWidgetsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val grid = remember(context, configuration) { homeGridSize(context) }
    val widgetsFlow = remember(widgetsViewModel, page) { widgetsViewModel.widgetsForPage(page) }
    val widgets by widgetsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    // Areas chosen by a drag or a resize, shown until the database confirms them (or refuses).
    val pending = remember { mutableStateMapOf<Long, GridRect>() }
    var selectedApp by remember { mutableStateOf<AppSelection?>(null) }
    var selectedWidget by remember { mutableStateOf<String?>(null) }
    val pageEntities = remember(allPinned, page) { allPinned.filter { it.page == page } }
    LaunchedEffect(pageEntities) {
        val stored = pageEntities.associate { it.id to HomeAppGrid.rectOf(it) }
        pending.keys.retainAll { id -> id in stored && stored[id] != pending[id] }
        if (selectedApp != null && selectedApp?.id !in stored) selectedApp = null
    }
    val shownEntities = pageEntities.map { entity ->
        pending[entity.id]?.let { entity.copy(cellX = it.x, cellY = it.y, spanX = it.width, spanY = it.height) } ?: entity
    }
    val layout = remember(widgets, shownEntities, grid) {
        WidgetGrid.resolveHome(SystemWidgetPlacement.drawable(widgets), shownEntities, grid)
    }
    val onPageLongPress by rememberUpdatedState(actions.onPageLongPress)
    val onPageTap by rememberUpdatedState(actions.onPageTap)
    val dragController = LocalAppDrag.current
    val draggingAny = dragController?.moved == true
    val editing = selectedApp != null || selectedWidget != null || draggingAny
    // T-78: where this page's grid is drawn, for a drop (the pager composes the next pages too).
    var gridBounds by remember { mutableStateOf<Rect?>(null) }
    val rtlGrid = LocalLayoutDirection.current == LayoutDirection.Rtl
    SideEffect {
        val bounds = gridBounds
        if (dragController != null && bounds != null) {
            dragController.homeGrids[page] = HomeGridTarget(page, bounds, grid, rtlGrid, layout.placed)
        }
    }
    DisposableEffect(dragController, page) {
        onDispose { if (dragController?.homeGrids?.get(page)?.bounds == gridBounds) dragController?.homeGrids?.remove(page) }
    }

    // T-113 (AC3): the apps as big words instead of the grid, outside edit mode.
    if (LocalHomeLayout.current == HomeLayout.INDEX && !editing) {
        HomeIndexPage(pinned = pinned, actions = actions, modifier = modifier)
        overlay?.let { Box(modifier.fillMaxSize()) { it(this, widgets.isNotEmpty()) } }
        return
    }
    Box(
        modifier = modifier
            // Long press on an empty area, also just above the dock: edit mode (R-26). A tap ends
            // the selection. Icons consume their own presses.
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        // A tap first ends the selection; on a page with nothing selected it ends edit mode (T-80).
                        if (selectedApp == null && selectedWidget == null) onPageTap()
                        selectedApp = null
                        selectedWidget = null
                    },
                    onLongPress = { onPageLongPress() },
                )
            }
            .semantics {
                onLongClick(label = "Modifier l'accueil") { onPageLongPress(); true }
            },
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 8.dp)
                .padding(bottom = WidgetGrid.BOTTOM_RESERVE_DP.dp)
                .onGloballyPositioned { gridBounds = it.boundsInRoot() }
                .then(if (editing) Modifier.homeCellGuides(grid.columns, grid.rows) else Modifier),
        ) {
            val cellWidth = maxWidth / grid.columns
            val cellHeight = maxHeight / grid.rows
            if (pinned.isEmpty() && layout.placed.keys.none { !WidgetGrid.isAppKey(it) }) {
                EmptyPageHint(Modifier.align(Alignment.Center))
            }
            HomeWidgetLayer(
                widgets = SystemWidgetPlacement.drawable(widgets),
                layout = layout,
                grid = grid,
                cellWidth = cellWidth,
                cellHeight = cellHeight,
                selectedId = selectedWidget,
                onSelect = { id ->
                    selectedWidget = id
                    if (id != null) selectedApp = null
                },
                depthScene = depthScene,
                onEditJson = actions.onEditWidget,
                onArrange = { id, target, failed -> actions.onArrange(page, id, target, failed) },
                fastWidgetIds = if (allWidgetsFast) widgets.mapTo(HashSet()) { it.widgetId } else fastWidgetIds,
                viewModel = widgetsViewModel,
            )
            pinned.forEach { item ->
                val id = item.entity.id
                val rect = layout.placed[WidgetGrid.appKey(id)] ?: return@forEach
                key(id) {
                    PinnedAppCell(
                        item = item,
                        rect = rect,
                        cellWidth = cellWidth,
                        cellHeight = cellHeight,
                        grid = grid,
                        othersByKey = layout.placed.filterKeys { it != WidgetGrid.appKey(id) },
                        page = page,
                        pages = pages,
                        allPinned = allPinned,
                        selection = selectedApp?.takeIf { it.id == id }?.mode,
                        onSelect = { mode ->
                            selectedApp = mode?.let { AppSelection(id, it) }
                            if (mode != null) selectedWidget = null
                        },
                        onPlace = { target ->
                            pending[id] = target
                            actions.onMove(item.entity, page, target) { pending.remove(id) }
                        },
                        onArrange = { target ->
                            pending[id] = target
                            actions.onArrange(page, WidgetGrid.appKey(id), target) { pending.remove(id) }
                        },
                        actions = actions,
                    )
                }
            }
            val overflow = pinned.filter { WidgetGrid.appKey(it.entity.id) in layout.overflow }
            if (overflow.isNotEmpty()) {
                AppOverflowNotice(
                    apps = overflow,
                    targetPages = pages.filter { it != page && HomeAppGrid.firstFreeCell(allPinned, it, grid) != null },
                    pages = pages,
                    actions = actions,
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }
        }
        overlay?.invoke(this, widgets.isNotEmpty())
    }
}

@Composable
private fun EmptyPageHint(modifier: Modifier = Modifier) {
    Text(
        "Cette page est vide.\nGlissez vers le haut pour voir vos apps, puis appui long sur une app " +
            "et glissez-la vers un bord de l'écran pour la poser ici.",
        color = Color.White.copy(alpha = 0.9f),
        fontSize = 13.sp,
        textAlign = TextAlign.Center,
        modifier = modifier
            .padding(Spacing.xl)
            .background(Color.Black.copy(alpha = Scrim.HINT), LocalLauncherTheme.current.shape)
            .padding(Spacing.l),
    )
}

/** Pinned apps with no room left on the grid (e.g. after the v4 migration on a short screen): listed to move or remove them. */
@Composable
private fun AppOverflowNotice(apps: List<PinnedApp>, targetPages: List<Int>, pages: List<Int>, actions: HomeAppActions, modifier: Modifier = Modifier) {
    var showMenu by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Text(
            "${apps.size} app(s) hors de la grille",
            color = Color.White,
            fontSize = 12.sp,
            modifier = Modifier
                .clickable { showMenu = true }
                .padding(8.dp),
        )
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            apps.forEach { item ->
                targetPages.forEach { target ->
                    DropdownMenuItem(
                        text = { Text("« ${item.app.label} » : ${moveToPageLabel(pages.indexOf(target)).lowercase()}") },
                        onClick = {
                            showMenu = false
                            actions.onMoveToPage(item.entity, target)
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Retirer « ${item.app.label} »") },
                    onClick = {
                        showMenu = false
                        actions.onRemove(item.entity)
                    },
                )
            }
        }
    }
}

@Composable
private fun PinnedAppCell(
    item: PinnedApp,
    rect: GridRect,
    cellWidth: Dp,
    cellHeight: Dp,
    grid: GridSize,
    othersByKey: Map<String, GridRect>,
    page: Int,
    pages: List<Int>,
    allPinned: List<HomeAppEntity>,
    selection: AppMode?,
    onSelect: (AppMode?) -> Unit,
    onPlace: (GridRect) -> Unit,
    onArrange: (GridRect) -> Unit,
    actions: HomeAppActions,
) {
    val others = othersByKey.values.toList()
    val context = LocalContext.current
    val density = LocalDensity.current
    val app = item.app
    val entity = item.entity.copy(cellX = rect.x, cellY = rect.y, spanX = rect.width, spanY = rect.height)
    val currentSelection by rememberUpdatedState(selection)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentEntity by rememberUpdatedState(item.entity)
    // The grid is mirrored in RTL, the finger movement is not (GridResize.alongLayout).
    val rtl by rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Rtl)
    val cellWidthPx by rememberUpdatedState(with(density) { cellWidth.toPx() })
    val cellHeightPx by rememberUpdatedState(with(density) { cellHeight.toPx() })
    // Other apps and the widgets, as drawn.
    val obstacles: (Int) -> Collection<GridRect> = { others }
    val noApps = emptyList<HomeAppEntity>()
    // T-78: a long press starts the drag of the whole home screen (other pages, dock, folders).
    val dragController = LocalAppDrag.current
    var cellCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val draggingThis = dragController?.isDraggingHome(item.entity.id) == true
    // The buttons would hide the cells under the finger once the app moves.
    LaunchedEffect(draggingThis) {
        if (draggingThis && currentSelection == AppMode.Actions) currentOnSelect(null)
    }

    val folderApps = item.folderApps
    // A folder opens; an app starts.
    val launch = if (folderApps != null) ({ actions.onOpenFolder(item.entity) }) else ({ launchSafely(context, app.launchIntent) })
    // The gesture detector lives as long as the cell (pointerInput(Unit)): it reads these. An app that
    // becomes a folder keeps its id, so its cell (and detector) stay: a captured `launch` opened the
    // first app instead of the folder (Timothe's feedback of 2026-12-02).
    val currentLaunch by rememberUpdatedState(launch)
    val currentApp by rememberUpdatedState(app)
    // T-108: a folder of 2 × 2 cells or more shows its apps; a tap on one launches it.
    val largeFolder = folderApps?.takeIf { LargeFolders.isLarge(rect.width) && LargeFolders.isLarge(rect.height) }
        ?.let { LargeFolders.grid(it.size, minOf(rect.width, rect.height)) }
    var tileCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val tapAt: (Offset) -> Unit = tap@{ position ->
        val tile = tileCoordinates
        val cell = cellCoordinates
        if (largeFolder == null || tile == null || cell == null || !tile.isAttached || !cell.isAttached) {
            launch()
            return@tap
        }
        val local = tile.localPositionOf(cell, position)
        when (val tap = LargeFolders.tapAt(local.x, local.y, tile.size.width.toFloat(), largeFolder, rtl)) {
            is LargeFolders.Tap.Launch -> launchSafely(context, folderApps[tap.index].launchIntent)
            LargeFolders.Tap.Open -> launch()
        }
    }
    val currentTapAt by rememberUpdatedState(tapAt)
    // One free-cell search per page: kept while the pinned apps, the page and the grid stay the same.
    val otherPages = remember(allPinned, page, pages, grid) {
        pages.filter { it != page && HomeAppGrid.firstFreeCell(allPinned, it, grid) != null }
    }
    val grow = HomeAppGrid.grow(entity, noApps, grid, obstacles)
    val shrink = HomeAppGrid.shrink(entity)
    val sizeToggle = LargeFolders.toggleSize(entity, noApps, grid, obstacles)
    val moves = APP_MOVES
    val selected = selection != null

    Box(
        modifier = Modifier
            .offset(x = cellWidth * rect.x, y = cellHeight * rect.y)
            .size(width = cellWidth * rect.width, height = cellHeight * rect.height)
            .zIndex(if (selected) 1f else 0f)
            .semantics(mergeDescendants = true) {
                if (folderApps != null) contentDescription = "Dossier ${app.label}, ${folderApps.size} app(s)"
                onClick(label = if (folderApps != null) "Ouvrir le dossier" else "Ouvrir") { launch(); true }
                onLongClick(label = if (folderApps != null) "Actions du dossier" else "Actions de l'app") { onSelect(AppMode.Actions); true }
                customActions = buildList {
                    add(CustomAccessibilityAction(if (folderApps != null) REMOVE_FOLDER_LABEL else REMOVE_LABEL) { actions.onRemove(item.entity); true })
                    // T-108: each app shown by a large folder can be launched from TalkBack too.
                    if (largeFolder != null) {
                        folderApps.take(largeFolder.direct).forEach { shown ->
                            add(CustomAccessibilityAction("Ouvrir ${shown.label}") { launchSafely(context, shown.launchIntent); true })
                        }
                    }
                    if (folderApps == null) {
                        add(CustomAccessibilityAction(INFO_LABEL) { openAppInfo(context, app.packageName); true })
                        add(CustomAccessibilityAction(UNINSTALL_LABEL) { uninstall(context, app.packageName); true })
                    }
                    grow?.let { add(CustomAccessibilityAction(GROW_LABEL) { onPlace(it); true }) }
                    shrink?.let { add(CustomAccessibilityAction(SHRINK_LABEL) { onPlace(it); true }) }
                    otherPages.forEach { target ->
                        add(CustomAccessibilityAction(moveToPageLabel(pages.indexOf(target))) { actions.onMoveToPage(item.entity, target); true })
                    }
                    moves.forEach { (label, dx, dy) ->
                        // Left/right are on screen: the grid is mirrored in RTL, as for the drag.
                        val column = GridResize.alongLayout(dx.toFloat(), rtl).toInt()
                        HomeAppGrid.moveBy(entity, column, dy, noApps, grid, obstacles)?.let { target ->
                            add(CustomAccessibilityAction(label) { onPlace(target); true })
                        }
                    }
                }
            }
            .onGloballyPositioned { cellCoordinates = it }
            .appGestures(
                isMoving = { currentSelection == AppMode.Move },
                onTap = { position -> currentTapAt(position) },
                onLongPress = { local ->
                    if (currentSelection != AppMode.Move) currentOnSelect(AppMode.Actions)
                    val coordinates = cellCoordinates
                    if (dragController != null && coordinates != null && coordinates.isAttached) {
                        dragController.start(currentApp, DragSource.Home(currentEntity), coordinates.localToRoot(local))
                    }
                },
            )
            // Faded at its place while it follows the finger (AppDragOverlay).
            .graphicsLayer { alpha = if (draggingThis) 0.3f else 1f }
            // T-116: entrance in a wave across the grid, and the spring press (MO1).
            .motionEnter(rect.y * grid.columns + rect.x)
            .motionPress()
            .padding(4.dp)
            .selectionOutline(selected),
        contentAlignment = Alignment.Center,
    ) {
        val hideLabel = LocalHideAppLabels.current
        if (largeFolder != null) {
            // T-108: the folder's apps in a square grid, its name under it.
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxSize()) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    LargeFolderTile(
                        apps = folderApps,
                        grid = largeFolder,
                        size = minOf(maxWidth, maxHeight),
                        modifier = Modifier.onGloballyPositioned { tileCoordinates = it },
                    )
                }
                if (!hideLabel) Text(
                    text = app.label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = Color.White,
                    style = TextStyle(shadow = OnWallpaper.labelShadow),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        } else {
            // A larger square shows a larger icon and label (Q-22); a hidden name stays TalkBack's description (R-26).
            ScaledContent(scale = WidgetSizing.appScale(rect), modifier = Modifier.fillMaxSize()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = if (hideLabel && folderApps == null) Modifier.semantics { contentDescription = app.label } else Modifier,
                ) {
                    if (folderApps != null) {
                        FolderIcon(folderApps, 48.dp)
                    } else {
                        // Same drawing as everywhere (monochrome in "Matrice", T-107).
                        AppIconImage(app, 48.dp)
                    }
                    if (!hideLabel) Text(
                        text = app.label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = Color.White,
                        // Readable on a light wallpaper (UI audit P1-4).
                        style = TextStyle(shadow = OnWallpaper.labelShadow),
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        when (selection) {
            AppMode.Actions -> AppButtonBar(rect = rect, cellHeight = cellHeight, grid = grid, onDismiss = { onSelect(null) }) {
                ItemActionButton(GridIcons.Move, MOVE_LABEL) { onSelect(AppMode.Move) }
                ItemActionButton(GridIcons.Resize, RESIZE_LABEL) { onSelect(AppMode.Resize) }
                // T-108: one tap from one cell to 2 × 2 and back (a large folder shows its apps).
                sizeToggle?.let { target ->
                    val growing = target.width > rect.width
                    ItemActionButton(if (growing) PhasmaIcons.Expand else PhasmaIcons.Collapse, if (growing) GROW_LABEL else SHRINK_LABEL) {
                        onSelect(null)
                        onPlace(target)
                    }
                }
                if (folderApps != null) {
                    // A folder only leaves home: its apps stay in the drawer.
                    ItemActionButton(Icons.Filled.Close, REMOVE_FOLDER_LABEL) { onSelect(null); actions.onRemove(item.entity) }
                } else {
                    ItemActionButton(Icons.Filled.Close, REMOVE_LABEL) { onSelect(null); actions.onRemove(item.entity) }
                    ItemActionButton(Icons.Filled.Info, INFO_LABEL) { onSelect(null); openAppInfo(context, app.packageName) }
                    // Uninstalling is not undone: last, apart, in the error colour (UI audit P1-9).
                    ItemActionDivider()
                    ItemActionButton(Icons.Filled.Delete, UNINSTALL_LABEL, tint = OnWallpaper.error) { onSelect(null); uninstall(context, app.packageName) }
                }
            }
            AppMode.Move -> AppButtonBar(rect = rect, cellHeight = cellHeight, grid = grid, onDismiss = { onSelect(null) }) {
                otherPages.lastOrNull { it < page }?.let { target ->
                    ItemActionButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, moveToPageLabel(pages.indexOf(target))) {
                        onSelect(null)
                        actions.onMoveToPage(item.entity, target)
                    }
                }
                otherPages.firstOrNull { it > page }?.let { target ->
                    ItemActionButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, moveToPageLabel(pages.indexOf(target))) {
                        onSelect(null)
                        actions.onMoveToPage(item.entity, target)
                    }
                }
                ItemActionButton(Icons.Filled.Check, DONE_LABEL) { onSelect(null) }
            }
            AppMode.Resize, null -> Unit
        }
    }
    if (selection == AppMode.Resize) {
        // Sibling of the cell, drawn in the grid box: the cell's gestures never see the handle's drag.
        // zIndex is compared between siblings only: above the selected cell (1), or the cell would
        // take the touches on the half of the handle that lies over it.
        Box(modifier = Modifier.fillMaxSize().zIndex(2f)) {
            ResizeHandle(
                rect = rect,
                cellWidth = cellWidth,
                cellHeight = cellHeight,
                others = others,
                grid = grid,
                resize = { dx, dy -> HomeAppGrid.resize(entity, dx, dy, cellWidthPx, cellHeightPx, grid) },
                onResize = onPlace,
                grow = grow,
                shrink = shrink,
                // T-84: over other items, they make room if they can.
                canArrange = { target -> GridPush.canArrange(target, othersByKey, grid) },
                onArrange = onArrange,
            )
        }
    }
}

/**
 * Icon buttons of a selected app ([ItemActionBar]): under it, or above it near the bottom of the
 * page (same rule as the widgets, T-84).
 */
@Composable
private fun AppButtonBar(rect: GridRect, cellHeight: Dp, grid: GridSize, onDismiss: () -> Unit, buttons: @Composable RowScope.() -> Unit) {
    ItemActionBar(itemHeight = cellHeight * rect.height, above = WidgetActionBarPlacement.above(rect, grid), onDismiss = onDismiss, buttons = buttons)
}

private const val MOVE_LABEL = "Déplacer"
private const val RESIZE_LABEL = "Redimensionner"
private const val DONE_LABEL = "Terminé"
private const val REMOVE_LABEL = "Retirer de l'accueil"
private const val REMOVE_FOLDER_LABEL = "Retirer le dossier de l'accueil"
private const val INFO_LABEL = "Infos de l'app"
private const val UNINSTALL_LABEL = "Désinstaller"

private fun moveToPageLabel(page: Int) = "Déplacer vers la page ${page + 1}"

/** Starts [intent], or says so if nothing can open it (app disabled meanwhile, settings missing). */
internal fun launchSafely(context: Context, intent: Intent?) {
    if (intent == null) return
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Impossible d'ouvrir cette app", Toast.LENGTH_SHORT).show()
    } catch (e: SecurityException) {
        Toast.makeText(context, "Impossible d'ouvrir cette app", Toast.LENGTH_SHORT).show()
    }
}

private fun openAppInfo(context: Context, packageName: String) = launchSafely(
    context,
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
)

/** System uninstall dialog (needs `REQUEST_DELETE_PACKAGES`); the app leaves the home pages on `PACKAGE_REMOVED`. */
private fun uninstall(context: Context, packageName: String) = launchSafely(
    context,
    Intent(Intent.ACTION_DELETE, Uri.fromParts("package", packageName, null)),
)

/**
 * Gestures of a pinned app: a tap calls [onTap]; a press held without moving calls
 * [onLongPress] with the press position (the home screen then drags the app, T-78: the rest of
 * the gesture is followed by `appDragTracker`). A movement before the long press is left to the
 * pager and the drawer swipe. The down event is consumed so that the page's own long press does
 * not fire on an icon. While [isMoving] (mode "Déplacer"), a press drags at once.
 */
private fun Modifier.appGestures(
    isMoving: () -> Boolean,
    /** A tap, at its position in the cell (T-108: large folders launch the app under the finger). */
    onTap: (Offset) -> Unit,
    onLongPress: (Offset) -> Unit,
): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        if (isMoving()) {
            onLongPress(down.position)
            return@awaitEachGesture
        }
        var tapped = false
        val held = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                val step = HomeAppGrid.pressStep(
                    pressed = change.pressed,
                    consumed = change.isConsumed,
                    movedBeyondSlop = (change.position - down.position).getDistance() > viewConfiguration.touchSlop,
                )
                if (step == PressStep.Tap) {
                    change.consume()
                    tapped = true
                }
                if (step != PressStep.Continue) break
            }
            false
        } == null
        if (tapped) onTap(down.position)
        if (held) onLongPress(down.position)
    }
}

/** Accessibility moves of a pinned app by one cell: label, dx, dy (built once, not per recomposition). */
private val APP_MOVES = listOf(
    Triple("Déplacer vers la gauche", -1, 0),
    Triple("Déplacer vers la droite", 1, 0),
    Triple("Déplacer vers le haut", 0, -1),
    Triple("Déplacer vers le bas", 0, 1),
)

/** When the date of the index page (AC3) turns over. Pure. */
internal object IndexDate {
    /** Milliseconds from [now] to the next midnight, at least one second (no busy loop at 23:59:59.999). */
    fun millisUntilNextDay(now: java.time.LocalDateTime): Long =
        java.time.Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis().coerceAtLeast(1_000)
}

/**
 * Index page (T-113, AC3): today's date, the apps of the page as big words in grid order (row
 * by row), and a search pill at the bottom, under the thumb. A tap launches the app or opens the
 * folder; a long press anywhere enters edit mode, where the grid comes back. The page's widgets
 * are not drawn here (GAPS).
 */
@Composable
private fun HomeIndexPage(pinned: List<PinnedApp>, actions: HomeAppActions, modifier: Modifier) {
    val context = LocalContext.current
    val theme = LocalLauncherTheme.current
    val ordered = remember(pinned) { HomeIndexOrder.of(pinned, { it.entity.cellY }, { it.entity.cellX }) }
    // Read again at each return to the home and at midnight (review #119): never yesterday's date.
    var today by remember { mutableStateOf(java.time.LocalDate.now()) }
    LifecycleResumeEffect(Unit) {
        today = java.time.LocalDate.now()
        onPauseOrDispose { }
    }
    LaunchedEffect(today) {
        delay(IndexDate.millisUntilNextDay(java.time.LocalDateTime.now()))
        today = java.time.LocalDate.now()
    }
    val date = remember(today) {
        today.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.FRANCE))
            .replaceFirstChar { it.uppercase() }
    }
    val onLongPress by rememberUpdatedState(actions.onPageLongPress)
    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = WidgetGrid.BOTTOM_RESERVE_DP.dp)
            .pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPress() }) }
            .semantics { onLongClick(label = "Modifier l'accueil") { onLongPress(); true } },
    ) {
        Text(date, color = theme.contentColor.copy(alpha = OnWallpaper.SECONDARY), style = TextStyle(fontFamily = theme.captionFamily), fontSize = 14.sp)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            if (ordered.isEmpty()) {
                Text("Aucune app sur cette page", color = theme.contentColor.copy(alpha = OnWallpaper.SECONDARY), fontSize = 16.sp)
            }
            ordered.forEach { item ->
                Text(
                    item.app.label,
                    color = theme.contentColor,
                    style = theme.displayStyle,
                    fontSize = 40.sp,
                    lineHeight = 46.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(item.entity.id) {
                            detectTapGestures(
                                onTap = {
                                    if (item.isFolder) actions.onOpenFolder(item.entity) else launchSafely(context, item.app.launchIntent)
                                },
                                onLongPress = { onLongPress() },
                            )
                        }
                        .semantics {
                            onClick(label = if (item.isFolder) "Ouvrir le dossier" else "Ouvrir") {
                                if (item.isFolder) actions.onOpenFolder(item.entity) else launchSafely(context, item.app.launchIntent)
                                true
                            }
                        }
                        .padding(vertical = 4.dp),
                )
            }
        }
        // Search under the thumb.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.14f))
                .clickable(onClickLabel = "Rechercher une app", onClick = actions.onSearch)
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = theme.contentColor.copy(alpha = OnWallpaper.SECONDARY))
            Text("Rechercher", color = theme.contentColor.copy(alpha = OnWallpaper.SECONDARY), modifier = Modifier.padding(start = 12.dp))
        }
    }
}
