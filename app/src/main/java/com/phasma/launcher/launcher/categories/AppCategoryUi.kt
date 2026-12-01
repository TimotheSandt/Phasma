package com.phasma.launcher.launcher.categories

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.launcher.AppInfo

/** What the drawer needs to show and edit the categories (T-70); null in the drawer = no chips. */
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
 * Row of category chips at the top of the drawer (T-70): "Toutes", the categories with their
 * number of apps, and "+" to add one. A long press on a category offers "Renommer" and "Supprimer"
 * ("Autres" cannot be deleted). Drawn in the launcher theme ([LocalLauncherTheme]).
 */
@Composable
fun CategoryChipsRow(
    categories: List<AppCategory>,
    counts: Map<Long, Int>,
    totalCount: Int,
    selected: Long?,
    onSelect: (Long?) -> Unit,
    onAdd: (String) -> Unit,
    onRename: (Long, String) -> Unit,
    onDelete: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var renaming by remember { mutableStateOf<AppCategory?>(null) }
    var deleting by remember { mutableStateOf<AppCategory?>(null) }
    var adding by remember { mutableStateOf(false) }

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "all") {
            CategoryChip(text = "$ALL_LABEL ($totalCount)", selected = selected == null, onClick = { onSelect(null) })
        }
        items(categories, key = { it.id }) { category ->
            var menu by remember { mutableStateOf(false) }
            Box {
                CategoryChip(
                    text = "${category.name} (${counts[category.id] ?: 0})",
                    selected = selected == category.id,
                    onClick = { onSelect(category.id) },
                    onLongClick = { menu = true },
                    actions = listOfNotNull(
                        CustomAccessibilityAction(RENAME_LABEL) { renaming = category; true },
                        if (category.isOther) null else CustomAccessibilityAction(DELETE_LABEL) { deleting = category; true },
                    ),
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(RENAME_LABEL) }, onClick = { menu = false; renaming = category })
                    if (!category.isOther) {
                        DropdownMenuItem(text = { Text(DELETE_LABEL) }, onClick = { menu = false; deleting = category })
                    }
                }
            }
        }
        item(key = "add") {
            CategoryChip(text = "+", selected = false, onClick = { adding = true }, description = "Nouvelle catégorie")
        }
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

/** One chip, in the launcher theme: accent when selected, the theme's surface otherwise. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    description: String? = null,
    actions: List<CustomAccessibilityAction> = emptyList(),
) {
    val theme = LocalLauncherTheme.current
    // A chip is short: the theme's rounding, capped at a pill.
    val shape = RoundedCornerShape(min(theme.cornerRadius, 18.dp))
    val border = if (selected) theme.accent else theme.borderColor
    Box(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .background(if (selected) theme.accent.copy(alpha = 0.45f) else theme.containerColor(blurred = false), shape)
            .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, role = Role.Tab)
            .semantics {
                this.selected = selected
                if (description != null) this.contentDescription = description
                if (actions.isNotEmpty()) customActions = actions
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = theme.contentColor, fontSize = 13.sp, maxLines = 1)
    }
}

/** Name of a new or renamed category, checked as it is typed ([CategoryNames]). */
@Composable
private fun CategoryNameDialog(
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
private const val ALL_LABEL = "Toutes"
private const val RENAME_LABEL = "Renommer"
private const val DELETE_LABEL = "Supprimer"
