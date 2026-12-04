package com.phasma.launcher.widgets

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHostView
import android.content.Context
import android.view.MotionEvent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.os.Build
import android.util.Log
import android.widget.RemoteViews
import android.widget.Toast
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.platform.LocalContext
import com.phasma.launcher.core.data.entity.FavoriteWidgetEntity
import com.phasma.launcher.widgets.favorites.AddToFavoritesDialog
import com.phasma.launcher.widgets.favorites.FavoriteGroups
import com.phasma.launcher.widgets.favorites.FavoriteKind
import com.phasma.launcher.widgets.favorites.FavoriteTemplate
import com.phasma.launcher.widgets.favorites.FavoriteTemplates
import com.phasma.launcher.widgets.favorites.FavoritesTab
import com.phasma.launcher.widgets.favorites.FavoritesTabActions
import com.phasma.launcher.widgets.favorites.JsonWidgetChoice
import com.phasma.launcher.widgets.favorites.WidgetFavoritesViewModel
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.theme.LauncherStyle
import com.phasma.launcher.core.theme.LauncherThemeValues
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.core.theme.dotGrid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.launch
import java.util.concurrent.Executor

/** What the picker can do besides adding an Android widget (each null when the caller offers none). */
data class WidgetPickerActions(
    /** T-75: a widget of one's own, made from an API, without writing JSON. */
    val onCreateWidget: (() -> Unit)? = null,
    /** T-74: an official PHASMA widget, placed at once; the size is a favorite's stored one (T-73), else null. */
    val onChooseOfficial: ((OfficialWidgetKind, preferred: Pair<Int, Int>?) -> Unit)? = null,
    /** T-37: import a `.json` file. */
    val onImportJson: (() -> Unit)? = null,
    /** T-72: a copy of an imported JSON widget (template of kind JSON). */
    val onChooseJson: ((FavoriteTemplate) -> Unit)? = null,
    /** T-73: "Créer une page avec ce groupe". */
    val onCreatePageFromGroup: ((groupId: Long) -> Unit)? = null,
)

/**
 * PHASMA's own widget picker (T-31, Q-23; tabs T-72): a full-screen window with three tabs,
 * reached by a tap on the tab row or a swipe left / right ([WidgetPickerTab.visible]):
 * - « PHASMA »: the official widgets (T-74) and the imported JSON widgets, with the import and
 *   "Créer un widget" (T-75) actions;
 * - « Apps »: the apps that offer widgets, two per row in square tiles rounded by the launcher
 *   theme (T-71: `LocalLauncherTheme`); a tap on an app lists its widgets with their preview,
 *   name and size; a tap on a widget calls [onChoose]. Back (or "Retour") goes back to the apps;
 * - « Favoris »: the favorite groups (T-73, [FavoritesTab]).
 * The star of a widget adds it to a favorite group ([AddToFavoritesDialog]).
 */
@Composable
fun WidgetPickerDialog(
    onDismiss: () -> Unit,
    onChoose: (AppWidgetProviderInfo) -> Unit,
    actions: WidgetPickerActions = WidgetPickerActions(),
    viewModel: WidgetPickerViewModel = hiltViewModel(),
    favoritesViewModel: WidgetFavoritesViewModel = hiltViewModel(),
) {
    LaunchedEffect(viewModel) { viewModel.refresh() }
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val groups by favoritesViewModel.groups.collectAsStateWithLifecycle()
    val jsonWidgets by favoritesViewModel.jsonWidgets.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Its messages are shown by rememberAddSystemWidgetLauncher, which outlives this window.
    var favoriteCandidate by remember { mutableStateOf<FavoriteTemplate?>(null) }
    val onFavorite: (FavoriteTemplate) -> Unit = { favoriteCandidate = it }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            val tabs = WidgetPickerTab.visible
            val pagerState = rememberPagerState(pageCount = { tabs.size })
            val scope = rememberCoroutineScope()
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Ajouter un widget",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    TextButton(onClick = onDismiss) { Text("Fermer") }
                }
                TabRow(selectedTabIndex = pagerState.currentPage) {
                    tabs.forEachIndexed { index, tab ->
                        Tab(
                            selected = pagerState.currentPage == index,
                            onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                            text = { Text(tab.title) },
                        )
                    }
                }
                HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
                    when (tabs[page]) {
                        WidgetPickerTab.PHASMA -> PhasmaWidgetsTab(jsonWidgets, actions, onFavorite)
                        WidgetPickerTab.SYSTEM -> SystemWidgetsTab(catalog, viewModel, onChoose, onFavorite)
                        WidgetPickerTab.FAVORITES -> FavoritesTab(
                            groups = groups,
                            actions = FavoritesTabActions(
                                onAdd = { entry ->
                                    chooseFavorite(entry, catalog, onChoose, actions) {
                                        Toast.makeText(context, it, Toast.LENGTH_LONG).show()
                                    }
                                },
                                onCreateGroup = favoritesViewModel::createGroup,
                                onRename = favoritesViewModel::rename,
                                onDelete = favoritesViewModel::deleteGroup,
                                onMove = favoritesViewModel::moveWidget,
                                onRemove = favoritesViewModel::removeWidget,
                                onCreatePage = actions.onCreatePageFromGroup,
                            ),
                        )
                        // Not in WidgetPickerTab.visible (docs/GAPS.md): never composed.
                        WidgetPickerTab.EXTRA -> Unit
                    }
                }
            }
        }
        favoriteCandidate?.let { template ->
            AddToFavoritesDialog(
                label = template.label,
                groups = groups,
                onDismiss = { favoriteCandidate = null },
                onChoose = { groupId, newName ->
                    favoriteCandidate = null
                    favoritesViewModel.addToGroup(groupId, newName, template)
                },
            )
        }
    }
}

/** A tap on a favorite: the same path as a tap in the tab it comes from; [unavailable] says why not. */
private fun chooseFavorite(
    entry: FavoriteWidgetEntity,
    catalog: WidgetPickerCatalogData?,
    onChoose: (AppWidgetProviderInfo) -> Unit,
    actions: WidgetPickerActions,
    unavailable: (String) -> Unit,
) {
    when (FavoriteGroups.kindOf(entry)) {
        FavoriteKind.OFFICIAL -> {
            val kind = FavoriteGroups.officialKindOf(entry)
            val choose = actions.onChooseOfficial
            // At the size shown in the group (and used by its page), then smaller (revue #66).
            if (kind != null && choose != null) choose(kind, entry.width to entry.height) else unavailable("Widget inconnu de cette version")
        }
        FavoriteKind.SYSTEM -> {
            val info = catalog?.providers?.get(entry.ref)
            if (info != null) onChoose(info) else unavailable("Widget indisponible : l'app est-elle encore installée ?")
        }
        FavoriteKind.JSON -> {
            val text = entry.jsonText
            val choose = actions.onChooseJson
            if (text != null && choose != null) {
                choose(FavoriteTemplates.json(entry.ref, entry.label, text, entry.width, entry.height))
            } else {
                unavailable("Widget JSON indisponible")
            }
        }
        null -> unavailable("Widget inconnu de cette version")
    }
}

/**
 * « PHASMA » tab (T-72): like the « Apps » tab, square tiles two per row, one per category of
 * official widgets (T-74, T-90 to T-97) and one for the JSON widgets; a tile opens its list
 * (« Retour » or the back gesture goes back to the tiles). JSON widgets: import a file, create one
 * (T-75), or a copy of an imported one ([jsonWidgets], null while read).
 */
@Composable
private fun PhasmaWidgetsTab(
    jsonWidgets: List<JsonWidgetChoice>?,
    actions: WidgetPickerActions,
    onFavorite: (FavoriteTemplate) -> Unit,
) {
    var selectedSection by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val chooseOfficial = actions.onChooseOfficial
    val sections = PhasmaPickerSections.sections(officialAvailable = chooseOfficial != null, jsonCount = jsonWidgets?.size)
    val selected = sections.firstOrNull { it.key == selectedSection }
    BackHandler(enabled = selected != null) { selectedSection = null }

    Column(Modifier.fillMaxSize()) {
        if (selected != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { selectedSection = null }) { Text("Retour") }
                Text(
                    text = selected.label,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
            }
        }
        if (selected == null && chooseOfficial != null) {
            // T-105: search across every official widget, from the tiles.
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Rechercher un widget (météo, F1, pas…)") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp),
            )
        }
        when {
            selected == null && query.isNotBlank() && chooseOfficial != null -> {
                val found = PhasmaPickerSections.search(query)
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
                    if (found.isEmpty()) item(key = "none") { Text("Aucun widget pour « $query »", style = MaterialTheme.typography.bodyMedium) }
                    items(found, key = { "found-${it.id}" }) { kind ->
                        PickerRow(
                            title = kind.label,
                            lines = listOf(kind.category.label + " · " + kind.description),
                            onClick = { chooseOfficial(kind, null) },
                            onFavorite = { onFavorite(FavoriteTemplates.official(kind)) },
                        )
                    }
                }
            }
            selected == null -> SectionTiles(sections) { selectedSection = it.key }
            selected.category != null && chooseOfficial != null -> LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // T-115 (SW1): each widget with its live preview, at the size it takes on the home.
                items(OfficialWidgetKind.entries.filter { it.category == selected.category }, key = { "official-${it.id}" }) { kind ->
                    OfficialPreviewRow(
                        kind = kind,
                        tile = Modifier.pickerTile(LocalLauncherTheme.current, MaterialTheme.colorScheme),
                        onClick = { chooseOfficial(kind, null) },
                        onFavorite = { onFavorite(FavoriteTemplates.official(kind)) },
                    )
                }
            }
            else -> JsonWidgetsList(jsonWidgets, actions, onFavorite)
        }
    }
}

/** Category tiles of the « PHASMA » tab, two per row, as the app tiles of the « Apps » tab. */
@Composable
private fun SectionTiles(sections: List<PhasmaPickerSection>, onOpen: (PhasmaPickerSection) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(sections, key = { it.key }) { section ->
            Column(
                modifier = Modifier
                    .aspectRatio(1f)
                    .pickerTile(LocalLauncherTheme.current, MaterialTheme.colorScheme)
                    .clickable(role = Role.Button, onClickLabel = "Voir les widgets") { onOpen(section) }
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(section.symbol, fontSize = 40.sp, textAlign = TextAlign.Center)
                Text(
                    section.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
                section.count?.let { count ->
                    Text(
                        if (count == 1) "1 widget" else "$count widgets",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** The JSON widgets: import, create, and the imported ones (null while read). */
@Composable
private fun JsonWidgetsList(
    jsonWidgets: List<JsonWidgetChoice>?,
    actions: WidgetPickerActions,
    onFavorite: (FavoriteTemplate) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "json-actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                actions.onImportJson?.let { TextButton(onClick = it) { Text("Importer un fichier .json") } }
                actions.onCreateWidget?.let { TextButton(onClick = it) { Text("Créer un widget") } }
            }
        }
        when {
            jsonWidgets == null -> item(key = "json-loading") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            jsonWidgets.isEmpty() -> item(key = "json-empty") {
                Text("Aucun widget JSON importé.", style = MaterialTheme.typography.bodyMedium)
            }
            else -> items(jsonWidgets, key = { "json-${it.widgetId}" }) { choice ->
                val choose = actions.onChooseJson
                PickerRow(
                    title = choice.label,
                    lines = listOfNotNull(
                        choice.pageIndex?.let { "Déjà sur la page ${it + 1} : en ajouter un autre" },
                        "${choice.template.width} × ${choice.template.height}",
                    ),
                    onClick = choose?.let { { it(choice.template) } },
                    onFavorite = { onFavorite(choice.template) },
                )
            }
        }
    }
}

/** A full-width tile of the picker: a tap adds the widget ([onClick]), the star adds it to a favorite group. */
@Composable
private fun PickerRow(title: String, lines: List<String>, onClick: (() -> Unit)?, onFavorite: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .pickerTile(LocalLauncherTheme.current, colors)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = "Ajouter ce widget", onClick = onClick) else Modifier)
            .padding(start = 16.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
            lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
        }
        FavoriteStar(title, onFavorite)
    }
}

@Composable
private fun FavoriteStar(label: String, onFavorite: () -> Unit) {
    IconButton(onClick = onFavorite) {
        Icon(Icons.Filled.Star, contentDescription = "Ajouter $label aux favoris", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** « Apps » tab (T-72): the apps that offer widgets, then the widgets of the app chosen. */
@Composable
private fun SystemWidgetsTab(
    catalog: WidgetPickerCatalogData?,
    viewModel: WidgetPickerViewModel,
    onChoose: (AppWidgetProviderInfo) -> Unit,
    onFavorite: (FavoriteTemplate) -> Unit,
) {
    var selectedPackage by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = catalog?.apps?.firstOrNull { it.group.packageName == selectedPackage }
    BackHandler(enabled = selected != null) { selectedPackage = null }

    Column(Modifier.fillMaxSize()) {
        if (selected != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { selectedPackage = null }) { Text("Retour") }
                Text(
                    text = selected.group.appLabel,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
            }
        }
        when {
            catalog == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            catalog.apps.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Aucune app installée ne propose de widget.", textAlign = TextAlign.Center)
            }
            selected == null -> AppTiles(catalog.apps) { selectedPackage = it.group.packageName }
            else -> WidgetList(selected, catalog.providers, viewModel, onChoose, onFavorite)
        }
    }
}

/** Apps offering widgets, two per row in square tiles rounded by the launcher theme. */
@Composable
private fun AppTiles(apps: List<WidgetPickerApp>, onOpen: (WidgetPickerApp) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(apps, key = { it.group.packageName }) { app ->
            Column(
                modifier = Modifier
                    .aspectRatio(1f)
                    .pickerTile(LocalLauncherTheme.current, MaterialTheme.colorScheme)
                    .clickable(role = Role.Button, onClickLabel = "Voir les widgets") { onOpen(app) }
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                AppIcon(app.icon, Modifier.size(56.dp))
                Text(
                    app.group.appLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
                val count = app.group.widgets.size
                Text(
                    if (count == 1) "1 widget" else "$count widgets",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun WidgetList(
    app: WidgetPickerApp,
    providers: Map<String, AppWidgetProviderInfo>,
    viewModel: WidgetPickerViewModel,
    onChoose: (AppWidgetProviderInfo) -> Unit,
    onFavorite: (FavoriteTemplate) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(app.group.widgets, key = { it.provider }) { widget ->
            val info = providers[widget.provider] ?: return@items
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pickerTile(LocalLauncherTheme.current, MaterialTheme.colorScheme)
                    .clickable(role = Role.Button, onClickLabel = "Ajouter ce widget") { onChoose(info) }
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                WidgetPreview(info, app.icon, viewModel)
                Text(
                    widget.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        WidgetPickerCatalog.sizeLabel(widget),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FavoriteStar(widget.label) {
                        onFavorite(FavoriteTemplates.system(widget.provider, app.group.appLabel, widget.label, WidgetPickerCatalog.cells(widget)))
                    }
                }
            }
        }
    }
}

/** Preview of [info]: static image, else Android 12 preview layout, else the app icon ([WidgetPickerCatalog.previewSource]). */
@Composable
private fun WidgetPreview(info: AppWidgetProviderInfo, appIcon: ImageBitmap?, viewModel: WidgetPickerViewModel) {
    val previewLayout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) info.previewLayout else 0
    // Keyed by provider: AppWidgetProviderInfo has no equals, and each refresh() makes new ones.
    val providerId = info.provider.flattenToString()
    var image by remember(providerId) { mutableStateOf<ImageBitmap?>(null) }
    var imagePending by remember(providerId) { mutableStateOf(info.previewImage != 0) }
    LaunchedEffect(providerId) {
        image = viewModel.previewImage(info)
        imagePending = false
    }
    val source = WidgetPickerCatalog.previewSource(
        hasImage = image != null,
        hasLayout = previewLayout != 0,
        imagePending = imagePending,
    )
    Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
        when (source) {
            PreviewSource.IMAGE -> Image(
                bitmap = checkNotNull(image),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            PreviewSource.LAYOUT ->
                AndroidView(
                    factory = { ctx ->
                        PreviewHostView(ctx).apply {
                            // Preview only: no appWidgetId is allocated or bound.
                            setAppWidget(AppWidgetManager.INVALID_APPWIDGET_ID, info)
                            // Inflation and image loading off the main thread; the result is
                            // applied on it (only Android 12+ has preview layouts).
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setExecutor(PREVIEW_EXECUTOR)
                            try {
                                updateAppWidget(RemoteViews(info.provider.packageName, previewLayout))
                            } catch (e: RuntimeException) {
                                Log.w("WidgetPicker", "Preview layout of ${info.provider} failed", e)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            PreviewSource.ICON -> AppIcon(appIcon, Modifier.size(64.dp))
        }
    }
}

@Composable
private fun AppIcon(icon: ImageBitmap?, modifier: Modifier) {
    if (icon != null) {
        Image(bitmap = icon, contentDescription = null, contentScale = ContentScale.Fit, modifier = modifier)
    } else {
        Box(modifier.clip(LocalLauncherTheme.current.tileShape).background(MaterialTheme.colorScheme.outlineVariant))
    }
}

/**
 * Tile of the picker in the launcher theme (T-71): its rounding, and for the glass styles (and
 * "Spectre", T-109) a lighter fill with a thin border (the picker window itself stays opaque).
 */
internal fun Modifier.pickerTile(theme: LauncherThemeValues, colors: ColorScheme): Modifier =
    when (theme.style) {
        LauncherStyle.MATRIX -> clip(theme.tileShape).background(colors.surfaceVariant).dotGrid(LauncherThemeValues.MATRIX_DOTS)
        LauncherStyle.OPAQUE, LauncherStyle.STRATA, LauncherStyle.INSTRUMENT, LauncherStyle.INDEX ->
            clip(theme.tileShape).background(colors.surfaceVariant)
        LauncherStyle.GLASSY, LauncherStyle.SPECTRE -> clip(theme.tileShape)
            .background(colors.surfaceVariant.copy(alpha = 0.55f))
            .border(1.dp, colors.outlineVariant, theme.tileShape)
    }

/** Shared by every preview layout of the picker: RemoteViews are inflated on the IO pool. */
private val PREVIEW_EXECUTOR: Executor = Dispatchers.IO.asExecutor()

/** Host view of a preview layout that ignores touches: a tap reaches the tile and adds the widget. */
private class PreviewHostView(context: Context) : AppWidgetHostView(context) {
    override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = true

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent?): Boolean = false
}
