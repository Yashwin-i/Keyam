package com.example.bthid

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs

class GyroController(
    context: Context,
    private val onMove: (dx: Int, dy: Int) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gyroSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val hasGyro: Boolean
        get() = gyroSensor != null

    @Volatile
    var sensitivity: Float = 0.8f

    @Volatile
    var isPaused: Boolean = false

    private var isRunning = false
    private var lastTimestamp = 0L
    private var accX = 0f
    private var accY = 0f

    // Filters out tiny resting sensor drift (rad/s)
    private val deadzone = 0.035f
    private val baseScale = 1400f

    fun start() {
        if (isRunning || gyroSensor == null) return
        lastTimestamp = 0L
        accX = 0f
        accY = 0f
        isRunning = sensorManager.registerListener(
            this,
            gyroSensor,
            SensorManager.SENSOR_DELAY_GAME
        )
    }

    fun stop() {
        if (!isRunning) return
        sensorManager.unregisterListener(this)
        isRunning = false
        lastTimestamp = 0L
        accX = 0f
        accY = 0f
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_GYROSCOPE) return

        if (lastTimestamp == 0L) {
            lastTimestamp = event.timestamp
            return
        }

        val dt = ((event.timestamp - lastTimestamp) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastTimestamp = event.timestamp

        if (isPaused) {
            accX = 0f
            accY = 0f
            return
        }

        // Phone held like a remote: Z-axis yaw = left/right, X-axis pitch = up/down
        val rawYaw = -event.values[2]
        val rawPitch = -event.values[0]

        val yaw = if (abs(rawYaw) < deadzone) 0f else rawYaw
        val pitch = if (abs(rawPitch) < deadzone) 0f else rawPitch

        if (yaw == 0f && pitch == 0f) return

        val scale = baseScale * sensitivity
        accX += yaw * dt * scale
        accY += pitch * dt * scale

        val dx = accX.toInt()
        val dy = accY.toInt()
        if (dx != 0 || dy != 0) {
            accX -= dx
            accY -= dy
            onMove(dx, dy)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}