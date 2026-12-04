package com.phasma.launcher.launcher

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.heading
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.phasma.launcher.launcher.categories.AppIconImage
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.text.input.ImeAction
import com.phasma.launcher.core.theme.motionEnter
import com.phasma.launcher.core.theme.motionPress
import com.phasma.launcher.core.theme.OnWallpaper
import com.phasma.launcher.core.theme.PhasmaIcons
import com.phasma.launcher.core.theme.Radius
import com.phasma.launcher.core.theme.Spacing
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.launcher.categories.AppDrawerFilter
import com.phasma.launcher.launcher.categories.CHANGE_CATEGORY_LABEL
import com.phasma.launcher.launcher.categories.CategoryOverview
import com.phasma.launcher.launcher.categories.ChangeCategoryDialog
import com.phasma.launcher.launcher.categories.DrawerCategories

/** What the drawer shows when no search is typed (T-77). */
enum class DrawerView {
    /** One tile per category with a preview of its apps; a tap opens the category. */
    CATEGORIES,

    /** Every app, sorted by label. */
    LIST,
}

/** What the drawer shows (T-77): the tiles, the apps of one category, or a flat list. Pure, unit tested. */
internal object DrawerMode {

    /** [overview]: the tiles; else the apps of [categoryId], or every app (filtered by the search) when null. */
    data class Shown(val overview: Boolean, val categoryId: Long?)

    /**
     * [openCategoryId] is the category opened, if it still exists. A search, the full list or the
     * lack of categories always shows the flat list.
     */
    fun of(hasCategories: Boolean, view: DrawerView, searching: Boolean, openCategoryId: Long?): Shown {
        val inCategories = hasCategories && view == DrawerView.CATEGORIES && !searching
        return Shown(overview = inCategories && openCategoryId == null, categoryId = openCategoryId.takeIf { inCategories })
    }

    /** What Back does in the drawer, one level at a time (Timothe's feedback of 2026-12-02). */
    enum class Back {
        /** Empties the search field. */
        CLEAR_SEARCH,

        /** From the apps of a category to the tiles. */
        CLOSE_CATEGORY,

        /** From the full list to the tiles. */
        SHOW_CATEGORIES,

        /** Closes the drawer. */
        CLOSE_DRAWER,
    }

    /** Back for a drawer showing [view], [openCategoryId] (null = none) and a search when [searching]. */
    fun back(hasCategories: Boolean, view: DrawerView, searching: Boolean, openCategoryId: Long?): Back = when {
        searching -> Back.CLEAR_SEARCH
        view == DrawerView.CATEGORIES && openCategoryId != null -> Back.CLOSE_CATEGORY
        hasCategories && view == DrawerView.LIST -> Back.SHOW_CATEGORIES
        else -> Back.CLOSE_DRAWER
    }
}

/** What the drawer shows (T-77), hoisted so that a drag held against an edge can go back up (T-78). */
@Stable
class DrawerNavigation {
    var view by mutableStateOf(DrawerView.CATEGORIES)

    /** Category shown in [DrawerView.CATEGORIES], null = the tiles. */
    var openCategoryId by mutableStateOf<Long?>(null)

    /** One level up: from a category to the tiles; false when already at the top. */
    fun up(): Boolean {
        if (view != DrawerView.CATEGORIES || openCategoryId == null) return false
        openCategoryId = null
        return true
    }

    companion object {
        /** Keeps the view and the open category across a rotation or the death of the process. */
        val saver: Saver<DrawerNavigation, Any> = listSaver<DrawerNavigation, Any>(
            save = { save(it.view, it.openCategoryId) },
            restore = { saved ->
                val (view, category) = restore(saved)
                DrawerNavigation().apply {
                    this.view = view
                    openCategoryId = category
                }
            },
        )

        /** The saved form of a view and an open category (Bundle-safe: a name and a Long). Pure, unit tested. */
        internal fun save(view: DrawerView, openCategoryId: Long?): List<Any> = listOf(view.name, openCategoryId ?: NO_CATEGORY)

        /** Back from [save]; anything unreadable gives the tiles. */
        internal fun restore(saved: List<Any>): Pair<DrawerView, Long?> {
            val view = DrawerView.entries.firstOrNull { it.name == saved.getOrNull(0) } ?: return DrawerView.CATEGORIES to null
            return view to (saved.getOrNull(1) as? Long)?.takeIf { it != NO_CATEGORY }
        }

        private const val NO_CATEGORY = -1L
    }
}

/** The drawer's [DrawerNavigation], saved like the rest of the screen state. */
@Composable
fun rememberDrawerNavigation(): DrawerNavigation = rememberSaveable(saver = DrawerNavigation.saver) { DrawerNavigation() }

/**
 * Full-screen app drawer with search (T-77, Timothe's feedback of 2026-12-02).
 * Shown full screen by a swipe up from anywhere on the home screen, dock included (Q-21).
 * With [categories] (T-70) it opens on the overview ([CategoryOverview]): one square tile per
 * category with a preview of its apps; a tap on a tile shows the apps of that category (Back or
 * the arrow returns to the tiles). The button at the top switches to the full list, sorted by
 * label, and back. A search always lists the matching apps of every category.
 * A long press on an app then a drag moves it (T-78, [AppDragController]): onto a category tile
 * (its category changes), or held against an edge, out of the category, then out of the drawer
 * onto home. Released without moving, it opens "Changer de catégorie". "Ajouter à l'accueil" /
 * "Ajouter au dock" ([onAddToHome] / [onAddToDock]) stay only as TalkBack actions.
 */
@Composable
fun AppDrawer(
    apps: List<AppInfo>,
    onAppClick: (AppInfo) -> Unit,
    modifier: Modifier = Modifier,
    onAddToHome: ((AppInfo) -> Unit)? = null,
    onAddToDock: ((AppInfo) -> Unit)? = null,
    categories: DrawerCategories? = null,
    navigation: DrawerNavigation = rememberDrawerNavigation(),
    onClose: (() -> Unit)? = null,
    layout: DrawerLayout = DrawerLayout.DEFAULT,
) {
    var searchQuery by remember { mutableStateOf("") }
    // T-113 (TI2): the A to Z list has no tiles; the categories still serve "Changer de catégorie".
    val alphabet = layout == DrawerLayout.ALPHABET
    val view = navigation.view
    val openCategoryId = navigation.openCategoryId
    val dragController = LocalAppDrag.current
    val assignment = categories?.assignment.orEmpty()
    val hasCategories = !alphabet && categories != null && categories.categories.isNotEmpty()
    val searching = searchQuery.isNotBlank()
    // A deleted category closes.
    val openCategory = openCategoryId?.let { id -> categories?.categories?.firstOrNull { it.id == id } }
    val mode = DrawerMode.of(hasCategories, view, searching, openCategory?.id)
    val showOverview = mode.overview
    val categoryFilter = mode.categoryId
    // Back goes up one level: search, category, full list, then out of the drawer ([onClose]).
    BackHandler(enabled = onClose != null || searching || categoryFilter != null || (hasCategories && view == DrawerView.LIST)) {
        when (DrawerMode.back(hasCategories, view, searching, categoryFilter)) {
            DrawerMode.Back.CLEAR_SEARCH -> searchQuery = ""
            DrawerMode.Back.CLOSE_CATEGORY -> navigation.openCategoryId = null
            DrawerMode.Back.SHOW_CATEGORIES -> navigation.view = DrawerView.CATEGORIES
            DrawerMode.Back.CLOSE_DRAWER -> onClose?.invoke()
        }
    }
    // T-78: a drop on a tile corrects the category, as "Changer de catégorie" does.
    val onSetCategory = categories?.onSetCategory
    SideEffect { dragController?.onCategoryDrop = onSetCategory?.let { set -> { app, id -> set(app, id) } } }
    DisposableEffect(dragController) { onDispose { dragController?.onCategoryDrop = null } }
    var changingCategoryOf by remember { mutableStateOf<AppInfo?>(null) }

    val theme = LocalLauncherTheme.current
    // T-113 (TI3): the keyboard opens with the drawer.
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    if (layout == DrawerLayout.SEARCH) {
        LaunchedEffect(Unit) {
            searchFocus.requestFocus()
            keyboard?.show()
        }
    }
    val searchBar: @Composable (Modifier) -> Unit = { barModifier ->
            Row(
                modifier = barModifier.fillMaxWidth().padding(start = Spacing.l, end = Spacing.s, top = Spacing.m, bottom = Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Search pill (UI audit P1-8).
                TextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.search_apps)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = if (searching) ({
                        IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Filled.Clear, contentDescription = "Effacer la recherche") }
                    }) else null,
                    shape = RoundedCornerShape(Radius.xl),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.White.copy(alpha = 0.18f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.12f),
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedPlaceholderColor = Color.White.copy(alpha = OnWallpaper.TERTIARY),
                        unfocusedPlaceholderColor = Color.White.copy(alpha = OnWallpaper.TERTIARY),
                        focusedLeadingIconColor = Color.White.copy(alpha = OnWallpaper.SECONDARY),
                        unfocusedLeadingIconColor = Color.White.copy(alpha = OnWallpaper.SECONDARY),
                        focusedTrailingIconColor = Color.White,
                        unfocusedTrailingIconColor = Color.White,
                        cursorColor = theme.accent,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    // "Rechercher" on the keyboard opens the first app found.
                    keyboardActions = KeyboardActions(onSearch = {
                        AppDrawerFilter.filter(apps, searchQuery, null, assignment, AppInfo::label, AppInfo::packageName).firstOrNull()?.let(onAppClick)
                    }),
                    modifier = Modifier.weight(1f).focusRequester(searchFocus),
                    singleLine = true,
                )
                if (hasCategories) {
                    val toList = view == DrawerView.CATEGORIES
                    IconButton(
                        onClick = {
                            navigation.view = if (toList) DrawerView.LIST else DrawerView.CATEGORIES
                            navigation.openCategoryId = null
                        },
                        modifier = Modifier.padding(start = Spacing.xs),
                    ) {
                        Icon(
                            if (toList) Icons.AutoMirrored.Filled.List else PhasmaIcons.Apps,
                            contentDescription = if (toList) "Liste complète" else "Catégories",
                            tint = theme.contentColor,
                        )
                    }
                }
            }
    }
    // Edge to edge: under the status bar, above the navigation bar and the keyboard (UI audit P1-7).
    Column(modifier = modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).imePadding()) {
        // Handle: the drawer closes with a swipe down.
        Box(
            Modifier
                .padding(top = Spacing.s)
                .align(Alignment.CenterHorizontally)
                .size(width = 32.dp, height = 4.dp)
                .background(Color.White.copy(alpha = 0.4f), RoundedCornerShape(50)),
        )
        if (!alphabet) searchBar(Modifier)

        if (showOverview && categories != null) {
            val appsByCategory = remember(apps, assignment) {
                AppDrawerFilter.byCategory(apps, assignment, AppInfo::packageName)
            }
            CategoryOverview(
                categories = categories.categories,
                appsByCategory = appsByCategory,
                onOpen = { navigation.openCategoryId = it.id },
                onAdd = categories.onAdd,
                onRename = categories.onRename,
                onDelete = categories.onDelete,
                // T-78: tiles are drop targets for a dragged app.
                onTilePositioned = dragController?.let { controller ->
                    { id, bounds -> if (bounds == null) controller.categoryTiles.remove(id) else controller.categoryTiles[id] = bounds }
                },
                highlighted = dragController?.hoveredCategory,
                // T-85: the large apps of a tile launch, or are dragged like any app.
                onAppClick = onAppClick,
                onChangeCategory = { changingCategoryOf = it },
            )
        } else {
            if (categoryFilter != null && openCategory != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { navigation.openCategoryId = null }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour aux catégories", tint = LocalLauncherTheme.current.contentColor)
                    }
                    Text(openCategory.name, color = LocalLauncherTheme.current.contentColor, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            val filteredApps = remember(apps, searchQuery, categoryFilter, assignment) {
                AppDrawerFilter.filter(apps, searchQuery, categoryFilter, assignment, AppInfo::label, AppInfo::packageName)
            }
            if (alphabet) {
                AlphabetList(
                    apps = filteredApps,
                    modifier = Modifier.weight(1f),
                    onAppClick = onAppClick,
                    onAddToHome = onAddToHome,
                    onAddToDock = onAddToDock,
                    onChangeCategory = categories?.let { { app -> changingCategoryOf = app } },
                    emptyMessage = if (searching) "Aucune app pour « ${searchQuery.trim()} »" else null,
                )
                // The search at the bottom, under the thumb (TI2).
                searchBar(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
            }
            if (filteredApps.isEmpty() && searching && !alphabet) {
                // Nothing found (UI audit P2-6).
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = 48.dp)) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.4f), modifier = Modifier.size(48.dp))
                    Text(
                        "Aucune app pour « ${searchQuery.trim()} »",
                        color = Color.White.copy(alpha = OnWallpaper.SECONDARY),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = Spacing.m, start = Spacing.xl, end = Spacing.xl),
                    )
                }
            }
            if (!alphabet) LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                contentPadding = WindowInsets.navigationBars.asPaddingValues(),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp)
            ) {
                // One item per launcher activity: an app may have several, so the package is not a key.
                itemsIndexed(filteredApps, key = { _, it -> "${it.packageName}/${it.className}" }) { index, app ->
                    AppGridItem(
                        app = app,
                        onClick = { onAppClick(app) },
                        onAddToHome = onAddToHome?.let { add -> { add(app) } },
                        onAddToDock = onAddToDock?.let { add -> { add(app) } },
                        onChangeCategory = categories?.let { { changingCategoryOf = app } },
                        enterIndex = index,
                    )
                }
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
 * Single app item of the drawer: icon (48 dp) above a truncated label, centred in its cell.
 * Long press then drag moves it over the home screen (T-78, [LocalAppDrag]); released without
 * moving, it opens "Changer de catégorie" ([onChangeCategory]). [onAddToHome] / [onAddToDock]
 * are TalkBack actions only (the buttons were removed, Timothe's feedback of 2026-12-02).
 */
@Composable
fun AppGridItem(
    app: AppInfo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onAddToHome: (() -> Unit)? = null,
    onAddToDock: (() -> Unit)? = null,
    onChangeCategory: (() -> Unit)? = null,
    /** A row of the A to Z list (T-113, TI2): the icon then the name, left-aligned. */
    row: Boolean = false,
    /** Place in the entrance wave (T-116). */
    enterIndex: Int = 0,
) {
    val dragController = LocalAppDrag.current
    val canHold = dragController != null || onChangeCategory != null
    var showMenu by remember { mutableStateOf(false) }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentApp by rememberUpdatedState(app)
    val hasCategoryMenu by rememberUpdatedState(onChangeCategory != null)
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val dragged = dragController != null && dragController.isDraggingFrom(DragSource.Drawer) && dragController.drag?.app?.key == app.key

    val gestures = if (!canHold) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
            .onGloballyPositioned { coordinates = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { currentOnClick() },
                    onLongPress = { local ->
                        val at = coordinates
                        if (dragController != null && at != null && at.isAttached) {
                            dragController.start(currentApp, DragSource.Drawer, at.localToRoot(local)) {
                                if (hasCategoryMenu) showMenu = true
                            }
                        } else {
                            showMenu = true
                        }
                    },
                )
            }
            // Same actions for TalkBack, which cannot drag.
            .semantics(mergeDescendants = true) {
                onClick(label = "Ouvrir") { onClick(); true }
                if (onChangeCategory != null) onLongClick(label = "Actions de l'app") { showMenu = true; true }
                customActions = listOfNotNull(
                    onAddToHome?.let { add -> CustomAccessibilityAction(ADD_TO_HOME_LABEL) { add(); true } },
                    onAddToDock?.let { add -> CustomAccessibilityAction(ADD_TO_DOCK_LABEL) { add(); true } },
                    onChangeCategory?.let { change -> CustomAccessibilityAction(CHANGE_CATEGORY_LABEL) { change(); true } },
                )
            }
    }

    // The whole cell, icon and name centred in it (T-77: they were stuck to the left of their cell).
    Box(
        modifier = modifier.motionEnter(enterIndex).motionPress().fillMaxWidth(),
        contentAlignment = if (row) Alignment.CenterStart else Alignment.TopCenter,
    ) {
        if (row) Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .then(gestures)
                .padding(horizontal = Spacing.l, vertical = Spacing.xs)
                .graphicsLayer { alpha = if (dragged) 0.3f else 1f },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconImage(app, 40.dp)
            Text(
                text = app.label,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = Color.White,
                modifier = Modifier.padding(start = Spacing.l),
            )
        } else Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
                .then(gestures)
                .graphicsLayer { alpha = if (dragged) 0.3f else 1f },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // No description: the name below is read (UI audit P1-12). Monochrome in "Matrice" (T-107).
            AppIconImage(app, 48.dp)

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
        if (onChangeCategory != null) {
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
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

private const val ADD_TO_HOME_LABEL = "Ajouter à l'accueil"
private const val ADD_TO_DOCK_LABEL = "Ajouter au dock"

/**
 * Every app from A to Z with a letter index on the right (T-113, TI2): a tap or a slide on the
 * index jumps to the letter. Rows are [AppGridItem] rows: same gestures as the grid.
 */
@Composable
private fun AlphabetList(
    apps: List<AppInfo>,
    modifier: Modifier,
    onAppClick: (AppInfo) -> Unit,
    onAddToHome: ((AppInfo) -> Unit)?,
    onAddToDock: ((AppInfo) -> Unit)?,
    onChangeCategory: ((AppInfo) -> Unit)?,
    emptyMessage: String?,
) {
    val sorted = remember(apps) { AlphabetIndex.sorted(apps, AppInfo::label) }
    val sections = remember(sorted) { AlphabetIndex.sections(sorted.map(AppInfo::label)) }
    // Position of each section's header in the list: a header before each first app.
    val headerIndex = remember(sections) { sections.mapIndexed { n, section -> section.firstIndex + n } }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val contentColor = LocalLauncherTheme.current.contentColor
    Box(modifier.fillMaxWidth()) {
        if (sorted.isEmpty() && emptyMessage != null) {
            Text(
                emptyMessage,
                color = Color.White.copy(alpha = OnWallpaper.SECONDARY),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 48.dp, start = Spacing.xl, end = Spacing.xl),
            )
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(end = INDEX_WIDTH)) {
            sections.forEachIndexed { n, section ->
                val end = sections.getOrNull(n + 1)?.firstIndex ?: sorted.size
                item(key = "header-${section.letter}") {
                    Text(
                        section.letter,
                        color = LocalLauncherTheme.current.accent,
                        style = LocalLauncherTheme.current.displayStyle,
                        fontSize = 20.sp,
                        modifier = Modifier
                            .padding(start = Spacing.l, top = Spacing.m, bottom = Spacing.xs)
                            .semantics { heading() },
                    )
                }
                items(sorted.subList(section.firstIndex, end), key = { "${it.packageName}/${it.className}" }) { app ->
                    AppGridItem(
                        app = app,
                        onClick = { onAppClick(app) },
                        onAddToHome = onAddToHome?.let { add -> { add(app) } },
                        onAddToDock = onAddToDock?.let { add -> { add(app) } },
                        onChangeCategory = onChangeCategory?.let { change -> { change(app) } },
                        row = true,
                    )
                }
            }
        }
        if (sections.size > 1) {
            var stripHeight by remember { mutableStateOf(1) }
            // One jump at a time (review #118): a new letter cancels the jump still running, the same letter does nothing.
            val jump = remember { arrayOfNulls<Job>(1) }
            var lastSection by remember { mutableStateOf(-1) }
            fun jumpTo(y: Float) {
                val n = AlphabetIndex.sectionAt(y / stripHeight, sections.size)
                if (n < 0 || (n == lastSection && jump[0]?.isActive == true)) return
                lastSection = n
                jump[0]?.cancel()
                jump[0] = scope.launch { listState.scrollToItem(headerIndex[n]) }
            }
            Column(
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(INDEX_WIDTH)
                    .fillMaxHeight()
                    .padding(vertical = Spacing.s)
                    .onSizeChanged { stripHeight = it.height.coerceAtLeast(1) }
                    .pointerInput(sections) {
                        detectVerticalDragGestures(
                            onDragStart = { jumpTo(it.y) },
                            onVerticalDrag = { change, _ -> jumpTo(change.position.y) },
                        )
                    },
            ) {
                sections.forEachIndexed { n, section ->
                    Text(
                        section.letter,
                        color = contentColor.copy(alpha = OnWallpaper.SECONDARY),
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClickLabel = "Aller à la lettre ${section.letter}") { scope.launch { listState.scrollToItem(headerIndex[n]) } },
                    )
                }
            }
        }
    }
}

/** Width of the letter index of the A to Z list. */
private val INDEX_WIDTH = 28.dp
