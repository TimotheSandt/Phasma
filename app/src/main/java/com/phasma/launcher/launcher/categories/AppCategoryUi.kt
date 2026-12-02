package com.phasma.launcher.launcher.categories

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
 * Overview of the drawer (T-77, Timothe's feedback of 2026-12-02): one square tile per category,
 * two per row, showing a preview of its apps ([CategoryPreviewLayout]: three large icons, then
 * smaller and smaller ones, the rest as "+N"), its name and its number of apps; then a "+" tile
 * to add a category. A tap opens the category ([onOpen]); a long press offers "Renommer" and
 * "Supprimer" ("Autres" cannot be deleted). In the launcher theme ([LocalLauncherTheme]).
 * [onTilePositioned] gets each tile's bounds in the root (null once it leaves the screen), for
 * the drop of a dragged app (T-78); [highlighted] is the tile under it.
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

/** Square tile of one category: preview of its apps, then its name and count. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryTile(
    category: AppCategory,
    apps: List<AppInfo>,
    highlighted: Boolean,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    actions: List<CustomAccessibilityAction>,
    modifier: Modifier = Modifier,
) {
    val theme = LocalLauncherTheme.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .drawerTile(highlighted)
            .combinedClickable(onClick = onOpen, onLongClick = onLongPress, onClickLabel = "Ouvrir la catégorie", role = Role.Button)
            .semantics(mergeDescendants = true) {
                contentDescription = "${category.name}, ${appCountLabel(apps.size)}"
                if (actions.isNotEmpty()) customActions = actions
            }
            .padding(10.dp),
    ) {
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (apps.isEmpty()) {
                Text(
                    "Vide",
                    color = theme.contentColor.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                CategoryPreview(apps, maxWidth.value, maxHeight.value)
            }
        }
        Text(
            category.name,
            color = theme.contentColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(appCountLabel(apps.size), color = theme.contentColor.copy(alpha = 0.7f), fontSize = 11.sp, maxLines = 1)
    }
}

/** Icons of [apps] laid out by [CategoryPreviewLayout] in [widthDp] × [heightDp]. */
@Composable
private fun CategoryPreview(apps: List<AppInfo>, widthDp: Float, heightDp: Float) {
    val preview = remember(apps.size, widthDp, heightDp) { CategoryPreviewLayout.layout(apps.size, widthDp, heightDp) }
    val gap = CategoryPreviewLayout.GAP_DP.dp
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        var index = 0
        preview.rows.forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                repeat(row.count) { slot ->
                    val isPlus = preview.overflow > 0 && rowIndex == preview.rows.lastIndex && slot == row.count - 1
                    if (isPlus) {
                        PlusSlot(preview.overflow, row.iconDp)
                    } else {
                        AppIconImage(apps[index], row.iconDp.dp)
                        index++
                    }
                }
            }
        }
    }
}

@Composable
private fun PlusSlot(count: Int, sizeDp: Float) {
    val theme = LocalLauncherTheme.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(theme.contentColor.copy(alpha = 0.2f)),
    ) {
        Text("+$count", color = theme.contentColor, fontSize = (sizeDp * 0.38f).coerceAtLeast(7f).sp, maxLines = 1)
    }
}

/** Icon of [app] at [size]; a grey square when it has none. */
@Composable
fun AppIconImage(app: AppInfo, size: Dp, modifier: Modifier = Modifier) {
    val bitmap = app.icon
    if (bitmap != null) {
        Image(bitmap = bitmap, contentDescription = null, contentScale = ContentScale.Fit, modifier = modifier.size(size))
    } else {
        Box(modifier.size(size).background(Color.Gray, RoundedCornerShape(size / 6)))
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
            .aspectRatio(1f)
            .drawerTile()
            .clickable(role = Role.Button, onClickLabel = "Nouvelle catégorie", onClick = onClick)
            .semantics { contentDescription = "Nouvelle catégorie" },
    ) {
        Text("+", color = theme.contentColor, fontSize = 40.sp)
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
