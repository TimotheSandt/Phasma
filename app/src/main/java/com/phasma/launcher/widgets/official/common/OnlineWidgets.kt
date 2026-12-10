package com.phasma.launcher.widgets.official.common

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.widgets.official.OfficialCard
import com.phasma.launcher.widgets.official.OfficialSettingsSpec
import com.phasma.launcher.widgets.official.WidgetMessage
import com.phasma.launcher.widgets.official.WidgetMuted
import com.phasma.launcher.widgets.official.WidgetSkeleton
import com.phasma.launcher.widgets.official.WidgetText
import com.phasma.launcher.widgets.official.launchOrToast
import com.phasma.launcher.widgets.official.rememberNow
import com.phasma.launcher.widgets.official.WeatherPlaceSetting
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class OnlineViewModel @Inject constructor(val client: OnlineClient) : ViewModel()

/** What an online widget shows: loading, an error (no last value), or the value. */
private sealed interface Net<out T> {
    data object Loading : Net<Nothing>
    data class Error(val message: String) : Net<Nothing>
    data class Ready<T>(val value: T) : Net<T>
}

/** Loads [load] when [key] changes and every [periodMillis] while visible; keeps the last value on an error. */
@Composable
private fun <T> rememberOnline(key: Any?, periodMillis: Long, load: suspend () -> T): Net<T> {
    var state by remember(key) { mutableStateOf<Net<T>>(Net.Loading) }
    val now = rememberNow(periodMillis)
    LaunchedEffect(key, now) {
        state = try {
            Net.Ready(load())
        } catch (e: CancellationException) {
            throw e
        } catch (e: OnlineException) {
            state as? Net.Ready ?: Net.Error(e.message ?: "Service indisponible")
        } catch (e: Exception) {
            // An odd answer a parser did not expect (revue de #132): an error, not a crash.
            state as? Net.Ready ?: Net.Error("Réponse illisible")
        }
    }
    return state
}

private fun open(url: String?) = url?.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it)) }

/** « Air et UV » (T-135): European air quality index, fine particles, UV index and pollen of a place. */
@Composable
internal fun AirWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: OnlineViewModel = hiltViewModel(), places: SunViewModel = hiltViewModel()) {
    val choice = WeatherPlaceSetting.read(settings)
    var permissionTick by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionTick++ }
    val flow = remember(places, choice, permissionTick) { choice?.let { places.place(it) } }
    val place by (flow ?: remember { kotlinx.coroutines.flow.flowOf(SunPlace.Loading) }).collectAsStateWithLifecycle(initialValue = SunPlace.Loading)
    OfficialCard(modifier, onSettings = onSettings) {
        if (choice == null) {
            WidgetMessage("Touchez pour choisir une ville", Modifier.clickable(onClick = onSettings))
            return@OfficialCard
        }
        when (val p = place) {
            SunPlace.Loading -> WidgetSkeleton(lines = 2)
            SunPlace.Unknown -> WidgetMessage("Position inconnue pour l'instant")
            SunPlace.NeedsPermission -> Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("L'air de votre position demande l'accès à la position approximative", color = WidgetMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                TextButton(onClick = { ask.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }) { Text("Autoriser", color = WidgetText) }
            }
            is SunPlace.Ready -> when (val air = rememberOnline(p.place.key, 15 * 60_000L) { viewModel.client.air(p.place) }) {
                Net.Loading -> WidgetSkeleton(lines = 2)
                is Net.Error -> WidgetMessage(air.message)
                is Net.Ready -> AirBody(air.value, p.place.name)
            }
        }
    }
}

@Composable
private fun AirBody(air: AirQuality, place: String) {
    val accent = LocalLauncherTheme.current.accent
    BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
        val tall = maxHeight >= 110.dp
        Column(Modifier.fillMaxSize().semantics(mergeDescendants = true) {
            contentDescription = "Air à $place : indice ${air.aqi ?: "inconnu"}, ${air.level.orEmpty()}, UV ${air.uv?.let { "%.0f".format(Locale.ROOT, it) } ?: "inconnu"}"
        }) {
            Caption("Air · $place", Modifier.padding(end = 22.dp))
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 2.dp)) {
                Figure(air.aqi?.toString() ?: "–", if (tall) 30f else 22f)
                Text(" ${air.level.orEmpty()}", color = if ((air.aqi ?: 0) >= 60) accent else WidgetMuted, fontSize = 12.sp, maxLines = 1)
            }
            air.aqi?.let { ShareBar(it / 100f, Modifier.padding(vertical = 4.dp), color = if (it >= 60) accent else WidgetText) }
            Spacer(Modifier.weight(1f))
            air.uv?.let { Text("UV ${"%.0f".format(Locale.ROOT, it)} · ${AirQuality.uvLevel(it)}", color = WidgetText, fontSize = 12.sp, maxLines = 1) }
            if (tall) {
                val pollen = air.topPollen
                Text(
                    if (pollen == null) "Pas de pollen" else "Pollen : ${pollen.first}, ${AirQuality.pollenLevel(pollen.second)}",
                    color = WidgetMuted, fontSize = 11.sp, maxLines = 1,
                )
                air.pm25?.let { Text("PM2,5 ${"%.0f".format(Locale.ROOT, it)} µg/m³", color = WidgetMuted, fontSize = 11.sp, maxLines = 1) }
            }
        }
    }
}

/** « Taux de change » (T-135): the European Central Bank rates of a currency, the first one over 30 days. */
@Composable
internal fun ExchangeWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: OnlineViewModel = hiltViewModel()) {
    val base = Rates.codes(settings[OfficialSettingsSpec.FX_FROM]).firstOrNull() ?: "EUR"
    val targets = Rates.codes(settings[OfficialSettingsSpec.FX_TO]).filter { it != base }.ifEmpty { listOf(if (base == "USD") "EUR" else "USD") }
    val latest = rememberOnline(base + targets, 60 * 60_000L) { viewModel.client.rates(base, targets) }
    val history = rememberOnline(base + targets.first(), 6 * 60 * 60_000L) { viewModel.client.history(base, targets.first(), LocalDate.now()) }
    val accent = LocalLauncherTheme.current.accent
    OfficialCard(modifier, onSettings = onSettings) {
        when (latest) {
            Net.Loading -> WidgetSkeleton(lines = 2)
            is Net.Error -> WidgetMessage(latest.message)
            is Net.Ready -> BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
                val tall = maxHeight >= 110.dp
                val first = targets.first()
                val points = (history as? Net.Ready)?.value?.map { it.second }.orEmpty()
                val change = Rates.changePercent(points)
                Column(Modifier.fillMaxSize()) {
                    Caption("1 $base · BCE ${latest.value.date}", Modifier.padding(end = 22.dp))
                    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.semantics(mergeDescendants = true) {
                        contentDescription = "1 $base vaut ${latest.value.rates[first]?.let(Rates::text) ?: "?"} $first"
                    }) {
                        Figure(latest.value.rates[first]?.let(Rates::text) ?: "–", if (tall) 26f else 20f)
                        Text(" $first", color = WidgetMuted, fontSize = 12.sp)
                    }
                    change?.let {
                        Text("%+.1f %% sur 30 j".format(Locale.FRENCH, it), color = if (it < 0) accent else WidgetMuted, fontSize = 11.sp)
                    }
                    if (tall && points.size > 1) Sparkline(points, Modifier.fillMaxWidth().weight(1f).padding(vertical = 4.dp))
                    else Spacer(Modifier.weight(1f))
                    targets.drop(1).forEach { code ->
                        Text("$code ${latest.value.rates[code]?.let(Rates::text) ?: "–"}", color = WidgetMuted, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** A small line of [values], scaled to its own minimum and maximum. */
@Composable
internal fun Sparkline(values: List<Double>, modifier: Modifier = Modifier) {
    val ink = WidgetText
    Canvas(modifier) {
        val min = values.min()
        val span = (values.max() - min).takeIf { it > 0 } ?: 1.0
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = size.width * i / (values.size - 1)
            val y = size.height * (1 - ((v - min) / span).toFloat())
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, ink, style = Stroke(1.5f * density, cap = StrokeCap.Round))
        val lastY = size.height * (1 - ((values.last() - min) / span).toFloat())
        drawCircle(ink, 2.5f * density, Offset(size.width, lastY))
    }
}

/** « Crypto » (T-135): prices and 24-hour change of a few coins (CoinGecko). */
@Composable
internal fun CryptoWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: OnlineViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val ids = CryptoPrices.ids(settings[OfficialSettingsSpec.CRYPTO_COINS]).ifEmpty { listOf("bitcoin", "ethereum") }
    val currency = if (settings[OfficialSettingsSpec.CRYPTO_CURRENCY] == "usd") "usd" else "eur"
    val coins = rememberOnline(ids + currency, 5 * 60_000L) { viewModel.client.crypto(ids, currency) }
    val accent = LocalLauncherTheme.current.accent
    OfficialCard(modifier, onSettings = onSettings) {
        when (coins) {
            Net.Loading -> WidgetSkeleton(lines = 3)
            is Net.Error -> WidgetMessage(coins.message)
            is Net.Ready -> if (coins.value.isEmpty()) WidgetMessage("Aucune de ces monnaies trouvée") else {
                Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.SpaceEvenly) {
                    Caption("Crypto · 24 h", Modifier.padding(end = 22.dp))
                    coins.value.forEach { coin ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                                .clickable(role = Role.Button, onClickLabel = "Voir ${CryptoPrices.label(coin.id)}") {
                                    open("https://www.coingecko.com/fr/pi%C3%A8ces/${coin.id}")?.let { context.launchOrToast(it, "le navigateur") }
                                }
                                .semantics(mergeDescendants = true) {
                                    contentDescription = "${CryptoPrices.label(coin.id)} ${CryptoPrices.price(coin.price, currency)}" +
                                        (coin.change24h?.let { ", %+.1f %%".format(Locale.FRENCH, it) } ?: "")
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(CryptoPrices.label(coin.id), color = WidgetText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(CryptoPrices.price(coin.price, currency), color = WidgetText, fontSize = 12.sp, maxLines = 1)
                            coin.change24h?.let {
                                Text("%+.1f %%".format(Locale.FRENCH, it), color = if (it < 0) accent else WidgetMuted, fontSize = 11.sp, maxLines = 1,
                                    textAlign = TextAlign.End, modifier = Modifier.padding(start = 6.dp).size(width = 52.dp, height = 16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** « Fil RSS » (T-135): the latest headlines of a feed; a tap opens the article. */
@Composable
internal fun RssWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: OnlineViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val url = settings[OfficialSettingsSpec.RSS_URL]?.trim().orEmpty()
    OfficialCard(modifier, onSettings = onSettings) {
        if (!FeedParser.validUrl(url)) {
            WidgetMessage("Touchez la roue pour donner l'adresse d'un fil", Modifier.clickable(onClick = onSettings))
            return@OfficialCard
        }
        when (val feed = rememberOnline(url, 15 * 60_000L) { viewModel.client.feed(url) }) {
            Net.Loading -> WidgetSkeleton(lines = 3)
            is Net.Error -> WidgetMessage(feed.message)
            is Net.Ready -> BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
                val lines = ((maxHeight.value - 20) / 34).toInt().coerceIn(1, 8)
                Column(Modifier.fillMaxSize()) {
                    Caption(feed.value.title.ifEmpty { "Fil" }, Modifier.padding(end = 22.dp))
                    if (feed.value.items.isEmpty()) WidgetMessage("Fil vide")
                    feed.value.items.take(lines).forEach { item ->
                        Text(
                            item.title, color = WidgetText, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                                .clickable(role = Role.Button, onClickLabel = "Lire l'article") { open(item.link)?.let { context.launchOrToast(it, "le navigateur") } }
                                .padding(vertical = 3.dp),
                        )
                    }
                }
            }
        }
    }
}

/** « Wikipédia » (T-135): on this day, yesterday's most read, or an article at random; a tap opens it. */
@Composable
internal fun WikiWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: OnlineViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val mode = Wiki.modeOf(settings[OfficialSettingsSpec.WIKI_MODE])
    var turn by remember { mutableIntStateOf(0) }
    val today = LocalDate.now()
    val entries = rememberOnline(mode to today, 60 * 60_000L) { viewModel.client.wiki(mode, today) }
    val ready = (entries as? Net.Ready)?.value.orEmpty()
    val entry = ready.getOrNull(if (ready.isEmpty()) 0 else turn % ready.size)
    OfficialCard(
        modifier,
        onClick = { open(entry?.url)?.let { context.launchOrToast(it, "Wikipédia") } },
        clickLabel = "Lire sur Wikipédia",
        onSettings = onSettings,
    ) {
        when {
            entries is Net.Loading -> WidgetSkeleton(lines = 3)
            entries is Net.Error -> WidgetMessage(entries.message)
            entry == null -> WidgetMessage("Rien aujourd'hui")
            else -> Column(Modifier.fillMaxSize().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 22.dp)) {
                    Caption(mode.label, Modifier.weight(1f))
                    if (ready.size > 1) {
                        Text("›", color = WidgetText, fontSize = 18.sp, modifier = Modifier.clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = "Suivant") { turn++ }.padding(horizontal = 8.dp))
                    }
                }
                Text(entry.heading, color = LocalLauncherTheme.current.accent, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                Text(entry.text, color = WidgetText, fontSize = 12.sp, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(top = 2.dp))
            }
        }
    }
}

