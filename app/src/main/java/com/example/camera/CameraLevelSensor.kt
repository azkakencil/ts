package com.example.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import kotlin.math.atan2

/**
 * Hardware accelerometer/gravity horizon level listener with DisplayManager axis remapping
 * (compliant across API 24-37+).
 */
class CameraLevelSensor(
    context: Context,
    private val onRollDegreesChanged: (Float) -> Unit
) : SensorEventListener {

    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val displayManager = appContext.getSystemService(DisplayManager::class.java)
    private val gravitySensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var smoothedDeg = 0f
    private var registered = false

    fun start() {
        if (registered || gravitySensor == null) return
        registered = sensorManager?.registerListener(
            this,
            gravitySensor,
            SensorManager.SENSOR_DELAY_UI
        ) == true
    }

    fun stop() {
        if (!registered) return
        runCatching { sensorManager?.unregisterListener(this) }
        registered = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        val rawX = event.values[0]
        val rawY = event.values[1]
        val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val (rx, ry) = when (rotation) {
            Surface.ROTATION_90 -> -rawY to rawX
            Surface.ROTATION_180 -> -rawX to -rawY
            Surface.ROTATION_270 -> rawY to -rawX
            else -> rawX to rawY
        }
        // Roll angle relative to portrait upright horizon
        val angleDeg = Math.toDegrees(atan2(rx.toDouble(), ry.toDouble())).toFloat()
        val delta = angleDeg - smoothedDeg
        if (kotlin.math.abs(delta) > 180f) {
            smoothedDeg = angleDeg
        } else {
            smoothedDeg += delta * 0.22f
        }
        onRollDegreesChanged(smoothedDeg)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
