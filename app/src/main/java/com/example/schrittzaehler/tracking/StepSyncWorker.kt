package com.example.schrittzaehler.tracking

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.schrittzaehler.StepApp
import com.example.schrittzaehler.core.SensorSample
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Liest den Hardware-Zähler einmalig und verbucht die Differenz. Läuft auch dann, wenn der
 * Foreground-Service vom System beendet wurde. Doppelte oder verspätete Werte (Service + Worker)
 * ordnet der Zeitstempel in der Kernlogik korrekt ein.
 */
class StepSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!TrackingController.hasActivityPermission(context)) return Result.success()
        val sm = context.getSystemService(SensorManager::class.java) ?: return Result.success()
        val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return Result.success()

        val sample = withTimeoutOrNull(READ_TIMEOUT_MS) { readOnce(sm, sensor, SampleFactory(context)) }
            ?: return Result.success() // kein Wert in der Zeit: nächster Lauf holt es nach

        runCatching { (context as StepApp).repository.onSample(sample) }
            .onFailure { return Result.retry() }
        return Result.success()
    }

    private suspend fun readOnce(sm: SensorManager, sensor: Sensor, factory: SampleFactory): SensorSample =
        suspendCancellableCoroutine { cont ->
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    if (event.values.isEmpty()) return
                    sm.unregisterListener(this)
                    if (cont.isActive) cont.resume(factory.create(event.values[0], event.timestamp))
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            // On-change-Sensoren liefern nach der Registrierung den letzten bekannten Wert.
            sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            cont.invokeOnCancellation { sm.unregisterListener(listener) }
        }

    companion object {
        private const val UNIQUE_NAME = "step-sync"
        private const val READ_TIMEOUT_MS = 10_000L

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<StepSyncWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
