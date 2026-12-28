package com.example.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import kotlin.math.exp

/**
 * Universal electronic image stabilization (Software Gyro/Accel EIS) that works across
 * every Android phone — including budget/legacy devices that lack hardware OIS or EIS.
 *
 * Uses gyroscope angular-rate tremor isolation (with accelerometer high-pass fallback when no
 * gyroscope is present) and remaps axes using DisplayManager rotation so framing counter-shifts
 * stay aligned in portrait and landscape orientations without blocking intentional pans.
 */
class CameraStabilizerSensor(
    context: Context,
    private val onOffsetUpdated: (shiftX: Float, shiftY: Float, rollRad: Float) -> Unit
) : SensorEventListener {

    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val displayManager = appContext.getSystemService(DisplayManager::class.java)

    private val gyroSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val accelSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var active = false
    private var lastTimestampNs = 0L

    // Gyro state (rad & rad/s)
    private var panX = 0f
    private var panY = 0f
    private var panZ = 0f
    private var offsetX = 0f
    private var offsetY = 0f
    private var rollOffsetRad = 0f

    // Accelerometer fallback state
    private var gravX = 0f
    private var gravY = 0f
    private var velX = 0f
    private var velY = 0f

    val hasHardwareMotionSensor: Boolean
        get() = gyroSensor != null || accelSensor != null

    fun start() {
        if (active) return
        val mgr = sensorManager ?: return
        resetState()
        val chosen = gyroSensor ?: accelSensor
        if (chosen != null) {
            active = mgr.registerListener(this, chosen, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun stop() {
        if (!active) return
        active = false
        sensorManager?.unregisterListener(this)
        resetState()
        onOffsetUpdated(0f, 0f, 0f)
    }

    private fun resetState() {
        lastTimestampNs = 0L
        panX = 0f
        panY = 0f
        panZ = 0f
        offsetX = 0f
        offsetY = 0f
        rollOffsetRad = 0f
        gravX = 0f
        gravY = 0f
        velX = 0f
        velY = 0f
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!active) return
        val ts = event.timestamp
        if (lastTimestampNs == 0L) {
            lastTimestampNs = ts
            if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                gravX = event.values[0]
                gravY = event.values[1]
            }
            return
        }
        val dt = ((ts - lastTimestampNs) * 1e-9f).coerceIn(0.001f, 0.05f)
        lastTimestampNs = ts

        val rot = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val raw0 = event.values[0]
        val raw1 = event.values[1]
        val raw2 = event.values[2]

        val (axisX, axisY, axisZ) = when (rot) {
            Surface.ROTATION_90 -> Triple(-raw1, raw0, raw2)
            Surface.ROTATION_180 -> Triple(-raw0, -raw1, raw2)
            Surface.ROTATION_270 -> Triple(raw1, -raw0, raw2)
            else -> Triple(raw0, raw1, raw2)
        }

        if (event.sensor.type == Sensor.TYPE_GYROSCOPE) {
            // Separate slow intentional pan from rapid hand jitter
            val panAlpha = 1f - exp(-dt * 2.2f)
            panX += (axisX - panX) * panAlpha
            panY += (axisY - panY) * panAlpha
            panZ += (axisZ - panZ) * panAlpha

            val shakePitch = axisX - panX
            val shakeYaw = axisY - panY
            val shakeRoll = axisZ - panZ

            // Integrate counter-shift in normalized GL clip coordinates and decay smoothly toward center
            val decay = exp(-dt * 5.2f)
            offsetX = (offsetX * decay - shakeYaw * dt * 0.42f).coerceIn(-MAX_SHIFT, MAX_SHIFT)
            offsetY = (offsetY * decay + shakePitch * dt * 0.42f).coerceIn(-MAX_SHIFT, MAX_SHIFT)
            rollOffsetRad = (rollOffsetRad * decay - shakeRoll * dt * 0.50f).coerceIn(-MAX_ROLL_RAD, MAX_ROLL_RAD)

            onOffsetUpdated(offsetX, offsetY, rollOffsetRad)
        } else if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            // Band-pass tremor estimation for devices without a gyroscope
            val gravAlpha = 1f - exp(-dt * 4.0f)
            gravX += (axisX - gravX) * gravAlpha
            gravY += (axisY - gravY) * gravAlpha

            val linX = axisX - gravX
            val linY = axisY - gravY

            val velDecay = exp(-dt * 7.5f)
            velX = velX * velDecay + linX * dt
            velY = velY * velDecay + linY * dt

            val posDecay = exp(-dt * 6.0f)
            offsetX = (offsetX * posDecay - velX * 0.045f).coerceIn(-MAX_ACCEL_SHIFT, MAX_ACCEL_SHIFT)
            offsetY = (offsetY * posDecay - velY * 0.045f).coerceIn(-MAX_ACCEL_SHIFT, MAX_ACCEL_SHIFT)

            onOffsetUpdated(offsetX, offsetY, 0f)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val MAX_SHIFT = 0.046f
        private const val MAX_ACCEL_SHIFT = 0.036f
        private const val MAX_ROLL_RAD = 0.032f
        const val OVERSCAN_SCALE = 1.11f
    }
}
