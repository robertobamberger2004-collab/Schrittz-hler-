package com.example.schrittzaehler.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

private class FakeStepStore : StepStore {
    var state = TrackerState()
    val days = mutableMapOf<LocalDate, Int>()
    var stateWrites = 0
    var stepWrites = 0

    override suspend fun <T> inTransaction(block: suspend () -> T): T = block()
    override suspend fun loadState() = state
    override suspend fun saveState(state: TrackerState) {
        this.state = state
        stateWrites++
    }

    override suspend fun addSteps(date: LocalDate, steps: Int) {
        days[date] = (days[date] ?: 0) + steps
        stepWrites++
    }
}

class StepRecorderTest {

    private val d15 = LocalDate.of(2026, 12, 15)
    private val d16 = LocalDate.of(2026, 12, 16)
    private val sec = 1_000_000_000L

    private val store = FakeStepStore()
    private var today = d15
    private val recorder = StepRecorder(store) { today }

    private var wall = 1_700_000_000_000L

    private fun feed(counter: Long, tsSec: Long, boot: Int = 7) = runBlocking {
        wall += 1_000
        recorder.onSample(SensorSample(counter, tsSec * sec, boot, wall))
    }

    @Test
    fun firstSampleCreatesNoStepsAndNoDayRow() {
        feed(10_000, 10)
        assertEquals(0, store.days.size)
        assertEquals(10_000L, store.state.lastCounter)
    }

    @Test
    fun stepsAreSummedPerDay() {
        feed(1_000, 10)
        feed(1_100, 20)
        feed(1_250, 30)
        assertEquals(250, store.days[d15])
    }

    @Test
    fun stepsAfterMidnightGoToNewDayAndOldDayStaysUntouched() {
        feed(1_000, 10)
        feed(1_100, 20)
        today = d16
        feed(1_160, 30)
        assertEquals(100, store.days[d15])
        assertEquals(60, store.days[d16])
    }

    @Test
    fun rebootIsCountedFromZeroAndContinuesCleanly() {
        feed(5_000, 100, boot = 7)
        feed(5_200, 110, boot = 7) // +200
        feed(80, 40, boot = 8)     // Neustart: +80
        feed(130, 70, boot = 8)    // +50
        assertEquals(330, store.days[d15])
    }

    @Test
    fun repeatedAndLateSamplesDoNotChangeTotal() {
        feed(1_000, 10)
        feed(1_100, 20)
        feed(1_100, 20)  // Duplikat
        feed(1_050, 15)  // verspätet
        feed(1_120, 30)
        assertEquals(120, store.days[d15])
    }

    @Test
    fun noWritesWhenNothingChanges() {
        feed(1_000, 10)
        val stepWrites = store.stepWrites
        feed(1_000, 10) // identischer Messwert inkl. Zeitstempel
        assertEquals(stepWrites, store.stepWrites)
        assertNull(store.days[d15])
    }
}
