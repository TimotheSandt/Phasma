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
import androidx.compose.foundation.lazy.grid.GridItemSpan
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.theme.LauncherStyle
import com.phasma.launcher.core.theme.LauncherThemeValues
import com.phasma.launcher.core.theme.LocalLauncherTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.launch
import java.util.concurrent.Executor

/**
 * PHASMA's own widget picker (T-31, Q-23), in place of the system `ACTION_APPWIDGET_PICK`:
 * a full-screen window lists the apps that offer widgets, two per row in square rounded tiles
 * (rounded by the launcher theme, T-71: `LocalLauncherTheme`); a tap on an app lists its widgets with their preview, name and size;
 * a tap on a widget calls [onChoose]. Back (or "Retour") goes from an app's widgets to the apps.
 *
 * Tabs ([WidgetPickerTab]) are only shown, with a swipe between them, once more than one exists.
 */
@Composable
fun WidgetPickerDialog(
    onDismiss: () -> Unit,
    onChoose: (AppWidgetProviderInfo) -> Unit,
    onCreateWidget: (() -> Unit)? = null,
    onChooseOfficial: ((OfficialWidgetKind) -> Unit)? = null,
    viewModel: WidgetPickerViewModel = hiltViewModel(),
) {
    LaunchedEffect(viewModel) { viewModel.refresh() }
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            val tabs = WidgetPickerTab.visible
            if (tabs.size > 1) {
                val pagerState = rememberPagerState(pageCount = { tabs.size })
                val scope = rememberCoroutineScope()
                Column(Modifier.fillMaxSize()) {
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
                        PickerTab(tabs[page], catalog, viewModel, onDismiss, onChoose, onCreateWidget, onChooseOfficial)
                    }
                }
            } else {
                PickerTab(tabs.single(), catalog, viewModel, onDismiss, onChoose, onCreateWidget, onChooseOfficial)
            }
        }
    }
}

@Composable
private fun PickerTab(
    tab: WidgetPickerTab,
    catalog: WidgetPickerCatalogData?,
    viewModel: WidgetPickerViewModel,
    onDismiss: () -> Unit,
    onChoose: (AppWidgetProviderInfo) -> Unit,
    onCreateWidget: (() -> Unit)?,
    onChooseOfficial: ((OfficialWidgetKind) -> Unit)?,
) {
    when (tab) {
        WidgetPickerTab.SYSTEM -> SystemWidgetsTab(catalog, viewModel, onDismiss, onChoose, onCreateWidget, onChooseOfficial)
        // Not in WidgetPickerTab.visible yet (docs/GAPS.md): never composed.
        WidgetPickerTab.PHASMA, WidgetPickerTab.EXTRA -> Unit
    }
}

@Composable
private fun SystemWidgetsTab(
    catalog: WidgetPickerCatalogData?,
    viewModel: WidgetPickerViewModel,
    onDismiss: () -> Unit,
    onChoose: (AppWidgetProviderInfo) -> Unit,
    onCreateWidget: (() -> Unit)?,
    onChooseOfficial: ((OfficialWidgetKind) -> Unit)?,
) {
    var selectedPackage by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = catalog?.apps?.firstOrNull { it.group.packageName == selectedPackage }
    BackHandler(enabled = selected != null) { selectedPackage = null }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected != null) {
                TextButton(onClick = { selectedPackage = null }) { Text("Retour") }
            }
            Text(
                text = selected?.group?.appLabel ?: "Ajouter un widget",
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            if (selected == null && onCreateWidget != null) {
                // T-75: a widget of one's own, made from an API, without writing JSON.
                TextButton(onClick = onCreateWidget) { Text("Créer un widget") }
            }
            TextButton(onClick = onDismiss) { Text("Fermer") }
        }
        when {
            catalog == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            selected == null && onChooseOfficial != null ->
                AppTiles(catalog.apps, onChooseOfficial) { selectedPackage = it.group.packageName }
            catalog.apps.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Aucune app installée ne propose de widget.", textAlign = TextAlign.Center)
            }
            selected == null -> AppTiles(catalog.apps, null) { selectedPackage = it.group.packageName }
            else -> WidgetList(selected, catalog.providers, viewModel, onChoose)
        }
    }
}

/**
 * Apps offering widgets, two per row. With [onChooseOfficial], the official PHASMA widgets (T-74)
 * come first, in a section of their own, then the Android widgets.
 */
@Composable
private fun AppTiles(
    apps: List<WidgetPickerApp>,
    onChooseOfficial: ((OfficialWidgetKind) -> Unit)?,
    onOpen: (WidgetPickerApp) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (onChooseOfficial != null) {
            item(key = "title-official", span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Widgets PHASMA") }
            items(OfficialWidgetKind.entries, key = { "official-${it.id}" }, span = { GridItemSpan(maxLineSpan) }) { kind ->
                OfficialTile(kind) { onChooseOfficial(kind) }
            }
            item(key = "title-android", span = { GridItemSpan(maxLineSpan) }) {
                SectionTitle(if (apps.isEmpty()) "Aucune app installée ne propose de widget." else "Widgets Android")
            }
        }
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

/** One official PHASMA widget: name, what it shows, and the size it takes when it fits. */
@Composable
private fun OfficialTile(kind: OfficialWidgetKind, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pickerTile(LocalLauncherTheme.current, MaterialTheme.colorScheme)
            .clickable(role = Role.Button, onClickLabel = "Ajouter ce widget", onClick = onClick)
            .padding(16.dp),
    ) {
        Text(kind.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(kind.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val (w, h) = kind.sizes.first()
        Text("$w × $h", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WidgetList(
    app: WidgetPickerApp,
    providers: Map<String, AppWidgetProviderInfo>,
    viewModel: WidgetPickerViewModel,
    onChoose: (AppWidgetProviderInfo) -> Unit,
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
                Text(
                    WidgetPickerCatalog.sizeLabel(widget),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
 * Tile of the picker in the launcher theme (T-71): its rounding, and for the glass style a
 * lighter fill with a thin border (the picker window itself stays opaque).
 */
private fun Modifier.pickerTile(theme: LauncherThemeValues, colors: ColorScheme): Modifier =
    when (theme.style) {
        LauncherStyle.OPAQUE -> clip(theme.tileShape).background(colors.surfaceVariant)
        LauncherStyle.GLASSY -> clip(theme.tileShape)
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
