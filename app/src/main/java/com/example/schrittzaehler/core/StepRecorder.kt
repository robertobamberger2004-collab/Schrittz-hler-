package com.example.schrittzaehler.core

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/** Persistenz-Abstraktion, damit die Aufzeichnungslogik ohne Android/Room testbar bleibt. */
interface StepStore {
    suspend fun <T> inTransaction(block: suspend () -> T): T
    suspend fun loadState(): TrackerState
    suspend fun saveState(state: TrackerState)

    /** Addiert [steps] auf den Tageswert von [date] (legt den Tag bei Bedarf an). */
    suspend fun addSteps(date: LocalDate, steps: Int)
}

/**
 * Verarbeitet Sensor-Messwerte seriell und atomar:
 * Zustand laden -> [StepAccumulator] -> Tagesschritte + neuen Zustand in einer Transaktion schreiben.
 *
 * Der Mutex stellt sicher, dass Service und Worker nicht gleichzeitig denselben Zustand lesen.
 * Die Reihenfolge verspäteter Messwerte regelt der Zeitstempel im [StepAccumulator].
 */
class StepRecorder(
    private val store: StepStore,
    private val today: () -> LocalDate = { LocalDate.now() },
) {
    private val mutex = Mutex()

    suspend fun onSample(sample: SensorSample): Accumulation = mutex.withLock {
        store.inTransaction {
            val state = store.loadState()
            val result = StepAccumulator.apply(
                state,
                Reading(
                    counter = sample.counter,
                    timestampNanos = sample.timestampNanos,
                    bootId = sample.bootId,
                    wallClockMs = sample.wallClockMs,
                    date = today(),
                ),
            )
            if (result.addedSteps > 0) {
                store.addSteps(result.date, result.addedSteps.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            }
            if (result.newState != state) {
                store.saveState(result.newState)
            }
            result
        }
    }
}
