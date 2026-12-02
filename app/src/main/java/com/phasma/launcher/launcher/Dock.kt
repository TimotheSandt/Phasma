package com.phasma.launcher.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.phasma.launcher.core.theme.LauncherSurface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex

/** Changes the user can make to the dock (T-05); null in [Dock] makes it read-only. */
data class DockActions(
    val onRemove: (AppInfo) -> Unit,
    /** Moves the app to this index of the dock. */
    val onMove: (AppInfo, Int) -> Unit,
)

private val ITEM_SIZE = 52.dp
private val ICON_SIZE = 44.dp

/**
 * Dock at the bottom of every home page (T-05): the same apps on all pages, at most
 * [DockApps.MAX], spread with equal gaps and centred ([DockLayout.positions]).
 *
 * Tap launches. Long press then drag (T-78): the app follows the finger over the whole home
 * screen ([AppDragController]): dropped elsewhere in the dock it takes that slot, dropped on a
 * home page it leaves the dock for that cell. Apps from a page or the drawer are dropped into it
 * the same way (it registers where it is drawn, [DockTarget]). A long press released without
 * moving opens the app's menu (remove, move left / right; also TalkBack actions). A swipe up on
 * the dock opens the drawer ([onSwipeUp]).
 */
@Composable
fun Dock(
    apps: List<AppInfo>,
    modifier: Modifier = Modifier,
    onSwipeUp: () -> Unit = {},
    actions: DockActions? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val itemPx = with(density) { ITEM_SIZE.toPx() }
    var menuFor by remember { mutableStateOf<ComponentKey?>(null) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val dragController = LocalAppDrag.current
    // T-78: where the dock is drawn, for a drop; updated with the number of apps.
    var rowBounds by remember { mutableStateOf<Rect?>(null) }
    SideEffect {
        val bounds = rowBounds ?: return@SideEffect
        val xs = DockLayout.positions(apps.size, bounds.width, itemPx)
        val centers = xs.map { x -> bounds.left + (if (rtl) bounds.width - x - itemPx else x) + itemPx / 2f }
        dragController?.dock = DockTarget(bounds, centers)
    }
    DisposableEffect(dragController) { onDispose { dragController?.dock = null } }
    val hovered = dragController != null && dragController.moved && rowBounds?.contains(dragController.position) == true

    LauncherSurface( // T-71: glass or opaque, rounding of the launcher theme
        modifier = modifier
            .padding(horizontal = 16.dp)
            .then(if (hovered) Modifier.border(2.dp, Color.White, RoundedCornerShape(16.dp)) else Modifier)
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
    ) {
        if (apps.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = ITEM_SIZE + 16.dp)
                    .onGloballyPositioned { rowBounds = it.boundsInRoot() },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Dock vide : appui long sur une app, puis glissez-la ici",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            return@LauncherSurface
        }
        Layout(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .onGloballyPositioned { rowBounds = it.boundsInRoot() },
            content = {
                apps.forEachIndexed { index, app ->
                    key(app.key) {
                        val launch = { launchSafely(context, app.launchIntent) }
                        val sides = DockLayout.sideTargets(index, apps.size, rtl)
                        val isDragged = dragController != null && dragController.isDraggingFrom(DragSource.Dock) && dragController.drag?.app?.key == app.key
                        var itemCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
                        Box(
                            modifier = Modifier
                                .size(ITEM_SIZE)
                                .zIndex(if (menuFor == app.key) 1f else 0f)
                                .graphicsLayer { alpha = if (isDragged) 0.3f else 1f }
                                .then(
                                    if (menuFor == app.key) Modifier.border(2.dp, Color.White, RoundedCornerShape(12.dp))
                                    else Modifier
                                )
                                .semantics(mergeDescendants = true) {
                                    // On the container: the name stays even when the icon is missing.
                                    contentDescription = app.label
                                    onClick(label = "Ouvrir") { launch(); true }
                                    if (actions != null) {
                                        onLongClick(label = "Actions du dock") { menuFor = app.key; true }
                                        customActions = buildList {
                                            add(CustomAccessibilityAction(REMOVE_LABEL) { actions.onRemove(app); true })
                                            sides.left?.let { to -> add(CustomAccessibilityAction(LEFT_LABEL) { actions.onMove(app, to); true }) }
                                            sides.right?.let { to -> add(CustomAccessibilityAction(RIGHT_LABEL) { actions.onMove(app, to); true }) }
                                        }
                                    }
                                }
                                .onGloballyPositioned { itemCoordinates = it }
                                .dockItemGestures(
                                    onTap = launch,
                                    editable = actions != null,
                                    onLongPress = { local ->
                                        val coordinates = itemCoordinates
                                        if (dragController != null && coordinates != null && coordinates.isAttached) {
                                            // Released without moving: the menu (T-78).
                                            dragController.start(app, DragSource.Dock, coordinates.localToRoot(local)) { menuFor = app.key }
                                        } else {
                                            menuFor = app.key
                                        }
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            val iconBitmap = app.icon
                            if (iconBitmap != null) {
                                Image(
                                    bitmap = iconBitmap,
                                    contentDescription = null,
                                    modifier = Modifier.size(ICON_SIZE),
                                    contentScale = ContentScale.Fit,
                                )
                            } else {
                                Box(Modifier.size(ICON_SIZE).background(Color.Gray, RoundedCornerShape(8.dp)))
                            }
                            if (actions != null) {
                                DropdownMenu(expanded = menuFor == app.key, onDismissRequest = { menuFor = null }) {
                                    DropdownMenuItem(text = { Text(REMOVE_LABEL) }, onClick = { menuFor = null; actions.onRemove(app) })
                                    sides.left?.let { to ->
                                        DropdownMenuItem(text = { Text(LEFT_LABEL) }, onClick = { menuFor = null; actions.onMove(app, to) })
                                    }
                                    sides.right?.let { to ->
                                        DropdownMenuItem(text = { Text(RIGHT_LABEL) }, onClick = { menuFor = null; actions.onMove(app, to) })
                                    }
                                }
                            }
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val itemConstraints = Constraints.fixed(itemPx.toInt(), itemPx.toInt())
            val placeables = measurables.map { it.measure(itemConstraints) }
            val width = constraints.maxWidth
            val xs = DockLayout.positions(placeables.size, width.toFloat(), itemPx)
            layout(width, itemPx.toInt()) {
                placeables.forEachIndexed { i, p -> p.placeRelative(xs[i].toInt(), 0) }
            }
        }
    }
}

private const val REMOVE_LABEL = "Retirer du dock"
private const val LEFT_LABEL = "Déplacer vers la gauche"
private const val RIGHT_LABEL = "Déplacer vers la droite"

/**
 * Gestures of a dock app: tap calls [onTap]; when [editable], a press held without moving calls
 * [onLongPress] with its position (the home screen then follows the drag, T-78). A movement
 * before the long press is left to the dock's swipe up and to the pager.
 */
private fun Modifier.dockItemGestures(
    onTap: () -> Unit,
    editable: Boolean,
    onLongPress: (Offset) -> Unit,
): Modifier = pointerInput(editable) {
    awaitEachGesture {
        val down = awaitFirstDown()
        var tapped = false
        val held = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (!change.isConsumed) {
                        change.consume()
                        tapped = true
                    }
                    break
                }
                if (change.isConsumed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
            }
            false
        } == null
        if (tapped) onTap()
        if (held && editable) onLongPress(down.position)
    }
}
