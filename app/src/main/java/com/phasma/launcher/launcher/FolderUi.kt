package com.phasma.launcher.launcher

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import com.phasma.launcher.core.theme.motionEnter
import com.phasma.launcher.core.theme.motionPress
import com.phasma.launcher.core.theme.dotGrid
import com.phasma.launcher.core.theme.LocalLauncherTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.drawBehind
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.core.theme.LauncherSurface
import com.phasma.launcher.launcher.categories.AppIconImage

/**
 * The [AppInfo] standing for folder row [entity] while it is drawn or dragged (T-79): its name
 * as label, no icon and nothing to launch; its `className` is the stored folder, so the drag
 * overlay can draw its preview.
 */
fun folderAppInfo(entity: HomeAppEntity, folder: HomeFolders.Folder): AppInfo =
    AppInfo(packageName = HomeFolders.PACKAGE, label = folder.name, icon = null, launchIntent = null, className = entity.className)

/** Icon of a folder: up to four of its apps, small, on a rounded square of [size] (theme's folder colour). */
@Composable
fun FolderIcon(apps: List<AppInfo>, size: Dp, modifier: Modifier = Modifier) {
    val gap = size / 12
    val mini = (size - gap * 3) / 2
    Box(
        modifier = modifier
            .size(size)
            .background(LocalLauncherTheme.current.folderColor, RoundedCornerShape(size / 4))
            .padding(gap),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            apps.take(4).chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { AppIconImage(it, mini) }
                }
            }
        }
    }
}

/**
 * Large folder (T-108): a [size] square of [grid] cells, the first apps as large icons, the rest
 * (if any) as small icons in the last cell with "+N". Taps are read by the home cell
 * ([LargeFolders.tapAt]); this only draws.
 */
@Composable
fun LargeFolderTile(apps: List<AppInfo>, grid: LargeFolders.Grid, size: Dp, modifier: Modifier = Modifier) {
    val gap = size / (grid.side * 10)
    val cell = (size - gap * (grid.side + 1)) / grid.side
    val icon = cell * 0.86f
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size / (grid.side * 3)))
            .background(LocalLauncherTheme.current.folderColor)
            .then(LocalLauncherTheme.current.dotGridColor?.let { Modifier.dotGrid(it) } ?: Modifier)
            .padding(gap),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            for (row in 0 until grid.side) {
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (col in 0 until grid.side) {
                        val index = row * grid.side + col
                        Box(Modifier.size(cell), contentAlignment = Alignment.Center) {
                            when {
                                index < grid.direct -> AppIconImage(apps[index], icon)
                                index == grid.direct && grid.hasRest -> FolderRest(apps.drop(grid.direct), grid, cell)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Last cell of a full large folder: [LargeFolders.Grid.restIcons] small icons, then "+N". */
@Composable
private fun FolderRest(rest: List<AppInfo>, grid: LargeFolders.Grid, cell: Dp) {
    val gap = cell / 14
    val mini = (cell - gap * 3) / 2
    Column(
        verticalArrangement = Arrangement.spacedBy(gap),
        modifier = Modifier.size(cell).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).padding(gap),
    ) {
        for (row in 0..1) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (col in 0..1) {
                    val index = row * 2 + col
                    when {
                        index < grid.restIcons -> AppIconImage(rest[index], mini)
                        index == grid.restIcons && grid.restMore > 0 -> Box(Modifier.size(mini), contentAlignment = Alignment.Center) {
                            Text(
                                "+${grid.restMore}",
                                color = Color.White,
                                fontSize = (mini.value * 0.42f).coerceAtLeast(7f).sp,
                                fontFamily = LocalLauncherTheme.current.captionFamily,
                                maxLines = 1,
                            )
                        }
                        else -> Box(Modifier.size(mini))
                    }
                }
            }
        }
    }
}

/** Icon of [app] while dragged: a folder shows its preview ([FolderIcon]), an app its icon. */
@Composable
fun DraggedIcon(app: AppInfo, size: Dp, appsByKey: Map<ComponentKey, AppInfo>) {
    if (HomeFolders.isFolder(app.key)) {
        FolderIcon(HomeFolders.decode(app.className).apps.mapNotNull { appsByKey[it] }, size)
    } else {
        AppIconImage(app, size)
    }
}

/**
 * Open folder (T-79): its name (tap to rename) and its apps over a veil; a tap on the veil or
 * Back closes it. Tap launches an app. Long press then drag takes the app out of the folder over
 * the whole home screen ([DragSource.Folder]: onto a page, into the dock, onto another app or
 * folder); the folder closes as soon as the app moves ([onDismiss]). A long press released
 * without moving offers "Retirer du dossier" (also a TalkBack action).
 */
@Composable
fun FolderOverlay(
    folderId: Long,
    name: String,
    apps: List<AppInfo>,
    onLaunch: (AppInfo) -> Unit,
    onRename: (String) -> Unit,
    onRemoveApp: (AppInfo) -> Unit,
    onDismiss: () -> Unit,
    /** DO2 (T-113): the folder takes the whole screen over an almost black veil. */
    fullScreen: Boolean = false,
) {
    var renaming by remember { mutableStateOf(false) }
    BackHandler(onBack = onDismiss)
    // Opening animation (T-105, UI audit P2-2): the veil fades in, the card grows from 88 %.
    val appear = remember(folderId) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(folderId) { appear.animateTo(1f, androidx.compose.animation.core.tween(com.phasma.launcher.core.theme.Motion.MEDIUM)) }
    val folderContent: @Composable (Modifier) -> Unit = { columnModifier ->
        Column(modifier = columnModifier) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = RENAME_LABEL) { renaming = true },
            ) {
                Text(
                    name,
                    color = Color.White,
                    fontSize = if (fullScreen) 34.sp else 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    // Dot font (T-106): the folder's name as a dotted heading.
                    style = LocalLauncherTheme.current.displayStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconButton(onClick = { renaming = true }) {
                    Icon(Icons.Filled.Edit, contentDescription = RENAME_LABEL, tint = Color.White)
                }
            }
            if (apps.isEmpty()) {
                Text(
                    "Les apps de ce dossier sont désactivées pour le moment.",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = if (fullScreen) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth().heightIn(max = 420.dp),
            ) {
                itemsIndexed(apps, key = { _, it -> "${it.packageName}/${it.className}" }) { index, app ->
                    FolderAppItem(
                        app = app,
                        index = index,
                        folderId = folderId,
                        onClick = { onLaunch(app) },
                        onRemove = { onRemoveApp(app) },
                    )
                }
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(Color.Black.copy(alpha = (if (fullScreen) FULL_SCREEN_VEIL else 0.55f) * appear.value)) }
            .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) }
            .semantics { onClick(label = "Fermer le dossier") { onDismiss(); true } },
        contentAlignment = Alignment.Center,
    ) {
        if (fullScreen) {
            // DO2: no card; the name and the apps over the whole screen, rising a little as they appear.
            // A tap between the apps closes it, as a tap on the veil does.
            folderContent(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(horizontal = 24.dp, vertical = 32.dp)
                    .graphicsLayer {
                        alpha = appear.value
                        translationY = (1f - appear.value) * 24.dp.toPx()
                    },
            )
            return@Box
        }
        // A tap on the card itself does not close the folder.
        LauncherSurface(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .graphicsLayer {
                    val v = appear.value
                    alpha = v
                    scaleX = 0.88f + 0.12f * v
                    scaleY = 0.88f + 0.12f * v
                }
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            folderContent(Modifier.padding(16.dp))
        }
    }
    if (renaming) {
        FolderNameDialog(
            initial = name,
            onConfirm = {
                renaming = false
                onRename(it)
            },
            onDismiss = { renaming = false },
        )
    }
}

@Composable
private fun FolderAppItem(app: AppInfo, index: Int, folderId: Long, onClick: () -> Unit, onRemove: () -> Unit) {
    val dragController = LocalAppDrag.current
    var showMenu by remember { mutableStateOf(false) }
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentApp by rememberUpdatedState(app)
    val currentOnClick by rememberUpdatedState(onClick)
    val source = DragSource.Folder(folderId)
    val dragged = dragController != null && dragController.isDraggingFrom(source) && dragController.drag?.app?.key == app.key
    Box(modifier = Modifier.motionEnter(index).motionPress().fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp)
                .onGloballyPositioned { coordinates = it }
                .pointerInput(folderId) {
                    detectTapGestures(
                        onTap = { currentOnClick() },
                        onLongPress = { local ->
                            val at = coordinates
                            if (dragController != null && at != null && at.isAttached) {
                                dragController.start(currentApp, source, at.localToRoot(local)) { showMenu = true }
                            } else {
                                showMenu = true
                            }
                        },
                    )
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = app.label
                    onClick(label = "Ouvrir") { onClick(); true }
                    customActions = listOf(CustomAccessibilityAction(REMOVE_FROM_FOLDER_LABEL) { onRemove(); true })
                }
                .graphicsLayer { alpha = if (dragged) 0.3f else 1f },
        ) {
            AppIconImage(app, 48.dp)
            Text(
                app.label,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            DropdownMenuItem(text = { Text(REMOVE_FROM_FOLDER_LABEL) }, onClick = { showMenu = false; onRemove() })
        }
    }
}

@Composable
private fun FolderNameDialog(initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(RENAME_LABEL) },
        text = {
            TextField(
                value = text,
                onValueChange = { text = it.take(HomeFolders.MAX_NAME) },
                singleLine = true,
                label = { Text("Nom") },
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text("Renommer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

private const val RENAME_LABEL = "Renommer le dossier"
const val REMOVE_FROM_FOLDER_LABEL = "Retirer du dossier"

/** Veil of a full-screen folder (DO2): the wallpaper almost gone. */
private const val FULL_SCREEN_VEIL = 0.92f
