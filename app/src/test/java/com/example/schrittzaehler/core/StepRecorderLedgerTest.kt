package com.example.schrittzaehler.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

private class MemStore : StepStore {
    var state = TrackerState()
    val days = mutableMapOf<LocalDate, Int>()
    override suspend fun <T> inTransaction(block: suspend () -> T): T = block()
    override suspend fun loadState() = state
    override suspend fun saveState(state: TrackerState) { this.state = state }
    override suspend fun addSteps(date: LocalDate, steps: Int) { days[date] = (days[date] ?: 0) + steps }
}

private class MemLedger : TravelLedger {
    var meters = 0.0
    val byDate = mutableMapOf<LocalDate, Double>()
    var calls = 0
    override suspend fun credit(date: LocalDate, meters: Double) {
        this.meters += meters; calls++
        byDate[date] = (byDate[date] ?: 0.0) + meters
    }
}

class StepRecorderLedgerTest {
    private val store = MemStore()
    private val ledger = MemLedger()
    private var stride = 0.75
    private var today = LocalDate.of(2026, 12, 15)
    private val recorder = StepRecorder(store, ledger, { stride }) { today }
    private val sec = 1_000_000_000L
    private var wall = 1_700_000_000_000L

    private fun feed(counter: Long, tsSec: Long, boot: Int = 7) = runBlocking {
        wall += 1_000
        recorder.onSample(SensorSample(counter, tsSec * sec, boot, wall))
    }

    @Test
    fun everyStepIsCreditedExactlyOnce() {
        feed(1_000, 10)            // Basislinie: keine Schritte
        feed(1_100, 20)            // +100
        feed(1_100, 20)            // Duplikat
        feed(1_050, 15)            // verspätet
        feed(1_300, 30)            // +200
        assertEquals(300, store.days[today])
        assertEquals(300 * 0.75, ledger.meters, 1e-9)
        assertEquals(2, ledger.calls)
    }

    @Test
    fun ledgerAlwaysMatchesStoredStepsTimesStride() {
        feed(500, 10)
        for (i in 1..50) feed(500L + i * 37, 10L + i)
        assertEquals(store.days[today]!! * stride, ledger.meters, 1e-6)
    }

    @Test
    fun rebootCreditsOnlyNewSteps() {
        feed(5_000, 100, boot = 7)
        feed(5_200, 110, boot = 7)   // +200
        feed(80, 40, boot = 8)       // Neustart: +80
        assertEquals(280 * 0.75, ledger.meters, 1e-9)
    }

    @Test
    fun strideChangeOnlyAffectsFutureSteps() {
        feed(1_000, 10)
        feed(1_100, 20)              // 100 * 0,75
        stride = 0.80
        feed(1_200, 30)              // 100 * 0,80
        assertEquals(75.0 + 80.0, ledger.meters, 1e-9)
    }

    @Test
    fun creditsAreBookedOnTheDayOfTheSteps() {
        feed(1_000, 10)
        feed(1_100, 20)
        today = today.plusDays(1)
        feed(1_150, 30)
        assertEquals(75.0, ledger.byDate[LocalDate.of(2026, 12, 15)]!!, 1e-9)
        assertEquals(37.5, ledger.byDate[LocalDate.of(2026, 12, 16)]!!, 1e-9)
    }

    @Test
    fun recorderWithoutLedgerStillWorks() {
        val plain = StepRecorder(store) { today }
        runBlocking { plain.onSample(SensorSample(100, 1 * sec, 7, wall)); plain.onSample(SensorSample(150, 2 * sec, 7, wall + 1)) }
        assertEquals(50, store.days[today])
    }
}
