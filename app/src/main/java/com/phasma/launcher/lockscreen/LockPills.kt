package com.phasma.launcher.lockscreen

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The three info pills of the lock screen « Horloge derrière le sujet » (T-115, VE1): battery,
 * next alarm, active Screen State. Pure, tested on the JVM; a missing value leaves its pill out.
 */
object LockPills {

    fun battery(percent: Int?, charging: Boolean): String? =
        percent?.takeIf { it in 0..100 }?.let { if (charging) "$it % en charge" else "$it %" }

    /** « Réveil 07:00 » within a day, else « Réveil lun. 07:00 »; null without an alarm. */
    fun alarm(nextMillis: Long?, nowMillis: Long, zone: ZoneId, locale: Locale = Locale.FRANCE): String? {
        if (nextMillis == null || nextMillis <= nowMillis) return null
        val at = Instant.ofEpochMilli(nextMillis).atZone(zone)
        val time = at.format(DateTimeFormatter.ofPattern("HH:mm", locale))
        return if (nextMillis - nowMillis < DAY_MILLIS) "Réveil $time" else "Réveil ${at.format(DateTimeFormatter.ofPattern("EEE", locale))} $time"
    }

    fun of(battery: String?, alarm: String?, stateName: String?): List<String> =
        listOfNotNull(battery, alarm, stateName?.takeIf { it.isNotBlank() })

    private const val DAY_MILLIS = 24 * 60 * 60 * 1000L
}

/** [LockPills] of now, read again each minute (battery from its sticky broadcast, the system's next alarm). */
@Composable
internal fun rememberLockPills(stateName: String?): List<String> {
    val context = LocalContext.current
    var pills by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(stateName) {
        while (true) {
            pills = readPills(context, stateName)
            delay(60_000)
        }
    }
    return pills
}

private fun readPills(context: Context, stateName: String?): List<String> {
    val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { intent ->
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else null
        LockPills.battery(percent, status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
    }
    val alarm = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime
    return LockPills.of(battery, LockPills.alarm(alarm, System.currentTimeMillis(), ZoneId.systemDefault()), stateName)
}
