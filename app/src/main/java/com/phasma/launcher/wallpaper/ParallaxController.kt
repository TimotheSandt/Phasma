package com.phasma.launcher.wallpaper

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offset for parallax effect, in dp.
 */
data class ParallaxOffset(val x: Float = 0f, val y: Float = 0f)

/**
 * Controls parallax effect using the device's accelerometer/gravity sensor.
 *
 * Parameters:
 *  - Sensor: TYPE_ACCELEROMETER or TYPE_GRAVITY
 *  - Frequency: SENSOR_DELAY_GAME (~20ms)
 *  - Smoothing: Low-pass filter alpha 0.1–0.4
 *  - Max amplitude: ±20dp per layer (configurable)
 *  - Layer factor: Layer N × 0.5 (deeper layers move less)
 */
@Singleton
class ParallaxController @Inject constructor(
    @ApplicationContext private val context: Context
) : SensorEventListener {

    companion object {
        /**
         * Share of the device tilt applied to a depth layer: the front layer (index 0) moves fully,
         * the deepest one about half. Safe for an empty or single-layer list.
         */
        fun layerFactor(layerIndex: Int, totalLayers: Int): Float {
            if (totalLayers <= 0) return 1f
            return 1f - (layerIndex.toFloat() / totalLayers) * 0.5f
        }

        private const val LOW_PASS_ALPHA = 0.15f
        /** Default maximum tilt-driven translation of the front layer, in dp (spec 02 §4.2). */
        const val MAX_OFFSET_DP = 20f
    }

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val _offset = MutableStateFlow(ParallaxOffset())
    val offset: StateFlow<ParallaxOffset> = _offset.asStateFlow()

    private var filteredX = 0f
    private var filteredY = 0f

    /** Largest shift of the front layer, in dp ([ParallaxSettings], T-64). */
    @Volatile
    var maxOffsetDp: Float = MAX_OFFSET_DP

    fun start() {
        gravitySensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    /** Parallax turned off ([ParallaxSettings]): stops the sensor and puts the layers back in place. */
    fun stopAndReset() {
        stop()
        filteredX = 0f
        filteredY = 0f
        _offset.value = ParallaxOffset()
    }

    /**
     * Get the parallax offset for a specific depth layer.
     * Deeper layers (higher index) move less.
     */
    fun getOffsetForLayer(layerIndex: Int, totalLayers: Int): ParallaxOffset {
        val factor = layerFactor(layerIndex, totalLayers)
        val current = _offset.value
        return ParallaxOffset(
            x = current.x * factor,
            y = current.y * factor
        )
    }

    override fun onSensorChanged(event: SensorEvent?) {
        event ?: return
        val rawX = event.values[0]
        val rawY = event.values[1]

        // Low-pass filter for smoothing
        filteredX = filteredX + LOW_PASS_ALPHA * (rawX - filteredX)
        filteredY = filteredY + LOW_PASS_ALPHA * (rawY - filteredY)

        // Normalize to ±MAX_OFFSET_DP range
        val normalizedX = (filteredX / 9.81f).coerceIn(-1f, 1f) * maxOffsetDp
        val normalizedY = (filteredY / 9.81f).coerceIn(-1f, 1f) * maxOffsetDp

        _offset.value = ParallaxOffset(normalizedX, normalizedY)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // Not needed
    }
}
