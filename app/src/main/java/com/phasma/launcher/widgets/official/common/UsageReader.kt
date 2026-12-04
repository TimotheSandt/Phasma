package com.phasma.launcher.widgets.official.common

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** An app of « Apps du moment » (T-132). */
data class UsedApp(val packageName: String, val label: String, val millis: Long, val icon: ImageBitmap?)

/**
 * Reads Android's usage log and mobile data counters for the usage widgets (T-132). Both need the
 * « accès aux données d'utilisation », granted by the user in the settings ([accessIntent]); without
 * it every read returns null. Blocking: call off the main thread.
 */
@Singleton
class UsageReader @Inject constructor(@ApplicationContext private val context: Context) {
    // Read by several widgets at once on Dispatchers.IO: every access holds the map's lock.
    private val icons = HashMap<String, ImageBitmap?>()
    private val labels = HashMap<String, String>()

    fun hasAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Today's screen time, from midnight; null without the access. */
    fun today(zone: ZoneId = ZoneId.systemDefault()): UsageDay? {
        if (!hasAccess()) return null
        val manager = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val from = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
        // A few hours before midnight, to know what was already on screen at midnight.
        val events = manager.queryEvents(from - LOOK_BACK, now) ?: return null
        val list = ArrayList<UsageEvent>()
        val event = UsageEvents.Event()
        while (events.getNextEvent(event)) {
            val kind = when (event.eventType) {
                RESUMED -> UsageEvent.Kind.APP_SHOWN
                PAUSED, STOPPED -> UsageEvent.Kind.APP_HIDDEN
                SCREEN_ON -> UsageEvent.Kind.SCREEN_ON
                SCREEN_OFF -> UsageEvent.Kind.SCREEN_OFF
                UNLOCKED -> UsageEvent.Kind.UNLOCKED
                else -> null
            } ?: continue
            list += UsageEvent(kind, event.packageName.orEmpty(), event.timeStamp)
        }
        return UsageDay.of(list, from, now, exclude = setOf(context.packageName))
    }

    /** The [count] apps used longest today, with label and icon. */
    fun topApps(day: UsageDay, count: Int): List<UsedApp> =
        day.apps.asSequence().filter { (pkg, _) -> launchable(pkg) }.take(count)
            .map { (pkg, millis) -> UsedApp(pkg, label(pkg), millis, icon(pkg)) }.toList()

    fun label(packageName: String): String = synchronized(labels) {
        labels.getOrPut(packageName) {
            runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
            }.getOrDefault(packageName)
        }
    }

    private fun launchable(packageName: String) = context.packageManager.getLaunchIntentForPackage(packageName) != null

    private fun icon(packageName: String): ImageBitmap? = synchronized(icons) {
        if (packageName in icons) return@synchronized icons[packageName] // a missing icon is cached too
        runCatching { context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96).asImageBitmap() }.getOrNull()
            .also { icons[packageName] = it }
    }

    fun launchIntent(packageName: String): Intent? = context.packageManager.getLaunchIntentForPackage(packageName)

    /** Mobile data received and sent between [from] and [to] (epoch ms); null without the access or the counters. */
    fun mobileBytes(from: Long, to: Long): Long? {
        if (!hasAccess()) return null
        val stats = context.getSystemService(NetworkStatsManager::class.java) ?: return null
        return try {
            // Null subscriber: every SIM. Android 10+ accepts it; older ones may refuse (see GAPS).
            @Suppress("DEPRECATION")
            val bucket: NetworkStats.Bucket = stats.querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, from, to)
            bucket.rxBytes + bucket.txBytes
        } catch (e: Exception) {
            Log.w(TAG, "Mobile data counters refused", e)
            null
        }
    }

    companion object {
        private const val TAG = "UsageWidgets"
        private const val LOOK_BACK = 6 * 3_600_000L

        // UsageEvents.Event types, by value: some names are newer than minSdk 26.
        private const val RESUMED = 1 // ACTIVITY_RESUMED (MOVE_TO_FOREGROUND)
        private const val PAUSED = 2 // ACTIVITY_PAUSED (MOVE_TO_BACKGROUND)
        private const val STOPPED = 23 // ACTIVITY_STOPPED (Android 10)
        private const val SCREEN_ON = 15 // SCREEN_INTERACTIVE (Android 9)
        private const val SCREEN_OFF = 16 // SCREEN_NON_INTERACTIVE (Android 9)
        private const val UNLOCKED = 18 // KEYGUARD_HIDDEN (Android 9)

        /** Screen of the settings where the access is granted. */
        val accessIntent: Intent get() = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
    }
}
