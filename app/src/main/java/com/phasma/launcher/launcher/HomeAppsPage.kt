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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.widgets.GridRect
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
)

private val CELL_HEIGHT = HomeAppGrid.CELL_HEIGHT_DP.dp

/** Space kept under the grid for the dock and the page indicator. */
private val BOTTOM_RESERVE = 120.dp

/**
 * App grid of home page [page] (T-69): [HomeAppGrid.COLUMNS] × [HomeAppGrid.ROWS] cells under
 * the widget zone, scrollable when the page is too short. Only pinned apps are shown; an empty
 * page explains how to add some.
 *
 * Tap launches. Long press selects the app and opens its menu (remove, app info, uninstall,
 * move to another page); without lifting the finger the same gesture drags it, and it snaps to
 * the nearest free cell at the end ([HomeAppGrid.drop]) or goes back. Every action is also a
 * TalkBack custom action. Long press on an empty area enters edit mode ([HomeAppActions.onPageLongPress], R-26).
 */
@Composable
fun HomeAppsGrid(
    page: Int,
    pageCount: Int,
    pinned: List<PinnedApp>,
    allPinned: List<HomeAppEntity>,
    actions: HomeAppActions,
    modifier: Modifier = Modifier,
) {
    // Cells chosen by a drag, shown until the database confirms them (or refuses).
    val pending = remember { mutableStateMapOf<Long, GridRect>() }
    var menuFor by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(pinned) {
        val stored = pinned.associate { it.entity.id to HomeAppGrid.rectOf(it.entity) }
        pending.keys.retainAll { id -> id in stored && stored[id] != pending[id] }
        if (menuFor != null && menuFor !in stored) menuFor = null
    }
    val onPageLongPress by rememberUpdatedState(actions.onPageLongPress)

    BoxWithConstraints(
        modifier = modifier
            // Long press on an empty area, also below the grid just above the dock: edit mode
            // (icons consume their own presses).
            .pointerInput(Unit) { detectTapGestures(onLongPress = { onPageLongPress() }) }
            .semantics {
                onLongClick(label = "Modifier l'accueil") { onPageLongPress(); true }
            },
    ) {
        // Scroll only when the grid does not fit: a scrollable area would take the swipe up
        // that opens the drawer.
        val gridHeight = CELL_HEIGHT * HomeAppGrid.ROWS
        val needsScroll = maxHeight < gridHeight + BOTTOM_RESERVE
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (needsScroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = 8.dp)
                .padding(bottom = BOTTOM_RESERVE)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(gridHeight),
            ) {
                val cellWidth = maxWidth / HomeAppGrid.COLUMNS
                if (pinned.isEmpty()) {
                    EmptyPageHint(Modifier.align(Alignment.Center))
                }
                pinned.forEach { item ->
                    val id = item.entity.id
                    val shownRect = pending[id] ?: HomeAppGrid.rectOf(item.entity)
                    key(id) {
                        PinnedAppCell(
                            item = item,
                            rect = shownRect,
                            cellWidth = cellWidth,
                            page = page,
                            pageCount = pageCount,
                            allPinned = allPinned,
                            menuOpen = menuFor == id,
                            onMenu = { open -> menuFor = if (open) id else null },
                            onPlace = { target ->
                                pending[id] = target
                                actions.onMove(item.entity, page, target) { pending.remove(id) }
                            },
                            actions = actions,
                        )
                    }
                }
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

@Composable
private fun PinnedAppCell(
    item: PinnedApp,
    rect: GridRect,
    cellWidth: Dp,
    page: Int,
    pageCount: Int,
    allPinned: List<HomeAppEntity>,
    menuOpen: Boolean,
    onMenu: (Boolean) -> Unit,
    onPlace: (GridRect) -> Unit,
    actions: HomeAppActions,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val app = item.app
    val entity = item.entity.copy(cellX = rect.x, cellY = rect.y)
    // Read only in graphicsLayer {}: dragging redraws without recomposing.
    var drag by remember { mutableStateOf(Offset.Zero) }
    var dragging by remember { mutableStateOf(false) }
    var returning by remember { mutableStateOf<Job?>(null) }
    val current by rememberUpdatedState(entity)
    val currentAll by rememberUpdatedState(allPinned)
    val currentOnPlace by rememberUpdatedState(onPlace)
    val currentOnMenu by rememberUpdatedState(onMenu)
    val cellWidthPx by rememberUpdatedState(with(density) { cellWidth.toPx() })
    val cellHeightPx = with(density) { CELL_HEIGHT.toPx() }
    val iconBitmap = app.icon

    val launch = { launchSafely(context, app.launchIntent) }
    val otherPages = (0 until pageCount).filter { it != page && HomeAppGrid.firstFreeCell(allPinned, it) != null }
    val moves = listOf(
        Triple("Déplacer vers la gauche", -1, 0),
        Triple("Déplacer vers la droite", 1, 0),
        Triple("Déplacer vers le haut", 0, -1),
        Triple("Déplacer vers le bas", 0, 1),
    )

    Box(
        modifier = Modifier
            .offset(x = cellWidth * rect.x, y = CELL_HEIGHT * rect.y)
            .size(width = cellWidth, height = CELL_HEIGHT)
            .zIndex(if (dragging || menuOpen) 1f else 0f)
            .semantics(mergeDescendants = true) {
                onClick(label = "Ouvrir") { launch(); true }
                onLongClick(label = "Actions de l'app") { onMenu(true); true }
                customActions = buildList {
                    add(CustomAccessibilityAction(REMOVE_LABEL) { actions.onRemove(item.entity); true })
                    add(CustomAccessibilityAction(INFO_LABEL) { openAppInfo(context, app.packageName); true })
                    add(CustomAccessibilityAction(UNINSTALL_LABEL) { uninstall(context, app.packageName); true })
                    otherPages.forEach { target ->
                        add(CustomAccessibilityAction(moveToPageLabel(target)) { actions.onMoveToPage(item.entity, target); true })
                    }
                    moves.forEach { (label, dx, dy) ->
                        HomeAppGrid.moveBy(entity, dx, dy, allPinned)?.let { target ->
                            add(CustomAccessibilityAction(label) { onPlace(target); true })
                        }
                    }
                }
            }
            .appGestures(
                onTap = launch,
                onLongPress = { currentOnMenu(true) },
                onDragStart = {
                    returning?.cancel()
                    returning = null
                    dragging = true
                    currentOnMenu(false)
                },
                onDrag = { delta -> drag += delta },
                onDragEnd = {
                    dragging = false
                    val target = HomeAppGrid.drop(current, drag.x, drag.y, cellWidthPx, cellHeightPx, currentAll)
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
                if (dragging || menuOpen) Modifier.border(2.dp, Color.White, RoundedCornerShape(12.dp)) else Modifier
            ),
        contentAlignment = Alignment.Center,
    ) {
        val hideLabel = LocalHideAppLabels.current
        // R-26: a hidden name stays TalkBack's description.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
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
        DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenu(false) }) {
            DropdownMenuItem(text = { Text(REMOVE_LABEL) }, onClick = { onMenu(false); actions.onRemove(item.entity) })
            DropdownMenuItem(text = { Text(INFO_LABEL) }, onClick = { onMenu(false); openAppInfo(context, app.packageName) })
            DropdownMenuItem(text = { Text(UNINSTALL_LABEL) }, onClick = { onMenu(false); uninstall(context, app.packageName) })
            otherPages.forEach { target ->
                DropdownMenuItem(
                    text = { Text(moveToPageLabel(target)) },
                    onClick = { onMenu(false); actions.onMoveToPage(item.entity, target) },
                )
            }
        }
    }
}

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
 */
private fun Modifier.appGestures(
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
        if (tapped) onTap()
        if (!held) return@awaitEachGesture
        onLongPress()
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
