package com.example.schrittzaehler.tracking

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.schrittzaehler.core.SensorSample
import com.example.schrittzaehler.core.UNKNOWN_BOOT

object TrackingController {
    private const val TAG = "TrackingController"

    fun hasActivityPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED

    fun hasStepSensor(context: Context): Boolean =
        context.getSystemService(SensorManager::class.java)
            ?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    /** Startet den Foreground-Service (idempotent). Gibt false zurück, wenn der Start nicht möglich war. */
    fun startService(context: Context): Boolean {
        if (!hasActivityPermission(context) || !hasStepSensor(context)) return false
        return try {
            ContextCompat.startForegroundService(context, Intent(context, StepCounterService::class.java))
            true
        } catch (e: Exception) {
            // z. B. ForegroundServiceStartNotAllowedException, wenn die App im Hintergrund ist.
            Log.w(TAG, "Service konnte nicht gestartet werden", e)
            false
        }
    }
}

/** Erzeugt [SensorSample]s mit Boot-ID und Zeitstempeln. */
class SampleFactory(context: Context) {
    // BOOT_COUNT steigt bei jedem Neustart; ändert sich innerhalb eines Prozesses nicht.
    private val bootId: Int = runCatching {
        Settings.Global.getInt(context.applicationContext.contentResolver, Settings.Global.BOOT_COUNT, UNKNOWN_BOOT)
    }.getOrDefault(UNKNOWN_BOOT)

    fun create(rawCounter: Float, eventTimestampNanos: Long): SensorSample = SensorSample(
        counter = rawCounter.toLong(), // Float ist bis 2^24 (~16,7 Mio.) exakt – deutlich mehr als Schritte seit Boot.
        timestampNanos = if (eventTimestampNanos > 0) eventTimestampNanos else SystemClock.elapsedRealtimeNanos(),
        bootId = bootId,
        wallClockMs = System.currentTimeMillis(),
    )
}
