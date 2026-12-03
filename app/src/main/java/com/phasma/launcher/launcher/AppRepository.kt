package com.phasma.launcher.launcher

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Minimal app info for the launcher grid and drawer: one launcher activity
 * ([packageName] / [className]).
 */
data class AppInfo(
    val packageName: String,
    val label: String,
    /** Icon already drawn into a bitmap off the main thread ([AppRepository]); null if it failed. */
    val icon: ImageBitmap?,
    val launchIntent: Intent?,
    val className: String = "",
    /** `ApplicationInfo.category` declared by the developer (T-70), -1 when undefined. */
    val androidCategory: Int = -1,
    /**
     * Monochrome glyph of the icon (T-107), an alpha mask drawn from the adaptive icon's
     * monochrome layer (Android 13+, when the app provides one); null otherwise.
     */
    val monoIcon: ImageBitmap? = null,
) {
    val key: ComponentKey get() = ComponentKey(packageName, className)
}

/**
 * Repository that queries installed launchable applications
 * via PackageManager.
 */
@Singleton
class AppRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {

    /**
     * Launcher activities, sorted by label; queried again after every install, uninstall or
     * change of a package (T-69), so uninstalled apps leave the home pages.
     */
    fun getInstalledApps(): Flow<List<AppInfo>> = packageChanges()
        .conflate()
        .map { queryApps() }
        .flowOn(Dispatchers.IO)

    private fun queryApps(): List<AppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos: List<ResolveInfo> = pm.queryIntentActivities(intent, 0)

        val used = HashSet<IconKey>()
        val apps = resolveInfos.map { ri ->
            val activity = ri.activityInfo
            val iconKey = IconKey(activity.packageName, activity.name, activity.iconResource, activity.applicationInfo.sourceDir)
            used += iconKey
            // An icon that could not be drawn is not cached: the next query tries again (revue de #104).
            val icons = iconCache[iconKey] ?: drawIcons(ri.loadIcon(pm)).also { if (it.color != null) iconCache[iconKey] = it }
            AppInfo(
                packageName = activity.packageName,
                label = ri.loadLabel(pm).toString(),
                icon = icons.color,
                monoIcon = icons.mono,
                launchIntent = launchIntentFor(activity.packageName, activity.name, pm),
                className = activity.name,
                androidCategory = activity.applicationInfo.category,
            )
        }.sortedBy { it.label.lowercase() }
        iconCache.keys.retainAll(used) // forget uninstalled or updated apps
        return apps
    }

    /**
     * True if [key]'s activity (or, without class name, its package) still exists, even
     * disabled. False only when PackageManager says it is gone; on any other error it is kept.
     * Call off the main thread.
     */
    fun componentExists(key: ComponentKey): Boolean {
        val pm = context.packageManager
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS
        return try {
            if (key.className.isEmpty()) pm.getApplicationInfo(key.packageName, flags)
            else pm.getActivityInfo(ComponentName(key.packageName, key.className), flags)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        } catch (e: RuntimeException) {
            true // system server unreachable: never remove a shortcut on a failed query
        }
    }

    /** Same activity, same icon resource, same APK (`sourceDir` changes on update): same bitmap. */
    private data class IconKey(val packageName: String, val className: String, val iconRes: Int, val sourceDir: String?)

    /** The icon in colour and its monochrome glyph (T-107), either null if it could not be drawn. */
    private data class DrawnIcons(val color: ImageBitmap?, val mono: ImageBitmap?)

    /** Icons drawn once and reused by every query (runs on IO only, through [queryApps]). */
    private val iconCache = ConcurrentHashMap<IconKey, DrawnIcons>()

    private fun drawIcons(drawable: Drawable?): DrawnIcons = DrawnIcons(drawIcon(drawable), drawMonochrome(drawable))

    /** Draws [drawable] into a bitmap of at most 192 px: done here, on IO, never during composition. */
    private fun drawIcon(drawable: Drawable?): ImageBitmap? = drawable?.let { d ->
        runCatching {
            val w = d.intrinsicWidth.coerceIn(1, 192)
            val h = d.intrinsicHeight.coerceIn(1, 192)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, w, h)
            d.draw(Canvas(bitmap))
            bitmap.asImageBitmap()
        }.getOrNull()
    }

    /**
     * The monochrome layer of an adaptive icon (Android 13+, T-107) as an alpha mask of the
     * icon's size, laid out as the system lays its layers ([MonochromeIcons.layerBounds]); null
     * without such a layer. One byte per pixel: tinted when drawn.
     */
    private fun drawMonochrome(drawable: Drawable?): ImageBitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || drawable !is AdaptiveIconDrawable) return null
        val layer = drawable.monochrome ?: return null
        return runCatching {
            val w = drawable.intrinsicWidth.coerceIn(1, 192)
            val h = drawable.intrinsicHeight.coerceIn(1, 192)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
            val (left, top, right, bottom) = MonochromeIcons.layerBounds(w, h)
            layer.setBounds(left, top, right, bottom)
            layer.draw(Canvas(bitmap))
            bitmap.asImageBitmap()
        }.getOrNull()
    }

    /** Intent of this very activity (an app may have several launcher activities). */
    private fun launchIntentFor(packageName: String, className: String, pm: PackageManager): Intent? =
        if (className.isEmpty()) pm.getLaunchIntentForPackage(packageName)
        else Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(packageName, className))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    /**
     * One event right after the receiver is registered (first query), then one per package
     * added, removed or changed. A removal that is part of an update
     * (`EXTRA_REPLACING`) is skipped: the app is still there, and the following "added"
     * refreshes the list.
     */
    private fun packageChanges(): Flow<Unit> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                if (intent.action == Intent.ACTION_PACKAGE_REMOVED && replacing) return
                trySend(Unit)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        // System broadcasts only: they are delivered to a non-exported receiver.
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        // First query only once the receiver is registered: no change can slip in between.
        trySend(Unit)
        awaitClose { context.unregisterReceiver(receiver) }
    }
}
