package com.example.schrittzaehler.tracking

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.schrittzaehler.R
import com.example.schrittzaehler.StepApp
import com.example.schrittzaehler.core.SensorSample
import com.example.schrittzaehler.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import java.text.NumberFormat

/**
 * Foreground-Service, der TYPE_STEP_COUNTER abonniert und jeden Messwert seriell ins Repository schreibt.
 *
 * Zuverlässigkeit beruht auf drei Ebenen:
 * 1. Der Hardware-Zähler läuft auch ohne App weiter; wir speichern nur Differenzen zum letzten Stand.
 * 2. Dieser Service (START_STICKY, Neustart per [BootReceiver]) hält die Erfassung nahezu live.
 * 3. [StepSyncWorker] liest den Zähler zusätzlich periodisch, falls der Service beendet wurde.
 */
class StepCounterService : Service(), SensorEventListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Sensor-Events kommen in Reihenfolge an. Ein Channel mit genau einem Konsumenten erhält diese
    // Reihenfolge; mehrere scope.launch-Aufrufe auf Dispatchers.Default würden sie vertauschen können.
    private val samples = Channel<SensorSample>(Channel.UNLIMITED)

    private var sensorManager: SensorManager? = null
    private var registered = false
    private var startFailed = false
    private lateinit var sampleFactory: SampleFactory
    private val numberFormat: NumberFormat = NumberFormat.getIntegerInstance()

    private val repository get() = (application as StepApp).repository

    override fun onCreate() {
        super.onCreate()
        sampleFactory = SampleFactory(this)
        createChannel()
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(null),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH,
            )
        } catch (e: Exception) {
            // z. B. SecurityException, wenn ACTIVITY_RECOGNITION zwischenzeitlich entzogen wurde.
            Log.e(TAG, "startForeground fehlgeschlagen", e)
            startFailed = true
            stopSelf()
            return
        }

        scope.launch {
            for (sample in samples) {
                runCatching { repository.onSample(sample) }
                    .onFailure { Log.e(TAG, "Messwert konnte nicht gespeichert werden", it) }
            }
        }
        scope.launch {
            // conflate + delay: Benachrichtigung höchstens alle ~10 s aktualisieren, immer mit dem neuesten Wert.
            repository.observeToday().conflate().collect { steps ->
                updateNotification(steps)
                delay(NOTIFICATION_MIN_INTERVAL_MS)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (startFailed) return START_NOT_STICKY
        registerSensor()
        return START_STICKY
    }

    private fun registerSensor() {
        if (registered) return
        val sm = getSystemService(SensorManager::class.java)
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (sm == null || sensor == null) {
            Log.w(TAG, "Kein Schrittzähler-Sensor, Service beendet sich")
            stopSelf()
            return
        }
        sensorManager = sm
        // Batching: Der Sensor darf Events bis zu MAX_REPORT_LATENCY_US sammeln. Das spart Akku;
        // die Zählerwerte bleiben korrekt, weil wir immer den kumulierten Stand verwenden.
        registered = sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL, MAX_REPORT_LATENCY_US)
        if (!registered) {
            Log.w(TAG, "registerListener lieferte false")
            stopSelf()
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_STEP_COUNTER || event.values.isEmpty()) return
        samples.trySend(sampleFactory.create(event.values[0], event.timestamp))
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDestroy() {
        if (registered) sensorManager?.unregisterListener(this)
        registered = false
        samples.close()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.channel_tracking_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.channel_tracking_description)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(steps: Int?): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = if (steps == null) {
            getString(R.string.notification_text_idle)
        } else {
            getString(R.string.notification_text_steps, numberFormat.format(steps))
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_steps)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun updateNotification(steps: Int) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(steps))
    }

    private companion object {
        const val TAG = "StepCounterService"
        const val CHANNEL_ID = "step_tracking"
        const val NOTIFICATION_ID = 1001
        const val NOTIFICATION_MIN_INTERVAL_MS = 10_000L

        /** Maximale Verzögerung, mit der der Sensor Events bündeln darf (10 s). */
        const val MAX_REPORT_LATENCY_US = 10_000_000
    }
}
