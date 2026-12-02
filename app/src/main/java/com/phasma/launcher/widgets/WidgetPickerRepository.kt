package com.phasma.launcher.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** One app of the picker, ready to draw. */
data class WidgetPickerApp(
    val group: WidgetAppGroup,
    val icon: ImageBitmap?,
)

/** Everything the picker lists; [providers] gives back the system info of a summary. */
data class WidgetPickerCatalogData(
    val apps: List<WidgetPickerApp>,
    val providers: Map<String, AppWidgetProviderInfo>,
)

/**
 * Widget providers of the device for PHASMA's picker (T-31, Q-23), read off the main thread.
 *
 * The last catalog is kept in [catalog] (shown at once when the picker opens again, then
 * refreshed by [refresh]); app icons and preview images are drawn once into bitmaps and cached
 * (keyed by the APK's update time, so an updated app is redrawn).
 */
@Singleton
class WidgetPickerRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val _catalog = MutableStateFlow<WidgetPickerCatalogData?>(null)
    val catalog: StateFlow<WidgetPickerCatalogData?> = _catalog.asStateFlow()

    private data class IconKey(val packageName: String, val lastUpdate: Long)
    private data class PreviewKey(val provider: String, val previewImage: Int, val lastUpdate: Long)

    private val iconCache = ConcurrentHashMap<IconKey, ImageBitmap>()

    /** Preview bitmaps, at most [PREVIEW_CACHE_BYTES]. */
    private val previewCache = object : LruCache<PreviewKey, ImageBitmap>(PREVIEW_CACHE_BYTES) {
        override fun sizeOf(key: PreviewKey, value: ImageBitmap) = value.width * value.height * 4
    }

    /** Reads the providers again (IO); the previous catalog stays shown meanwhile. */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        try {
            _catalog.value = load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            // System server unreachable: keep the last list, or show an empty one.
            Log.w(TAG, "Reading widget providers failed", e)
            if (_catalog.value == null) _catalog.value = WidgetPickerCatalogData(emptyList(), emptyMap())
        }
    }

    private fun load(): WidgetPickerCatalogData {
        val pm = context.packageManager
        val infos = AppWidgetManager.getInstance(context).getInstalledProvidersForProfile(Process.myUserHandle())
        val density = context.resources.displayMetrics.density
        val providers = HashMap<String, AppWidgetProviderInfo>()
        val summaries = infos.map { info ->
            val id = info.provider.flattenToString()
            providers[id] = info
            WidgetProviderSummary(
                provider = id,
                packageName = info.provider.packageName,
                label = runCatching { info.loadLabel(pm) }.getOrNull()?.takeIf { it.isNotBlank() } ?: info.provider.className,
                minWidthDp = info.minWidth / density,
                minHeightDp = info.minHeight / density,
                targetCellWidth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) info.targetCellWidth else 0,
                targetCellHeight = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) info.targetCellHeight else 0,
                homeScreen = (info.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0,
            )
        }
        val labels = HashMap<String, String?>()
        val groups = WidgetPickerCatalog.group(summaries, appLabel = { pkg ->
            labels.getOrPut(pkg) {
                runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
            }
        })
        val used = HashSet<IconKey>()
        val apps = groups.map { group ->
            val key = IconKey(group.packageName, lastUpdate(pm, group.packageName))
            used += key
            val icon = iconCache[key] ?: runCatching { pm.getApplicationIcon(group.packageName) }.getOrNull()
                ?.let { draw(it, ICON_MAX_PX) }
                ?.also { iconCache[key] = it }
            WidgetPickerApp(group, icon)
        }
        iconCache.keys.retainAll(used) // uninstalled or updated apps
        return WidgetPickerCatalogData(apps, providers)
    }

    /** Static preview image of [info] (IO, cached), or null when it has none or it failed. */
    suspend fun previewImage(info: AppWidgetProviderInfo): ImageBitmap? {
        if (info.previewImage == 0) return null
        return withContext(Dispatchers.IO) {
            val key = PreviewKey(info.provider.flattenToString(), info.previewImage, lastUpdate(context.packageManager, info.provider.packageName))
            previewCache.get(key) ?: runCatching { info.loadPreviewImage(context, context.resources.displayMetrics.densityDpi) }
                .onFailure { Log.w(TAG, "Preview of ${key.provider} failed", it) }
                .getOrNull()
                ?.let { draw(it, PREVIEW_MAX_PX) }
                ?.also { previewCache.put(key, it) }
        }
    }

    private fun lastUpdate(pm: PackageManager, pkg: String): Long =
        runCatching { pm.getPackageInfo(pkg, 0).lastUpdateTime }.getOrDefault(0L)

    /** Draws [drawable] into a bitmap whose longest side is at most [maxPx]. */
    private fun draw(drawable: Drawable, maxPx: Int): ImageBitmap? = runCatching {
        val w0 = drawable.intrinsicWidth.coerceAtLeast(1)
        val h0 = drawable.intrinsicHeight.coerceAtLeast(1)
        val scale = minOf(1f, maxPx.toFloat() / maxOf(w0, h0))
        val w = (w0 * scale).toInt().coerceAtLeast(1)
        val h = (h0 * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(Canvas(bitmap))
        bitmap.asImageBitmap()
    }.getOrNull()

    private companion object {
        const val TAG = "WidgetPicker"
        const val ICON_MAX_PX = 192
        const val PREVIEW_MAX_PX = 480
        const val PREVIEW_CACHE_BYTES = 16 * 1024 * 1024
    }
}
