package com.example.schrittzaehler

import android.app.Application
import com.example.schrittzaehler.core.StepRecorder
import com.example.schrittzaehler.data.RoomStepStore
import com.example.schrittzaehler.data.SettingsStore
import com.example.schrittzaehler.data.StepDatabase
import com.example.schrittzaehler.data.StepRepository
import com.example.schrittzaehler.tracking.StepSyncWorker

/** Hält die Singletons; Service, Worker, Receiver und UI greifen alle auf dasselbe Repository zu. */
class StepApp : Application() {
    val database: StepDatabase by lazy { StepDatabase.create(this) }
    val repository: StepRepository by lazy {
        StepRepository(database.stepDao(), StepRecorder(RoomStepStore(database)))
    }
    val settings: SettingsStore by lazy { SettingsStore(this) }

    override fun onCreate() {
        super.onCreate()
        // Sicherheitsnetz: liest den Hardware-Zähler alle ~15 Min, falls der Service vom System beendet wurde.
        StepSyncWorker.schedule(this)
    }
}
