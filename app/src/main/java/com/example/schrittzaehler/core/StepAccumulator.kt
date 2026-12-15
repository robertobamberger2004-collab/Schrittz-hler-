package com.example.schrittzaehler.core

import java.time.LocalDate

/** Wert für "Boot-ID unbekannt" (Settings.Global.BOOT_COUNT nicht lesbar). */
const val UNKNOWN_BOOT = -1

/**
 * Ist die Boot-ID unbekannt und ein Messwert "älter" als der letzte, entscheidet der Wanduhr-Abstand:
 * Liegt die letzte Messung länger zurück als dieser Wert, war es ein Neustart – sonst ein verspäteter Messwert.
 */
const val UNKNOWN_BOOT_REBOOT_GAP_MS = 120_000L

/** Persistierter Zustand des Trackers (genau eine Zeile in der Datenbank). */
data class TrackerState(
    /** Letzter verarbeiteter Rohwert von TYPE_STEP_COUNTER (Schritte seit Boot); null = noch keine Basis. */
    val lastCounter: Long? = null,
    /** Zeitstempel (elapsedRealtime, ns) des letzten verarbeiteten Messwerts. */
    val lastTimestampNanos: Long = 0L,
    /** Boot-ID des letzten Messwerts. */
    val bootId: Int = UNKNOWN_BOOT,
    /** Wanduhrzeit (ms) des letzten verarbeiteten Messwerts. */
    val lastWallMs: Long = 0L,
)

/** Ein Rohmesswert des Sensors, ergänzt um Kontext. */
data class SensorSample(
    val counter: Long,
    val timestampNanos: Long,
    val bootId: Int,
    val wallClockMs: Long,
)

/** Messwert plus das Datum, dem neue Schritte zugeordnet werden. */
data class Reading(
    val counter: Long,
    val timestampNanos: Long,
    val bootId: Int,
    val wallClockMs: Long,
    val date: LocalDate,
)

enum class AccumulationKind {
    /** Erste Messung überhaupt: nur Basis setzen, keine Schritte zählen. */
    BASELINE_SET,

    /** Normalfall: Zähler ist gewachsen. */
    DELTA,

    /** Neustart erkannt: der Zähler begann bei 0, also zählt der gesamte Wert. */
    REBOOT,

    /** Zähler fiel ohne Neustart (Sensor-Reset): wie Neustart behandelt. */
    SENSOR_RESET,

    /** Verspäteter/doppelter Messwert, älter als der letzte: ignoriert. */
    STALE,

    /** Gleicher Zählerstand, nichts zu tun. */
    UNCHANGED,
}

data class Accumulation(
    val newState: TrackerState,
    val addedSteps: Long,
    val date: LocalDate,
    val kind: AccumulationKind,
)

/**
 * Reine Funktion, die aus altem Zustand und neuem Messwert die zu addierenden Schritte berechnet.
 * Keine Android-Abhängigkeiten, daher vollständig per JVM-Unit-Test prüfbar.
 */
object StepAccumulator {

    fun apply(state: TrackerState, reading: Reading): Accumulation {
        val last = state.lastCounter

        // Ungültiger Rohwert: nichts ändern.
        if (reading.counter < 0) {
            return Accumulation(state, 0, reading.date, AccumulationKind.UNCHANGED)
        }

        val fresh = TrackerState(
            lastCounter = reading.counter,
            lastTimestampNanos = reading.timestampNanos,
            bootId = reading.bootId,
            lastWallMs = reading.wallClockMs,
        )

        if (last == null) {
            return Accumulation(fresh, 0, reading.date, AccumulationKind.BASELINE_SET)
        }

        val bootKnown = state.bootId != UNKNOWN_BOOT && reading.bootId != UNKNOWN_BOOT
        val olderThanLast = reading.timestampNanos < state.lastTimestampNanos

        return when {
            // Andere Boot-ID: Gerät wurde neu gestartet, Zähler begann bei 0.
            bootKnown && state.bootId != reading.bootId ->
                Accumulation(fresh, reading.counter, reading.date, AccumulationKind.REBOOT)

            // Boot-ID unbekannt: großer Wanduhr-Abstand + älterer Zeitstempel = Neustart.
            !bootKnown && olderThanLast &&
                reading.wallClockMs - state.lastWallMs > UNKNOWN_BOOT_REBOOT_GAP_MS ->
                Accumulation(fresh, reading.counter, reading.date, AccumulationKind.REBOOT)

            // Älter als der zuletzt verarbeitete Wert (gleicher Boot): verspätet, ignorieren.
            olderThanLast ->
                Accumulation(state, 0, reading.date, AccumulationKind.STALE)

            // Gleicher Boot, neuerer Zeitstempel, aber kleinerer Zähler: Sensor wurde zurückgesetzt.
            reading.counter < last ->
                Accumulation(fresh, reading.counter, reading.date, AccumulationKind.SENSOR_RESET)

            reading.counter == last ->
                Accumulation(fresh, 0, reading.date, AccumulationKind.UNCHANGED)

            else ->
                Accumulation(fresh, reading.counter - last, reading.date, AccumulationKind.DELTA)
        }
    }
}
