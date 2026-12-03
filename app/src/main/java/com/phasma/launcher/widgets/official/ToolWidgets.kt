package com.phasma.launcher.widgets.official

import com.phasma.launcher.core.theme.LocalLauncherTheme
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Battery level and charge (T-90), read from the sticky ACTION_BATTERY_CHANGED. Pure parts tested. */
data class BatteryInfo(
    val percent: Int,
    val charging: Boolean,
    val plugged: String?,
    val temperatureC: Float?,
) {
    companion object {
        /** From the extras of ACTION_BATTERY_CHANGED (level, scale, status, plugged, temperature in tenths). */
        fun from(level: Int, scale: Int, status: Int, plugged: Int, temperatureTenths: Int): BatteryInfo? {
            if (level < 0 || scale <= 0) return null
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            val source = when (plugged) {
                BatteryManager.BATTERY_PLUGGED_AC -> "secteur"
                BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "sans fil"
                else -> null
            }
            return BatteryInfo(
                percent = (level * 100f / scale).roundToInt().coerceIn(0, 100),
                charging = charging,
                plugged = source,
                temperatureC = temperatureTenths.takeIf { it > Int.MIN_VALUE && it != 0 }?.let { it / 10f },
            )
        }

        /** `1 h 05 avant la charge complète`, or null when unknown (negative) or not charging. */
        fun chargeTimeText(millis: Long): String? {
            if (millis <= 0) return null
            val minutes = (millis + 59_999) / 60_000
            return if (minutes >= 60) "${minutes / 60} h ${"%02d".format(Locale.ROOT, minutes % 60)} avant 100 %" else "$minutes min avant 100 %"
        }
    }
}

/** « Batterie » (T-90). */
@Composable
internal fun BatteryWidget(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var info by remember { mutableStateOf<BatteryInfo?>(null) }
    var chargeTime by remember { mutableStateOf<String?>(null) }
    SystemBroadcast(Intent.ACTION_BATTERY_CHANGED) { intent ->
        info = BatteryInfo.from(
            level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
            scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
            status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1),
            plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0),
            temperatureTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE),
        )
        chargeTime = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && info?.charging == true) {
            context.getSystemService(BatteryManager::class.java)?.computeChargeTimeRemaining()?.let(BatteryInfo::chargeTimeText)
        } else {
            null
        }
    }
    val current = info
    OfficialCard(modifier, onClick = { context.launchOrToast(Intent(Intent.ACTION_POWER_USAGE_SUMMARY), "l'écran de la batterie") }, clickLabel = "Ouvrir la batterie") {
        if (current == null) {
            WidgetSkeleton(lines = 2)
            return@OfficialCard
        }
        val color = when {
            current.charging -> Color(0xFF66BB6A)
            current.percent <= 15 -> Color(0xFFEF5350)
            current.percent <= 30 -> Color(0xFFFFCA28)
            else -> Color.White
        }
        Row(Modifier.fillMaxSize().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Canvas(Modifier.size(width = 22.dp, height = 40.dp)) {
                val cap = 4.dp.toPx()
                drawRoundRect(Color.White.copy(alpha = 0.8f), topLeft = Offset(size.width * 0.3f, 0f), size = Size(size.width * 0.4f, cap), cornerRadius = CornerRadius(2f))
                drawRoundRect(Color.White.copy(alpha = 0.8f), topLeft = Offset(0f, cap), size = Size(size.width, size.height - cap), cornerRadius = CornerRadius(4.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                val inner = (size.height - cap - 4.dp.toPx()) * current.percent / 100f
                drawRoundRect(color, topLeft = Offset(2.dp.toPx(), size.height - 2.dp.toPx() - inner), size = Size(size.width - 4.dp.toPx(), inner), cornerRadius = CornerRadius(2.dp.toPx()))
            }
            Column {
                Text("${current.percent} %", color = WidgetText, fontSize = 24.sp, style = LocalLauncherTheme.current.displayStyle)
                val line = when {
                    chargeTime != null -> chargeTime
                    current.charging -> "En charge" + (current.plugged?.let { " ($it)" } ?: "")
                    else -> null
                }
                line?.let { Text(it, color = WidgetMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                current.temperatureC?.let { Text("%.1f °C".format(Locale.FRENCH, it), color = WidgetMuted, fontSize = 10.sp) }
            }
        }
    }
}

/** « Phase de la lune » (T-90): the lit part drawn from the illumination. */
@Composable
internal fun MoonWidget(modifier: Modifier = Modifier) {
    val now = rememberNow(3_600_000)
    val phase = MoonPhase.at(now)
    val nextFull = Instant.ofEpochMilli(now + MoonPhase.untilNextFull(now)).atZone(ZoneId.systemDefault())
    val percent = (phase.illumination * 100).roundToInt()
    OfficialCard(modifier) {
        Row(Modifier.fillMaxSize().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Canvas(Modifier.fillMaxHeight().padding(4.dp).size(56.dp).semantics { contentDescription = "${phase.name}, $percent %" }) {
                val r = size.minDimension / 2
                val c = center
                drawCircle(Color.White.copy(alpha = 0.12f), r, c)
                // Lit part: half disc on the lit side plus (or minus) an ellipse of half-width |1 - 2k| r.
                val k = phase.illumination.toFloat()
                val litRight = phase.waxing // northern hemisphere
                val path = Path().apply {
                    val half = androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r)
                    arcTo(half, -90f, if (litRight) 180f else -180f, forceMoveTo = true)
                    val ex = kotlin.math.abs(1 - 2 * k) * r
                    val ellipse = androidx.compose.ui.geometry.Rect(c.x - ex, c.y - r, c.x + ex, c.y + r)
                    // Back up along the terminator: bulging to the dark side when more than half lit.
                    val sweep = if ((k > 0.5f) == litRight) 180f else -180f
                    arcTo(ellipse, 90f, sweep, forceMoveTo = false)
                    close()
                }
                drawPath(path, Color(0xFFF5F0DC))
            }
            Column {
                Text(phase.name, color = WidgetText, fontSize = 14.sp, maxLines = 2)
                Text("$percent % éclairée", color = WidgetMuted, fontSize = 11.sp)
                Text("Pleine lune : " + nextFull.format(DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH)), color = WidgetMuted, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

/** « Note rapide » (T-90): the text of the settings; a tap edits it. */
@Composable
internal fun NoteWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val text = settings[OfficialSettingsSpec.TEXT].orEmpty()
    OfficialCard(modifier, onClick = onSettings, clickLabel = "Modifier la note") {
        if (text.isBlank()) {
            WidgetMessage("Touchez pour écrire une note")
        } else {
            Text(
                text, color = WidgetText, fontSize = 14.sp, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}
