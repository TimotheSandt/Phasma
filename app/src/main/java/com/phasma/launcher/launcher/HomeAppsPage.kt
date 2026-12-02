package com.phasma.launcher.launcher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.ContentScale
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.widgets.GROW_LABEL
import com.phasma.launcher.widgets.GridIcons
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A pinned app and the installed app it points to. */
data class PinnedApp(val entity: HomeAppEntity, val app: AppInfo)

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
 * same gesture drags it, and it snaps to the nearest free area at the end ([HomeAppGrid.drop])
 * or goes back. "Redimensionner" shows a corner handle: the icon grows over several cells
 * ([HomeAppGrid.resize]). Every action is also a TalkBack custom action ("Agrandir" / "Réduire"
 * included). Long press on an empty area enters edit mode ([HomeAppActions.onPageLongPress],
 * R-26); a tap there ends the selection. Names are hidden with [LocalHideAppLabels].
 * With [depthScene], widgets can sit behind wallpaper layers (T-30). [fastWidgetIds]: widgets shown
 * by the active Screen State, refreshed at their fast cadence (official widgets, T-74).
 */
@Composable
fun HomeAppsGrid(
    page: Int,
    pageCount: Int,
    pinned: List<PinnedApp>,
    allPinned: List<HomeAppEntity>,
    actions: HomeAppActions,
    modifier: Modifier = Modifier,
    depthScene: WallpaperDepthScene? = null,
    fastWidgetIds: Set<String> = emptySet(),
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
    val editing = selectedApp != null || selectedWidget != null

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
                fastWidgetIds = fastWidgetIds,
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
                        others = layout.placed.filterKeys { it != WidgetGrid.appKey(id) }.values.toList(),
                        page = page,
                        pageCount = pageCount,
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
                        actions = actions,
                    )
                }
            }
            val overflow = pinned.filter { WidgetGrid.appKey(it.entity.id) in layout.overflow }
            if (overflow.isNotEmpty()) {
                AppOverflowNotice(
                    apps = overflow,
                    targetPages = (0 until pageCount).filter { it != page && HomeAppGrid.firstFreeCell(allPinned, it, grid) != null },
                    actions = actions,
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }
        }
    }
}

@Composable
private fun EmptyPageHint(modifier: Modifier = Modifier) {
    Text(
        "Cette page est vide.\nAppui long sur une app du tiroir > « Ajouter à l'accueil ».\n" +
            "Glissez vers le haut pour voir toutes vos apps.",
        color = Color.White.copy(alpha = 0.8f),
        fontSize = 13.sp,
        textAlign = TextAlign.Center,
        modifier = modifier
            .padding(24.dp)
            .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(12.dp),
    )
}

/** Pinned apps with no room left on the grid (e.g. after the v4 migration on a short screen): listed to move or remove them. */
@Composable
private fun AppOverflowNotice(apps: List<PinnedApp>, targetPages: List<Int>, actions: HomeAppActions, modifier: Modifier = Modifier) {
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
                        text = { Text("« ${item.app.label} » : ${moveToPageLabel(target).lowercase()}") },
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
    others: List<GridRect>,
    page: Int,
    pageCount: Int,
    allPinned: List<HomeAppEntity>,
    selection: AppMode?,
    onSelect: (AppMode?) -> Unit,
    onPlace: (GridRect) -> Unit,
    actions: HomeAppActions,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val app = item.app
    val entity = item.entity.copy(cellX = rect.x, cellY = rect.y, spanX = rect.width, spanY = rect.height)
    // Read only in graphicsLayer {}: dragging redraws without recomposing.
    var drag by remember { mutableStateOf(Offset.Zero) }
    var dragging by remember { mutableStateOf(false) }
    var returning by remember { mutableStateOf<Job?>(null) }
    val current by rememberUpdatedState(entity)
    val currentOthers by rememberUpdatedState(others)
    val currentGrid by rememberUpdatedState(grid)
    val currentSelection by rememberUpdatedState(selection)
    val currentOnPlace by rememberUpdatedState(onPlace)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val cellWidthPx by rememberUpdatedState(with(density) { cellWidth.toPx() })
    val cellHeightPx by rememberUpdatedState(with(density) { cellHeight.toPx() })
    // The grid is mirrored in RTL, the finger movement is not (GridResize.alongLayout).
    val rtl by rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Rtl)
    val iconBitmap = app.icon
    // Other apps and the widgets, as drawn.
    val obstacles: (Int) -> Collection<GridRect> = { others }
    val noApps = emptyList<HomeAppEntity>()

    val launch = { launchSafely(context, app.launchIntent) }
    // One free-cell search per page: kept while the pinned apps, the page and the grid stay the same.
    val otherPages = remember(allPinned, page, pageCount, grid) {
        (0 until pageCount).filter { it != page && HomeAppGrid.firstFreeCell(allPinned, it, grid) != null }
    }
    val grow = HomeAppGrid.grow(entity, noApps, grid, obstacles)
    val shrink = HomeAppGrid.shrink(entity)
    val moves = APP_MOVES
    val selected = selection != null

    Box(
        modifier = Modifier
            .offset(x = cellWidth * rect.x, y = cellHeight * rect.y)
            .size(width = cellWidth * rect.width, height = cellHeight * rect.height)
            .zIndex(if (dragging || selected) 1f else 0f)
            .semantics(mergeDescendants = true) {
                onClick(label = "Ouvrir") { launch(); true }
                onLongClick(label = "Actions de l'app") { onSelect(AppMode.Actions); true }
                customActions = buildList {
                    add(CustomAccessibilityAction(REMOVE_LABEL) { actions.onRemove(item.entity); true })
                    add(CustomAccessibilityAction(INFO_LABEL) { openAppInfo(context, app.packageName); true })
                    add(CustomAccessibilityAction(UNINSTALL_LABEL) { uninstall(context, app.packageName); true })
                    grow?.let { add(CustomAccessibilityAction(GROW_LABEL) { onPlace(it); true }) }
                    shrink?.let { add(CustomAccessibilityAction(SHRINK_LABEL) { onPlace(it); true }) }
                    otherPages.forEach { target ->
                        add(CustomAccessibilityAction(moveToPageLabel(target)) { actions.onMoveToPage(item.entity, target); true })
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
            .appGestures(
                isMoving = { currentSelection == AppMode.Move },
                onTap = launch,
                onLongPress = { currentOnSelect(AppMode.Actions) },
                onDragStart = {
                    returning?.cancel()
                    returning = null
                    dragging = true
                    // The buttons would hide the cells under the finger.
                    if (currentSelection == AppMode.Actions) currentOnSelect(null)
                },
                onDrag = { delta -> drag += delta },
                onDragEnd = {
                    dragging = false
                    val target = HomeAppGrid.drop(current, GridResize.alongLayout(drag.x, rtl), drag.y, cellWidthPx, cellHeightPx, noApps, currentGrid) { currentOthers }
                    if (target != HomeAppGrid.rectOf(current)) {
                        currentOnPlace(target)
                        drag = Offset.Zero
                    } else {
                        returning = scope.launch {
                            animate(Offset.VectorConverter, drag, Offset.Zero) { value, _ -> drag = value }
                        }
                    }
                },
                onDragCancel = {
                    dragging = false
                    returning = scope.launch {
                        animate(Offset.VectorConverter, drag, Offset.Zero) { value, _ -> drag = value }
                    }
                },
            )
            .graphicsLayer {
                translationX = drag.x
                translationY = drag.y
            }
            .padding(4.dp)
            .then(
                if (dragging || selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(12.dp)) else Modifier
            ),
        contentAlignment = Alignment.Center,
    ) {
        val hideLabel = LocalHideAppLabels.current
        // A larger square shows a larger icon and label (Q-22); a hidden name stays TalkBack's description (R-26).
        ScaledContent(scale = WidgetSizing.appScale(rect), modifier = Modifier.fillMaxSize()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = if (hideLabel) Modifier.semantics { contentDescription = app.label } else Modifier,
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Box(modifier = Modifier.size(48.dp).background(Color.Gray, RoundedCornerShape(8.dp)))
                }
                if (!hideLabel) Text(
                    text = app.label,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = Color.White,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        when (selection) {
            AppMode.Actions -> AppButtonBar(rect = rect, cellHeight = cellHeight, onDismiss = { onSelect(null) }) {
                BarButton(GridIcons.Move, MOVE_LABEL) { onSelect(AppMode.Move) }
                BarButton(GridIcons.Resize, RESIZE_LABEL) { onSelect(AppMode.Resize) }
                BarButton(Icons.Filled.Close, REMOVE_LABEL) { onSelect(null); actions.onRemove(item.entity) }
                BarButton(Icons.Filled.Info, INFO_LABEL) { onSelect(null); openAppInfo(context, app.packageName) }
                BarButton(Icons.Filled.Delete, UNINSTALL_LABEL) { onSelect(null); uninstall(context, app.packageName) }
            }
            AppMode.Move -> AppButtonBar(rect = rect, cellHeight = cellHeight, onDismiss = { onSelect(null) }) {
                otherPages.lastOrNull { it < page }?.let { target ->
                    BarButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, moveToPageLabel(target)) {
                        onSelect(null)
                        actions.onMoveToPage(item.entity, target)
                    }
                }
                otherPages.firstOrNull { it > page }?.let { target ->
                    BarButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, moveToPageLabel(target)) {
                        onSelect(null)
                        actions.onMoveToPage(item.entity, target)
                    }
                }
                BarButton(Icons.Filled.Check, DONE_LABEL) { onSelect(null) }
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
            )
        }
    }
}

/**
 * Horizontal row of icon buttons over (or under, on the first row) a selected app, in a popup
 * that does not take the focus: the gesture that opened it can go on dragging the app.
 */
@Composable
private fun AppButtonBar(rect: GridRect, cellHeight: Dp, onDismiss: () -> Unit, buttons: @Composable RowScope.() -> Unit) {
    val density = LocalDensity.current
    val barHeight = 56.dp
    val offsetY = with(density) {
        if (rect.y > 0) -(barHeight + 4.dp).roundToPx() else (cellHeight * rect.height).roundToPx()
    }
    Popup(
        alignment = Alignment.TopCenter,
        offset = IntOffset(0, offsetY),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false),
    ) {
        Surface(color = Color.Black.copy(alpha = 0.75f), shape = RoundedCornerShape(28.dp)) {
            Row(
                modifier = Modifier.height(barHeight).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = buttons,
            )
        }
    }
}

/** Icon-only button; [label] is read by TalkBack. */
@Composable
private fun BarButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = label, tint = Color.White)
    }
}

private const val MOVE_LABEL = "Déplacer"
private const val RESIZE_LABEL = "Redimensionner"
private const val DONE_LABEL = "Terminé"
private const val REMOVE_LABEL = "Retirer de l'accueil"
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
 * [onLongPress], then the rest of the same gesture drags ([onDragStart], [onDrag], then
 * [onDragEnd] on a normal release or [onDragCancel] when the system cancels the gesture).
 * A movement before the long press is left to the pager and the drawer swipe. The down event is
 * consumed so that the page's own long press does not fire on an icon.
 * While [isMoving] (mode "Déplacer"), a press drags at once and a tap does nothing.
 */
private fun Modifier.appGestures(
    isMoving: () -> Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        var tapped = false
        val moving = isMoving()
        val held = moving || withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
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
        if (tapped) onTap()
        if (!held) return@awaitEachGesture
        if (!moving) onLongPress()
        var dragging = false
        var total = Offset.Zero
        var cancelled = false
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id }
            // Decided before consuming: a consumed release is a cancellation.
            val step = HomeAppGrid.dragStep(
                present = change != null,
                pressed = change?.pressed == true,
                consumed = change?.isConsumed == true,
            )
            if (step != DragStep.Move) {
                change?.consume()
                cancelled = step == DragStep.Cancel
                break
            }
            change ?: break
            val delta = change.position - change.previousPosition
            total += delta
            if (!dragging && total.getDistance() > viewConfiguration.touchSlop) {
                dragging = true
                onDragStart()
                onDrag(total)
            } else if (dragging) {
                onDrag(delta)
            }
            change.consume()
        }
        if (dragging) if (cancelled) onDragCancel() else onDragEnd()
    }
}

/** Accessibility moves of a pinned app by one cell: label, dx, dy (built once, not per recomposition). */
private val APP_MOVES = listOf(
    Triple("Déplacer vers la gauche", -1, 0),
    Triple("Déplacer vers la droite", 1, 0),
    Triple("Déplacer vers le haut", 0, -1),
    Triple("Déplacer vers le bas", 0, 1),
)
