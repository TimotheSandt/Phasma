package com.phasma.launcher.widgets.favorites

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.phasma.launcher.core.data.entity.FavoriteWidgetEntity
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.widgets.pickerTile

/** Actions of the "Favoris" tab of the widget picker (T-73). */
data class FavoritesTabActions(
    /** Places a copy of the widget on the current page (like a tap in the other tabs). */
    val onAdd: (FavoriteWidgetEntity) -> Unit,
    val onCreateGroup: (String?) -> Unit,
    val onRename: (groupId: Long, name: String) -> Unit,
    val onDelete: (groupId: Long) -> Unit,
    val onMove: (widgetId: Long, offset: Int) -> Unit,
    val onRemove: (widgetId: Long) -> Unit,
    /** "Créer une page avec ce groupe"; null when the home screen offers no such action. */
    val onCreatePage: ((groupId: Long) -> Unit)?,
)

/**
 * "Favoris" tab (T-73): every group with its widgets in order. A tap on a widget adds it to the
 * current page; arrows reorder it, the cross takes it out of the group. The menu of a group renames
 * it, deletes it, or creates a home page holding its widgets. Tiles follow the launcher theme (T-71).
 */
@Composable
fun FavoritesTab(groups: List<FavoriteGroup>, actions: FavoritesTabActions) {
    // Group being named: NEW_GROUP for a new one, null when no dialog is open.
    var naming by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "new") {
            TextButton(onClick = { naming = NEW_GROUP }) { Text("Nouveau groupe") }
        }
        if (groups.isEmpty()) {
            item(key = "empty") {
                Text(
                    "Aucun groupe. Ajoutez un widget aux favoris avec l'étoile des autres onglets, " +
                        "ou par un appui long sur un widget de l'accueil puis « Favori ».",
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                )
            }
        }
        groups.forEach { (group, widgets) ->
            item(key = "group-${group.id}") {
                GroupHeader(
                    name = group.name,
                    count = widgets.size,
                    onRename = { naming = group.id },
                    onDelete = { deleting = group.id },
                    onCreatePage = actions.onCreatePage?.takeIf { widgets.isNotEmpty() }?.let { create -> { create(group.id) } },
                )
            }
            if (widgets.isEmpty()) {
                item(key = "empty-${group.id}") {
                    Text("Groupe vide", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp))
                }
            }
            items(widgets, key = { "widget-${it.id}" }) { widget ->
                FavoriteRow(
                    widget = widget,
                    first = widget == widgets.first(),
                    last = widget == widgets.last(),
                    actions = actions,
                )
            }
        }
    }

    naming?.let { groupId ->
        val isNew = groupId == NEW_GROUP
        NameDialog(
            title = if (isNew) "Nouveau groupe" else "Renommer le groupe",
            initial = if (isNew) "" else groups.firstOrNull { it.group.id == groupId }?.group?.name.orEmpty(),
            allowBlank = isNew,
            onDismiss = { naming = null },
            onConfirm = { name ->
                naming = null
                if (isNew) actions.onCreateGroup(name.ifBlank { null }) else actions.onRename(groupId, name)
            },
        )
    }
    deleting?.let { id ->
        val group = groups.firstOrNull { it.group.id == id }
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Supprimer « ${group?.group?.name.orEmpty()} » ?") },
            text = { Text("Le groupe et sa liste disparaissent. Les widgets déjà placés sur l'accueil restent.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    actions.onDelete(id)
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Annuler") } },
        )
    }
}

/** Room ids start at 1: -1 names the group being created. */
private const val NEW_GROUP = -1L

@Composable
private fun GroupHeader(name: String, count: Int, onRename: () -> Unit, onDelete: () -> Unit, onCreatePage: (() -> Unit)?) {
    var menu by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (count == 1) "1 widget" else "$count widgets", style = MaterialTheme.typography.bodySmall)
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Actions du groupe $name") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (onCreatePage != null) {
                    DropdownMenuItem(text = { Text("Créer une page avec ce groupe") }, onClick = { menu = false; onCreatePage() })
                }
                DropdownMenuItem(text = { Text("Renommer") }, onClick = { menu = false; onRename() })
                DropdownMenuItem(text = { Text("Supprimer le groupe") }, onClick = { menu = false; onDelete() })
            }
        }
    }
}

@Composable
private fun FavoriteRow(widget: FavoriteWidgetEntity, first: Boolean, last: Boolean, actions: FavoritesTabActions) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .pickerTile(LocalLauncherTheme.current, colors)
            .clickable(role = Role.Button, onClickLabel = "Ajouter ce widget à la page") { actions.onAdd(widget) }
            .padding(start = 12.dp),
    ) {
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(widget.label, style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                "${kindLabel(widget)} · ${widget.width} × ${widget.height}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        IconButton(onClick = { actions.onMove(widget.id, -1) }, enabled = !first) {
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Monter ${widget.label}")
        }
        IconButton(onClick = { actions.onMove(widget.id, 1) }, enabled = !last) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Descendre ${widget.label}")
        }
        IconButton(onClick = { actions.onRemove(widget.id) }) {
            Icon(Icons.Filled.Close, contentDescription = "Retirer ${widget.label} du groupe")
        }
    }
}

private fun kindLabel(widget: FavoriteWidgetEntity): String = when (FavoriteGroups.kindOf(widget)) {
    FavoriteKind.OFFICIAL -> "PHASMA"
    FavoriteKind.SYSTEM -> "Android"
    FavoriteKind.JSON -> "JSON"
    null -> "inconnu"
}

/**
 * Asks which group [label] goes to (T-73): an existing group, or a new one named here. Shared by
 * the picker's stars and the "Favori" button of a placed widget.
 */
@Composable
fun AddToFavoritesDialog(
    label: String,
    groups: List<FavoriteGroup>,
    onDismiss: () -> Unit,
    onChoose: (groupId: Long?, newGroupName: String?) -> Unit,
) {
    var newName by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajouter « $label » aux favoris") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                groups.forEach { (group, widgets) ->
                    Text(
                        "${group.name} (${widgets.size})",
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { onChoose(group.id, null) }
                            .padding(vertical = 10.dp),
                    )
                }
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.take(FavoriteGroups.MAX_NAME_LENGTH) },
                    label = { Text("Nouveau groupe") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onChoose(null, newName.ifBlank { null }) }) { Text("Créer le groupe") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun NameDialog(title: String, initial: String, allowBlank: Boolean, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(FavoriteGroups.MAX_NAME_LENGTH) },
                label = { Text("Nom") },
                placeholder = if (allowBlank) ({ Text("Favoris") }) else null,
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = allowBlank || FavoriteGroups.cleanName(name) != null) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
