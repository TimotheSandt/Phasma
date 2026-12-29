package com.phasma.launcher.widgets.official.common

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** State of the toggles of « Réglages rapides » (T-131). */
data class QuickState(val torch: Boolean, val dnd: Boolean, val ringer: Ringer, val rotation: Boolean)

/**
 * Reads and changes what the device widgets show (T-131): storage, memory, network, torch,
 * Ne pas déranger, ringer, auto-rotation, compass. Used by the widgets and by
 * `OfficialDataRefresher` for the conditions. No permission at install: changing Ne pas déranger
 * (and the silent ringer) needs the notification policy access, the rotation the « modifier les
 * paramètres système » access, both asked from the widget.
 */
@Singleton
class DeviceReader @Inject constructor(@ApplicationContext private val context: Context) {
    private val cameras = context.getSystemService(CameraManager::class.java)
    private val torchState = MutableStateFlow(false)
    private var torchCamera: String? = null
    private var torchWatched = false

    fun stats(): DeviceStats {
        val fs = StatFs(Environment.getDataDirectory().path)
        val mem = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(mem)
        return DeviceStats(fs.totalBytes, fs.availableBytes, mem.totalMem, mem.availMem, SystemClock.elapsedRealtime())
    }

    fun connection(): ConnectionInfo {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        return ConnectionInfo.of(
            hasNetwork = caps != null,
            wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
            cellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true,
            ethernet = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true,
            vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true,
            notMetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true,
            airplane = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1,
        )
    }

    /** Torch on or off, followed from the camera service once asked for. */
    fun torch(): StateFlow<Boolean> {
        watchTorch()
        return torchState
    }

    @Synchronized
    private fun watchTorch() {
        if (torchWatched || cameras == null) return
        torchWatched = true
        torchCamera = runCatching {
            cameras.cameraIdList.firstOrNull { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        }.getOrNull()
        cameras.registerTorchCallback(object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == torchCamera) torchState.value = enabled
            }
        }, Handler(Looper.getMainLooper()))
    }

    fun hasTorch(): Boolean {
        watchTorch()
        return torchCamera != null
    }

    /** False when there is no flash or the camera is in use. */
    fun setTorch(on: Boolean): Boolean {
        val id = torchCamera ?: return false
        return try {
            cameras?.setTorchMode(id, on)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Torch refused", e)
            false
        }
    }

    private val notifications get() = context.getSystemService(NotificationManager::class.java)
    private val audio get() = context.getSystemService(AudioManager::class.java)

    fun canChangeDnd(): Boolean = notifications?.isNotificationPolicyAccessGranted == true

    fun canChangeRotation(): Boolean = Settings.System.canWrite(context)

    fun quick(): QuickState = QuickState(
        torch = torch().value,
        dnd = (notifications?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL) != NotificationManager.INTERRUPTION_FILTER_ALL,
        ringer = when (audio?.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> Ringer.SILENT
            AudioManager.RINGER_MODE_VIBRATE -> Ringer.VIBRATE
            else -> Ringer.NORMAL
        },
        rotation = Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1,
    )

    /** Ne pas déranger on (priority only) or off; false without the access. */
    fun setDnd(on: Boolean): Boolean {
        if (!canChangeDnd()) return false
        notifications?.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
        return true
    }

    fun setRinger(mode: Ringer): Boolean = try {
        audio?.ringerMode = when (mode) {
            Ringer.NORMAL -> AudioManager.RINGER_MODE_NORMAL
            Ringer.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
            Ringer.SILENT -> AudioManager.RINGER_MODE_SILENT
        }
        true
    } catch (e: SecurityException) {
        false // silent while Ne pas déranger may not be changed
    }

    fun setRotation(on: Boolean): Boolean {
        if (!canChangeRotation()) return false
        return Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (on) 1 else 0)
    }

    /** The rotation-vector sensor, or null when the phone has no compass. */
    fun headingSensor(): Sensor? = context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    /** One heading reading (degrees from north), or null without a sensor or within 2 s. */
    suspend fun headingOnce(): Float? {
        val sensors = context.getSystemService(SensorManager::class.java) ?: return null
        val sensor = headingSensor() ?: return null
        return withTimeoutOrNull(2_000) {
            suspendCancellableCoroutine { cont ->
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        sensors.unregisterListener(this)
                        if (cont.isActive) cont.resume(azimuth(event.values))
                    }

                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                }
                sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                cont.invokeOnCancellation { sensors.unregisterListener(listener) }
            }
        }
    }

    companion object {
        private const val TAG = "DeviceWidgets"

        /** Azimuth in degrees (0 = north) of a rotation vector. */
        fun azimuth(rotationVector: FloatArray): Float {
            val matrix = FloatArray(9)
            SensorManager.getRotationMatrixFromVector(matrix, rotationVector)
            val orientation = FloatArray(3)
            SensorManager.getOrientation(matrix, orientation)
            return Compass.normalize(Math.toDegrees(orientation[0].toDouble()).toFloat())
        }

        val panelsAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    }
}
