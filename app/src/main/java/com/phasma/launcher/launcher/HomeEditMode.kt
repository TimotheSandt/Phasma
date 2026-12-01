package com.phasma.launcher.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * "Masquer le nom des apps" (R-26), read by the home grid and the dock. The drawer does not read
 * it: names always show there. A hidden name stays the content description for TalkBack.
 */
val LocalHideAppLabels = compositionLocalOf { false }

/** One action of the edit bar: icon, TalkBack description, action. */
class HomeEditAction(val icon: ImageVector, val description: String, val onClick: () -> Unit)

/**
 * Actions of the edit bar, in order; "Terminé" is always the last one ([HomeEditBar] keeps it
 * visible). [onDepth] is null when the depth model needs no action (downloading or ready);
 * [onScreenStates] opens the Screen States editor (v0.5), none when null; [onCreateWidget] opens
 * the widget editor (T-75). [onOnboarding] relaunches the onboarding (T-63): temporary entry until
 * "Réglages > Relancer l'onboarding" (docs/GAPS.md).
 */
fun homeEditActions(
    onWallpaper: () -> Unit,
    onDepth: (() -> Unit)?,
    depthLabel: String,
    onAddWidget: () -> Unit,
    onImportJson: () -> Unit,
    onCreateWidget: () -> Unit,
    onScreenStates: (() -> Unit)?,
    onSettings: () -> Unit,
    onOnboarding: () -> Unit,
    onDone: () -> Unit,
): List<HomeEditAction> = buildList {
    add(HomeEditAction(Icons.Filled.AccountBox, "Fond d'écran", onWallpaper))
    onDepth?.let { add(HomeEditAction(Icons.Filled.Star, depthLabel, it)) }
    add(HomeEditAction(Icons.Filled.Add, "Ajouter un widget", onAddWidget))
    add(HomeEditAction(Icons.AutoMirrored.Filled.List, "Importer un widget JSON", onImportJson))
    add(HomeEditAction(Icons.Filled.Create, "Créer un widget", onCreateWidget))
    onScreenStates?.let { add(HomeEditAction(Icons.Filled.PlayArrow, "Screen States", it)) }
    add(HomeEditAction(Icons.Filled.Settings, "Réglages de l'accueil", onSettings))
    add(HomeEditAction(Icons.Filled.Info, "Relancer l'accueil de PHASMA", onOnboarding))
    add(HomeEditAction(Icons.Filled.Check, "Terminé", onDone))
}

/**
 * Edit mode bar: icons only, each with its TalkBack description. The last action ("Terminé",
 * see [homeEditActions]) is always visible at the end; the others share the rest of the width,
 * evenly spread, and scroll sideways when the window is too narrow for all of them.
 */
@Composable
fun HomeEditBar(actions: List<HomeEditAction>, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.padding(horizontal = 16.dp),
        color = Color.Black.copy(alpha = 0.55f),
        shape = RoundedCornerShape(24.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BoxWithConstraints(modifier = Modifier.weight(1f)) {
                Row(
                    // At least the visible width, so that the icons stay spread when they all fit.
                    modifier = Modifier.horizontalScroll(rememberScrollState()).widthIn(min = maxWidth),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    actions.dropLast(1).forEach { EditBarButton(it) }
                }
            }
            actions.lastOrNull()?.let { EditBarButton(it) }
        }
    }
}

@Composable
private fun EditBarButton(action: HomeEditAction) {
    IconButton(onClick = action.onClick) {
        Icon(action.icon, contentDescription = action.description, tint = Color.White)
    }
}

/** Frosted-glass look of the edit buttons: translucent white over the wallpaper, thin light border. */
private fun Modifier.glassy(): Modifier = this
    .background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(20.dp))
    .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(20.dp))

/** Glassy button with an icon and a label (its text is what TalkBack reads). */
@Composable
private fun GlassButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .glassy()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White)
        Text(label, color = Color.White, modifier = Modifier.padding(start = 8.dp))
    }
}

/** "Supprimer la page", shown at the top of every home page in edit mode. */
@Composable
fun DeletePageButton(page: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().padding(top = 40.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
        GlassButton(Icons.Filled.Delete, "Supprimer la page ${page + 1}", onClick)
    }
}

/** Page "+" after the last home page in edit mode: one glassy button at the top adds a page. */
@Composable
fun AddPagePage(onAdd: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize().padding(top = 40.dp), contentAlignment = Alignment.TopCenter) {
        GlassButton(Icons.Filled.Add, "Ajouter une page", onAdd)
    }
}

/** Confirmation before deleting a page with apps: move them (when they fit), remove them from home, or cancel. */
@Composable
fun PageDeleteDialog(
    prompt: PageDeletePrompt,
    onMove: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Supprimer la page ${prompt.page + 1} ?") },
        text = {
            Text(
                "Elle contient ${prompt.apps} app(s). " +
                    (if (prompt.canMove) "Vous pouvez les déplacer vers les autres pages ou les retirer de l'accueil. "
                    else "Il n'y a pas assez de place sur les autres pages pour les déplacer. ") +
                    "Retirées, elles restent dans le tiroir.",
            )
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (prompt.canMove) TextButton(onClick = onMove) { Text("Déplacer les apps") }
                TextButton(onClick = onRemove) { Text("Retirer les apps de l'accueil") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/**
 * "Réglages de l'accueil": "Masquer le nom des apps" (DataStore) and, with [onTransition],
 * "Transition des pages" (T-16, currently [transitionLabel]), which opens its own dialog.
 */
@Composable
fun HomeSettingsDialog(
    hideAppLabels: Boolean,
    onHideAppLabels: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    transitionLabel: String? = null,
    onTransition: (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Réglages de l'accueil") },
        text = {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = hideAppLabels, role = Role.Switch, onValueChange = onHideAppLabels)
                        .padding(vertical = 8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Masquer le nom des apps")
                        Text(
                            "Sur l'accueil et le dock. Le tiroir garde les noms.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(checked = hideAppLabels, onCheckedChange = null)
                }
                if (onTransition != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button, onClick = onTransition)
                            .padding(vertical = 8.dp),
                    ) {
                        Text("Transition des pages")
                        transitionLabel?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
    )
}
