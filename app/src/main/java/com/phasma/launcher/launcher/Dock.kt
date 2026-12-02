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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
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
 * Tap launches. Long press on an app opens its menu (remove, move left / right; also TalkBack
 * actions); without lifting the finger, the same gesture drags it sideways and it takes the
 * slot nearest to where it is dropped ([DockLayout.dropIndex]). Apps are added from the drawer
 * ("Ajouter au dock"). A swipe up on the dock opens the drawer ([onSwipeUp]).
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
    // Sideways movement after which a long press becomes a drag and closes the menu.
    val slopPx = with(density) { 12.dp.toPx() }
    var rowWidth by remember { mutableFloatStateOf(0f) }
    var menuFor by remember { mutableStateOf<ComponentKey?>(null) }
    var dragging by remember { mutableStateOf<ComponentKey?>(null) }
    var dragX by remember { mutableFloatStateOf(0f) }
    val rtl by rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Rtl)
    val currentApps by rememberUpdatedState(apps)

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
        if (apps.isEmpty()) {
            Box(Modifier.fillMaxWidth().heightIn(min = ITEM_SIZE + 16.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Dock vide : appui long sur une app du tiroir > « Ajouter au dock »",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            return@Surface
        }
        Layout(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .onSizeChanged { rowWidth = it.width.toFloat() },
            content = {
                apps.forEachIndexed { index, app ->
                    key(app.key) {
                        val isDragged = dragging == app.key
                        val launch = { launchSafely(context, app.launchIntent) }
                        val sides = DockLayout.sideTargets(index, apps.size, rtl)
                        Box(
                            modifier = Modifier
                                .size(ITEM_SIZE)
                                .zIndex(if (isDragged || menuFor == app.key) 1f else 0f)
                                .graphicsLayer { translationX = if (isDragged) dragX else 0f }
                                .then(
                                    if (isDragged || menuFor == app.key) Modifier.border(2.dp, Color.White, RoundedCornerShape(12.dp))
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
                                .dockItemGestures(
                                    onTap = launch,
                                    editable = actions != null,
                                    onLongPress = { menuFor = app.key },
                                    onDrag = { total ->
                                        if (kotlin.math.abs(total) > slopPx) menuFor = null
                                        dragging = app.key
                                        dragX = total
                                    },
                                    onDragEnd = { total ->
                                        val from = currentApps.indexOfFirst { it.key == app.key }
                                        val positions = DockLayout.positions(currentApps.size, rowWidth, itemPx)
                                        val to = DockLayout.dropIndex(from, total, positions, itemPx, rtl)
                                        dragging = null
                                        dragX = 0f
                                        if (from >= 0 && to != from) {
                                            menuFor = null
                                            actions?.onMove(app, to)
                                        }
                                    },
                                    onDragCancel = {
                                        dragging = null
                                        dragX = 0f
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
 * [onLongPress], then the same gesture drags sideways ([onDrag] with the total offset, then
 * [onDragEnd] or [onDragCancel]). A movement before the long press is left to the dock's swipe
 * up and to the pager.
 */
private fun Modifier.dockItemGestures(
    onTap: () -> Unit,
    editable: Boolean,
    onLongPress: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onDragCancel: () -> Unit,
): Modifier = pointerInput(editable) { dockGestureLoop(onTap, editable, onLongPress, onDrag, onDragEnd, onDragCancel) }

private suspend fun PointerInputScope.dockGestureLoop(
    onTap: () -> Unit,
    editable: Boolean,
    onLongPress: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onDragCancel: () -> Unit,
) = awaitEachGesture {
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
    if (!held || !editable) return@awaitEachGesture
    onLongPress()
    var total = 0f
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
        if (change == null || change.isConsumed) {
            onDragCancel()
            break
        }
        if (!change.pressed) {
            change.consume()
            onDragEnd(total)
            break
        }
        val dx = change.positionChange().x
        change.consume()
        if (dx != 0f) {
            total += dx
            onDrag(total)
        }
    }
}
