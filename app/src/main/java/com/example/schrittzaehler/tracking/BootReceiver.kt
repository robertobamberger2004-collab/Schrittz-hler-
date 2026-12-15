package com.example.schrittzaehler.tracking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Startet die Erfassung nach einem Neustart neu. Dass der Zähler dabei bei 0 beginnt, erkennt die
 * Logik selbst über die Boot-ID – der Receiver muss dafür nichts speichern.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        TrackingController.startService(context)
    }
}
