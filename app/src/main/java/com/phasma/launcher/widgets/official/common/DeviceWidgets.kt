package com.phasma.launcher.widgets.official.common

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.widgets.official.OfficialCard
import com.phasma.launcher.widgets.official.WidgetMessage
import com.phasma.launcher.widgets.official.WidgetSkeleton
import com.phasma.launcher.widgets.official.WidgetMuted
import com.phasma.launcher.widgets.official.WidgetText
import com.phasma.launcher.widgets.official.launchOrToast
import com.phasma.launcher.widgets.official.rememberNow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.cos
import kotlin.math.sin

@HiltViewModel
class DeviceViewModel @Inject constructor(val reader: DeviceReader) : ViewModel()

/** Thin bar of a share (0..1). */
@Composable
internal fun ShareBar(fraction: Float, modifier: Modifier = Modifier, color: Color = WidgetText) {
    Box(modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(WidgetText.copy(alpha = 0.15f))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(color))
    }
}

/**
 * [read] run off the main thread each time [keys] change (StatFs, Settings and AudioManager reads
 * can block); null until the first answer, then the last one while the next is read.
 */
@Composable
private fun <T : Any> rememberIoRead(vararg keys: Any?, read: () -> T): T? {
    var value by remember { mutableStateOf<T?>(null) }
    LaunchedEffect(*keys) { value = withContext(Dispatchers.IO) { read() } }
    return value
}

/** « Appareil » (T-131): free storage, memory in use, time since the last start. */
@Composable
internal fun DeviceInfoWidget(modifier: Modifier = Modifier, viewModel: DeviceViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val now = rememberNow(15_000)
    val stats = rememberIoRead(now) { viewModel.reader.stats() } ?: return OfficialCard(modifier) { WidgetSkeleton() }
    OfficialCard(modifier, onClick = { context.launchOrToast(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS), "le stockage") }, clickLabel = "Ouvrir le stockage") {
        BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
            val tall = maxHeight >= 110.dp
            Column(Modifier.fillMaxSize().semantics(mergeDescendants = true) {
                contentDescription = "Stockage : ${DeviceStats.gb(stats.storageFree)} Go libres, mémoire utilisée ${stats.ramUsedPercent} %, allumé depuis ${stats.uptimeText}"
            }) {
                Caption("Stockage")
                Row(verticalAlignment = Alignment.Bottom) {
                    Figure(DeviceStats.gb(stats.storageFree), if (tall) 30f else 22f)
                    Text(" Go libres sur ${DeviceStats.gb(stats.storageTotal)}", color = WidgetMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                ShareBar(stats.storageUsedPercent / 100f, Modifier.padding(top = 4.dp))
                if (tall) {
                    Spacer(Modifier.height(8.dp))
                    Row {
                        Caption("Mémoire", Modifier.weight(1f))
                        Caption("${stats.ramUsedPercent} %")
                    }
                    ShareBar(stats.ramUsedPercent / 100f, Modifier.padding(top = 4.dp))
                    Spacer(Modifier.weight(1f))
                    Text("Allumé depuis ${stats.uptimeText}", color = WidgetMuted, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}

internal fun internetPanel(): Intent =
    if (DeviceReader.panelsAvailable) Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) else Intent(Settings.ACTION_WIRELESS_SETTINGS)

/** « Connexion » (T-131): network in use, metered, VPN, airplane mode. */
@Composable
internal fun ConnectionWidget(modifier: Modifier = Modifier, viewModel: DeviceViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val now = rememberNow(5_000)
    val info = rememberIoRead(now) { viewModel.reader.connection() } ?: return OfficialCard(modifier) { WidgetSkeleton() }
    val icon = when (info.type) {
        ConnectionInfo.NetType.WIFI -> DeviceIcons.Wifi
        ConnectionInfo.NetType.NONE -> if (info.airplane) DeviceIcons.Airplane else DeviceIcons.WifiOff
        else -> DeviceIcons.Signal
    }
    val details = listOf(
        if (info.metered) "Limité" else "Non limité",
        if (info.vpn) "VPN actif" else "Sans VPN",
    ).takeIf { info.connected } ?: listOf(if (info.airplane) "Mode avion" else "Hors ligne")
    OfficialCard(modifier, onClick = { context.launchOrToast(internetPanel(), "les réglages Internet") }, clickLabel = "Ouvrir Internet") {
        Column(Modifier.fillMaxSize().padding(12.dp).semantics(mergeDescendants = true) { contentDescription = "Réseau : ${info.type.label}, ${details.joinToString(", ")}" }) {
            Caption("Réseau")
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                Icon(icon, contentDescription = null, tint = if (info.connected) WidgetText else LocalLauncherTheme.current.accent, modifier = Modifier.size(28.dp))
                Text(info.type.label, color = WidgetText, fontSize = 18.sp, modifier = Modifier.padding(start = 8.dp), maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            details.forEach { Text(it, color = WidgetMuted, fontSize = 11.sp, maxLines = 1) }
            if (info.connected && info.airplane) Text("Mode avion", color = WidgetMuted, fontSize = 11.sp)
        }
    }
}

private class Tile(val label: String, val icon: ImageVector, val on: Boolean?, val action: () -> Unit)

private fun Context.askDndAccess() = launchOrToast(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), "l'accès Ne pas déranger")

private fun Context.askWriteSettings() =
    launchOrToast(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")), "l'accès aux paramètres système")

/**
 * « Réglages rapides » (T-131): torch, Ne pas déranger, ringer and rotation change in place (the
 * last ones ask their access once); Wi-Fi, Internet, Bluetooth and airplane mode open Android's
 * panel or settings, as Android no longer lets an app switch them.
 */
@Composable
internal fun QuickSettingsWidget(modifier: Modifier = Modifier, viewModel: DeviceViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val reader = viewModel.reader
    val torch by reader.torch().collectAsStateWithLifecycle()
    var tick by remember { mutableIntStateOf(0) }
    val now = rememberNow(3_000)
    val read = rememberIoRead(now, tick, torch) { reader.quick() to reader.connection() } ?: return OfficialCard(modifier) { WidgetSkeleton() }
    val (state, conn) = read
    fun after(ok: Boolean, fallback: () -> Unit) {
        if (!ok) fallback()
        tick++
    }
    val tiles = listOf(
        Tile("Lampe", DeviceIcons.Torch, torch) {
            if (!reader.hasTorch() || !reader.setTorch(!torch)) context.launchOrToast(Intent(Settings.ACTION_SETTINGS), "les réglages")
        },
        Tile("Ne pas déranger", DeviceIcons.DoNotDisturb, state.dnd) { after(reader.setDnd(!state.dnd)) { context.askDndAccess() } },
        Tile(
            "Sonnerie ${state.ringer.label}",
            when (state.ringer) {
                Ringer.NORMAL -> DeviceIcons.Bell
                Ringer.VIBRATE -> DeviceIcons.Vibrate
                Ringer.SILENT -> DeviceIcons.BellOff
            },
            state.ringer != Ringer.NORMAL,
        ) {
            val next = state.ringer.next(reader.canChangeDnd())
            after(reader.setRinger(next)) { context.askDndAccess() }
        },
        Tile("Wi-Fi", DeviceIcons.Wifi, conn.type == ConnectionInfo.NetType.WIFI) {
            context.launchOrToast(if (DeviceReader.panelsAvailable) Intent(Settings.Panel.ACTION_WIFI) else Intent(Settings.ACTION_WIFI_SETTINGS), "le Wi-Fi")
        },
        Tile("Internet", DeviceIcons.Signal, conn.connected) { context.launchOrToast(internetPanel(), "Internet") },
        Tile("Bluetooth", DeviceIcons.Bluetooth, null) { context.launchOrToast(Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "le Bluetooth") },
        Tile("Rotation", DeviceIcons.Rotation, state.rotation) { after(reader.setRotation(!state.rotation)) { context.askWriteSettings() } },
        Tile("Avion", DeviceIcons.Airplane, conn.airplane) { context.launchOrToast(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS), "le mode avion") },
    )
    val theme = LocalLauncherTheme.current
    OfficialCard(modifier) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp)) {
            val rows = if (maxHeight >= 110.dp) 2 else 1
            val columns = 4
            val shown = tiles.take(rows * columns)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                shown.chunked(columns).forEach { row ->
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { tile ->
                            val on = tile.on == true
                            Column(
                                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp))
                                    .background(if (on) theme.accent else WidgetText.copy(alpha = 0.12f))
                                    .clickable(role = Role.Switch, onClickLabel = tile.label, onClick = tile.action)
                                    .semantics { stateDescription = if (tile.on == null) "" else if (on) "activé" else "désactivé" },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                val ink = if (on) Color.White else WidgetText
                                Icon(tile.icon, contentDescription = tile.label, tint = ink, modifier = Modifier.size(20.dp))
                                if (rows == 2) Text(
                                    tile.label.substringBefore(' ').let { if (tile.label.startsWith("Ne pas")) "NPD" else it },
                                    color = ink, fontSize = 9.sp, maxLines = 1, textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** « Boussole » (T-131): the phone's heading from the rotation-vector sensor, while visible. */
@Composable
internal fun CompassWidget(modifier: Modifier = Modifier, viewModel: DeviceViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val sensor = remember { viewModel.reader.headingSensor() }
    var heading by remember { mutableStateOf<Float?>(null) }
    if (sensor != null) {
        DisposableEffect(sensor) {
            val manager = context.getSystemService(SensorManager::class.java)
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    heading = Compass.smooth(heading, DeviceReader.azimuth(event.values))
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            manager?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            onDispose { manager?.unregisterListener(listener) }
        }
    }
    val accent = LocalLauncherTheme.current.accent
    val ink = WidgetText
    val mute = WidgetMuted
    OfficialCard(modifier) {
        if (sensor == null) {
            WidgetMessage("Pas de boussole sur ce téléphone")
            return@OfficialCard
        }
        val h = heading ?: 0f
        val label = "${Compass.direction(h)} ${h.toInt()}°"
        Column(Modifier.fillMaxSize().padding(8.dp).semantics(mergeDescendants = true) { contentDescription = "Boussole : $label" }, horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.weight(1f).fillMaxWidth()) {
                val r = size.minDimension / 2 * 0.92f
                val c = center
                // The dial turns so that north stays north; the needle points up (the phone's top).
                rotate(-h, c) {
                    for (i in 0 until 36) {
                        val a = Math.toRadians(i * 10.0)
                        val inner = if (i % 9 == 0) r * 0.80f else r * 0.88f
                        drawLine(
                            if (i == 0) accent else if (i % 9 == 0) ink else mute.copy(alpha = 0.6f),
                            Offset(c.x + inner * sin(a).toFloat(), c.y - inner * cos(a).toFloat()),
                            Offset(c.x + r * sin(a).toFloat(), c.y - r * cos(a).toFloat()),
                            strokeWidth = (if (i % 9 == 0) 2.5f else 1f) * density,
                            cap = StrokeCap.Round,
                        )
                    }
                }
                val needle = Path().apply {
                    moveTo(c.x, c.y - r * 0.62f)
                    lineTo(c.x + r * 0.10f, c.y)
                    lineTo(c.x - r * 0.10f, c.y)
                    close()
                }
                drawPath(needle, accent)
                drawCircle(ink, 3.dp.toPx(), c)
            }
            Text(if (heading == null) "…" else label, color = WidgetText, fontSize = 13.sp, maxLines = 1)
        }
    }
}
