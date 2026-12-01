package com.phasma.launcher.launcher

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Minimal app info for the launcher grid and drawer: one launcher activity
 * ([packageName] / [className]).
 */
data class AppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val launchIntent: Intent?,
    val className: String = "",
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
        .onStart { emit(Unit) }
        .conflate()
        .map { queryApps() }
        .flowOn(Dispatchers.IO)

    private fun queryApps(): List<AppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos: List<ResolveInfo> = pm.queryIntentActivities(intent, 0)

        return resolveInfos.map { ri ->
            val activity = ri.activityInfo
            AppInfo(
                packageName = activity.packageName,
                label = ri.loadLabel(pm).toString(),
                icon = ri.loadIcon(pm),
                launchIntent = launchIntentFor(activity.packageName, activity.name, pm),
                className = activity.name,
            )
        }.sortedBy { it.label.lowercase() }
    }

    /** Intent of this very activity (an app may have several launcher activities). */
    private fun launchIntentFor(packageName: String, className: String, pm: PackageManager): Intent? =
        if (className.isEmpty()) pm.getLaunchIntentForPackage(packageName)
        else Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(packageName, className))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    /**
     * One event per package added, removed or changed. A removal that is part of an update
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
        awaitClose { context.unregisterReceiver(receiver) }
    }
}
