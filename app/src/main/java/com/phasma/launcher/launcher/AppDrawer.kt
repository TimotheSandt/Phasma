package com.phasma.launcher.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phasma.launcher.R
import com.phasma.launcher.launcher.categories.AppDrawerFilter
import com.phasma.launcher.launcher.categories.CHANGE_CATEGORY_LABEL
import com.phasma.launcher.launcher.categories.CategoryChipsRow
import com.phasma.launcher.launcher.categories.ChangeCategoryDialog
import com.phasma.launcher.launcher.categories.DrawerCategories

/**
 * Full-screen app drawer with search, sorted by label.
 * Shown full screen by a swipe up from anywhere on the home screen, dock included (Q-21; it
 * was also the last page of the pager until the v0.4 fixes). With [onAddToHome] / [onAddToDock],
 * a long press on an app (or the TalkBack action) offers "Ajouter à l'accueil" / "Ajouter au dock" (T-05).
 * With [categories] (T-70), a row of category chips filters the list ("Toutes" by default) and the
 * long press also offers "Changer de catégorie"; the alphabetical order and the search stay.
 */
@Composable
fun AppDrawer(
    apps: List<AppInfo>,
    onAppClick: (AppInfo) -> Unit,
    modifier: Modifier = Modifier,
    onAddToHome: ((AppInfo) -> Unit)? = null,
    onAddToDock: ((AppInfo) -> Unit)? = null,
    categories: DrawerCategories? = null,
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<Long?>(null) }
    // A deleted category falls back to "Toutes".
    val selected = selectedCategory?.takeIf { id -> categories?.categories?.any { it.id == id } == true }
    val assignment = categories?.assignment.orEmpty()
    val filteredApps = remember(apps, searchQuery, selected, assignment) {
        AppDrawerFilter.filter(apps, searchQuery, selected, assignment, AppInfo::label, AppInfo::packageName)
    }
    var changingCategoryOf by remember { mutableStateOf<AppInfo?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        TextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text(stringResource(R.string.search_apps)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            singleLine = true,
        )

        if (categories != null && categories.categories.isNotEmpty()) {
            val counts = remember(apps, assignment) { AppDrawerFilter.counts(apps, assignment, AppInfo::packageName) }
            CategoryChipsRow(
                categories = categories.categories,
                counts = counts,
                totalCount = apps.size,
                selected = selected,
                onSelect = { selectedCategory = it },
                onAdd = categories.onAdd,
                onRename = categories.onRename,
                onDelete = categories.onDelete,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp)
        ) {
            // One item per launcher activity: an app may have several, so the package is not a key.
            items(filteredApps, key = { "${it.packageName}/${it.className}" }) { app ->
                AppGridItem(
                    app = app,
                    onClick = { onAppClick(app) },
                    onAddToHome = onAddToHome?.let { add -> { add(app) } },
                    onAddToDock = onAddToDock?.let { add -> { add(app) } },
                    onChangeCategory = categories?.let { { changingCategoryOf = app } },
                )
            }
        }
    }

    val changing = changingCategoryOf
    if (categories != null && changing != null) {
        ChangeCategoryDialog(
            appLabel = changing.label,
            categories = categories.categories,
            current = assignment[changing.packageName]?.categoryId,
            corrected = changing.packageName in categories.correctedPackages,
            onChoose = { id ->
                changingCategoryOf = null
                categories.onSetCategory(changing, id)
            },
            onDismiss = { changingCategoryOf = null },
        )
    }
}

/**
 * Single app item of the drawer: icon (48 dp) above a truncated label.
 * With [onAddToHome], [onAddToDock] or [onChangeCategory], a long press opens a menu with
 * "Ajouter à l'accueil" / "Ajouter au dock" / "Changer de catégorie" (also TalkBack actions).
 */
@Composable
fun AppGridItem(
    app: AppInfo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onAddToHome: (() -> Unit)? = null,
    onAddToDock: (() -> Unit)? = null,
    onChangeCategory: (() -> Unit)? = null,
) {
    val iconBitmap = app.icon
    val hasMenu = onAddToHome != null || onAddToDock != null || onChangeCategory != null
    var showMenu by remember { mutableStateOf(false) }
    val currentOnClick by rememberUpdatedState(onClick)

    val gestures = if (!hasMenu) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
            .pointerInput(Unit) {
                detectTapGestures(onTap = { currentOnClick() }, onLongPress = { showMenu = true })
            }
            // Same actions for TalkBack, which cannot perform the raw gestures.
            .semantics(mergeDescendants = true) {
                onClick(label = "Ouvrir") { onClick(); true }
                onLongClick(label = "Actions de l'app") { showMenu = true; true }
                customActions = listOfNotNull(
                    onAddToHome?.let { add -> CustomAccessibilityAction(ADD_TO_HOME_LABEL) { add(); true } },
                    onAddToDock?.let { add -> CustomAccessibilityAction(ADD_TO_DOCK_LABEL) { add(); true } },
                    onChangeCategory?.let { change -> CustomAccessibilityAction(CHANGE_CATEGORY_LABEL) { change(); true } },
                )
            }
    }

    // The whole cell, icon and name centred in it (T-77: they were stuck to the left of their cell).
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
                .then(gestures),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = app.label,
                    modifier = Modifier.size(48.dp),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color.Gray, shape = RoundedCornerShape(8.dp))
                )
            }

            Text(
                text = app.label,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (hasMenu) {
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                if (onAddToHome != null) {
                    DropdownMenuItem(
                        text = { Text(ADD_TO_HOME_LABEL) },
                        onClick = {
                            showMenu = false
                            onAddToHome()
                        },
                    )
                }
                if (onAddToDock != null) {
                    DropdownMenuItem(
                        text = { Text(ADD_TO_DOCK_LABEL) },
                        onClick = {
                            showMenu = false
                            onAddToDock()
                        },
                    )
                }
                if (onChangeCategory != null) {
                    DropdownMenuItem(
                        text = { Text(CHANGE_CATEGORY_LABEL) },
                        onClick = {
                            showMenu = false
                            onChangeCategory()
                        },
                    )
                }
            }
        }
    }
}

private const val ADD_TO_HOME_LABEL = "Ajouter à l'accueil"
private const val ADD_TO_DOCK_LABEL = "Ajouter au dock"
