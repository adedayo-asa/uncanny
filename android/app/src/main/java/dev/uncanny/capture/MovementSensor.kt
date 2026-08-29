package dev.uncanny.capture

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.sqrt

/** Movement energy is unknown for this epoch (no accelerometer, or none yet). */
const val NO_MOTION_DATA = -1.0

/**
 * Accumulates accelerometer magnitudes over one epoch. Gravity is removed by
 * subtracting the epoch's own mean magnitude, so orientation does not matter
 * and only actual movement contributes.
 */
class MovementAccumulator {
    private var count = 0
    private var sum = 0.0
    private var sumSquares = 0.0

    fun add(
        x: Float,
        y: Float,
        z: Float,
    ) {
        val magnitude = sqrt((x * x + y * y + z * z).toDouble())
        count += 1
        sum += magnitude
        sumSquares += magnitude * magnitude
    }

    /** Standard deviation of magnitude in m/s^2, or [NO_MOTION_DATA]. */
    fun energy(): Double {
        if (count < 2) return NO_MOTION_DATA
        val mean = sum / count
        val variance = sumSquares / count - mean * mean
        return sqrt(abs(variance))
    }

    fun reset() {
        count = 0
        sum = 0.0
        sumSquares = 0.0
    }
}

/**
 * Low-rate accelerometer sampling alongside audio capture. 5 Hz is enough to
 * see a turn in bed and costs far less than the microphone.
 */
class MovementSensor(
    private val sensorManager: SensorManager?,
) : SensorEventListener {
    private val accumulator = MovementAccumulator()

    fun start() {
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        sensorManager.registerListener(this, sensor, SAMPLING_PERIOD_US)
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
    }

    /** Energy since the previous call, then starts the next epoch's window. */
    fun consumeEnergy(): Double =
        synchronized(accumulator) {
            accumulator.energy().also { accumulator.reset() }
        }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.values.size < 3) return
        synchronized(accumulator) {
            accumulator.add(event.values[0], event.values[1], event.values[2])
        }
    }

    override fun onAccuracyChanged(
        sensor: Sensor?,
        accuracy: Int,
    ) = Unit

    private companion object {
        const val SAMPLING_PERIOD_US = 200_000
    }
}
