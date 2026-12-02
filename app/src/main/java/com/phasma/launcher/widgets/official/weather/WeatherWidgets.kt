package com.phasma.launcher.widgets.official.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.widgets.dsl.render.drawWeatherIcon
import com.phasma.launcher.widgets.official.OfficialCard
import com.phasma.launcher.widgets.official.WeatherPlaceSetting
import com.phasma.launcher.widgets.official.WidgetMessage
import com.phasma.launcher.widgets.official.WidgetMuted
import com.phasma.launcher.widgets.official.WidgetText
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** State of a weather widget (T-91). */
sealed interface WeatherUi {
    data object Loading : WeatherUi
    data object NeedsLocationPermission : WeatherUi
    data class Ready(val place: String, val forecast: Forecast, val error: String? = null) : WeatherUi
    data class Failed(val message: String) : WeatherUi
}

/**
 * Coarse position of the phone (T-91): the last known one when it is less than [MAX_AGE_MS] old,
 * else a fresh one (network provider, at most 20 s). Null without the permission or a fix.
 */
@Singleton
class DeviceLocation @Inject constructor(@ApplicationContext private val context: Context) {

    fun permitted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // checked by permitted()
    suspend fun current(): GeoPlace? {
        if (!permitted()) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = manager.getProviders(true)
        val last = providers.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < MAX_AGE_MS) return last.toPlace()
        val provider = listOf(LocationManager.NETWORK_PROVIDER, "fused", LocationManager.GPS_PROVIDER)
            .firstOrNull { it in providers } ?: return last?.toPlace()
        val fresh = withTimeoutOrNull(20_000) {
            suspendCancellableCoroutine<Location?> { cont ->
                val signal = androidx.core.os.CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                try {
                    LocationManagerCompat.getCurrentLocation(manager, provider, signal, EXECUTOR) { cont.resume(it) }
                } catch (e: SecurityException) {
                    cont.resume(null)
                } catch (e: IllegalArgumentException) {
                    cont.resume(null)
                }
            }
        }
        return (fresh ?: last)?.toPlace()
    }

    private fun Location.toPlace() = GeoPlace("Ma position", latitude, longitude)

    private companion object {
        const val MAX_AGE_MS = 30 * 60_000L
        val EXECUTOR = Executors.newSingleThreadExecutor()
    }
}

/** Forecasts of the weather widgets (T-91), every 15 min while one is on screen. */
@HiltViewModel
class WeatherViewModel @Inject constructor(
    private val source: OpenMeteoClient,
    private val location: DeviceLocation,
) : ViewModel() {

    suspend fun search(name: String): List<GeoPlace> = source.search(name)

    fun locationPermitted(): Boolean = location.permitted()

    fun forecast(choice: WeatherPlaceSetting.Choice): Flow<WeatherUi> = flow {
        var last: WeatherUi.Ready? = null
        while (true) {
            val next = try {
                val place = when (choice) {
                    is WeatherPlaceSetting.Choice.Fixed -> choice.place
                    WeatherPlaceSetting.Choice.Here -> if (!location.permitted()) {
                        emit(WeatherUi.NeedsLocationPermission)
                        null
                    } else {
                        location.current() ?: throw WeatherException("Position inconnue pour l'instant")
                    }
                }
                place?.let { WeatherUi.Ready(it.name, source.forecast(it)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: WeatherException) {
                Log.w(TAG, "Weather refresh failed: ${e.message}")
                last?.copy(error = e.message) ?: WeatherUi.Failed(e.message ?: "Météo indisponible")
            }
            if (next != null) {
                if (next is WeatherUi.Ready && next.error == null) last = next
                emit(next)
            }
            delay(if (next is WeatherUi.Ready && next.error == null) OpenMeteoClient.TTL_MILLIS else RETRY_MS)
        }
    }

    private companion object {
        const val TAG = "WeatherWidget"
        const val RETRY_MS = 60_000L
    }
}

private val FR = Locale.FRENCH
private val HOUR = DateTimeFormatter.ofPattern("HH'h'", FR)
private val DAY = DateTimeFormatter.ofPattern("EEE", FR)
private val Sun = Color(0xFFFFD54F)
private val Rain = Color(0xFF81D4FA)

private fun deg(value: Double) = "${value.roundToInt()}°"

@Composable
private fun WeatherIcon(code: Int, isDay: Boolean, size: androidx.compose.ui.unit.Dp) {
    val name = WeatherCodes.icon(code, isDay)
    val tint = when (name) {
        "sun" -> Sun
        "rain", "storm" -> Rain
        else -> Color.White
    }
    Canvas(Modifier.size(size)) { drawWeatherIcon(name, tint) }
}

private class WeatherHandle(val state: WeatherUi, val askPermission: () -> Unit)

@Composable
private fun rememberWeather(choice: WeatherPlaceSetting.Choice, viewModel: WeatherViewModel): WeatherHandle {
    var permissionTick by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionTick++ }
    val flow = remember(viewModel, choice, permissionTick) { viewModel.forecast(choice) }
    val state by flow.collectAsStateWithLifecycle(initialValue = WeatherUi.Loading)
    return WeatherHandle(state) { launcher.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }
}

/** Card body of a weather widget that is not ready: setup, permission, loading or error. True when drawn. */
@Composable
private fun drawNotReady(handle: WeatherHandle?, onSettings: () -> Unit): Boolean {
    val state = handle?.state
    when {
        handle == null -> WidgetMessage("Touchez pour choisir une ville", Modifier.clickable(onClick = onSettings))
        state == WeatherUi.Loading -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.size(20.dp), color = WidgetMuted, strokeWidth = 2.dp)
        }
        state == WeatherUi.NeedsLocationPermission -> Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("La météo de votre position demande l'accès à la position approximative", color = WidgetMuted, fontSize = 12.sp)
            TextButton(onClick = handle.askPermission) { Text("Autoriser", color = WidgetText) }
        }
        state is WeatherUi.Failed -> WidgetMessage(state.message)
        else -> return false
    }
    return true
}

/** « Météo » (T-91): now, today's min / max, the next hours and the rain in the coming two hours. */
@Composable
fun WeatherWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: WeatherViewModel = hiltViewModel()) {
    val choice = WeatherPlaceSetting.read(settings)
    val handle = choice?.let { rememberWeather(it, viewModel) }
    OfficialCard(modifier, onSettings = onSettings) {
        if (drawNotReady(handle, onSettings)) return@OfficialCard
        val ready = handle?.state as WeatherUi.Ready
        val f = ready.forecast
        val today = f.days.firstOrNull()
        val now = LocalDateTime.now()
        val rain = RainNowcast.sentence(f.quarters, now)
        val description = "Météo ${ready.place} : ${deg(f.current.temperature)}, ${WeatherCodes.label(f.current.code)}"
        BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp).semantics { contentDescription = description }) {
            val wide = maxWidth >= 220.dp
            val tall = maxHeight >= 110.dp
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WeatherIcon(f.current.code, f.current.isDay, if (tall) 44.dp else 28.dp)
                    Column(Modifier.weight(1f)) {
                        Text(deg(f.current.temperature), color = WidgetText, fontSize = if (tall) 30.sp else 22.sp, fontWeight = FontWeight.Light)
                        Text(ready.place, color = WidgetMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (wide || tall) Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(end = 18.dp)) {
                        Text(WeatherCodes.label(f.current.code), color = WidgetText, fontSize = 12.sp, maxLines = 1)
                        today?.let { Text("${deg(it.min)} / ${deg(it.max)}", color = WidgetMuted, fontSize = 11.sp) }
                        f.current.apparent?.let { if (wide) Text("Ressenti ${deg(it)}", color = WidgetMuted, fontSize = 10.sp) }
                    }
                }
                if (tall) {
                    val line = rain ?: ready.error ?: today?.let { d ->
                        listOfNotNull(d.sunrise?.let { "Lever ${it.toLocalTime()}" }, d.sunset?.let { "coucher ${it.toLocalTime()}" }).joinToString(", ").ifEmpty { null }
                    }
                    line?.let { Text(it, color = if (rain != null) Rain else WidgetMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                if (wide && tall) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        f.hours.filter { it.time.isAfter(now.minusHours(1)) }.take(6).forEach { h ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(h.time.format(HOUR), color = WidgetMuted, fontSize = 10.sp)
                                WeatherIcon(h.code, h.time.hour in 7..20, 18.dp)
                                Text(deg(h.temperature), color = WidgetText, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** « Prévisions 7 jours » (T-91): one column (wide) or line (narrow) per day. */
@Composable
fun WeatherWeekWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: WeatherViewModel = hiltViewModel()) {
    val choice = WeatherPlaceSetting.read(settings)
    val handle = choice?.let { rememberWeather(it, viewModel) }
    OfficialCard(modifier, onSettings = onSettings) {
        if (drawNotReady(handle, onSettings)) return@OfficialCard
        val ready = handle?.state as WeatherUi.Ready
        val days = ready.forecast.days.take(7)
        val today = LocalDate.now()
        BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp)) {
            val columns = maxWidth >= 220.dp && maxWidth > maxHeight
            Column(Modifier.fillMaxSize()) {
                Text(ready.place + (ready.error?.let { " · $it" } ?: ""), color = WidgetMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (columns) {
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        days.forEach { d ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(if (d.date == today) "auj." else d.date.format(DAY), color = WidgetMuted, fontSize = 10.sp)
                                WeatherIcon(d.code, true, 22.dp)
                                Text(deg(d.max), color = WidgetText, fontSize = 12.sp)
                                Text(deg(d.min), color = WidgetMuted, fontSize = 11.sp)
                                d.rainChance?.takeIf { it >= 20 }?.let { Text("$it %", color = Rain, fontSize = 9.sp) }
                            }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.SpaceEvenly) {
                        days.forEach { d ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (d.date == today) "auj." else d.date.format(DAY), color = WidgetMuted, fontSize = 11.sp, modifier = Modifier.width(36.dp))
                                WeatherIcon(d.code, true, 16.dp)
                                Text(d.rainChance?.takeIf { it >= 20 }?.let { " $it %" } ?: "", color = Rain, fontSize = 10.sp, modifier = Modifier.weight(1f))
                                Text("${deg(d.min)} / ${deg(d.max)}", color = WidgetText, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Place editor of the weather settings (T-91): « Ma position » or a city found by name. Writes the
 * keys of [WeatherPlaceSetting] into [values].
 */
@Composable
fun PlaceEditor(label: String, values: MutableMap<String, String>, viewModel: WeatherViewModel = hiltViewModel()) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<GeoPlace>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    val choice = WeatherPlaceSetting.read(values)
    fun set(next: WeatherPlaceSetting.Choice) {
        WeatherPlaceSetting.KEYS.forEach { values.remove(it) }
        values.putAll(WeatherPlaceSetting.write(next))
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) set(WeatherPlaceSetting.Choice.Here) else message = "Position refusée : choisissez une ville"
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(
            when (choice) {
                null -> "Aucun lieu choisi"
                WeatherPlaceSetting.Choice.Here -> "Ma position"
                is WeatherPlaceSetting.Choice.Fixed -> choice.place.name
            },
            style = MaterialTheme.typography.bodyLarge,
        )
        FilterChip(
            selected = choice == WeatherPlaceSetting.Choice.Here,
            onClick = {
                if (viewModel.locationPermitted()) set(WeatherPlaceSetting.Choice.Here)
                else permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            },
            label = { Text("Ma position") },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Ville") }, singleLine = true, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                scope.launch {
                    message = null
                    results = try {
                        viewModel.search(query).also { if (it.isEmpty()) message = "Aucune ville trouvée" }
                    } catch (e: WeatherException) {
                        message = e.message
                        emptyList()
                    }
                }
            }) { Text("Chercher") }
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        results.forEach { place ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        set(WeatherPlaceSetting.Choice.Fixed(place))
                        results = emptyList()
                        query = ""
                    }
                    .padding(vertical = 6.dp),
            ) {
                Text(place.name)
                if (place.detail.isNotEmpty()) Text(place.detail, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
