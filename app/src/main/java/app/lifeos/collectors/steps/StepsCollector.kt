package app.lifeos.collectors.steps

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import app.lifeos.core.permissions.DeviceHealthChecker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

@Serializable
data class StepsPayload(
    @SerialName("delta_steps")
    val deltaSteps: Int,
    @SerialName("sensor_total")
    val sensorTotal: Long
)

@Singleton
class StepsCollector @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun hasRequiredPermission(): Boolean =
        DeviceHealthChecker.hasActivityRecognition(context)

    fun hasStepCounterSensor(): Boolean =
        DeviceHealthChecker.hasStepCounterSensor(context)

    /**
     * Reads a single cumulative step-counter sample from [Sensor.TYPE_STEP_COUNTER]
     * with a bounded timeout and immediately unregisters the listener.
     */
    suspend fun readCurrentCounter(): Long? {
        if (!hasRequiredPermission()) return null

        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            ?: return null
        val stepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
            ?: return null

        return withTimeoutOrNull(READ_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                val completed = AtomicBoolean(false)

                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent?) {
                        if (!completed.compareAndSet(false, true)) return
                        sensorManager.unregisterListener(this)
                        val reading = event?.values?.firstOrNull()?.toLong()
                        if (continuation.isActive) {
                            continuation.resume(reading)
                        }
                    }

                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                        // No-op.
                    }
                }

                continuation.invokeOnCancellation {
                    if (completed.compareAndSet(false, true)) {
                        sensorManager.unregisterListener(listener)
                    } else {
                        sensorManager.unregisterListener(listener)
                    }
                }

                val registered = runCatching {
                    sensorManager.registerListener(
                        listener,
                        stepSensor,
                        SensorManager.SENSOR_DELAY_NORMAL
                    )
                }.getOrDefault(false)

                if (!registered && completed.compareAndSet(false, true)) {
                    sensorManager.unregisterListener(listener)
                    if (continuation.isActive) {
                        continuation.resume(null)
                    }
                }
            }
        }
    }

    companion object {
        const val TYPE_STEPS_DELTA = "STEPS_DELTA"
        private const val READ_TIMEOUT_MS = 1_500L
    }
}
