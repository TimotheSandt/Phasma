package com.phasma.launcher.launcher.categories

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import com.phasma.launcher.launcher.MonochromeIcons
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.semantics.onClick
import com.phasma.launcher.core.theme.OnWallpaper
import com.phasma.launcher.core.theme.Radius
import com.phasma.launcher.core.theme.Spacing
import com.phasma.launcher.launcher.DragSource
import com.phasma.launcher.launcher.LocalAppDrag
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.launcher.AppInfo

/** What the drawer needs to show and edit the categories (T-70, T-77); null in the drawer = a plain list. */
class DrawerCategories(
    val categories: List<AppCategory>,
    val assignment: Map<String, CategoryAssignment>,
    val correctedPackages: Set<String>,
    /** Category id, or null to go back to the automatic category. */
    val onSetCategory: (app: AppInfo, categoryId: Long?) -> Unit,
    val onAdd: (String) -> Unit,
    val onRename: (Long, String) -> Unit,
    val onDelete: (Long) -> Unit,
)

/**
 * Overview of the drawer (T-77, T-85, Timothe's feedback of 2026-12-02): one tile per category,
 * two per row, in the launcher theme ([LocalLauncherTheme]): its name on top, then a 2 × 2 grid
 * ([CategoryTileLayout]): three apps as large icons, which launch ([onAppClick]) or are dragged
 * like any app of the drawer (long press, T-78; released without moving: [onChangeCategory]),
 * and the rest of the category in the fourth cell. Then a "+" tile to add a category. A tap on
 * the tile (name, rest, background) opens the category ([onOpen]); a long press offers
 * "Renommer" and "Supprimer" ("Autres" cannot be deleted). [onTilePositioned] gets each tile's
 * bounds in the root (null once it leaves the screen), for the drop of a dragged app (T-78);
 * [highlighted] is the tile under it.
 */
@Composable
fun CategoryOverview(
    categories: List<AppCategory>,
    appsByCategory: Map<Long, List<AppInfo>>,
    onOpen: (AppCategory) -> Unit,
    onAdd: (String) -> Unit,
    onRename: (Long, String) -> Unit,
    onDelete: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onTilePositioned: ((Long, Rect?) -> Unit)? = null,
    highlighted: Long? = null,
    onAppClick: (AppInfo) -> Unit = {},
    onChangeCategory: ((AppInfo) -> Unit)? = null,
) {
    var renaming by remember { mutableStateOf<AppCategory?>(null) }
    var deleting by remember { mutableStateOf<AppCategory?>(null) }
    var adding by remember { mutableStateOf(false) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        gridItems(categories, key = { it.id }) { category ->
            var menu by remember { mutableStateOf(false) }
            if (onTilePositioned != null) {
                DisposableEffect(category.id) { onDispose { onTilePositioned(category.id, null) } }
            }
            Box {
                CategoryTile(
                    category = category,
                    apps = appsByCategory[category.id].orEmpty(),
                    highlighted = highlighted == category.id,
                    onOpen = { onOpen(category) },
                    onLongPress = { menu = true },
                    onAppClick = onAppClick,
                    onChangeCategory = onChangeCategory,
                    actions = listOfNotNull(
                        CustomAccessibilityAction(RENAME_LABEL) { renaming = category; true },
                        if (category.isOther) null else CustomAccessibilityAction(DELETE_LABEL) { deleting = category; true },
                    ),
                    modifier = if (onTilePositioned == null) Modifier
                    else Modifier.onGloballyPositioned { onTilePositioned(category.id, it.boundsInRoot()) },
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(RENAME_LABEL) }, onClick = { menu = false; renaming = category })
                    if (!category.isOther) {
                        DropdownMenuItem(text = { Text(DELETE_LABEL) }, onClick = { menu = false; deleting = category })
                    }
                }
            }
        }
        item(key = "add") { AddCategoryTile(onClick = { adding = true }) }
    }

    if (adding) {
        CategoryNameDialog(
            title = "Nouvelle catégorie",
            initial = "",
            existing = categories,
            exceptId = null,
            onConfirm = { adding = false; onAdd(it) },
            onDismiss = { adding = false },
        )
    }
    renaming?.let { category ->
        CategoryNameDialog(
            title = "Renommer « ${category.name} »",
            initial = category.name,
            existing = categories,
            exceptId = category.id,
            onConfirm = { renaming = null; onRename(category.id, it) },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { category ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Supprimer « ${category.name} » ?") },
            text = {
                Text("Ses apps seront classées de nouveau automatiquement, et les corrections vers cette catégorie seront oubliées.")
            },
            confirmButton = {
                TextButton(onClick = { deleting = null; onDelete(category.id) }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Annuler") } },
        )
    }
}

/** Background, border and rounding of a drawer tile, in the launcher theme (T-71). */
@Composable
private fun Modifier.drawerTile(highlighted: Boolean = false): Modifier {
    val theme = LocalLauncherTheme.current
    val border = if (highlighted) theme.accent else theme.borderColor
    return this
        .clip(theme.tileShape)
        .background(if (highlighted) theme.accent.copy(alpha = 0.35f) else theme.containerColor(blurred = false))
        .then(if (border != null) Modifier.border(if (highlighted) 2.dp else 1.dp, border, theme.tileShape) else Modifier)
}

/** Tile of one category: its name and count on top, then three large apps and the rest (T-85). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryTile(
    category: AppCategory,
    apps: List<AppInfo>,
    highlighted: Boolean,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onAppClick: (AppInfo) -> Unit,
    onChangeCategory: ((AppInfo) -> Unit)?,
    actions: List<CustomAccessibilityAction>,
    modifier: Modifier = Modifier,
) {
    val theme = LocalLauncherTheme.current
    val tile = CategoryTileLayout.of(apps.size)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawerTile(highlighted)
            .combinedClickable(onClick = onOpen, onLongClick = onLongPress, onClickLabel = "Ouvrir la catégorie", role = Role.Button)
            .semantics {
                contentDescription = "${category.name}, ${appCountLabel(apps.size)}"
                if (actions.isNotEmpty()) customActions = actions
            }
            .padding(Spacing.m),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.s)) {
            Text(
                category.name,
                color = theme.surfaceContent,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${apps.size}",
                color = theme.surfaceContent.copy(alpha = OnWallpaper.TERTIARY),
                fontSize = 12.sp,
                maxLines = 1,
                modifier = Modifier.padding(start = Spacing.xs),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            for (row in 0..1) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    for (col in 0..1) {
                        val index = row * 2 + col
                        val cell = Modifier.weight(1f).aspectRatio(1f)
                        when {
                            index < tile.large -> TileApp(apps[index], onAppClick, onChangeCategory, cell)
                            index == 3 && tile.hasRest -> RestCell(apps.drop(CategoryTileLayout.FEATURED), tile, onOpen, cell)
                            else -> Box(cell)
                        }
                    }
                }
            }
        }
    }
}

/**
 * One large app of a category tile (T-85): a tap launches it; a long press then a drag moves it
 * like an app of the list (T-78, [LocalAppDrag]); released without moving, "Changer de catégorie".
 */
@Composable
private fun TileApp(app: AppInfo, onAppClick: (AppInfo) -> Unit, onChangeCategory: ((AppInfo) -> Unit)?, modifier: Modifier) {
    val dragController = LocalAppDrag.current
    val currentApp by rememberUpdatedState(app)
    val currentClick by rememberUpdatedState(onAppClick)
    val currentChange by rememberUpdatedState(onChangeCategory)
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val dragged = dragController != null && dragController.isDraggingFrom(DragSource.Drawer) && dragController.drag?.app?.key == app.key
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .onGloballyPositioned { coordinates = it }
            .pointerInput(Unit) {
                // The down is consumed: the tile's own tap and long press (open, rename) stay out of it.
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var tapped = false
                    val held = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                tapped = !change.isConsumed
                                change.consume()
                                break
                            }
                            if (change.isConsumed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                        }
                    } == null
                    if (tapped) currentClick(currentApp)
                    if (held) {
                        val at = coordinates
                        if (dragController != null && at != null && at.isAttached) {
                            dragController.start(currentApp, DragSource.Drawer, at.localToRoot(down.position)) { currentChange?.invoke(currentApp) }
                        } else {
                            currentChange?.invoke(currentApp)
                        }
                    }
                }
            }
            .graphicsLayer { alpha = if (dragged) 0.3f else 1f }
            .semantics(mergeDescendants = true) {
                contentDescription = app.label
                onClick(label = "Ouvrir") { onAppClick(app); true }
                onChangeCategory?.let { change -> customActions = listOf(CustomAccessibilityAction(CHANGE_CATEGORY_LABEL) { change(app); true }) }
            },
    ) {
        BoxWithConstraints(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            AppIconImage(app, maxWidth * 0.86f)
        }
    }
}

/** Fourth cell of a category tile when it has more than four apps: the rest as small icons, "+N" last (T-85). */
@Composable
private fun RestCell(rest: List<AppInfo>, tile: CategoryTileLayout.Tile, onOpen: () -> Unit, modifier: Modifier) {
    val theme = LocalLauncherTheme.current
    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(Radius.s))
            .background(theme.surfaceContent.copy(alpha = 0.10f))
            .clickable(role = Role.Button, onClickLabel = "Ouvrir la catégorie", onClick = onOpen)
            .padding(Spacing.xs),
    ) {
        val icon = (maxWidth - Spacing.xs) / 2
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            for (row in 0..1) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    for (col in 0..1) {
                        val index = row * 2 + col
                        when {
                            index < tile.restIcons -> AppIconImage(rest[index], icon)
                            index == tile.restIcons && tile.restMore > 0 -> PlusSlot(tile.restMore, icon.value)
                            else -> Box(Modifier.size(icon))
                        }
                    }
                }
            }
        }
    }
}

/** "+N" in the last small slot of the rest cell. */
@Composable
private fun PlusSlot(count: Int, sizeDp: Float) {
    val theme = LocalLauncherTheme.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(theme.surfaceContent.copy(alpha = 0.2f)),
    ) {
        Text("+$count", color = theme.surfaceContent, fontSize = (sizeDp * 0.38f).coerceAtLeast(7f).sp, maxLines = 1)
    }
}

/** Icon of [app] at [size]; a grey square when it has none. */
@Composable
fun AppIconImage(app: AppInfo, size: Dp, modifier: Modifier = Modifier) {
    val bitmap = app.icon
    val glyph = app.monoIcon
    // T-107: monochrome icons when the theme asks for them (MonochromeIcons).
    when (MonochromeIcons.look(LocalLauncherTheme.current.monochromeIcons, glyph != null, bitmap != null)) {
        MonochromeIcons.Look.GLYPH -> Box(modifier.size(size).clip(CircleShape).background(MonochromeIcons.DISC)) {
            Image(
                bitmap = glyph!!,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(MonochromeIcons.GLYPH_COLOR, BlendMode.SrcIn),
                modifier = Modifier.matchParentSize(),
            )
        }
        MonochromeIcons.Look.GRAYSCALE -> Image(
            bitmap = bitmap!!,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = MonochromeIcons.GRAYSCALE_FILTER,
            modifier = modifier.size(size),
        )
        MonochromeIcons.Look.ORIGINAL -> Image(bitmap = bitmap!!, contentDescription = null, contentScale = ContentScale.Fit, modifier = modifier.size(size))
        MonochromeIcons.Look.NONE -> Box(modifier.size(size).background(Color.Gray, RoundedCornerShape(size / 6)))
    }
}

/** "+" tile at the end of the overview: a new category. */
@Composable
private fun AddCategoryTile(onClick: () -> Unit) {
    val theme = LocalLauncherTheme.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp)
            .drawerTile()
            .clickable(role = Role.Button, onClickLabel = "Nouvelle catégorie", onClick = onClick)
            .semantics { contentDescription = "Nouvelle catégorie" },
    ) {
        Icon(Icons.Filled.Add, contentDescription = null, tint = theme.surfaceContent, modifier = Modifier.size(32.dp))
    }
}

private fun appCountLabel(count: Int) = if (count == 1) "1 app" else "$count apps"

/** Name of a new or renamed category, checked as it is typed ([CategoryNames]). */
@Composable
internal fun CategoryNameDialog(
    title: String,
    initial: String,
    existing: List<AppCategory>,
    exceptId: Long?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    val result = CategoryNames.validate(name, existing, exceptId)
    val error = CategoryNames.message(result).takeIf { name.isNotEmpty() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                label = { Text("Nom") },
            )
        },
        confirmButton = {
            TextButton(onClick = { (result as? CategoryNames.Result.Valid)?.let { onConfirm(it.name) } }, enabled = result is CategoryNames.Result.Valid) {
                Text("Valider")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/**
 * "Changer de catégorie" for [appLabel] (T-70): every category, the current one checked, and
 * "Automatique" when the user already corrected it. The choice is saved as a correction.
 */
@Composable
fun ChangeCategoryDialog(
    appLabel: String,
    categories: List<AppCategory>,
    current: Long?,
    corrected: Boolean,
    onChoose: (Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Catégorie de « $appLabel »") },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                if (corrected) {
                    item(key = "auto") {
                        CategoryOption(label = "Automatique (retirer la correction)", selected = false) { onChoose(null) }
                    }
                }
                items(categories, key = { it.id }) { category ->
                    CategoryOption(label = category.name, selected = category.id == current) { onChoose(category.id) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun CategoryOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(modifier = Modifier.padding(start = 8.dp)) { Text(label) }
    }
}

const val CHANGE_CATEGORY_LABEL = "Changer de catégorie"
private const val RENAME_LABEL = "Renommer"
private const val DELETE_LABEL = "Supprimer"
