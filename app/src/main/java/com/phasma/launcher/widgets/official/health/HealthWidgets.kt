package com.phasma.launcher.widgets.official.health

import com.phasma.launcher.core.theme.safeScreenMargins
import androidx.compose.foundation.layout.PaddingValues
import com.phasma.launcher.core.theme.LocalLauncherTheme
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.PermissionController
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.widgets.official.OfficialCard
import com.phasma.launcher.widgets.official.OfficialSettingsSpec
import com.phasma.launcher.widgets.official.WidgetMessage
import com.phasma.launcher.widgets.official.WidgetMuted
import com.phasma.launcher.widgets.official.WidgetText
import com.phasma.launcher.widgets.official.launchOrToast
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

/** State of a health widget (T-92). */
sealed interface HealthUi<out T> {
    data object Loading : HealthUi<Nothing>
    /** Health Connect missing or to update; [canUseSensor]: the step counter can replace it. */
    data class NoHealthConnect(val needsUpdate: Boolean, val canUseSensor: Boolean) : HealthUi<Nothing>
    /** Health Connect is there but this widget's permissions are not granted. */
    data class NeedsPermission(val permissions: Set<String>) : HealthUi<Nothing>
    data object NeedsSensorPermission : HealthUi<Nothing>
    data class Ready<T>(val value: T) : HealthUi<T>
    data class Failed(val message: String) : HealthUi<Nothing>
}

/** Values of the health widgets (T-92), read every [PERIOD_MS] while a widget is on screen. */
@HiltViewModel
class HealthViewModel @Inject constructor(private val repository: HealthRepository) : ViewModel() {

    /** Steps of today: Health Connect when granted, else the phone's step counter ([sensorOnly] forces it). */
    fun activity(sensorOnly: Boolean): Flow<HealthUi<ActivityToday>> = flow {
        if (!sensorOnly) {
            val availability = repository.availability()
            if (availability == HealthAvailability.AVAILABLE) {
                if (repository.stepPermissions.first() in repository.granted()) {
                    emitAll(poll { repository.activityToday() })
                    return@flow
                }
                if (!repository.hasStepSensor()) {
                    emit(HealthUi.NeedsPermission(repository.stepPermissions))
                    return@flow
                }
            } else if (!repository.hasStepSensor()) {
                emit(HealthUi.NoHealthConnect(availability == HealthAvailability.NEEDS_UPDATE, canUseSensor = false))
                return@flow
            }
        }
        when {
            !repository.hasStepSensor() -> emit(HealthUi.Failed("Pas de podomètre sur ce téléphone"))
            !repository.stepSensorPermitted() -> emit(HealthUi.NeedsSensorPermission)
            else -> {
                emit(HealthUi.Loading)
                emitAll(repository.sensorSteps().map { HealthUi.Ready(it) })
            }
        }
    }

    fun week(): Flow<HealthUi<List<Pair<LocalDate, Long>>>> = gated(repository.stepPermissions) { repository.stepsWeek() }

    fun heart(): Flow<HealthUi<HeartSummary>> = gated(repository.heartPermissions) { repository.heart() }

    fun sleep(): Flow<HealthUi<SleepSummary?>> = flow {
        // No session last night is a valid answer (« Pas de nuit enregistrée »), not an error.
        emitAll(gatedNullable(repository.sleepPermissions) { repository.lastNight() })
    }

    /** Health Connect wanted, [permissions] granted, then [read] polled. */
    private fun <T : Any> gated(permissions: Set<String>, read: suspend () -> T?): Flow<HealthUi<T>> = flow {
        val availability = repository.availability()
        when {
            availability != HealthAvailability.AVAILABLE ->
                emit(HealthUi.NoHealthConnect(availability == HealthAvailability.NEEDS_UPDATE, canUseSensor = false))
            !repository.granted().containsAll(permissions) -> emit(HealthUi.NeedsPermission(permissions))
            else -> emitAll(poll(read))
        }
    }

    private fun <T> gatedNullable(permissions: Set<String>, read: suspend () -> T): Flow<HealthUi<T>> = flow {
        val availability = repository.availability()
        when {
            availability != HealthAvailability.AVAILABLE ->
                emit(HealthUi.NoHealthConnect(availability == HealthAvailability.NEEDS_UPDATE, canUseSensor = false))
            !repository.granted().containsAll(permissions) -> emit(HealthUi.NeedsPermission(permissions))
            else -> while (true) {
                emit(readOnce { HealthUi.Ready(read()) })
                delay(PERIOD_MS)
            }
        }
    }

    private fun <T : Any> poll(read: suspend () -> T?): Flow<HealthUi<T>> = flow {
        while (true) {
            emit(readOnce { read()?.let { HealthUi.Ready(it) } ?: HealthUi.Failed("Données indisponibles") })
            delay(PERIOD_MS)
        }
    }

    private suspend fun <T> readOnce(block: suspend () -> HealthUi<T>): HealthUi<T> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: SecurityException) {
        HealthUi.Failed("Autorisation retirée dans Health Connect")
    } catch (e: Exception) {
        // Health Connect throws RemoteException / IllegalStateException (quota, provider restarted).
        Log.w(TAG, "Health read failed", e)
        HealthUi.Failed("Health Connect ne répond pas")
    }

    private companion object {
        const val TAG = "HealthWidgets"
        const val PERIOD_MS = 5 * 60_000L
    }
}

private val StepsColor = Color(0xFF66BB6A)
private val HeartColor = Color(0xFFEF5350)
private val SleepColor = Color(0xFF9FA8DA)

/**
 * Collects [flow] (rebuilt after a permission answer) and draws [content] once ready; draws the
 * setup states (Health Connect to install, permissions to grant) otherwise.
 */
@Composable
private fun <T> HealthCard(
    modifier: Modifier,
    onSettings: (() -> Unit)?,
    flow: (tick: Int) -> Flow<HealthUi<T>>,
    content: @Composable (T) -> Unit,
) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val hcLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { tick++ }
    val sensorLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val source = remember(tick) { flow(tick) }
    val state by source.collectAsStateWithLifecycle(initialValue = HealthUi.Loading)
    OfficialCard(modifier, onSettings = onSettings) {
        when (val s = state) {
            HealthUi.Loading -> com.phasma.launcher.widgets.official.WidgetSkeleton(lines = 2)
            is HealthUi.Failed -> WidgetMessage(s.message)
            is HealthUi.NoHealthConnect -> SetupMessage(
                if (s.needsUpdate) "Health Connect doit être mis à jour" else "Installez Health Connect pour lire vos données de santé",
                if (s.needsUpdate) "Mettre à jour" else "Installer",
            ) {
                context.launchOrToast(
                    Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding")),
                    "le Play Store",
                )
            }
            is HealthUi.NeedsPermission -> SetupMessage(
                "Autorisez PHASMA à lire ces données dans Health Connect (activez aussi le partage dans OHealth ou votre app santé)",
                "Autoriser",
            ) { hcLauncher.launch(s.permissions) }
            HealthUi.NeedsSensorPermission -> SetupMessage("Le podomètre demande l'accès à l'activité physique", "Autoriser") {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) sensorLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
            }
            is HealthUi.Ready -> content(s.value)
        }
    }
}

@Composable
private fun SetupMessage(text: String, action: String, onAction: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = WidgetMuted, fontSize = 11.sp, textAlign = TextAlign.Center)
        TextButton(onClick = onAction) { Text(action, color = WidgetText) }
    }
}

/** « Pas du jour » (T-92): ring of the goal, steps, distance and calories. */
@Composable
fun StepsWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: HealthViewModel = hiltViewModel()) {
    val goal = HealthFormat.goal(settings[OfficialSettingsSpec.GOAL])
    val sensorOnly = settings[OfficialSettingsSpec.SOURCE] == "sensor"
    HealthCard(modifier, onSettings, { viewModel.activity(sensorOnly) }) { a ->
        val progress = HealthFormat.progress(a.steps, goal)
        BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp).semantics { contentDescription = "${a.steps} pas sur $goal" }) {
            val wide = maxWidth > maxHeight * 1.4f
            val ringSize = minOf(maxHeight, maxWidth, 96.dp)
            val ring = @Composable {
                Box(Modifier.size(ringSize), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = 6.dp.toPx()
                        drawArc(Color.White.copy(alpha = 0.15f), -90f, 360f, false, style = Stroke(stroke), topLeft = Offset(stroke / 2, stroke / 2), size = Size(size.width - stroke, size.height - stroke))
                        drawArc(StepsColor, -90f, 360f * progress, false, style = Stroke(stroke, cap = StrokeCap.Round), topLeft = Offset(stroke / 2, stroke / 2), size = Size(size.width - stroke, size.height - stroke))
                    }
                    Text(HealthFormat.steps(a.steps), color = WidgetText, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
            val details = @Composable {
                Column {
                    Text("Pas · objectif ${HealthFormat.steps(goal)}", color = WidgetMuted, fontSize = 10.sp)
                    a.distanceMeters?.let { Text(HealthFormat.distance(it), color = WidgetText, fontSize = 13.sp) }
                    a.activeKcal?.let { Text(HealthFormat.kcal(it), color = WidgetText, fontSize = 13.sp) }
                    Text(a.source.label, color = WidgetMuted, fontSize = 9.sp)
                }
            }
            if (wide) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { ring(); details() }
            } else {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) { ring() }
            }
        }
    }
}

/** « Pas de la semaine » (T-92): one bar per day, the goal as a line. */
@Composable
fun StepsWeekWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: HealthViewModel = hiltViewModel()) {
    val goal = HealthFormat.goal(settings[OfficialSettingsSpec.GOAL])
    HealthCard(modifier, onSettings, { viewModel.week() }) { days ->
        val heights = HealthFormat.bars(days.map { it.second }, goal)
        val goalLine = HealthFormat.bars(listOf(goal), maxOf(goal, days.maxOfOrNull { it.second } ?: 0)).first()
        Column(Modifier.fillMaxSize().padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 6.dp)) {
            Text("Pas · 7 jours · moyenne ${HealthFormat.steps(days.map { it.second }.average().toLong())}", color = WidgetMuted, fontSize = 10.sp)
            Row(Modifier.fillMaxWidth().weight(1f).padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                days.forEachIndexed { i, (date, steps) ->
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Canvas(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 3.dp)) {
                            val h = size.height * heights[i]
                            drawRoundRect(if (steps >= goal) StepsColor else Color.White.copy(alpha = 0.6f), Offset(0f, size.height - h), Size(size.width, h), CornerRadius(3.dp.toPx()))
                            val y = size.height * (1 - goalLine)
                            drawLine(StepsColor.copy(alpha = 0.6f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                        }
                        Text(date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.FRENCH), color = if (date == LocalDate.now()) WidgetText else WidgetMuted, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}

/** « Fréquence cardiaque » (T-92). */
@Composable
fun HeartWidget(modifier: Modifier = Modifier, viewModel: HealthViewModel = hiltViewModel()) {
    HealthCard(modifier, null, { viewModel.heart() }) { h ->
        Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("♥ Cardio", color = HeartColor, fontSize = 11.sp)
            Text(h.lastBpm?.let { "$it bpm" } ?: "—", color = WidgetText, fontSize = 24.sp, style = LocalLauncherTheme.current.displayStyle)
            h.lastAt?.let { Text("à ${it.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))}", color = WidgetMuted, fontSize = 10.sp) }
            if (h.minBpm != null && h.maxBpm != null) Text("Aujourd'hui ${h.minBpm}–${h.maxBpm}", color = WidgetMuted, fontSize = 10.sp)
        }
    }
}

/** « Sommeil » (T-92): last night's duration asleep and its times. */
@Composable
fun SleepWidget(modifier: Modifier = Modifier, viewModel: HealthViewModel = hiltViewModel()) {
    HealthCard(modifier, null, { viewModel.sleep() }) { s ->
        Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("☾ Sommeil", color = SleepColor, fontSize = 11.sp)
            if (s == null) {
                Text("Pas de nuit enregistrée", color = WidgetMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
            } else {
                Text(HealthFormat.duration(s.asleep), color = WidgetText, fontSize = 24.sp, style = LocalLauncherTheme.current.displayStyle)
                val hm = DateTimeFormatter.ofPattern("HH:mm")
                Text("${s.start.format(hm)} → ${s.end.format(hm)}", color = WidgetMuted, fontSize = 10.sp)
            }
        }
    }
}

/**
 * Why PHASMA reads health data (T-92): shown by Health Connect from its permission screen
 * (required for the permissions to be granted). Read-only, nothing leaves the phone.
 */
class HealthPrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Column(Modifier.fillMaxSize().padding(safeScreenMargins(PaddingValues())).verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("PHASMA et vos données de santé", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "PHASMA lit seulement vos pas, la distance, les calories actives, la fréquence cardiaque et le sommeil, " +
                            "pour les afficher dans les widgets santé de l'écran d'accueil. Ces données ne sont ni écrites, ni " +
                            "copiées, ni envoyées hors du téléphone. Vous pouvez retirer l'accès à tout moment dans Health Connect.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    TextButton(onClick = { finish() }) { Text("Fermer") }
                }
            }
        }
    }
}
