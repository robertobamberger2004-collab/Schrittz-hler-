package com.example.schrittzaehler

import android.app.Application
import com.example.schrittzaehler.core.StepRecorder
import com.example.schrittzaehler.core.DashboardModel
import com.example.schrittzaehler.data.RoomStepStore
import com.example.schrittzaehler.data.RoomTravelLedger
import com.example.schrittzaehler.data.RouteStore
import com.example.schrittzaehler.data.TripEngine
import com.example.schrittzaehler.net.NominatimClient
import com.example.schrittzaehler.net.OsrmClient
import com.example.schrittzaehler.data.SettingsStore
import com.example.schrittzaehler.data.StepDatabase
import com.example.schrittzaehler.data.StepRepository
import com.example.schrittzaehler.tracking.StepSyncWorker

/** Hält die Singletons; Service, Worker, Receiver und UI greifen alle auf dasselbe Repository zu. */
class StepApp : Application() {
    val database: StepDatabase by lazy { StepDatabase.create(this) }
    val settings: SettingsStore by lazy { SettingsStore(this) }
    val routeStore: RouteStore by lazy { RouteStore(this) }
    val tripEngine: TripEngine by lazy { TripEngine(database, routeStore) }
    val osrm: OsrmClient by lazy { OsrmClient() }
    val nominatim: NominatimClient by lazy { NominatimClient() }

    val repository: StepRepository by lazy {
        val recorder = StepRecorder(
            store = RoomStepStore(database),
            ledger = RoomTravelLedger(database.tripDao()),
            // Schrittlänge in Metern aus der aktuell eingestellten Körpergröße
            strideMeters = { DashboardModel.strideCm(settings.state.value.heightCm) / 100.0 },
        )
        // Nach jeder Aufzeichnung wandert die Weltreise-Position weiter, auch wenn die App nicht offen ist.
        StepRepository(database.stepDao(), recorder, onRecorded = { tripEngine.sync() })
    }

    override fun onCreate() {
        super.onCreate()
        // Sicherheitsnetz: liest den Hardware-Zähler alle ~15 Min, falls der Service vom System beendet wurde.
        StepSyncWorker.schedule(this)
    }
}
