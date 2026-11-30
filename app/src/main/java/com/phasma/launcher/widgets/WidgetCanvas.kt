package com.phasma.launcher.widgets

import android.widget.Toast
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Composable canvas for placing and arranging widgets.
 * Supports drag & drop with magnetic grid snapping.
 *
 * Widgets are rendered with Z-order based on depthLayerIndex:
 *  - Index 0: foreground (in front of all wallpaper layers)
 *  - Index N: behind wallpaper layer N
 */
@Composable
fun WidgetCanvas(
    widgets: List<WidgetPlacement>,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        widgets
            .sortedBy { it.depthLayerIndex }
            .forEach { widget ->
                // TODO: Render each widget at its position
                //  - System widgets: AndroidView wrapping AppWidgetHostView
                //  - JSON widgets: drawn by HomeWidgetStack for now (no free placement)
                //  - SDK widgets: Bridge to external APK rendering
            }
    }
}

/**
 * Widget placement on the canvas.
 */
data class WidgetPlacement(
    val widgetId: String,
    val depthLayerIndex: Int,  // 0 = foreground, N = behind layer N
    val x: Float,
    val y: Float,
    val width: Int,   // Grid units
    val height: Int,  // Grid units
)

/** Height of one grid row for system widgets (Android sizing: n cells ≈ 70 × n − 30 dp). */
private val SYSTEM_WIDGET_ROW_HEIGHT = 80.dp
private const val REMOVE_LABEL = "Retirer le widget"

/**
 * Widget stack of one home page: Android system widgets (T-32, T-33 minimal) and imported JSON
 * widgets (T-37), stacked at the top of the page in grid-row order. System widgets take their
 * grid width share and provider default height; JSON widgets take the full width and the
 * height of their content. Long-press on a widget offers removal.
 * The stack takes at most half of the page and scrolls beyond, so the app grid always keeps
 * room and every widget stays reachable (and removable).
 * Drag & drop and the magnetic grid are not done (see GAPS.md).
 */
@Composable
fun HomeWidgetStack(
    pageIndex: Int,
    modifier: Modifier = Modifier,
    viewModel: SystemWidgetsViewModel = hiltViewModel(),
    jsonViewModel: JsonWidgetsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    LaunchedEffect(jsonViewModel) {
        jsonViewModel.errors.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
    val flow = remember(viewModel, pageIndex) { viewModel.stackForPage(pageIndex) }
    val widgets by flow.collectAsStateWithLifecycle(initialValue = emptyList())
    if (widgets.isEmpty()) return
    // As the first child of the page Column, the constraints give the full page height.
    BoxWithConstraints(modifier = modifier) {
        val maxStackHeight = SystemWidgetPlacement.maxStackHeightDp(maxHeight.value).dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxStackHeight)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            widgets.forEach { widget ->
                key(widget.widgetId) {
                    when (widget.type) {
                        WidgetType.JSON -> JsonWidgetItem(widget = widget, viewModel = jsonViewModel)
                        else -> SystemWidgetItem(widget = widget, viewModel = viewModel)
                    }
                }
            }
        }
    }
}

/** Imported JSON widget: label, fields of `layouts.full`, then last update, waiting state or error. */
@Composable
private fun JsonWidgetItem(widget: WidgetEntity, viewModel: JsonWidgetsViewModel) {
    var showMenu by remember { mutableStateOf(false) }
    val openMenu = remember { { showMenu = true } }
    val flow = remember(viewModel, widget) { viewModel.display(widget) }
    val ui by flow.collectAsStateWithLifecycle(initialValue = null)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .longPressBeforeChildren(openMenu)
            .semantics {
                customActions = listOf(CustomAccessibilityAction(REMOVE_LABEL) { openMenu(); true })
            }
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color.Black.copy(alpha = 0.4f),
            shape = RoundedCornerShape(12.dp),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                val current = ui
                if (current == null) {
                    Text("Chargement…", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                } else {
                    JsonWidgetContent(current)
                }
            }
        }
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            DropdownMenuItem(
                text = { Text(REMOVE_LABEL) },
                onClick = {
                    showMenu = false
                    viewModel.remove(widget)
                },
            )
        }
    }
}

@Composable
private fun JsonWidgetContent(ui: JsonWidgetUi) {
    Text(ui.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    ui.rows.forEach { row ->
        Text(
            row.label,
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            row.value,
            color = Color(row.colorArgb.toInt()),
            fontSize = row.fontSizeSp.sp,
            fontWeight = if (row.bold) FontWeight.Bold else FontWeight.Normal,
        )
    }
    val (statusText, statusColor) = when (val status = ui.status) {
        JsonWidgetStatus.Waiting -> "En attente de données" to Color.White.copy(alpha = 0.6f)
        is JsonWidgetStatus.Updated -> "Mis à jour à ${status.time}" to Color.White.copy(alpha = 0.6f)
        is JsonWidgetStatus.Failed -> buildString {
            append("Erreur : ").append(status.message)
            status.lastUpdate?.let { append(" (données de ").append(it).append(")") }
        } to Color(0xFFFFB4AB)
    }
    Text(
        statusText,
        color = statusColor,
        fontSize = 11.sp,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun SystemWidgetItem(widget: WidgetEntity, viewModel: SystemWidgetsViewModel) {
    var showMenu by remember { mutableStateOf(false) }
    val openMenu = remember { { showMenu = true } }
    val available = remember(widget.appWidgetId) { viewModel.widgetInfo(widget.appWidgetId) != null }
    Box(
        modifier = Modifier
            .fillMaxWidth(widget.width.toFloat() / SystemWidgetPlacement.GRID_COLUMNS)
            .height(SYSTEM_WIDGET_ROW_HEIGHT * widget.height)
            .padding(vertical = 4.dp)
            .longPressBeforeChildren(openMenu)
            .semantics {
                customActions = listOf(CustomAccessibilityAction(REMOVE_LABEL) { openMenu(); true })
            }
    ) {
        if (available) {
            AndroidView(
                factory = { ctx -> viewModel.createHostView(ctx, widget.appWidgetId) },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = Color.Black.copy(alpha = 0.4f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("Widget indisponible", color = Color.White)
                }
            }
        }
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            DropdownMenuItem(
                text = { Text(REMOVE_LABEL) },
                onClick = {
                    showMenu = false
                    viewModel.remove(widget)
                },
            )
        }
    }
}

/**
 * Long-press detection that sees touches before the hosted AppWidgetHostView (Initial pass):
 * a plain detectTapGestures would never fire because the View consumes them. Once the long
 * press fires, the rest of the gesture is consumed, which sends ACTION_CANCEL to the View.
 */
private fun Modifier.longPressBeforeChildren(onLongPress: () -> Unit): Modifier =
    pointerInput(onLongPress) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes
                        .firstOrNull { it.id == down.id } ?: break
                    val moved = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                    if (!change.pressed || change.isConsumed || moved) break
                }
                true
            }
            if (released == null) { // timeout: still pressed and not moved
                onLongPress()
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
    }
