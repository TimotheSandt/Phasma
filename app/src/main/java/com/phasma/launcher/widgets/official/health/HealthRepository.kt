package com.phasma.launcher.widgets.official.health

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.phasma.launcher.widgets.official.OfficialSettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Health Connect on this phone (T-92). */
enum class HealthAvailability { AVAILABLE, NEEDS_UPDATE, UNAVAILABLE }

/**
 * Health data of the widgets (T-92): read-only access to Health Connect, which gathers what OHealth
 * (OnePlus), Samsung Health, Google Fit… write; OHealth has no public API of its own (checked
 * 2026-12-02, docs/QUESTIONS.md Q-45). Every read is done while a widget is on screen (the
 * launcher is then in the foreground, as Health Connect requires).
 */
@Singleton
class HealthRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: OfficialSettingsStore,
) {

    val stepPermissions: Set<String> = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
    )
    val heartPermissions: Set<String> = setOf(HealthPermission.getReadPermission(HeartRateRecord::class))
    val sleepPermissions: Set<String> = setOf(HealthPermission.getReadPermission(SleepSessionRecord::class))
    val allPermissions: Set<String> = stepPermissions + heartPermissions + sleepPermissions

    fun availability(): HealthAvailability = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthAvailability.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthAvailability.NEEDS_UPDATE
        else -> HealthAvailability.UNAVAILABLE
    }

    private fun client(): HealthConnectClient? =
        if (availability() == HealthAvailability.AVAILABLE) HealthConnectClient.getOrCreate(context) else null

    suspend fun granted(): Set<String> = try {
        client()?.permissionController?.getGrantedPermissions().orEmpty()
    } catch (e: Exception) {
        // The provider can be killed or updated while asked; treat as nothing granted.
        Log.w(TAG, "Health Connect permissions not read", e)
        emptySet()
    }

    private fun zone(): ZoneId = ZoneId.systemDefault()

    /** Steps, distance and active calories since midnight; null without Health Connect or its step permission. */
    suspend fun activityToday(): ActivityToday? {
        val client = client() ?: return null
        val granted = granted()
        if (HealthPermission.getReadPermission(StepsRecord::class) !in granted) return null
        val start = LocalDate.now().atStartOfDay(zone()).toInstant()
        val metrics = buildSet {
            add(StepsRecord.COUNT_TOTAL)
            if (HealthPermission.getReadPermission(DistanceRecord::class) in granted) add(DistanceRecord.DISTANCE_TOTAL)
            if (HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class) in granted) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
        }
        val result = client.aggregate(AggregateRequest(metrics, TimeRangeFilter.between(start, Instant.now())))
        return ActivityToday(
            steps = result[StepsRecord.COUNT_TOTAL] ?: 0,
            distanceMeters = result[DistanceRecord.DISTANCE_TOTAL]?.inMeters,
            activeKcal = result[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories,
            source = StepSource.HEALTH_CONNECT,
        )
    }

    /** Steps of the last 7 days, oldest first (today last); null without the permission. */
    suspend fun stepsWeek(): List<Pair<LocalDate, Long>>? {
        val client = client() ?: return null
        if (HealthPermission.getReadPermission(StepsRecord::class) !in granted()) return null
        val today = LocalDate.now()
        val first = today.minusDays(6)
        val groups = client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(first.atStartOfDay(), LocalDateTime.now()),
                timeRangeSlicer = Period.ofDays(1),
            ),
        )
        val byDay = groups.associate { it.startTime.toLocalDate() to (it.result[StepsRecord.COUNT_TOTAL] ?: 0L) }
        return (0..6).map { first.plusDays(it.toLong()) }.map { it to (byDay[it] ?: 0L) }
    }

    /** Last heart rate of the last 24 h, and today's min / max; null without the permission. */
    suspend fun heart(): HeartSummary? {
        val client = client() ?: return null
        if (heartPermissions.first() !in granted()) return null
        val now = Instant.now()
        val records = client.readRecords(
            ReadRecordsRequest(
                recordType = HeartRateRecord::class,
                timeRangeFilter = TimeRangeFilter.between(now.minus(Duration.ofHours(24)), now),
                ascendingOrder = false,
                pageSize = 20,
            ),
        ).records
        val last = records.flatMap { it.samples }.maxByOrNull { it.time }
        val start = LocalDate.now().atStartOfDay(zone()).toInstant()
        val today = client.aggregate(
            AggregateRequest(setOf(HeartRateRecord.BPM_MIN, HeartRateRecord.BPM_MAX), TimeRangeFilter.between(start, now)),
        )
        return HeartSummary(
            lastBpm = last?.beatsPerMinute,
            lastAt = last?.time?.atZone(zone())?.toLocalDateTime(),
            minBpm = today[HeartRateRecord.BPM_MIN],
            maxBpm = today[HeartRateRecord.BPM_MAX],
        )
    }

    /** Latest sleep session ended since 18:00 yesterday; null without the permission or a session. */
    suspend fun lastNight(): SleepSummary? {
        val client = client() ?: return null
        if (sleepPermissions.first() !in granted()) return null
        val from = HealthFormat.nightWindowStart(LocalDate.now()).atZone(zone()).toInstant()
        val session = client.readRecords(
            ReadRecordsRequest(
                recordType = SleepSessionRecord::class,
                timeRangeFilter = TimeRangeFilter.between(from, Instant.now()),
                ascendingOrder = false,
                pageSize = 5,
            ),
        ).records.maxByOrNull { it.endTime } ?: return null
        val awake = session.stages
            .filter { it.stage == SleepSessionRecord.STAGE_TYPE_AWAKE || it.stage == SleepSessionRecord.STAGE_TYPE_OUT_OF_BED }
            .fold(Duration.ZERO) { acc, s -> acc + Duration.between(s.startTime, s.endTime) }
        return SleepSummary(
            start = session.startTime.atZone(zone()).toLocalDateTime(),
            end = session.endTime.atZone(zone()).toLocalDateTime(),
            asleep = Duration.between(session.startTime, session.endTime) - awake,
        )
    }

    // ---- Phone step counter (fallback without Health Connect) ----

    fun hasStepSensor(): Boolean = context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    fun stepSensorPermitted(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    /**
     * Today's steps from the step counter while collected (the sensor is unregistered when the
     * widget leaves the screen). The day's base is kept in DataStore ([StepCounterDay]).
     */
    fun sensorSteps(): Flow<ActivityToday> = callbackFlow {
        val manager = context.getSystemService(SensorManager::class.java)
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (manager == null || sensor == null || !stepSensorPermitted()) {
            close()
            return@callbackFlow
        }
        var state = StepCounterDay.fromSettings(settings.observe(PEDOMETER_KEY).first())
        state?.let { if (it.date == LocalDate.now()) trySend(ActivityToday(it.steps, source = StepSource.PHONE_SENSOR)) }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val next = StepCounterDay.update(state, event.values.firstOrNull() ?: return, LocalDate.now())
                state = next
                trySend(ActivityToday(next.steps, source = StepSource.PHONE_SENSOR))
                launchSave(next)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        awaitClose { manager.unregisterListener(listener) }
    }

    /**
     * Today's steps from the step counter, read once (T-99): listens up to 3 s for the sensor's
     * current count, else the day's last stored count; null without sensor or permission.
     */
    suspend fun sensorStepsNow(): ActivityToday? {
        if (!hasStepSensor() || !stepSensorPermitted()) return null
        var latest: ActivityToday? = null
        withTimeoutOrNull(3_000) { sensorSteps().collect { latest = it } }
        return latest
    }

    private var pendingSave: StepCounterDay? = null
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Saves at most one state at a time (the sensor can fire every step). */
    private fun launchSave(state: StepCounterDay) {
        synchronized(this) {
            val idle = pendingSave == null
            pendingSave = state
            if (!idle) return
        }
        saveScope.launch {
            delay(5_000)
            val toSave = synchronized(this@HealthRepository) { pendingSave.also { pendingSave = null } } ?: return@launch
            try {
                settings.update(PEDOMETER_KEY) { old -> old + toSave.toSettings() }
            } catch (e: java.io.IOException) {
                Log.w(TAG, "Step counter base not saved", e)
            }
        }
    }

    companion object {
        private const val TAG = "HealthWidgets"
        /** Settings key (not a widget id) shared by every step widget. */
        const val PEDOMETER_KEY = "shared-pedometer"
    }
}
