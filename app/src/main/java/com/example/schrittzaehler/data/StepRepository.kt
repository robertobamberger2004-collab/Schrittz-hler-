package com.example.schrittzaehler.data

import com.example.schrittzaehler.core.HISTORY_DAYS
import com.example.schrittzaehler.core.SensorSample
import com.example.schrittzaehler.core.StepRecorder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/** Tageswerte der letzten [HISTORY_DAYS] Tage plus das Datum, auf das sich "heute" bezieht. */
data class Snapshot(val today: LocalDate, val byDate: Map<LocalDate, Int>)

/** Emittiert das aktuelle Datum und bei Tageswechsel (spätestens nach [periodMs]) das neue. */
fun dateTicker(periodMs: Long = 30_000L, clock: () -> LocalDate = { LocalDate.now() }): Flow<LocalDate> =
    flow {
        while (true) {
            emit(clock())
            delay(periodMs)
        }
    }.distinctUntilChanged()

class StepRepository(
    private val dao: StepDao,
    private val recorder: StepRecorder,
    private val dateFlow: Flow<LocalDate> = dateTicker(),
    private val onRecorded: suspend () -> Unit = {},
) {
    suspend fun onSample(sample: SensorSample) {
        recorder.onSample(sample)
        // Ein Fehler der Weltreise darf die Schrittzählung nie stören.
        try { onRecorded() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { /* nächster Messwert versucht es erneut */ }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeSnapshot(): Flow<Snapshot> =
        dateFlow.flatMapLatest { today ->
            val from = today.minusDays(HISTORY_DAYS - 1L).toString()
            dao.observeSince(from).map { rows ->
                Snapshot(today, rows.associate { LocalDate.parse(it.date) to it.steps })
            }
        }

    fun observeToday(): Flow<Int> =
        observeSnapshot().map { it.byDate[it.today] ?: 0 }.distinctUntilChanged()
}
