package com.phasma.launcher.widgets.official.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.widgets.official.OfficialCard
import com.phasma.launcher.widgets.official.OfficialSettingsSpec
import com.phasma.launcher.widgets.official.WidgetMessage
import com.phasma.launcher.widgets.official.WidgetMuted
import com.phasma.launcher.widgets.official.WidgetText
import com.phasma.launcher.widgets.official.launchOrToast
import com.phasma.launcher.widgets.official.rememberNow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

@HiltViewModel
class UsageViewModel @Inject constructor(val reader: UsageReader) : ViewModel()

/** What a usage widget shows: still reading, no access yet, or the value. */
private sealed interface Read<out T> {
    data object Loading : Read<Nothing>
    data object NoAccess : Read<Nothing>
    data object Failed : Read<Nothing>
    data class Ready<T>(val value: T) : Read<T>
}

/** Reads [block] off the main thread every [periodMillis] while the widget is visible. */
@Composable
private fun <T> rememberUsage(reader: UsageReader, periodMillis: Long, block: (UsageReader) -> T?): Read<T> {
    val now = rememberNow(periodMillis)
    var state by remember { mutableStateOf<Read<T>>(Read.Loading) }
    LaunchedEffect(now) {
        state = withContext(Dispatchers.IO) {
            if (!reader.hasAccess()) Read.NoAccess else block(reader)?.let { Read.Ready(it) } ?: Read.Failed
        }
    }
    return state
}

private const val ASK = "Touchez pour autoriser l'accès aux données d'utilisation"
private const val UNAVAILABLE = "Compteurs indisponibles sur ce téléphone"

/** « Temps d'écran » (T-132): today's screen time, unlocks and the longest break. */
@Composable
internal fun ScreenTimeWidget(modifier: Modifier = Modifier, viewModel: UsageViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val read = rememberUsage(viewModel.reader, 60_000) { r -> r.today()?.let { it to r.topApps(it, 3) } }
    val ready = read as? Read.Ready
    OfficialCard(
        modifier,
        onClick = {
            if (ready == null) context.launchOrToast(UsageReader.accessIntent, "l'accès aux données d'utilisation")
            else context.launchOrToast(android.content.Intent(android.provider.Settings.ACTION_SETTINGS), "les réglages")
        },
        clickLabel = if (ready == null) "Autoriser" else "Ouvrir les réglages",
    ) {
        when (read) {
            Read.Loading -> WidgetMessage("…")
            Read.NoAccess -> WidgetMessage(ASK)
            Read.Failed -> WidgetMessage(UNAVAILABLE)
            is Read.Ready -> {
                val (day, top) = read.value
                BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
                    val tall = maxHeight >= 110.dp
                    Column(Modifier.fillMaxSize().semantics(mergeDescendants = true) {
                        contentDescription = "Temps d'écran aujourd'hui : ${UsageDay.text(day.screenMillis)}, ${day.unlocks} déverrouillages"
                    }) {
                        Caption("Temps d'écran")
                        Figure(UsageDay.text(day.screenMillis), if (tall) 30f else 22f, Modifier.padding(top = 2.dp))
                        Text("${day.unlocks} déverrouillages", color = WidgetMuted, fontSize = 11.sp, maxLines = 1)
                        if (tall) {
                            Text("Plus longue pause ${UsageDay.text(day.longestBreakMillis)}", color = WidgetMuted, fontSize = 11.sp, maxLines = 1)
                            Spacer(Modifier.weight(1f))
                            val total = day.screenMillis.coerceAtLeast(1)
                            top.forEach { app ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 3.dp)) {
                                    Text(app.label, color = WidgetText, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(72.dp))
                                    ShareBar(app.millis.toFloat() / total, Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** « Données mobiles » (T-132): today's and the period's mobile data, against a monthly limit. */
@Composable
internal fun MobileDataWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: UsageViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val limit = MobileData.limitBytes(settings[OfficialSettingsSpec.DATA_LIMIT])
    val cycleDay = MobileData.cycleDay(settings[OfficialSettingsSpec.DATA_DAY])
    val read = rememberUsage(viewModel.reader, 5 * 60_000) { r -> mobileUsage(r, cycleDay) }
    val accent = LocalLauncherTheme.current.accent
    OfficialCard(
        modifier,
        onClick = { context.launchOrToast(if (read is Read.Ready) dataUsageIntent() else UsageReader.accessIntent, "la consommation de données") },
        clickLabel = "Ouvrir la consommation",
        onSettings = onSettings,
    ) {
        when (read) {
            Read.Loading -> WidgetMessage("…")
            Read.NoAccess -> WidgetMessage(ASK)
            Read.Failed -> WidgetMessage(UNAVAILABLE)
            is Read.Ready -> {
                val (today, cycle) = read.value
                Column(Modifier.fillMaxSize().padding(12.dp).semantics(mergeDescendants = true) {
                    contentDescription = "Données mobiles : ${MobileData.text(today)} aujourd'hui, ${MobileData.text(cycle)} depuis le $cycleDay"
                }) {
                    Caption("Données mobiles", Modifier.padding(end = 22.dp))
                    Figure(MobileData.text(cycle), 26f, Modifier.padding(top = 2.dp))
                    Text(if (limit != null) "sur ${MobileData.text(limit)} depuis le $cycleDay" else "depuis le $cycleDay", color = WidgetMuted, fontSize = 11.sp, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    if (limit != null) ShareBar(cycle.toFloat() / limit, Modifier.padding(bottom = 4.dp), color = if (cycle >= limit) accent else WidgetText)
                    Text("Aujourd'hui ${MobileData.text(today)}", color = WidgetMuted, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}

/** Android's data usage screen (Android 9+), or the network settings before. */
private fun dataUsageIntent(): android.content.Intent = android.content.Intent(
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) android.provider.Settings.ACTION_DATA_USAGE_SETTINGS
    else android.provider.Settings.ACTION_WIRELESS_SETTINGS,
)

/** Today's and the billing period's mobile bytes, or null. */
internal fun mobileUsage(reader: UsageReader, cycleDay: Int, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long>? {
    val now = System.currentTimeMillis()
    val today = LocalDate.now(zone)
    val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val cycleStart = MobileData.cycleStart(today, cycleDay).atStartOfDay(zone).toInstant().toEpochMilli()
    val todayBytes = reader.mobileBytes(dayStart, now) ?: return null
    val cycleBytes = reader.mobileBytes(cycleStart, now) ?: return null
    return todayBytes to cycleBytes
}

/** « Apps du moment » (T-132): the apps used longest today, opened by a tap. */
@Composable
internal fun TopAppsWidget(modifier: Modifier = Modifier, viewModel: UsageViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val reader = viewModel.reader
    val read = rememberUsage(reader, 60_000) { r -> r.today()?.let { r.topApps(it, 4) } }
    OfficialCard(modifier, onClick = if (read is Read.Ready) null else ({ context.launchOrToast(UsageReader.accessIntent, "l'accès aux données d'utilisation") })) {
        when (read) {
            Read.Loading -> WidgetMessage("…")
            Read.NoAccess -> WidgetMessage(ASK)
            Read.Failed -> WidgetMessage(UNAVAILABLE)
            is Read.Ready -> if (read.value.isEmpty()) WidgetMessage("Aucune app ouverte aujourd'hui") else {
                Column(Modifier.fillMaxSize().padding(10.dp)) {
                    Caption("Apps du jour")
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        read.value.forEach { app ->
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                    .clickable(role = Role.Button, onClickLabel = "Ouvrir ${app.label}") {
                                        reader.launchIntent(app.packageName)?.let { context.launchOrToast(it, app.label) }
                                    }
                                    .padding(vertical = 4.dp)
                                    .semantics(mergeDescendants = true) { contentDescription = "${app.label}, ${UsageDay.text(app.millis)}" },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                app.icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))) }
                                    ?: Spacer(Modifier.height(36.dp))
                                Text(app.label, color = WidgetText, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                                Text(UsageDay.text(app.millis), color = WidgetMuted, fontSize = 9.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
