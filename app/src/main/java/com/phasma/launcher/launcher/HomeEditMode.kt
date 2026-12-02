package com.phasma.launcher.launcher

import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.phasma.launcher.core.theme.Elevation
import com.phasma.launcher.core.theme.Motion
import com.phasma.launcher.core.theme.OnWallpaper
import com.phasma.launcher.core.theme.Scrim
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.phasma.launcher.core.theme.LauncherSurface
import com.phasma.launcher.core.theme.PhasmaIcons
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.settings.BottomZoneIndicator

/**
 * "Masquer le nom des apps" (R-26), read by the home grid and the dock. The drawer does not read
 * it: names always show there. A hidden name stays the content description for TalkBack.
 */
val LocalHideAppLabels = compositionLocalOf { false }

/**
 * One action of the edit bar: icon, label (shown under the icon and read by TalkBack), action.
 * With [menu], a tap opens these entries instead (label to action), e.g. the wallpaper and the
 * 3D depth download.
 */
class HomeEditAction(
    val icon: ImageVector,
    val description: String,
    val onClick: () -> Unit,
    val menu: List<Pair<String, () -> Unit>> = emptyList(),
)

/**
 * Actions of the edit bar (T-80, Timothe's feedback of 2026-12-02): only "Réglages", "Screen
 * States", "Widget" and "Fond d'écran". The rest moved: importing or creating a widget is in the
 * widget picker (tab « PHASMA »), "Relancer l'accueil de PHASMA" in the settings, and the 3D depth
 * download in the menu of "Fond d'écran" ([depthAction], null when there is nothing to do:
 * downloading or ready). There is no "Terminé": a tap on an empty area of the page ends edit mode.
 * [onScreenStates] opens the Screen States editor (v0.5), none when null.
 */
fun homeEditActions(
    onSettings: () -> Unit,
    onScreenStates: (() -> Unit)?,
    onAddWidget: () -> Unit,
    onWallpaper: () -> Unit,
    depthAction: Pair<String, () -> Unit>?,
): List<HomeEditAction> = buildList {
    add(HomeEditAction(Icons.Filled.Settings, "Réglages", onSettings))
    onScreenStates?.let { add(HomeEditAction(PhasmaIcons.Layers, "Screen States", it)) }
    add(HomeEditAction(PhasmaIcons.Widgets, "Widget", onAddWidget))
    add(
        HomeEditAction(
            PhasmaIcons.Wallpaper,
            "Fond d'écran",
            onWallpaper,
            menu = if (depthAction == null) emptyList() else listOf("Changer le fond d'écran" to onWallpaper, depthAction),
        ),
    )
}

/**
 * Edit mode bar (T-80): the actions side by side, evenly spread, each an icon above its label, in
 * the launcher theme (T-71). Edit mode ends with a tap on an empty area of the page (or Back).
 */
@Composable
fun HomeEditBar(actions: List<HomeEditAction>, modifier: Modifier = Modifier, onDone: (() -> Unit)? = null) {
    // TalkBack cannot "touch an empty area": the bar offers "Valider" as an action (T-80).
    val doneAction = onDone?.let { done -> Modifier.semantics { customActions = listOf(CustomAccessibilityAction(DONE_ACTION_LABEL) { done(); true }) } }
    LauncherSurface(modifier = modifier.padding(horizontal = 16.dp).then(doneAction ?: Modifier)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                actions.forEach { EditBarButton(it) }
            }
            Text(
                EDIT_DONE_HINT,
                color = LocalLauncherTheme.current.contentColor.copy(alpha = OnWallpaper.SECONDARY),
                fontSize = 11.sp,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
    }
}

/** Hint under the edit bar: how to leave edit mode now that "Terminé" is gone (T-80). */
const val EDIT_DONE_HINT = "Touchez l'écran pour valider"

/** TalkBack action of the edit bar that leaves edit mode (T-80). */
const val DONE_ACTION_LABEL = "Valider et quitter le mode édition"

/** Icon and label of the edit bar; an action with a menu opens it. */
@Composable
private fun EditBarButton(action: HomeEditAction) {
    val theme = LocalLauncherTheme.current
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .clip(theme.shape)
                .clickable(role = Role.Button, onClickLabel = action.description) {
                    if (action.menu.isEmpty()) action.onClick() else menuOpen = true
                }
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .widthIn(min = 64.dp),
        ) {
            Icon(action.icon, contentDescription = null, tint = theme.contentColor)
            Text(action.description, color = theme.contentColor, fontSize = 12.sp, maxLines = 1)
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            action.menu.forEach { (label, run) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { menuOpen = false; run() })
            }
        }
    }
}

/** Edit button with an icon and a label (its text is what TalkBack reads), in the launcher theme (T-71). */
@Composable
private fun GlassButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, iconTint: Color? = null) {
    LauncherSurface(modifier = modifier) {
        Row(
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = iconTint ?: LocalLauncherTheme.current.contentColor)
            Text(label, color = LocalLauncherTheme.current.contentColor, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/**
 * Indicator of the bottom zone (T-68), shown while a Screen State is active: [BottomZoneIndicator.VISIBLE]
 * draws a bar in the accent colour, [BottomZoneIndicator.MINIMAL] a thin light line. A tap (or
 * TalkBack) opens the menu of the active state (Q-31); the touch area is larger than the line.
 */
@Composable
fun BottomZoneHandle(mode: BottomZoneIndicator, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val theme = LocalLauncherTheme.current
    val (width, height, color) = when (mode) {
        BottomZoneIndicator.VISIBLE -> Triple(64.dp, 5.dp, theme.accent)
        BottomZoneIndicator.MINIMAL -> Triple(36.dp, 2.dp, Color.White.copy(alpha = 0.5f))
        BottomZoneIndicator.HIDDEN -> return
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(width = 96.dp, height = 16.dp)
            .clickable(role = Role.Button, onClickLabel = "Ouvrir le menu de l'état", onClick = onClick)
            .semantics { contentDescription = "Menu du Screen State actif" },
    ) {
        Box(Modifier.size(width, height).clip(RoundedCornerShape(50)).background(color))
    }
}

/**
 * "Retirer" zone at the top of home while an app from a page, the dock or a folder is dragged
 * (T-84, Timothe's feedback of 2026-12-02): let go on it, the app leaves home (it stays in the
 * drawer). It lights up under the finger ([active]); [onPositioned] gets its bounds in the root.
 */
@Composable
fun RemoveDropZone(active: Boolean, onPositioned: (Rect?) -> Unit, modifier: Modifier = Modifier) {
    val theme = LocalLauncherTheme.current
    val scale by animateFloatAsState(if (active) 1.08f else 1f, Motion.lift(), label = "removeZoneScale")
    DisposableEffect(Unit) { onDispose { onPositioned(null) } }
    Box(modifier = modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .onGloballyPositioned { onPositioned(it.boundsInRoot()) }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .shadow(Elevation.bar, RoundedCornerShape(50))
                .background(if (active) OnWallpaper.error else Color.Black.copy(alpha = Scrim.BAR), RoundedCornerShape(50))
                .padding(horizontal = 28.dp, vertical = 14.dp)
                .semantics { contentDescription = REMOVE_ZONE_LABEL },
        ) {
            val content = if (active) Color.Black else theme.contentColor
            Icon(Icons.Filled.Close, contentDescription = null, tint = content)
            Text("Retirer", color = content, fontSize = 15.sp, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

private const val REMOVE_ZONE_LABEL = "Lâcher ici pour retirer l'app de l'accueil"

/** "Supprimer la page", shown at the top of a home page in edit mode when it can be deleted ([HomePages.showDeleteButton]). */
@Composable
fun DeletePageButton(page: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().padding(top = 40.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
        GlassButton(Icons.Filled.Delete, "Supprimer la page ${page + 1}", onClick, iconTint = OnWallpaper.error)
    }
}

/**
 * Page "+" after the last home page in edit mode: one glassy button at the top adds a page, and
 * the pager stays on the new page (its key, `NavigationAxis.keyAt`, T-80). A tap elsewhere ends
 * edit mode ([onTapEmpty]).
 */
@Composable
fun AddPagePage(onAdd: () -> Unit, modifier: Modifier = Modifier, onTapEmpty: () -> Unit = {}) {
    val currentOnTap by rememberUpdatedState(onTapEmpty)
    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { currentOnTap() }) }
            .padding(top = 40.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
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
            // The safe action first and filled, the destructive one in the error colour (UI audit P1-10).
            Column(horizontalAlignment = Alignment.End) {
                if (prompt.canMove) FilledTonalButton(onClick = onMove, modifier = Modifier.fillMaxWidth()) { Text("Déplacer les apps") }
                TextButton(
                    onClick = onRemove,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Retirer les apps de l'accueil") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

