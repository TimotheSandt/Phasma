package com.phasma.launcher.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Minimal app info for the launcher grid and drawer.
 */
data class AppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val launchIntent: Intent?,
)

/**
 * Repository that queries installed launchable applications
 * via PackageManager.
 */
@Singleton
class AppRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun getInstalledApps(): Flow<List<AppInfo>> = flow {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos: List<ResolveInfo> = pm.queryIntentActivities(intent, 0)

        val apps = resolveInfos.map { ri ->
            AppInfo(
                packageName = ri.activityInfo.packageName,
                label = ri.loadLabel(pm).toString(),
                icon = ri.loadIcon(pm),
                launchIntent = pm.getLaunchIntentForPackage(ri.activityInfo.packageName),
            )
        }.sortedBy { it.label.lowercase() }

        emit(apps)
    }.flowOn(Dispatchers.IO)
}
